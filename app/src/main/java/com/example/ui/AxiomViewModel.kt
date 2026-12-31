package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ChatRepository
import com.example.data.ai.AxiomAiService
import com.example.data.ai.AxiomPersona
import com.example.data.ai.ChatTurn
import com.example.data.local.AxiomPreferences
import com.example.data.local.ChatErrorKind
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.data.remote.FirestoreUserSettings
import com.example.ui.components.CoreVisualState
import com.example.ui.theme.ThemeMode
import com.example.util.NetworkMonitor
import com.example.voice.SpeechOutput
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class UiNotice {
    TTS_ENABLED,
    TTS_DISABLED,
    TTS_UNAVAILABLE,
    THEME_DARK,
    THEME_LIGHT,
    CHAT_CLEARED,
    COPIED
}

data class AxiomUiState(
    val messages: List<MessageEntity> = emptyList(),
    val inputText: String = "",
    val streamingText: String = "",
    val isThinking: Boolean = false,
    val isStreaming: Boolean = false,
    val isOnline: Boolean = true,
    val isListening: Boolean = false,
    val micAmplitude: Float = 0f,
    val isSpeaking: Boolean = false,
    val ttsEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val showClearDialog: Boolean = false,
    val showMicPermissionDeniedBanner: Boolean = false,
    val isInCall: Boolean = false,
    val isCallMuted: Boolean = false,
    val lastCallUserUtterance: String = "",
    val lastCallAxiomCaption: String = ""
) {
    val isBusy: Boolean get() = isThinking || isStreaming

    val coreState: CoreVisualState
        get() = when {
            isListening -> CoreVisualState.LISTENING
            isStreaming -> CoreVisualState.STREAMING
            isThinking -> CoreVisualState.THINKING
            isSpeaking -> CoreVisualState.SPEAKING
            !isOnline -> CoreVisualState.OFFLINE
            messages.lastOrNull()?.isError == true -> CoreVisualState.ERROR
            else -> CoreVisualState.IDLE
        }
}

