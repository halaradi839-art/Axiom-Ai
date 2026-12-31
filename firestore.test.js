const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_axiom_01";
const BOB_UID = "bob_axiom_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write messages or settings", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "USER",
      text: "Unauthorized",
      failed: false,
      errorKind: "NONE",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );
});

test("Owner can create, list, update, and delete valid messages matching Kotlin payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const msgRef = aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1");

  // Empty subcollection list must succeed (no resource.data reference in allow list)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").orderBy("createdAt", "asc").get()
  );

  // User message create payload (no @DocumentId `id`, no null retryPrompt)
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      role: "USER",
      text: "Explain entropy without poetry.",
      failed: false,
      errorKind: "NONE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Error card message create payload with retryPrompt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_err_1").set({
      userId: ALICE_UID,
      role: "ASSISTANT",
      text: "",
      failed: true,
      errorKind: "RATE_LIMIT",
      retryPrompt: "Explain entropy without poetry.",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update on mutable fields only
  await assertSucceeds(
    msgRef.update({
      text: "Updated prompt.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(msgRef.get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("messages").orderBy("createdAt", "asc").get()
  );
  await assertSucceeds(msgRef.delete());
});

test("Messages reject shadow fields, @DocumentId id, future timestamps, immutable mutations, and invalid roles", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const msgs = aliceDb.collection("users").doc(ALICE_UID).collection("messages");

  // Shadow/ghost field rejected
  await assertFails(
    msgs.doc("msg_ghost").set({
      userId: ALICE_UID,
      role: "USER",
      text: "Ghost field",
      failed: false,
      errorKind: "NONE",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Explicit `id` field rejected (matches @DocumentId invariant)
  await assertFails(
    msgs.doc("msg_with_id").set({
      id: "msg_with_id",
      userId: ALICE_UID,
      role: "USER",
      text: "Has id field",
      failed: false,
      errorKind: "NONE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Tampered future timestamp rejected
  await assertFails(
    msgs.doc("msg_future").set({
      userId: ALICE_UID,
      role: "USER",
      text: "From the future",
      failed: false,
      errorKind: "NONE",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Invalid role rejected
  await assertFails(
    msgs.doc("msg_role").set({
      userId: ALICE_UID,
      role: "SYSTEM",
      text: "Injected role",
      failed: false,
      errorKind: "NONE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Oversized text rejected
  await assertFails(
    msgs.doc("msg_big").set({
      userId: ALICE_UID,
      role: "USER",
      text: "a".repeat(32001),
      failed: false,
      errorKind: "NONE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mismatched userId rejected
  await assertFails(
    msgs.doc("msg_spoof").set({
      userId: BOB_UID,
      role: "USER",
      text: "Spoofed owner",
      failed: false,
      errorKind: "NONE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Seed valid doc to test immutable field updates
  await assertSucceeds(
    msgs.doc("msg_valid").set({
      userId: ALICE_UID,
      role: "USER",
      text: "Original",
      failed: false,
      errorKind: "NONE",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    msgs.doc("msg_valid").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    msgs.doc("msg_valid").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user isolation blocks Bob from reading, listing, modifying, or deleting Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    const ts = new Date(Date.now() - 5000);
    await adminDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "USER",
      text: "Private prompt",
      failed: false,
      errorKind: "NONE",
      createdAt: ts,
      updatedAt: ts,
    });
    await adminDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").set({
      userId: ALICE_UID,
      ttsEnabled: true,
      themeMode: "DARK",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").update({
      text: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get());
});

test("Owner can create and update user settings with valid theme enum and booleans", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const prefsRef = aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences");

  await assertSucceeds(
    prefsRef.set({
      userId: ALICE_UID,
      ttsEnabled: false,
      themeMode: "DARK",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    prefsRef.update({
      ttsEnabled: true,
      themeMode: "LIGHT",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Invalid themeMode rejected
  await assertFails(
    prefsRef.update({
      themeMode: "NEON",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost key rejected
  await assertFails(
    prefsRef.update({
      extraFlag: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Unknown root collections are denied by global safety net", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("messages").get());
  await assertFails(aliceDb.collection("admins").doc(ALICE_UID).set({ role: "admin" }));
});
