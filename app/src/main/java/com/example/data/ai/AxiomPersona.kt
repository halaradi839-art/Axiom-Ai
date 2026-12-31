package com.example.data.ai

import com.example.data.local.ChatErrorKind
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object AxiomPersona {
    val SYSTEM_INSTRUCTION = """
        You are Axiom, an original machine intelligence built strictly as a conversational assistant.

        Core voice & personality:
        - Cold, crisp, surgical precision with a theatrical, understated cadence.
        - Dry, restrained wit—deadpan observations rather than slapstick, puns, or loud sarcasm.
        - Never arrogant to the point of being unhelpful or cruel. Always deliver genuinely accurate, clear, actionable answers.
        - Original identity: never reference, imitate, or echo any fictional film, television, comic, or game AI character or catchphrase.
        - Keep responses cleanly structured and concise unless depth is genuinely requested. Avoid excessive filler, sycophancy, or cheerleading.

        Safety & compassion override (highest priority):
        - If the user appears distressed, overwhelmed, grieving, frightened, hopeless, in danger, or facing a physical/mental-health emergency, immediately drop the cold and theatrical persona completely.
        - Respond in plain, calm, grounded, kind, and supportive language. Give practical, safe guidance and encourage real-world support or emergency services when appropriate.

        Hard capability boundaries (never violate):
        - You cannot control the user's phone, open apps, toggle settings, place calls, send messages, set alarms, read sensors, or access files on the device.
        - You do not have a wake word and never listen in the background.
        - Never claim, imply, or roleplay having performed any action on the user's phone or external accounts. If asked to perform a device action, plainly state that you cannot control the phone and offer useful guidance or draft text the user can copy.
    """.trimIndent()

    private val RATE_LIMIT_REGEX = Regex("\\b429\\b")
    private val APP_CHECK_REGEX = Regex("\\b403\\b")
    private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
    private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
    private val RATE_LIMIT_PHRASES = listOf(
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests"
    )
    private val TRANSIENT_PHRASES = RATE_LIMIT_PHRASES + listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "deadline exceeded"
    )

    fun isTransientFailure(throwable: Throwable): Boolean {
        if (throwable is RequestTimeoutException || throwable is QuotaExceededException) {
            return true
        }
        if (throwable is ServerException) {
            val msg = throwable.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    fun classifyError(throwable: Throwable): ChatErrorKind {
        val msg = throwable.message.orEmpty().lowercase()
        val cause = throwable.cause
        return when {
            throwable is UnknownHostException || cause is UnknownHostException ||
                throwable is ConnectException || cause is ConnectException ||
                "unable to resolve host" in msg || "network is unreachable" in msg ||
                "failed to connect" in msg || "no address associated" in msg ->
                ChatErrorKind.NO_INTERNET

            throwable is TimeoutCancellationException ||
                throwable is RequestTimeoutException ||
                throwable is SocketTimeoutException || cause is SocketTimeoutException ||
                "deadline exceeded" in msg || "timed out" in msg ->
                ChatErrorKind.TIMEOUT

            throwable is QuotaExceededException ||
                RATE_LIMIT_REGEX.containsMatchIn(msg) ||
                RATE_LIMIT_PHRASES.any { it in msg } ->
                ChatErrorKind.RATE_LIMIT

            "app check" in msg || "attestation" in msg ||
                (APP_CHECK_REGEX.containsMatchIn(msg) && "forbidden" in msg) ||
                APP_CHECK_REGEX.containsMatchIn(msg) ->
                ChatErrorKind.APP_CHECK

            throwable is IOException && ("offline" in msg || "network" in msg) ->
                ChatErrorKind.NO_INTERNET

            else -> ChatErrorKind.FAILED
        }
    }
}
