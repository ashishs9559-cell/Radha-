package com.example.overlay

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.MainActivity
import com.example.R
import com.example.ai.RadhaAiService
import com.example.ai.brain.BrainOutputEvent
import com.example.ai.brain.ContextManager
import com.example.ai.brain.MemoryEngine
import com.example.ai.brain.RadhaBrain
import com.example.ai.brain.UnderstandingEngine
import com.example.ai.providers.GeminiProvider
import com.example.ai.providers.OfflineAIProvider
import com.example.ai.providers.ProviderManager
import com.example.call.WakeWordNotificationHelper
import com.example.commands.CommandRouter
import com.example.control.AndroidAppController
import com.example.control.AppControlCommand
import com.example.control.AppControlParser
import com.example.control.ReminderScheduler
import com.example.control.ScreenAutomationCoordinator
import com.example.data.AssistantLanguage
import com.example.data.ChatRepository
import com.example.data.MemoryRepository
import com.example.data.SettingsRepository
import com.example.security.SecurityConfirmationGuard
import com.example.voice.TextToSpeechManager
import com.example.voice.VoiceInputManager
import com.example.voice.VoiceSessionManager
import com.example.voice.WakeWordManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Handles "Hey RADHA" / "Hey AI" activations while another app is in front of the launcher
 * using pure voice + notification feedback (no floating 3D hologram pop-up window).
 */
