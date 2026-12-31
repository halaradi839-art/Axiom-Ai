package com.example.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

interface SpeechOutput {
    val isSpeaking: StateFlow<Boolean>
    val isAvailable: StateFlow<Boolean>
    fun speak(text: String, onFinished: (() -> Unit)? = null)
    fun stop()
    fun shutdown()
}

class TtsSpeaker(private val context: Context) : SpeechOutput {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null
    private var pendingCallback: (() -> Unit)? = null
    private var initializing = false
    private val completionCallbacks = ConcurrentHashMap<String, () -> Unit>()

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isAvailable = MutableStateFlow(true)
    override val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private fun ensureInitialized() {
        if (ready || initializing) return
        initializing = true
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                initializing = false
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    if (engine != null) {
                        val targetLocale = Locale.getDefault()
                        val localeResult = engine.setLanguage(targetLocale)
                        if (localeResult == TextToSpeech.LANG_MISSING_DATA ||
                            localeResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            engine.setLanguage(Locale.US)
                        }
                        selectDeepSyntheticVoice(engine, engine.voice?.locale ?: targetLocale)
                        engine.setPitch(LOW_VOICE_PITCH)
                        engine.setSpeechRate(AX_SPEECH_RATE)
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                _isSpeaking.value = true
                            }

                            override fun onDone(utteranceId: String?) {
                                _isSpeaking.value = false
                                utteranceId?.let { id -> completionCallbacks.remove(id)?.invoke() }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                _isSpeaking.value = false
                                utteranceId?.let { id -> completionCallbacks.remove(id)?.invoke() }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                _isSpeaking.value = false
                                utteranceId?.let { id -> completionCallbacks.remove(id)?.invoke() }
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                _isSpeaking.value = false
                                if (utteranceId != null) {
                                    completionCallbacks.remove(utteranceId)
                                }
                            }
                        })
                        ready = true
                        _isAvailable.value = true
                        val queued = pendingText
                        val queuedCb = pendingCallback
                        pendingText = null
                        pendingCallback = null
                        if (!queued.isNullOrBlank()) {
                            enqueueSpeech(queued, queuedCb)
                        }
                    }
                } else {
                    ready = false
                    pendingText = null
                    val cb = pendingCallback
                    pendingCallback = null
                    _isAvailable.value = false
                    cb?.invoke()
                }
            }
        } catch (_: Exception) {
            initializing = false
            ready = false
            _isAvailable.value = false
            val cb = pendingCallback
            pendingCallback = null
            cb?.invoke()
        }
    }

    private fun selectDeepSyntheticVoice(engine: TextToSpeech, locale: Locale) {
        try {
            val candidates = engine.voices
                ?.filter { voice ->
                    voice.locale.language.equals(locale.language, ignoreCase = true) &&
                        !voice.isNetworkConnectionRequired &&
                        (voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true)
                }
                .orEmpty()
            if (candidates.isEmpty()) return

            // Prefer lower-register local voices installed on the device for a calm, resonant timbre.
            val preferred = candidates.maxByOrNull { voiceScore(it, locale) }
            if (preferred != null) {
                engine.voice = preferred
            }
        } catch (_: Exception) {
            // Keep default engine voice if voice enumeration is unsupported.
        }
    }

    private fun voiceScore(voice: Voice, locale: Locale): Int {
        var score = 0
        val name = voice.name.lowercase(Locale.ROOT)
        if (voice.locale.country.equals(locale.country, ignoreCase = true)) score += 3
        if (voice.quality >= Voice.QUALITY_HIGH) score += 2
        if (name.contains("male") && !name.contains("female")) score += 4
        if (name.contains("-iom") || name.contains("-tpd") || name.contains("-rjs") ||
            name.contains("baritone") || name.contains("bass") || name.contains("-d-")
        ) {
            score += 3
        }
        return score
    }

    override fun speak(text: String, onFinished: (() -> Unit)?) {
        val cleaned = stripMarkdownForSpeech(text)
        if (cleaned.isBlank()) {
            onFinished?.invoke()
            return
        }
        if (!ready) {
            pendingText = cleaned
            pendingCallback = onFinished
            ensureInitialized()
            return
        }
        enqueueSpeech(cleaned, onFinished)
    }

    private fun enqueueSpeech(cleanedText: String, onFinished: (() -> Unit)?) {
        val engine = tts ?: run {
            onFinished?.invoke()
            return
        }
        try {
            completionCallbacks.clear()
            engine.setPitch(LOW_VOICE_PITCH)
            engine.setSpeechRate(AX_SPEECH_RATE)
            val utteranceId = UUID.randomUUID().toString()
            if (onFinished != null) {
                completionCallbacks[utteranceId] = onFinished
            }
            val params = Bundle()
            engine.speak(cleanedText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            _isSpeaking.value = true
        } catch (_: Exception) {
            _isSpeaking.value = false
            onFinished?.invoke()
        }
    }

    override fun stop() {
        pendingText = null
        pendingCallback = null
        completionCallbacks.clear()
        _isSpeaking.value = false
        try {
            tts?.stop()
        } catch (_: Exception) {
            // Ignore shutdown races
        }
    }

    override fun shutdown() {
        pendingText = null
        pendingCallback = null
        completionCallbacks.clear()
        _isSpeaking.value = false
        ready = false
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
            // Ignore cleanup errors
        } finally {
            tts = null
        }
    }

    companion object {
        // Deep, calm, resonant synthetic baritone tuning (original Axiom voice profile).
        const val LOW_VOICE_PITCH = 0.58f
        const val AX_SPEECH_RATE = 0.90f

        private val CODE_FENCE_REGEX = Regex("```[a-zA-Z0-9_-]*\\n?([\\s\\S]*?)```")
        private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
        private val BOLD_ITALIC_REGEX = Regex("\\*{1,3}([^*]+)\\*{1,3}|_{1,3}([^_]+)_{1,3}")
        private val HEADER_REGEX = Regex("(?m)^#{1,6}\\s+")
        private val BULLET_REGEX = Regex("(?m)^\\s*[-*•]\\s+")
        private val LINK_REGEX = Regex("\\[([^]]+)]\\(([^)]+)\\)")
        private val EXTRA_WHITESPACE_REGEX = Regex("\\s{2,}")

        fun stripMarkdownForSpeech(raw: String): String {
            var text = raw
            text = CODE_FENCE_REGEX.replace(text) { " Code snippet omitted. " }
            text = LINK_REGEX.replace(text) { match -> match.groupValues[1] }
            text = INLINE_CODE_REGEX.replace(text) { match -> match.groupValues[1] }
            text = BOLD_ITALIC_REGEX.replace(text) { match ->
                match.groupValues[1].ifEmpty { match.groupValues[2] }
            }
            text = HEADER_REGEX.replace(text, "")
            text = BULLET_REGEX.replace(text, "")
            text = EXTRA_WHITESPACE_REGEX.replace(text, " ")
            return text.trim()
        }
    }
}
