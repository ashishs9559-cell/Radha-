package com.example.ai.brain

import com.example.commands.CommandRouter
import com.example.control.ReminderScheduler
import com.example.data.AppControlResult
import com.example.data.AssistantLanguage
import com.example.data.ChatMessage
import com.example.data.PersonalMemory
import com.example.data.WeatherUiState
import com.example.ai.providers.AIRequest
import com.example.ai.providers.ProviderManager
import com.example.security.PendingSecurityConfirmation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Generates adaptive tone/reasoning guidance and decides the safest, fastest execution path
 * before calling any external AI model.
 */
class ReasoningEngine {
    fun buildGuidance(understanding: UnderstandingResult): String {
        val emotionHint = when (understanding.emotion) {
            DetectedUserEmotion.STRESSED_ANXIOUS -> "User feels stressed; be extra calm, reassuring, and warm."
            DetectedUserEmotion.TIRED_LOW -> "User seems tired/low; respond gently with soft caring warmth."
            DetectedUserEmotion.WARM_POSITIVE -> "User is upbeat; match their warmth with joyful energy."
            DetectedUserEmotion.PLAYFUL -> "User is playful; respond cheerfully with light natural wit."
            DetectedUserEmotion.FOCUSED -> "User is focused; be sharp, crisp, and helpful."
            DetectedUserEmotion.GRATEFUL -> "User is expressing gratitude; respond warmly and graciously."
            DetectedUserEmotion.CONFUSED -> "User seems confused; explain simply and clearly step by step."
            DetectedUserEmotion.NEUTRAL -> "Respond warmly, naturally, and concisely."
        }
        val followUpHint = if (understanding.isFollowUp) {
            "This is a direct follow-up to the previous turn; continue smoothly."
        } else {
            ""
        }
        return listOf(emotionHint, followUpHint).filter { it.isNotBlank() }.joinToString(" ")
    }
}

sealed interface BrainOutputEvent {
    data class RequireSecurityConfirmation(val confirmation: PendingSecurityConfirmation) : BrainOutputEvent
    data class ActionCompleted(
        val result: AppControlResult,
        val shouldContinueListening: Boolean
    ) : BrainOutputEvent
    data class StreamingPartial(val partialText: String) : BrainOutputEvent
    data class CompletedReply(
        val text: String,
        val statusMessage: String? = null,
        val providerId: String,
        val isOfflineFallback: Boolean,
        val shouldContinueListening: Boolean
    ) : BrainOutputEvent
}

/**
 * Decides whether a voice/text turn should continue listening afterward (Google Assistant style)
 * or conclude cleanly.
 */
class ConversationEngine {
    fun shouldFollowUpVoice(
        intent: BrainIntent,
        didLaunchExternalApp: Boolean,
        isGoodbye: Boolean
    ): Boolean {
        if (isGoodbye || didLaunchExternalApp) return false
        return intent == BrainIntent.CLARIFICATION_NEEDED ||
            intent == BrainIntent.QUESTION ||
            intent == BrainIntent.CONVERSATION
    }
}

/**
 * Independent Intelligence Brain of RADHA AI.
 * Owns understanding, context retrieval, memory retrieval, safety validation, reasoning,
 * command routing, replaceable AI provider invocation, and natural response orchestration.
 */
