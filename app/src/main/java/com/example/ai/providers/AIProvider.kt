package com.example.ai.providers

import com.example.data.AssistantLanguage
import com.example.data.ChatMessage
import com.example.data.PersonalMemory
import com.example.data.RadhaDefaults
import kotlinx.coroutines.flow.Flow

data class AIRequest(
    val userMessage: String,
    val history: List<ChatMessage>,
    val preferredLanguage: AssistantLanguage,
    val ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME,
    val memories: List<PersonalMemory> = emptyList(),
    val liveContext: String = "",
    val brainGuidance: String = ""
)

data class AIProviderResult(
    val text: String,
    val providerId: String,
    val isOffline: Boolean
)

/**
 * Replaceable intelligence engine interface controlled by [com.example.ai.brain.RadhaBrain].
 * Providers generate candidate responses using context curated by Radha AI; they never own
 * memory, permissions, or decision routing.
 */
interface AIProvider {
    val providerId: String
    val isOnlineRequired: Boolean

    fun isAvailable(): Boolean

    fun streamReply(request: AIRequest): Flow<String>
}
