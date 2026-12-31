package com.example.data.remote

import androidx.annotation.Keep
import com.example.data.local.ChatErrorKind
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.ui.theme.ThemeMode
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.USER,
    val text: String = "",
    val failed: Boolean = false,
    val errorKind: String = ChatErrorKind.NONE.name,
    val retryPrompt: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toUiMessage(): MessageEntity {
        val safeRole = if (role == MessageRole.ASSISTANT) MessageRole.ASSISTANT else MessageRole.USER
        val safeKind = ChatErrorKind.entries.firstOrNull { it.name == errorKind }?.name
            ?: ChatErrorKind.FAILED.name
        val millis = (createdAt ?: updatedAt)?.toDate()?.time ?: System.currentTimeMillis()
        return MessageEntity(
            id = stableNumericId(id),
            docId = id,
            role = safeRole,
            text = text,
            timestamp = millis,
            isError = failed,
            errorKind = safeKind,
            retryPrompt = retryPrompt
        )
    }

    companion object {
        const val MAX_TEXT_LENGTH = 32_000
        const val MAX_RETRY_PROMPT_LENGTH = 8_000

        fun buildCreatePayload(
            userId: String,
            role: String,
            text: String,
            failed: Boolean,
            errorKind: ChatErrorKind,
            retryPrompt: String? = null
        ): Map<String, Any> {
            val safeRole = if (role == MessageRole.ASSISTANT) MessageRole.ASSISTANT else MessageRole.USER
            val trimmedText = text.take(MAX_TEXT_LENGTH)
            val trimmedRetry = retryPrompt?.take(MAX_RETRY_PROMPT_LENGTH)?.takeIf { it.isNotBlank() }
            val raw = mutableMapOf<String, Any?>(
                "userId" to userId,
                "role" to safeRole,
                "text" to trimmedText,
                "failed" to failed,
                "errorKind" to errorKind.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (trimmedRetry != null) {
                raw["retryPrompt"] = trimmedRetry
            }
            @Suppress("UNCHECKED_CAST")
            return raw.filterValues { it != null } as Map<String, Any>
        }

        private fun stableNumericId(docId: String): Long {
            if (docId.isEmpty()) return 0L
            return docId.hashCode().toLong() and 0x7FFF_FFFFL
        }
    }
}

@Keep
@IgnoreExtraProperties
data class FirestoreUserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ttsEnabled: Boolean = false,
    val themeMode: String = ThemeMode.DARK.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedThemeMode(): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == themeMode } ?: ThemeMode.DARK

    companion object {
        const val DOC_ID = "preferences"

        fun buildCreatePayload(
            userId: String,
            ttsEnabled: Boolean,
            themeMode: ThemeMode
        ): Map<String, Any> = mapOf(
            "userId" to userId,
            "ttsEnabled" to ttsEnabled,
            "themeMode" to themeMode.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        fun buildUpdatePayload(
            ttsEnabled: Boolean,
            themeMode: ThemeMode
        ): Map<String, Any> = mapOf(
            "ttsEnabled" to ttsEnabled,
            "themeMode" to themeMode.name,
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }
}
