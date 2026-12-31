package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.ChatRepository
import com.example.data.local.ChatErrorKind
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

class FirestoreChatRepository(
    private val db: FirebaseFirestore,
    private val scopedUserId: String,
    private val auth: FirebaseAuth = Firebase.auth
) : ChatRepository {

    constructor(context: Context, scopedUserId: String) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        scopedUserId = scopedUserId
    )

    private val idToDocId = ConcurrentHashMap<Long, String>()

    private fun requireUserId(): String {
        val current = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(current == scopedUserId) { "Signed-in user changed; refusing cross-user Firestore operation." }
        return current
    }

    private fun messagesCollection(uid: String) =
        db.collection("users").document(uid).collection("messages")

    private fun settingsDoc(uid: String) =
        db.collection("users").document(uid)
            .collection("settings")
            .document(FirestoreUserSettings.DOC_ID)

    override val messages: Flow<List<MessageEntity>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/messages"
        emitAll(
            messagesCollection(uid)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    val list = snapshot.toObjects(
                        FirestoreMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toUiMessage() }
                    idToDocId.clear()
                    list.forEach { msg ->
                        if (msg.docId.isNotEmpty()) {
                            idToDocId[msg.id] = msg.docId
                        }
                    }
                    list
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSettings(): Flow<FirestoreUserSettings?> = flow {
        val uid = requireUserId()
        val path = "users/$uid/settings/${FirestoreUserSettings.DOC_ID}"
        emitAll(
            settingsDoc(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            FirestoreUserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveSettings(ttsEnabled: Boolean, themeMode: ThemeMode): Result<Unit> {
        var path = "users/$scopedUserId/settings/${FirestoreUserSettings.DOC_ID}"
        return try {
            val uid = requireUserId()
            val ref = settingsDoc(uid)
            path = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(FirestoreUserSettings.buildUpdatePayload(ttsEnabled, themeMode)).await()
            } else {
                ref.set(FirestoreUserSettings.buildCreatePayload(uid, ttsEnabled, themeMode)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun addUserMessage(text: String, timestamp: Long): Long =
        createMessage(
            role = MessageRole.USER,
            text = text,
            failed = false,
            errorKind = ChatErrorKind.NONE,
            retryPrompt = null
        ).getOrDefault(0L)

    override suspend fun addAssistantMessage(text: String, timestamp: Long): Long =
        createMessage(
            role = MessageRole.ASSISTANT,
            text = text,
            failed = false,
            errorKind = ChatErrorKind.NONE,
            retryPrompt = null
        ).getOrDefault(0L)

    override suspend fun addErrorMessage(
        errorKind: ChatErrorKind,
        retryPrompt: String,
        timestamp: Long
    ): Long =
        createMessage(
            role = MessageRole.ASSISTANT,
            text = "",
            failed = true,
            errorKind = errorKind,
            retryPrompt = retryPrompt
        ).getOrDefault(0L)

    private suspend fun createMessage(
        role: String,
        text: String,
        failed: Boolean,
        errorKind: ChatErrorKind,
        retryPrompt: String?
    ): Result<Long> {
        var docPath = "users/$scopedUserId/messages"
        return try {
            val uid = requireUserId()
            val docRef = messagesCollection(uid).document()
            docPath = docRef.path
            val payload = FirestoreMessage.buildCreatePayload(
                userId = uid,
                role = role,
                text = text,
                failed = failed,
                errorKind = errorKind,
                retryPrompt = retryPrompt
            )
            docRef.set(payload).await()
            val numericId = docRef.id.hashCode().toLong() and 0x7FFF_FFFFL
            idToDocId[numericId] = docRef.id
            Result.success(numericId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteMessage(id: Long) {
        val docId = idToDocId[id] ?: return
        deleteMessageByDocId(docId)
    }

    suspend fun deleteMessageByDocId(docId: String): Result<Unit> {
        if (docId.isBlank()) return Result.success(Unit)
        var docPath = "users/$scopedUserId/messages/$docId"
        return try {
            val uid = requireUserId()
            val ref = messagesCollection(uid).document(docId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun clearChat() {
        clearChatResult()
    }

    suspend fun clearChatResult(): Result<Unit> {
        var path = "users/$scopedUserId/messages"
        return try {
            val uid = requireUserId()
            val col = messagesCollection(uid)
            path = col.path
            val snapshot = col.get().await()
            if (snapshot.isEmpty) {
                return Result.success(Unit)
            }
            val chunks = snapshot.documents.chunked(BATCH_DELETE_LIMIT)
            for (chunk in chunks) {
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            idToDocId.clear()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        private const val BATCH_DELETE_LIMIT = 450
    }
}