class AxiomViewModel(
    private val repository: ChatRepository,
    private val aiService: AxiomAiService,
    private val preferences: AxiomPreferences,
    private val networkMonitor: NetworkMonitor,
    private val speechOutput: SpeechOutput,
    private val remoteSettings: Flow<FirestoreUserSettings?>? = null,
    private val onPersistSettings: (suspend (ttsEnabled: Boolean, themeMode: ThemeMode) -> Unit)? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AxiomUiState(
            ttsEnabled = preferences.isTtsEnabled(),
            themeMode = preferences.getThemeMode(),
            isOnline = networkMonitor.isOnline()
        )
    )
    val uiState: StateFlow<AxiomUiState> = _uiState.asStateFlow()

    private val _notices = MutableSharedFlow<UiNotice>(extraBufferCapacity = 4)
    val notices: SharedFlow<UiNotice> = _notices.asSharedFlow()

    private val _errorNotices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errorNotices: SharedFlow<String> = _errorNotices.asSharedFlow()

    private var generationJob: Job? = null
    private var lastSubmittedTextBeforePartial: String = ""

    init {
        viewModelScope.launch {
            repository.messages
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing chat messages", rootError)
                    _errorNotices.tryEmit(
                        rootError.localizedMessage ?: "Unable to sync conversation history."
                    )
                }
                .collect { list ->
                    _uiState.update { it.copy(messages = list) }
                }
        }
        if (remoteSettings != null) {
            viewModelScope.launch {
                remoteSettings
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        Log.w(TAG, "Error observing synced settings", firestoreError ?: error)
                    }
                    .collect { settings ->
                        if (settings != null) {
                            val mode = settings.resolvedThemeMode()
                            preferences.setTtsEnabled(settings.ttsEnabled)
                            preferences.setThemeMode(mode)
                            _uiState.update {
                                it.copy(
                                    ttsEnabled = settings.ttsEnabled,
                                    themeMode = mode
                                )
                            }
                        }
                    }
            }
        }
        viewModelScope.launch {
            networkMonitor.observeIsOnline().collect { online ->
                _uiState.update { it.copy(isOnline = online) }
            }
        }
        viewModelScope.launch {
            speechOutput.isSpeaking.collect { speaking ->
                _uiState.update { it.copy(isSpeaking = speaking) }
            }
        }
    }

    fun onInputChanged(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun onSpeechListeningChanged(listening: Boolean, amplitude: Float) {
        if (listening && !_uiState.value.isListening) {
            lastSubmittedTextBeforePartial = _uiState.value.inputText.trim()
        }
        _uiState.update {
            it.copy(
                isListening = listening,
                micAmplitude = if (listening) amplitude else 0f
            )
        }
    }

    fun onSpeechPartialResult(transcript: String) {
        val combined = if (lastSubmittedTextBeforePartial.isEmpty()) {
            transcript
        } else {
            "$lastSubmittedTextBeforePartial $transcript"
        }
        _uiState.update { it.copy(inputText = combined) }
    }

    fun onSpeechFinalResult(transcript: String) {
        val combined = if (lastSubmittedTextBeforePartial.isEmpty()) {
            transcript
        } else {
            "$lastSubmittedTextBeforePartial $transcript"
        }
        lastSubmittedTextBeforePartial = ""
        _uiState.update {
            it.copy(
                inputText = combined,
                isListening = false,
                micAmplitude = 0f
            )
        }
    }

    fun onSpeechError(message: String) {
        lastSubmittedTextBeforePartial = ""
        _uiState.update { it.copy(isListening = false, micAmplitude = 0f) }
        _errorNotices.tryEmit(message)
    }

    fun onMicPermissionDenied() {
        _uiState.update {
            it.copy(
                showMicPermissionDeniedBanner = true,
                isListening = false,
                micAmplitude = 0f
            )
        }
    }

    fun onMicPermissionGranted() {
        _uiState.update { it.copy(showMicPermissionDeniedBanner = false) }
    }

    fun dismissMicPermissionBanner() {
        _uiState.update { it.copy(showMicPermissionDeniedBanner = false) }
    }

    fun toggleTts() {
        val newEnabled = !_uiState.value.ttsEnabled
        val currentTheme = _uiState.value.themeMode
        preferences.setTtsEnabled(newEnabled)
        _uiState.update { it.copy(ttsEnabled = newEnabled) }
        onPersistSettings?.let { persist ->
            viewModelScope.launch { persist(newEnabled, currentTheme) }
        }
        if (!newEnabled) {
            speechOutput.stop()
            _notices.tryEmit(UiNotice.TTS_DISABLED)
        } else {
            if (!speechOutput.isAvailable.value) {
                _notices.tryEmit(UiNotice.TTS_UNAVAILABLE)
            } else {
                _notices.tryEmit(UiNotice.TTS_ENABLED)
            }
        }
    }

    fun stopSpeaking() {
        speechOutput.stop()
    }

    fun speakMessage(text: String) {
        if (!speechOutput.isAvailable.value) {
            _notices.tryEmit(UiNotice.TTS_UNAVAILABLE)
            return
        }
        speechOutput.speak(text, onFinished = null)
    }

    fun enterCall() {
        speechOutput.stop()
        _uiState.update {
            it.copy(
                isInCall = true,
                isCallMuted = false,
                lastCallUserUtterance = "",
                lastCallAxiomCaption = "Online. Speak when ready."
            )
        }
    }

    fun exitCall() {
        cancelActiveGeneration(persistPartial = false)
        speechOutput.stop()
        _uiState.update {
            it.copy(
                isInCall = false,
                isListening = false,
                micAmplitude = 0f
            )
        }
    }

    fun setCallMuted(muted: Boolean) {
        _uiState.update { it.copy(isCallMuted = muted) }
    }

    fun sendCallUtterance(
        transcript: String,
        onReplyFinishedSpeaking: () -> Unit
    ) {
        val prompt = transcript.trim()
        if (prompt.isEmpty() || _uiState.value.isBusy) return

        speechOutput.stop()
        val historySnapshot = _uiState.value.messages
            .filter { !it.isError && it.text.isNotBlank() }
            .map { ChatTurn(role = it.role, text = it.text) }

        _uiState.update {
            it.copy(
                lastCallUserUtterance = prompt,
                lastCallAxiomCaption = ""
            )
        }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            repository.addUserMessage(prompt)
            if (!networkMonitor.isOnline()) {
                _uiState.update {
                    it.copy(
                        isOnline = false,
                        isThinking = false,
                        isStreaming = false,
                        lastCallAxiomCaption = "No internet connection. Reconnect and try again."
                    )
                }
                repository.addErrorMessage(
                    errorKind = ChatErrorKind.NO_INTERNET,
                    retryPrompt = prompt
                )
                return@launch
            }
            streamAndPersist(
                history = historySnapshot,
                prompt = prompt,
                forceSpeak = true,
                onFinishedSpeaking = onReplyFinishedSpeaking
            )
        }
    }

    fun toggleTheme() {
        val next = when (_uiState.value.themeMode) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
        }
        val currentTts = _uiState.value.ttsEnabled
        preferences.setThemeMode(next)
        _uiState.update { it.copy(themeMode = next) }
        onPersistSettings?.let { persist ->
            viewModelScope.launch { persist(currentTts, next) }
        }
        _notices.tryEmit(
            if (next == ThemeMode.DARK) UiNotice.THEME_DARK else UiNotice.THEME_LIGHT
        )
    }

    fun requestClearChat() {
        _uiState.update { it.copy(showClearDialog = true) }
    }

    fun dismissClearChatDialog() {
        _uiState.update { it.copy(showClearDialog = false) }
    }

    fun confirmClearChat() {
        cancelActiveGeneration(persistPartial = false)
        speechOutput.stop()
        _uiState.update { it.copy(showClearDialog = false, streamingText = "") }
        viewModelScope.launch {
            repository.clearChat()
            _notices.tryEmit(UiNotice.CHAT_CLEARED)
        }
    }

    fun notifyCopied() {
        _notices.tryEmit(UiNotice.COPIED)
    }

    fun sendMessage(overrideText: String? = null) {
        val prompt = (overrideText ?: _uiState.value.inputText).trim()
        if (prompt.isEmpty() || _uiState.value.isBusy) return

        speechOutput.stop()
        lastSubmittedTextBeforePartial = ""

        val historySnapshot = _uiState.value.messages
            .filter { !it.isError && it.text.isNotBlank() }
            .map { ChatTurn(role = it.role, text = it.text) }

        if (overrideText == null) {
            _uiState.update { it.copy(inputText = "") }
        }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            repository.addUserMessage(prompt)
            if (!networkMonitor.isOnline()) {
                _uiState.update { it.copy(isOnline = false, isThinking = false, isStreaming = false) }
                repository.addErrorMessage(
                    errorKind = ChatErrorKind.NO_INTERNET,
                    retryPrompt = prompt
                )
                return@launch
            }
            streamAndPersist(history = historySnapshot, prompt = prompt)
        }
    }

    fun retryMessage(errorMessage: MessageEntity) {
        val prompt = errorMessage.retryPrompt?.trim().orEmpty()
        if (prompt.isEmpty() || _uiState.value.isBusy) return

        speechOutput.stop()

        val historySnapshot = _uiState.value.messages
            .takeWhile { it.id != errorMessage.id }
            .filter { !it.isError && it.text.isNotBlank() }
            .let { before ->
                if (before.lastOrNull()?.role == MessageRole.USER && before.lastOrNull()?.text == prompt) {
                    before.dropLast(1)
                } else {
                    before
                }
            }
            .map { ChatTurn(role = it.role, text = it.text) }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            repository.deleteMessage(errorMessage.id)
            if (!networkMonitor.isOnline()) {
                _uiState.update { it.copy(isOnline = false, isThinking = false, isStreaming = false) }
                repository.addErrorMessage(
                    errorKind = ChatErrorKind.NO_INTERNET,
                    retryPrompt = prompt
                )
                return@launch
            }
            streamAndPersist(history = historySnapshot, prompt = prompt)
        }
    }

    fun stopGeneration() {
        cancelActiveGeneration(persistPartial = true)
    }

    private fun cancelActiveGeneration(persistPartial: Boolean) {
        val partial = _uiState.value.streamingText.trim()
        generationJob?.cancel()
        generationJob = null
        _uiState.update { it.copy(isThinking = false, isStreaming = false, streamingText = "") }
        if (persistPartial && partial.isNotEmpty()) {
            viewModelScope.launch {
                repository.addAssistantMessage(partial)
            }
        }
    }

    private suspend fun streamAndPersist(
        history: List<ChatTurn>,
        prompt: String,
        forceSpeak: Boolean = false,
        onFinishedSpeaking: (() -> Unit)? = null
    ) {
        _uiState.update {
            it.copy(
                isThinking = true,
                isStreaming = false,
                streamingText = ""
            )
        }
        val buffer = StringBuilder()
        try {
            aiService.streamReply(history, prompt).collect { chunk ->
                if (chunk.isNotEmpty()) {
                    buffer.append(chunk)
                    val current = buffer.toString()
                    _uiState.update {
                        it.copy(
                            isThinking = false,
                            isStreaming = true,
                            streamingText = current,
                            lastCallAxiomCaption = if (it.isInCall) current else it.lastCallAxiomCaption
                        )
                    }
                }
            }
            val finalReply = buffer.toString().trim()
            if (finalReply.isEmpty()) {
                repository.addErrorMessage(
                    errorKind = ChatErrorKind.FAILED,
                    retryPrompt = prompt
                )
                if (_uiState.value.isInCall) {
                    _uiState.update {
                        it.copy(lastCallAxiomCaption = "Reply came back empty. Tap the pulse button to retry.")
                    }
                }
            } else {
                repository.addAssistantMessage(finalReply)
                if (_uiState.value.isInCall) {
                    _uiState.update { it.copy(lastCallAxiomCaption = finalReply) }
                }
                if (forceSpeak || _uiState.value.ttsEnabled) {
                    speechOutput.speak(finalReply, onFinished = onFinishedSpeaking)
                } else {
                    onFinishedSpeaking?.invoke()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Axiom streaming failed", e)
            val kind = AxiomPersona.classifyError(e)
            repository.addErrorMessage(
                errorKind = kind,
                retryPrompt = prompt
            )
            if (_uiState.value.isInCall) {
                val msg = when (kind) {
                    ChatErrorKind.NO_INTERNET -> "No internet connection. Reconnect and try again."
                    ChatErrorKind.RATE_LIMIT -> "Rate limit reached. Wait a moment, then speak again."
                    ChatErrorKind.TIMEOUT -> "The uplink timed out. Tap the pulse button to speak again."
                    ChatErrorKind.APP_CHECK -> "Service verification failed. Restart the app and try again."
                    else -> "Reply interrupted. Tap the pulse button to speak again."
                }
                _uiState.update { it.copy(lastCallAxiomCaption = msg) }
            }
        } finally {
            _uiState.update {
                it.copy(
                    isThinking = false,
                    isStreaming = false,
                    streamingText = ""
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        speechOutput.shutdown()
    }

    companion object {
        private const val TAG = "AxiomViewModel"

        fun factory(
            repository: ChatRepository,
            aiService: AxiomAiService,
            preferences: AxiomPreferences,
            networkMonitor: NetworkMonitor,
            speechOutput: SpeechOutput,
            remoteSettings: Flow<FirestoreUserSettings?>? = null,
            onPersistSettings: (suspend (ttsEnabled: Boolean, themeMode: ThemeMode) -> Unit)? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AxiomViewModel(
                    repository = repository,
                    aiService = aiService,
                    preferences = preferences,
                    networkMonitor = networkMonitor,
                    speechOutput = speechOutput,
                    remoteSettings = remoteSettings,
                    onPersistSettings = onPersistSettings
                ) as T
            }
        }
    }
}
