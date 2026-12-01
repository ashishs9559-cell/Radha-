package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChatRepository(private val chatDao: ChatDao) {

    fun observeSessions(): Flow<List<ChatSessionSummary>> =
        chatDao.observeSessionsWithPreview().map { rows ->
            rows.map { row ->
                ChatSessionSummary(
                    id = row.id,
                    title = row.title,
                    preview = row.lastMessage.orEmpty(),
                    updatedAt = row.updatedAt,
                    messageCount = row.messageCount
                )
            }
        }

    fun observeMessages(sessionId: Long): Flow<List<ChatMessage>> =
        chatDao.observeMessagesForSession(sessionId).map { entities ->
            entities.map { entity ->
                ChatMessage(
                    id = entity.id,
                    sessionId = entity.sessionId,
                    isUser = entity.isUser,
                    text = entity.text,
                    timestamp = entity.timestamp
                )
            }
        }

    suspend fun ensureInitialSession(): Long {
        val latest = chatDao.getLatestSession()
        if (latest != null) {
            val messages = chatDao.getMessagesForSessionOnce(latest.id)
            if (messages.isEmpty()) {
                seedGreeting(latest.id)
            }
            return latest.id
        }
        return createNewSession()
    }

    suspend fun createNewSession(): Long {
        val now = System.currentTimeMillis()
        val sessionId = chatDao.insertSession(
            ChatSessionEntity(
                title = RadhaDefaults.DEFAULT_SESSION_TITLE,
                createdAt = now,
                updatedAt = now
            )
        )
        seedGreeting(sessionId)
        return sessionId
    }

    suspend fun createCallSession(callerLabel: String, greeting: String): Long {
        val now = System.currentTimeMillis()
        val safeCaller = callerLabel.trim().ifBlank { "Incoming Call" }
        val sessionId = chatDao.insertSession(
            ChatSessionEntity(
                title = "Call • $safeCaller".take(42),
                createdAt = now,
                updatedAt = now
            )
        )
        chatDao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                isUser = false,
                text = greeting,
                timestamp = now
            )
        )
        return sessionId
    }

    suspend fun addUserMessage(sessionId: Long, text: String): Long {
        val now = System.currentTimeMillis()
        val existingMessages = chatDao.getMessagesForSessionOnce(sessionId)
        val isFirstUserPrompt = existingMessages.none { it.isUser }

        val messageId = chatDao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                isUser = true,
                text = text,
                timestamp = now
            )
        )

        if (isFirstUserPrompt) {
            val cleanTitle = text.trim().replace('\n', ' ').take(42)
                .ifBlank { RadhaDefaults.DEFAULT_SESSION_TITLE }
            chatDao.updateSessionMetadata(sessionId, cleanTitle, now)
        } else {
            chatDao.touchSession(sessionId, now)
        }
        return messageId
    }

    suspend fun addAssistantMessage(sessionId: Long, text: String): Long {
        val now = System.currentTimeMillis()
        val messageId = chatDao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                isUser = false,
                text = text,
                timestamp = now
            )
        )
        chatDao.touchSession(sessionId, now)
        return messageId
    }

    suspend fun clearSession(sessionId: Long) {
        val now = System.currentTimeMillis()
        chatDao.deleteMessagesForSession(sessionId)
        chatDao.updateSessionMetadata(sessionId, RadhaDefaults.DEFAULT_SESSION_TITLE, now)
        seedGreeting(sessionId)
    }

    suspend fun deleteSession(sessionId: Long, currentSessionId: Long): Long {
        chatDao.deleteSession(sessionId)
        return if (sessionId == currentSessionId) {
            ensureInitialSession()
        } else {
            currentSessionId
        }
    }

    suspend fun deleteAllHistory(): Long {
        chatDao.deleteAllSessions()
        return createNewSession()
    }

    private suspend fun seedGreeting(sessionId: Long) {
        chatDao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                isUser = false,
                text = RadhaDefaults.GREETING_HI,
                timestamp = System.currentTimeMillis()
            )
        )
    }
}
