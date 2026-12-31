package com.example

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ChatRepository
import com.example.data.RoomChatRepository
import com.example.data.ai.AxiomAiService
import com.example.data.ai.AxiomPersona
import com.example.data.ai.ChatTurn
import com.example.data.local.AxiomDatabase
import com.example.data.local.AxiomPreferences
import com.example.data.local.ChatErrorKind
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.ui.AxiomScreen
import com.example.ui.AxiomUiState
import com.example.ui.AxiomViewModel
import com.example.ui.CallScreen
import com.example.ui.components.CoreVisualState
import com.example.ui.theme.AxiomTheme
import com.example.ui.theme.ThemeMode
import com.example.util.NetworkMonitor
import com.example.voice.SpeechOutput
import com.example.voice.TtsSpeaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AxiomUnitAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var database: AxiomDatabase
    private lateinit var roomRepository: ChatRepository
    private lateinit var vmRepository: FakeChatRepository
    private lateinit var fakePrefs: FakeAxiomPreferences
    private lateinit var fakeNetwork: FakeNetworkMonitor
    private lateinit var fakeSpeech: FakeSpeechOutput

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AxiomDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        roomRepository = RoomChatRepository(database.messageDao())
        vmRepository = FakeChatRepository()
        fakePrefs = FakeAxiomPreferences()
        fakeNetwork = FakeNetworkMonitor(online = true)
        fakeSpeech = FakeSpeechOutput()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `room persistence saves orders deletes and clears messages`() = runTest {
        val userId = roomRepository.addUserMessage("Hello Axiom", timestamp = 100L)
        val replyId = roomRepository.addAssistantMessage("Proceed.", timestamp = 200L)
        val loaded = roomRepository.messages.first()
        assertEquals(2, loaded.size)
        assertEquals(userId, loaded[0].id)
        assertEquals(replyId, loaded[1].id)
        assertEquals(MessageRole.USER, loaded[0].role)
        assertEquals("Proceed.", loaded[1].text)

        roomRepository.deleteMessage(replyId)
        assertEquals(1, roomRepository.messages.first().size)

        roomRepository.clearChat()
        assertTrue(roomRepository.messages.first().isEmpty())
    }

    @Test
    fun `error classification maps offline rate limit timeout app check and generic`() {
        assertEquals(
            ChatErrorKind.NO_INTERNET,
            AxiomPersona.classifyError(UnknownHostException("Unable to resolve host"))
        )
        assertEquals(
            ChatErrorKind.RATE_LIMIT,
            AxiomPersona.classifyError(RuntimeException("HTTP 429 quota exceeded"))
        )
        assertEquals(
            ChatErrorKind.TIMEOUT,
            AxiomPersona.classifyError(SocketTimeoutException("Read timed out"))
        )
        assertEquals(
            ChatErrorKind.APP_CHECK,
            AxiomPersona.classifyError(RuntimeException("HTTP 403 App Check token invalid"))
        )
        assertEquals(
            ChatErrorKind.FAILED,
            AxiomPersona.classifyError(IllegalStateException("Unexpected error"))
        )
    }

    @Test
    fun `tts pitch is low and markdown sanitizer strips formatting`() {
        assertTrue(TtsSpeaker.LOW_VOICE_PITCH <= 0.60f)
        val raw = "## Status\n- **Precision** is *mandatory*\nUse `val x = 1`.\n```kotlin\nfun main() {}\n```"
        val cleaned = TtsSpeaker.stripMarkdownForSpeech(raw)
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("```"))
        assertFalse(cleaned.contains("`"))
        assertTrue(cleaned.contains("Precision is mandatory"))
        assertTrue(cleaned.contains("Code snippet omitted."))
    }

    @Test
    fun `streaming reply saves to room and triggers tts only when enabled`() = runTest {
        val ai = FakeAxiomAiService(chunks = listOf("Acceptable ", "question."))
        val vm = AxiomViewModel(vmRepository, ai, fakePrefs, fakeNetwork, fakeSpeech)
        advanceUntilIdle()

        vm.sendMessage("Test prompt")
        advanceUntilIdle()

        var messages = vmRepository.messages.first()
        assertEquals(2, messages.size)
        assertEquals("Acceptable question.", messages[1].text)
        assertTrue(fakeSpeech.spokenTexts.isEmpty())

        vm.toggleTts()
        assertTrue(fakePrefs.isTtsEnabled())

        vm.sendMessage("Second prompt")
        advanceUntilIdle()

        messages = vmRepository.messages.first()
        assertEquals(4, messages.size)
        assertEquals(listOf("Acceptable question."), fakeSpeech.spokenTexts)
    }

    @Test
    fun `offline send shows no internet error and retry succeeds without duplicate user prompt`() = runTest {
        fakeNetwork.setOnline(false)
        val ai = FakeAxiomAiService(chunks = listOf("Back online."))
        val vm = AxiomViewModel(vmRepository, ai, fakePrefs, fakeNetwork, fakeSpeech)
        advanceUntilIdle()

        vm.sendMessage("Ping")
        advanceUntilIdle()

        val afterFail = vmRepository.messages.first()
        assertEquals(2, afterFail.size)
        assertEquals(MessageRole.USER, afterFail[0].role)
        assertTrue(afterFail[1].isError)
        assertEquals(ChatErrorKind.NO_INTERNET.name, afterFail[1].errorKind)
        assertEquals(CoreVisualState.OFFLINE, vm.uiState.value.coreState)

        fakeNetwork.setOnline(true)
        vm.retryMessage(afterFail[1])
        advanceUntilIdle()

        val afterRetry = vmRepository.messages.first()
        assertEquals(2, afterRetry.size)
        assertEquals("Ping", afterRetry[0].text)
        assertFalse(afterRetry[1].isError)
        assertEquals("Back online.", afterRetry[1].text)
    }

    @Test
    fun `rate limit and failed replies produce distinct retryable error cards`() = runTest {
        val rateLimitAi = FakeAxiomAiService(failure = RuntimeException("429 too many requests"))
        val vm = AxiomViewModel(vmRepository, rateLimitAi, fakePrefs, fakeNetwork, fakeSpeech)
        advanceUntilIdle()

        vm.sendMessage("Burst")
        advanceUntilIdle()
        val rateErr = vmRepository.messages.first().last()
        assertTrue(rateErr.isError)
        assertEquals(ChatErrorKind.RATE_LIMIT.name, rateErr.errorKind)
        assertEquals("Burst", rateErr.retryPrompt)

        val failAi = FakeAxiomAiService(failure = IllegalStateException("broken stream"))
        val vm2 = AxiomViewModel(vmRepository, failAi, fakePrefs, fakeNetwork, fakeSpeech)
        advanceUntilIdle()
        vm2.sendMessage("Oops")
        advanceUntilIdle()
        val genericErr = vmRepository.messages.first().last()
        assertTrue(genericErr.isError)
        assertEquals(ChatErrorKind.FAILED.name, genericErr.errorKind)
    }

    @Test
    fun `clear chat confirmation keeps history on cancel and wipes on confirm`() = runTest {
        val ai = FakeAxiomAiService(chunks = listOf("Stored."))
        val vm = AxiomViewModel(vmRepository, ai, fakePrefs, fakeNetwork, fakeSpeech)
        advanceUntilIdle()
        vm.sendMessage("Hello")
        advanceUntilIdle()
        assertEquals(2, vmRepository.messages.first().size)

        vm.requestClearChat()
        assertTrue(vm.uiState.value.showClearDialog)

        vm.dismissClearChatDialog()
        assertFalse(vm.uiState.value.showClearDialog)
        assertEquals(2, vmRepository.messages.first().size)

        vm.requestClearChat()
        vm.confirmClearChat()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.showClearDialog)
        assertTrue(vmRepository.messages.first().isEmpty())
    }

    @Test
    fun `theme toggles cleanly between dark and light and persists`() = runTest {
        val vm = AxiomViewModel(vmRepository, FakeAxiomAiService(), fakePrefs, fakeNetwork, fakeSpeech)
        assertEquals(ThemeMode.DARK, vm.uiState.value.themeMode)

        vm.toggleTheme()
        assertEquals(ThemeMode.LIGHT, vm.uiState.value.themeMode)
        assertEquals(ThemeMode.LIGHT, fakePrefs.getThemeMode())

        vm.toggleTheme()
        assertEquals(ThemeMode.DARK, vm.uiState.value.themeMode)
        assertEquals(ThemeMode.DARK, fakePrefs.getThemeMode())
    }

    @Test
    fun `mic denied banner still allows typing and sending`() = runTest {
        val ai = FakeAxiomAiService(chunks = listOf("Understood."))
        val vm = AxiomViewModel(vmRepository, ai, fakePrefs, fakeNetwork, fakeSpeech)
        advanceUntilIdle()

        vm.onMicPermissionDenied()
        assertTrue(vm.uiState.value.showMicPermissionDeniedBanner)

        vm.onInputChanged("Typed without mic")
        vm.sendMessage()
        advanceUntilIdle()

        val list = vmRepository.messages.first()
        assertEquals(2, list.size)
        assertEquals("Typed without mic", list[0].text)
        assertEquals("Understood.", list[1].text)
    }

    @Test
    fun `compose ui renders empty state clear dialog error retry and mic denied typing`() {
        var sentText: String? = null
        var retried = false
        var cleared = false
        val messages = listOf(
            MessageEntity(id = 1, role = MessageRole.USER, text = "Status?"),
            MessageEntity(
                id = 2,
                role = MessageRole.ASSISTANT,
                text = "",
                isError = true,
                errorKind = ChatErrorKind.RATE_LIMIT.name,
                retryPrompt = "Status?"
            )
        )

        composeRule.setContent {
            AxiomTheme(themeMode = ThemeMode.DARK) {
                AxiomScreen(
                    uiState = AxiomUiState(
                        messages = messages,
                        inputText = "Retry test",
                        showClearDialog = true,
                        showMicPermissionDeniedBanner = true
                    ),
                    snackbarHostState = remember { SnackbarHostState() },
                    onInputChanged = {},
                    onSend = { sentText = it ?: "from_input" },
                    onStopGeneration = {},
                    onMicClick = {},
                    onToggleTts = {},
                    onStopSpeaking = {},
                    onSpeakMessage = {},
                    onToggleTheme = {},
                    onRequestClearChat = {},
                    onDismissClearChat = {},
                    onConfirmClearChat = { cleared = true },
                    onRetryMessage = { retried = true },
                    onDismissMicBanner = {},
                    onOpenAppSettings = {},
                    onCopied = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("header_hexagon_core").assertIsDisplayed()
        composeRule.onNodeWithTag("mic_denied_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("message_input").assertIsEnabled()
        composeRule.onNodeWithTag("clear_chat_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_clear_button").performClick()
        assertTrue(cleared)

        composeRule.onNodeWithTag("error_card_rate_limit").assertIsDisplayed()
        composeRule.onNodeWithTag("retry_button").performClick()
        assertTrue(retried)

        composeRule.onNodeWithTag("send_button").performClick()
        assertEquals("from_input", sentText)
    }

    @Test
    fun `compose empty state supports typing and suggestion click`() {
        var typed = ""
        composeRule.setContent {
            AxiomTheme(themeMode = ThemeMode.LIGHT) {
                AxiomScreen(
                    uiState = AxiomUiState(),
                    snackbarHostState = remember { SnackbarHostState() },
                    onInputChanged = { typed = it },
                    onSend = {},
                    onStopGeneration = {},
                    onMicClick = {},
                    onToggleTts = {},
                    onStopSpeaking = {},
                    onSpeakMessage = {},
                    onToggleTheme = {},
                    onRequestClearChat = {},
                    onDismissClearChat = {},
                    onConfirmClearChat = {},
                    onRetryMessage = {},
                    onDismissMicBanner = {},
                    onOpenAppSettings = {},
                    onCopied = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_hexagon_core").assertIsDisplayed()
        composeRule.onNodeWithTag("tts_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("message_input").performTextInput("Hello")
        assertEquals("Hello", typed)
    }

    @Test
    fun `call mode speaks replies regardless of tts toggle and invokes turn callback`() = runTest {
        val ai = FakeAxiomAiService(chunks = listOf("Standing ", "by."))
        val vm = AxiomViewModel(vmRepository, ai, fakePrefs, fakeNetwork, fakeSpeech)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.ttsEnabled)
        vm.enterCall()
        assertTrue(vm.uiState.value.isInCall)
        assertFalse(vm.uiState.value.isCallMuted)

        var turnFinished = false
        vm.sendCallUtterance("Status report") {
            turnFinished = true
        }
        advanceUntilIdle()

        val saved = vmRepository.messages.first()
        assertEquals(2, saved.size)
        assertEquals("Status report", saved[0].text)
        assertEquals("Standing by.", saved[1].text)
        assertEquals(listOf("Standing by."), fakeSpeech.spokenTexts)
        assertEquals("Standing by.", vm.uiState.value.lastCallAxiomCaption)
        assertTrue(turnFinished)

        vm.setCallMuted(true)
        assertTrue(vm.uiState.value.isCallMuted)

        vm.exitCall()
        assertFalse(vm.uiState.value.isInCall)
        assertFalse(vm.uiState.value.isListening)
    }

    @Test
    fun `compose call screen renders body companion and call controls`() {
        var mutedToggled = false
        var interrupted = false
        var ended = false

        composeRule.setContent {
            AxiomTheme(themeMode = ThemeMode.DARK) {
                CallScreen(
                    uiState = AxiomUiState(
                        isInCall = true,
                        isSpeaking = true
                    ),
                    isMuted = false,
                    hasMicPermission = true,
                    lastUserUtterance = "Are you online?",
                    lastAxiomCaption = "Fully operational.",
                    onToggleMute = { mutedToggled = true },
                    onInterruptAndSpeak = { interrupted = true },
                    onEndCall = { ended = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("call_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("call_axiom_body").assertIsDisplayed()
        composeRule.onNodeWithTag("call_captions_button").assertIsDisplayed()
        composeRule.onNodeWithTag("call_caption_card").assertIsDisplayed()

        composeRule.onNodeWithTag("call_mute_button").performClick()
        assertTrue(mutedToggled)

        composeRule.onNodeWithTag("call_speak_button").performClick()
        assertTrue(interrupted)

        composeRule.onNodeWithTag("call_end_button").performClick()
        assertTrue(ended)
    }
}

private class FakeChatRepository : ChatRepository {
    private var nextId = 1L
    private val backing = MutableStateFlow<List<MessageEntity>>(emptyList())
    override val messages: Flow<List<MessageEntity>> = backing

    override suspend fun addUserMessage(text: String, timestamp: Long): Long {
        val id = nextId++
        backing.value = backing.value + MessageEntity(
            id = id,
            role = MessageRole.USER,
            text = text,
            timestamp = timestamp
        )
        return id
    }

    override suspend fun addAssistantMessage(text: String, timestamp: Long): Long {
        val id = nextId++
        backing.value = backing.value + MessageEntity(
            id = id,
            role = MessageRole.ASSISTANT,
            text = text,
            timestamp = timestamp
        )
        return id
    }

    override suspend fun addErrorMessage(
        errorKind: ChatErrorKind,
        retryPrompt: String,
        timestamp: Long
    ): Long {
        val id = nextId++
        backing.value = backing.value + MessageEntity(
            id = id,
            role = MessageRole.ASSISTANT,
            text = "",
            timestamp = timestamp,
            isError = true,
            errorKind = errorKind.name,
            retryPrompt = retryPrompt
        )
        return id
    }

    override suspend fun deleteMessage(id: Long) {
        backing.value = backing.value.filterNot { it.id == id }
    }

    override suspend fun clearChat() {
        backing.value = emptyList()
    }
}

private class FakeAxiomAiService(
    private val chunks: List<String> = emptyList(),
    private val failure: Throwable? = null
) : AxiomAiService {
    override fun streamReply(history: List<ChatTurn>, userMessage: String): Flow<String> = flow {
        failure?.let { throw it }
        for (chunk in chunks) {
            emit(chunk)
        }
    }
}

private class FakeAxiomPreferences : AxiomPreferences {
    private var tts = false
    private var theme = ThemeMode.DARK
    override fun isTtsEnabled(): Boolean = tts
    override fun setTtsEnabled(enabled: Boolean) { tts = enabled }
    override fun getThemeMode(): ThemeMode = theme
    override fun setThemeMode(mode: ThemeMode) { theme = mode }
}

private class FakeNetworkMonitor(online: Boolean) : NetworkMonitor {
    private val state = MutableStateFlow(online)
    fun setOnline(online: Boolean) { state.value = online }
    override fun isOnline(): Boolean = state.value
    override fun observeIsOnline(): Flow<Boolean> = state
}

private class FakeSpeechOutput : SpeechOutput {
    val spokenTexts = mutableListOf<String>()
    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking
    private val _isAvailable = MutableStateFlow(true)
    override val isAvailable: StateFlow<Boolean> = _isAvailable
    override fun speak(text: String, onFinished: (() -> Unit)?) {
        spokenTexts.add(text)
        onFinished?.invoke()
    }
    override fun stop() {
        _isSpeaking.value = false
    }
    override fun shutdown() = Unit
}
