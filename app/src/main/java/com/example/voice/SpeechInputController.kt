package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class SpeechInputController(
    private val context: Context,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private var recognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _micAmplitude = MutableStateFlow(0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening() {
        if (!isAvailable()) {
            onError("Speech recognition is unavailable on this device. You can keep typing normally.")
            return
        }
        stopInternal(cancel = true)

        val instance = try {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        } catch (_: Exception) {
            onError("Could not start speech recognition. You can keep typing normally.")
            return
        }

        instance.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
                _micAmplitude.value = 0.08f
            }

            override fun onBeginningOfSpeech() {
                _isListening.value = true
            }

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _micAmplitude.value = normalized
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _micAmplitude.value = 0f
            }

            override fun onError(error: Int) {
                _isListening.value = false
                _micAmplitude.value = 0f
                val message = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio capture failed. Try again or type instead."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Microphone permission is required for voice input."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Speech service needs a network connection."
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Tap the mic to try again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out before speech began."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Wait a moment."
                    SpeechRecognizer.ERROR_CLIENT -> null
                    else -> "Voice input could not complete. Typing remains available."
                }
                if (message != null) {
                    onError(message)
                }
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                _micAmplitude.value = 0f
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    onFinalResult(text)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    onPartialResult(text)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        recognizer = instance
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            _isListening.value = true
            instance.startListening(intent)
        } catch (_: Exception) {
            _isListening.value = false
            _micAmplitude.value = 0f
            onError("Could not open the microphone. Typing remains available.")
        }
    }

    fun stopListening() {
        stopInternal(cancel = false)
    }

    fun cancel() {
        stopInternal(cancel = true)
    }

    private fun stopInternal(cancel: Boolean) {
        _isListening.value = false
        _micAmplitude.value = 0f
        val current = recognizer ?: return
        try {
            if (cancel) current.cancel() else current.stopListening()
        } catch (_: Exception) {
            // Ignore already-stopped errors
        }
        if (cancel) {
            try {
                current.destroy()
            } catch (_: Exception) {
                // Ignore cleanup errors
            }
            recognizer = null
        }
    }

    fun release() {
        stopInternal(cancel = true)
    }
}