class RadhaBrain(
    private val understandingEngine: UnderstandingEngine = UnderstandingEngine(),
    val contextManager: ContextManager = ContextManager(),
    val memoryEngine: MemoryEngine = MemoryEngine(),
    private val safetyEngine: SafetyEngine = SafetyEngine(),
    private val reasoningEngine: ReasoningEngine = ReasoningEngine(),
    private val commandRouter: CommandRouter? = null,
    private val toolCallingEngine: ToolCallingEngine = ToolCallingEngine(memoryEngine, commandRouter),
    private val conversationEngine: ConversationEngine = ConversationEngine(),
    private val providerManager: ProviderManager
) {

    fun stripStreamingDirectives(raw: String): String {
        return toolCallingEngine.stripPartialDirectives(raw)
    }

    fun inspectSafety(rawInput: String): PendingSecurityConfirmation? {
        return safetyEngine.inspectRequest(rawInput)
    }

    suspend fun executeToolDirectives(
        raw: String,
        skipReminderSave: Boolean = false
    ): ToolExecutionSummary {
        return toolCallingEngine.processAndExecute(
            raw = raw,
            skipReminderSave = skipReminderSave
        )
    }

    fun processTurn(
        rawInput: String,
        history: List<ChatMessage>,
        preferredLanguage: AssistantLanguage,
        ownerName: String,
        weatherState: WeatherUiState = WeatherUiState.Loading,
        skipSecurityCheck: Boolean = false
    ): Flow<BrainOutputEvent> = flow {
        val text = rawInput.trim()
        if (text.isEmpty()) return@flow

        // 1. Safety validation first
        if (!skipSecurityCheck) {
            safetyEngine.inspectRequest(text)?.let { confirmation ->
                emit(BrainOutputEvent.RequireSecurityConfirmation(confirmation))
                return@flow
            }
        }

        // 2. Language, Intent, Emotion, and Clarification understanding
        val trimmedHistory = contextManager.trimConversationWindow(history)
        val understanding = understandingEngine.understand(
            rawInput = text,
            preferredLanguage = preferredLanguage,
            recentHistory = trimmedHistory,
            pendingDraft = contextManager.pendingReminderDraft
        )

        // 3. Ambiguous reminder needing time clarification (e.g. "kal subah Prayagraj jaane ki yaad dilana")
        if (understanding.intent == BrainIntent.CLARIFICATION_NEEDED &&
            understanding.clarificationPrompt != null
        ) {
            contextManager.setPendingReminderDraft(understanding.pendingReminderDraft)
            emit(
                BrainOutputEvent.CompletedReply(
                    text = understanding.clarificationPrompt,
                    providerId = "radha_brain_local",
                    isOfflineFallback = false,
                    shouldContinueListening = true
                )
            )
            return@flow
        }

        // Clear any resolved clarification draft once user proceeds
        contextManager.setPendingReminderDraft(null)

        // 4. Direct Command execution via CommandRouter (App / Screen / Battery / Maps / SMS)
        if (understanding.intent == BrainIntent.COMMAND && commandRouter != null) {
            val cmdResult = commandRouter.routeAndExecute(
                rawInput = text,
                preferredLanguage = preferredLanguage
            )
            if (cmdResult != null && cmdResult.handled) {
                emit(
                    BrainOutputEvent.ActionCompleted(
                        result = cmdResult,
                        shouldContinueListening = false
                    )
                )
                return@flow
            }
        }

        // 5. Local timed reminder / explicit memory capture right away
        var localStatusMessage: String? = null
        var localReminderScheduled = false
        var localMemorySaved: Pair<com.example.data.MemoryCategory, String>? = null
        val explicitReminder = understanding.explicitReminder
        if (explicitReminder != null) {
            val (dueAtMillis, label) = explicitReminder
            val savedId = memoryEngine.saveAndScheduleReminder(label, dueAtMillis)
            if (savedId != null) {
                localReminderScheduled = true
                localStatusMessage = "Reminder set (${ReminderScheduler.formatScheduleTime(dueAtMillis)}): $label"
            }
        } else {
            understanding.explicitMemory?.let { (category, fact) ->
                memoryEngine.saveFact(fact, category)
                localMemorySaved = category to fact
                localStatusMessage = "Memory saved: $fact"
            }
        }

        // 6. Retrieve relevant memories & live context
        val relevantMemories: List<PersonalMemory> = memoryEngine.retrieveRelevantMemories(text, limit = 15)

        // 6.5. Instant local brain fast path (time, date, tomorrow, live weather, quick math,
        //      identity, memory lookup, goodbye, or standalone memory/reminder confirmation)
        val isGoodbye = understandingEngine.isEndConversationPhrase(text)
        LocalInstantBrain.tryResolve(
            understanding = understanding,
            ownerName = ownerName,
            preferredLanguage = preferredLanguage,
            weatherState = weatherState,
            memories = relevantMemories,
            localReminderScheduled = localReminderScheduled,
            localMemorySaved = localMemorySaved,
            isGoodbye = isGoodbye
        )?.let { instant ->
            emit(
                BrainOutputEvent.CompletedReply(
                    text = instant.text,
                    statusMessage = localStatusMessage,
                    providerId = "radha_brain_local",
                    isOfflineFallback = false,
                    shouldContinueListening = instant.shouldContinueListening
                )
            )
            return@flow
        }

        val liveContext = contextManager.buildLiveContext(weatherState = weatherState)
        val guidance = reasoningEngine.buildGuidance(understanding)

        val request = AIRequest(
            userMessage = understanding.normalizedText,
            history = trimmedHistory,
            preferredLanguage = preferredLanguage,
            ownerName = ownerName,
            memories = relevantMemories,
            liveContext = liveContext,
            brainGuidance = guidance
        )

        // 7. Stream through ProviderManager (Online Gemini -> Offline Fallback)
        var rawResponse = ""
        var usedProviderId = "radha_brain_local"
        var isOfflineFallback = false

        providerManager.streamWithFallback(request).collect { event ->
            rawResponse = event.accumulatedText
            usedProviderId = event.providerId
            isOfflineFallback = event.isOfflineFallback
            emit(BrainOutputEvent.StreamingPartial(toolCallingEngine.stripPartialDirectives(rawResponse)))
        }

        // 8. Execute any structured tool directives emitted by the provider
        val toolSummary = toolCallingEngine.processAndExecute(
            raw = rawResponse,
            skipReminderSave = localReminderScheduled
        )
        val finalReply = toolSummary.cleanedResponse.ifBlank {
            if (localReminderScheduled && explicitReminder != null) {
                if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "Got it $ownerName, I've saved that reminder for ${ReminderScheduler.formatScheduleTime(explicitReminder.first)}."
                } else {
                    "जी $ownerName, मैंने यह रिमाइंडर ${ReminderScheduler.formatScheduleTime(explicitReminder.first)} के लिए सेव कर लिया है, समय पर याद दिला दूँगी!"
                }
            } else {
                ""
            }
        }

        val followUp = conversationEngine.shouldFollowUpVoice(
            intent = understanding.intent,
            didLaunchExternalApp = false,
            isGoodbye = understandingEngine.isEndConversationPhrase(text)
        )

        emit(
            BrainOutputEvent.CompletedReply(
                text = finalReply,
                statusMessage = toolSummary.statusMessage ?: localStatusMessage,
                providerId = usedProviderId,
                isOfflineFallback = isOfflineFallback,
                shouldContinueListening = followUp
            )
        )
    }
}
