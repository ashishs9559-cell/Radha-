package com.example.ai.providers

import com.example.ai.RadhaAiService
import kotlinx.coroutines.flow.Flow

/**
 * Cloud reasoning & language-generation adapter backed by [RadhaAiService] (Firebase AI Logic).
 */
class GeminiProvider(
    private val aiService: RadhaAiService,
    private val availabilityCheck: () -> Boolean = { true }
) : AIProvider {

    override val providerId: String = "gemini_cloud"
    override val isOnlineRequired: Boolean = true

    override fun isAvailable(): Boolean = availabilityCheck()

    override fun streamReply(request: AIRequest): Flow<String> {
        val enrichedContext = buildString {
            if (request.liveContext.isNotBlank()) {
                append(request.liveContext.trim())
            }
            if (request.brainGuidance.isNotBlank()) {
                if (isNotEmpty()) append(" | ")
                append(request.brainGuidance.trim())
            }
        }
        return aiService.streamJarvisReply(
            history = request.history,
            userMessage = request.userMessage,
            preferredLanguage = request.preferredLanguage,
            ownerName = request.ownerName,
            memories = request.memories,
            liveContext = enrichedContext
        )
    }
}
