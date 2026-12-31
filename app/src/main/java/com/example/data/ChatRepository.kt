package com.example.data

import com.example.data.local.ChatErrorKind
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    val messages: Flow<List<MessageEntity>>
    suspend fun addUserMessage(text: String, timestamp: Long = System.currentTimeMillis()): Long
    suspend fun addAssistantMessage(text: String, timestamp: Long = System.currentTimeMillis()): Long
    suspend fun addErrorMessage(
        errorKind: ChatErrorKind,
        retryPrompt: String,
        timestamp: Long = System.currentTimeMillis()
    ): Long
    suspend fun deleteMessage(id: Long)
    suspend fun clearChat()
}

class RoomChatRepository(private val dao: MessageDao) : ChatRepository {
    override val messages: Flow<List<MessageEntity>> = dao.observeMessages()

    override suspend fun addUserMessage(text: String, timestamp: Long): Long =
        dao.insertMessage(
            MessageEntity(
                role = MessageRole.USER,
                text = text,
                timestamp = timestamp
            )
        )

    override suspend fun addAssistantMessage(text: String, timestamp: Long): Long =
        dao.insertMessage(
            MessageEntity(
                role = MessageRole.ASSISTANT,
                text = text,
                timestamp = timestamp
            )
        )

    override suspend fun addErrorMessage(
        errorKind: ChatErrorKind,
        retryPrompt: String,
        timestamp: Long
    ): Long =
        dao.insertMessage(
            MessageEntity(
                role = MessageRole.ASSISTANT,
                text = "",
                timestamp = timestamp,
                isError = true,
                errorKind = errorKind.name,
                retryPrompt = retryPrompt
            )
        )

    override suspend fun deleteMessage(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun clearChat() {
        dao.clearAll()
    }
}