class BackgroundVoiceCoordinator(
    private val context: Context,
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val aiService: RadhaAiService,
    private val appController: AndroidAppController,
    private val voiceInputManager: VoiceInputManager,
    private val ttsManager: TextToSpeechManager,
    private val wakeWordManager: WakeWordManager,
    private val memoryRepository: MemoryRepository,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null,
    private val reminderScheduler: ReminderScheduler? = null,
    private val radhaBrain: RadhaBrain? = null,
    private val voiceSessionManager: VoiceSessionManager? = null
) {

    companion object {
        private const val TAG = "BgVoiceCoordinator"
        private const val MAX_CONVERSATION_TURNS = 12
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val effectiveBrain: RadhaBrain by lazy {
        radhaBrain ?: RadhaBrain(
            contextManager = ContextManager(appContext),
            memoryEngine = MemoryEngine(memoryRepository, reminderScheduler),
            commandRouter = CommandRouter(appContext, appController, screenAutomationCoordinator),
            providerManager = ProviderManager(
                context = appContext,
                primaryProvider = GeminiProvider(aiService),
                offlineProvider = OfflineAIProvider(appContext)
            )
        )
    }

    private val _isMainActivityInForeground = MutableStateFlow(false)
    val isMainActivityInForeground: StateFlow<Boolean> = _isMainActivityInForeground.asStateFlow()

    private var wakeCollectorJob: Job? = null
    private var activeTurnJob: Job? = null
    private var isCollecting = false

    fun setMainActivityForeground(inForeground: Boolean) {
        _isMainActivityInForeground.value = inForeground
        if (inForeground) {
            activeTurnJob?.cancel()
        } else {
            startCollecting()
            scope.launch {
                val settings = settingsRepository.settings.first()
                if (settings.wakeWordEnabled) {
                    wakeWordManager.resumeIfArmed(settings.language)
                }
            }
        }
    }

    fun startCollecting() {
        if (isCollecting && wakeCollectorJob?.isActive == true) return
        isCollecting = true
        wakeCollectorJob?.cancel()
        wakeCollectorJob = scope.launch {
            wakeWordManager.wakeEvents.collect { event ->
                if (_isMainActivityInForeground.value) {
                    // MainActivity / RadhaViewModel handles launcher voice directly.
                    return@collect
                }
                startBackgroundTurn(initialCommand = event.commandText, skipGreeting = false)
            }
        }
    }

    fun openMainApplication() {
        activeTurnJob?.cancel()
        voiceInputManager.stopListening()
        ttsManager.stop()
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            appContext.startActivity(launchIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to launch MainActivity from background voice", e)
        }
    }

    fun cancelActiveTurn() {
        activeTurnJob?.cancel()
        voiceInputManager.stopListening()
        ttsManager.stop()
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
    }

    fun shutdown() {
        isCollecting = false
        wakeCollectorJob?.cancel()
        activeTurnJob?.cancel()
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
    }

    private fun startBackgroundTurn(initialCommand: String?, skipGreeting: Boolean) {
        activeTurnJob?.cancel()

        activeTurnJob = scope.launch {
            val settings = settingsRepository.settings.first()
            var navigatedToMainApp = false

            wakeWordManager.pauseAndAwaitRelease()
            ttsManager.stop()
            voiceInputManager.stopListening()

            val greetingSpoken = "जी ${settings.ownerName}, बताइए?"
            val bannerText = if (initialCommand.isNullOrBlank()) {
                "Listening for your command • Tap to open RADHA"
            } else {
                initialCommand
            }
            WakeWordNotificationHelper.showWakeActivatedNotification(appContext, bannerText)

            try {
                // 1. Obtain command (either already included in wake phrase, or speak greeting & listen)
                val spokenCommand = if (!initialCommand.isNullOrBlank()) {
                    initialCommand.trim()
                } else {
                    if (!skipGreeting) {
                        ttsManager.speakAndAwait(
                            text = greetingSpoken,
                            preferredLanguage = settings.language,
                            femalePreferred = settings.femaleVoicePreferred,
                            speechRate = settings.speechRate,
                            speechPitch = settings.speechPitch,
                            humanAiVoice = settings.humanAiVoiceEnabled,
                            voicePersona = settings.voicePersona
                        )
                        delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
                    }

                    voiceSessionManager?.enterRecording(owner = "BG_VOICE", armContinuousFollowUp = true)
                    voiceInputManager.listenOnce(
                        language = settings.language,
                        timeoutMs = 10_500L
                    ).getOrNull()?.trim().orEmpty()
                }

                if (spokenCommand.isBlank()) {
                    voiceSessionManager?.endConversationSession(keepWakeArmed = settings.wakeWordEnabled)
                    return@launch
                }

                // 1.5. Immediate Stop / Off command on turn 0 (e.g. "Hey Radha stop" or "Hey AI" -> "Stop")
                if (UnderstandingEngine.isStopVoicePhrase(spokenCommand)) {
                    val byeReply = if (settings.language == AssistantLanguage.ENGLISH) {
                        "Okay, I'm off. Say 'Hey RADHA' or 'Hey AI' anytime."
                    } else {
                        "ठीक है, मैं बंद हो गई। ज़रूरत हो तो 'Hey RADHA' या 'Hey AI' बोलें।"
                    }
                    ttsManager.speakAndAwait(
                        text = byeReply,
                        preferredLanguage = settings.language,
                        femalePreferred = settings.femaleVoicePreferred,
                        speechRate = settings.speechRate,
                        speechPitch = settings.speechPitch,
                        humanAiVoice = settings.humanAiVoiceEnabled,
                        voicePersona = settings.voicePersona
                    )
                    delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
                    voiceSessionManager?.endConversationSession(keepWakeArmed = settings.wakeWordEnabled)
                    return@launch
                }

                // 2. Check explicit request to open main RADHA launcher
                val parsedCommand = AppControlParser.parseCommand(spokenCommand)
                if (parsedCommand is AppControlCommand.OpenRadhaApp) {
                    ttsManager.speakAndAwait(
                        text = appContext.getString(R.string.overlay_open_app_spoken),
                        preferredLanguage = AssistantLanguage.HINDI,
                        femalePreferred = settings.femaleVoicePreferred,
                        speechRate = settings.speechRate,
                        speechPitch = settings.speechPitch,
                        humanAiVoice = settings.humanAiVoiceEnabled,
                        voicePersona = settings.voicePersona
                    )
                    navigatedToMainApp = true
                    openMainApplication()
                    return@launch
                }

                val sessionId = chatRepository.ensureInitialSession()

                // 3. Hands-free multi-turn voice loop until user says "Stop"
                var currentQuery = spokenCommand

                for (turn in 0 until MAX_CONVERSATION_TURNS) {
                    if (turn == 0) {
                        chatRepository.addUserMessage(sessionId, currentQuery)
                    } else {
                        delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
                        voiceSessionManager?.enterRecording(
                            owner = "BG_VOICE",
                            armContinuousFollowUp = true,
                            isFollowUpTurn = true
                        )
                        val nextText = voiceInputManager.listenOnce(
                            language = settings.language,
                            timeoutMs = 6_200L
                        ).getOrNull()?.trim().orEmpty()

                        if (nextText.isBlank()) break

                        if (UnderstandingEngine.isStopVoicePhrase(nextText)) {
                            val byeReply = if (settings.language == AssistantLanguage.ENGLISH) {
                                "Okay, I'm off. Say 'Hey RADHA' or 'Hey AI' anytime."
                            } else {
                                "ठीक है, मैं बंद हो गई। ज़रूरत हो तो 'Hey RADHA' या 'Hey AI' बोलें।"
                            }
                            chatRepository.addUserMessage(sessionId, nextText)
                            val savedByeId = chatRepository.addAssistantMessage(sessionId, byeReply)
                            ttsManager.speakAndAwait(
                                text = byeReply,
                                messageId = savedByeId,
                                preferredLanguage = settings.language,
                                femalePreferred = settings.femaleVoicePreferred,
                                speechRate = settings.speechRate,
                                speechPitch = settings.speechPitch,
                                humanAiVoice = settings.humanAiVoiceEnabled,
                                voicePersona = settings.voicePersona
                            )
                            delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
                            voiceSessionManager?.endConversationSession(keepWakeArmed = settings.wakeWordEnabled)
                            break
                        }

                        chatRepository.addUserMessage(sessionId, nextText)
                        currentQuery = nextText
                    }

                    voiceSessionManager?.enterProcessing(owner = "BG_BRAIN")

                    val latestHistory = chatRepository.observeMessages(sessionId).first()
                    var skipSecurityCheck = false
                    var securityAborted = false
                    var shouldContinueConversation = false

                    while (true) {
                        var requiresSecurityRetry = false
                        var completedActionEvent: BrainOutputEvent.ActionCompleted? = null
                        var completedReplyEvent: BrainOutputEvent.CompletedReply? = null

                        effectiveBrain.processTurn(
                            rawInput = currentQuery,
                            history = latestHistory,
                            preferredLanguage = settings.language,
                            ownerName = settings.ownerName,
                            skipSecurityCheck = skipSecurityCheck
                        ).collect { event ->
                            when (event) {
                                is BrainOutputEvent.RequireSecurityConfirmation -> {
                                    val securityPrompt = appContext.getString(R.string.security_voice_prompt)
                                    ttsManager.speakAndAwait(
                                        text = securityPrompt,
                                        preferredLanguage = AssistantLanguage.HINDI,
                                        femalePreferred = settings.femaleVoicePreferred,
                                        speechRate = settings.speechRate,
                                        speechPitch = settings.speechPitch,
                                        humanAiVoice = false,
                                        voicePersona = settings.voicePersona
                                    )
                                    delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
                                    voiceSessionManager?.enterRecording(owner = "BG_VOICE", armContinuousFollowUp = false)
                                    val confirmReply = voiceInputManager.listenOnce(
                                        language = settings.language,
                                        timeoutMs = 6_000L
                                    ).getOrNull()?.trim().orEmpty()

                                    if (SecurityConfirmationGuard.isVoiceConfirmationAffirmative(confirmReply)) {
                                        skipSecurityCheck = true
                                        requiresSecurityRetry = true
                                    } else {
                                        val cancelledMsg = appContext.getString(R.string.security_action_cancelled)
                                        chatRepository.addAssistantMessage(sessionId, cancelledMsg)
                                        ttsManager.speakAndAwait(
                                            text = cancelledMsg,
                                            preferredLanguage = AssistantLanguage.HINDI,
                                            femalePreferred = settings.femaleVoicePreferred,
                                            speechRate = settings.speechRate,
                                            speechPitch = settings.speechPitch,
                                            humanAiVoice = false,
                                            voicePersona = settings.voicePersona
                                        )
                                        securityAborted = true
                                    }
                                }
                                is BrainOutputEvent.ActionCompleted -> {
                                    completedActionEvent = event
                                }
                                is BrainOutputEvent.StreamingPartial -> Unit
                                is BrainOutputEvent.CompletedReply -> {
                                    completedReplyEvent = event
                                }
                            }
                        }

                        if (securityAborted) {
                            shouldContinueConversation = false
                            break
                        }
                        if (requiresSecurityRetry) {
                            voiceSessionManager?.enterProcessing(owner = "BG_BRAIN")
                            continue
                        }

                        val actionDone = completedActionEvent
                        if (actionDone != null) {
                            val savedId = chatRepository.addAssistantMessage(sessionId, actionDone.result.feedbackMessage)
                            ttsManager.speakAndAwait(
                                text = actionDone.result.feedbackMessage,
                                messageId = savedId,
                                preferredLanguage = settings.language,
                                femalePreferred = settings.femaleVoicePreferred,
                                speechRate = settings.speechRate,
                                speechPitch = settings.speechPitch,
                                humanAiVoice = settings.humanAiVoiceEnabled,
                                voicePersona = settings.voicePersona
                            )
                            shouldContinueConversation = actionDone.shouldContinueListening
                            break
                        }

                        val replyDone = completedReplyEvent
                        if (replyDone != null && replyDone.text.isNotBlank()) {
                            val savedId = chatRepository.addAssistantMessage(sessionId, replyDone.text)
                            WakeWordNotificationHelper.showWakeActivatedNotification(appContext, replyDone.text)
                            ttsManager.speakAndAwait(
                                text = replyDone.text,
                                messageId = savedId,
                                preferredLanguage = settings.language,
                                femalePreferred = settings.femaleVoicePreferred,
                                speechRate = settings.speechRate,
                                speechPitch = settings.speechPitch,
                                humanAiVoice = settings.humanAiVoiceEnabled,
                                voicePersona = settings.voicePersona
                            )
                            shouldContinueConversation = replyDone.shouldContinueListening
                        } else {
                            shouldContinueConversation = false
                        }
                        break
                    }

                    if (!shouldContinueConversation) {
                        break
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Background voice turn failed", e)
            } finally {
                voiceSessionManager?.endConversationSession(keepWakeArmed = false)
                if (!navigatedToMainApp && !_isMainActivityInForeground.value) {
                    val latestSettings = settingsRepository.settings.first()
                    if (latestSettings.wakeWordEnabled) {
                        wakeWordManager.resumeIfArmed(latestSettings.language)
                    }
                }
            }
        }
    }
}
