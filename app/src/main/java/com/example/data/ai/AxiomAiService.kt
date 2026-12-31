package com.example.data.ai

import android.util.Log
import com.example.data.local.MessageRole
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withTimeout

data class ChatTurn(
    val role: String,
    val text: String
)

interface AxiomAiService {
    fun streamReply(history: List<ChatTurn>, userMessage: String): Flow<String>
}

class FirebaseAxiomAiService : AxiomAiService {

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(AxiomPersona.SYSTEM_INSTRUCTION)
            }
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen requires ThinkingLevel.LOW (MINIMAL throws HTTP 400).
        createModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.MINIMAL)
    }

    override fun streamReply(history: List<ChatTurn>, userMessage: String): Flow<String> = channelFlow {
        val firebaseHistory: List<Content> = history
            .filter { it.text.isNotBlank() }
            .takeLast(MAX_HISTORY_TURNS)
            .map { turn ->
                val firebaseRole = if (turn.role == MessageRole.USER) "user" else "model"
                content(role = firebaseRole) { text(turn.text) }
            }

        suspend fun streamFrom(model: GenerativeModel): Boolean {
            val chat = model.startChat(history = firebaseHistory)
            var emittedAny = false
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    emittedAny = true
                    send(delta)
                }
            }
            return emittedAny
        }

        val emitted = try {
            withTimeout(PRIMARY_TIMEOUT_MS) { streamFrom(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!AxiomPersona.isTransientFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; failing over to $FALLBACK_MODEL", e)
            withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackModel) }
        }

        if (!emitted) {
            throw IllegalStateException("Model returned an empty response.")
        }
    }

    companion object {
        private const val TAG = "FirebaseAxiomAiService"
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val MAX_HISTORY_TURNS = 24
    }
}
