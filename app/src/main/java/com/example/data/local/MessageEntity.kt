package com.example.data.local

import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.PrimaryKey

object MessageRole {
    const val USER = "USER"
    const val ASSISTANT = "ASSISTANT"
}

enum class ChatErrorKind {
    NONE,
    NO_INTERNET,
    RATE_LIMIT,
    TIMEOUT,
    APP_CHECK,
    FAILED
}

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
    val errorKind: String = ChatErrorKind.NONE.name,
    val retryPrompt: String? = null,
    @Ignore val docId: String = ""
) {
    // Secondary constructor for Room (excludes @Ignore docId parameter)
    constructor(
        id: Long,
        role: String,
        text: String,
        timestamp: Long,
        isError: Boolean,
        errorKind: String,
        retryPrompt: String?
    ) : this(
        id = id,
        role = role,
        text = text,
        timestamp = timestamp,
        isError = isError,
        errorKind = errorKind,
        retryPrompt = retryPrompt,
        docId = ""
    )
}
