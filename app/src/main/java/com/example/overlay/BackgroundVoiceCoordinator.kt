package com.example.overlay

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.MainActivity
import com.example.R
import com.example.accessibility.ScreenAutomationCoordinator
import com.example.ai.RadhaAiService
import com.example.call.CallAssistantCoordinator
import com.example.control.AndroidAppController
import com.example.control.AppControlCommand
import com.example.control.AppControlParser
import com.example.data.AssistantLanguage
import com.example.data.ChatRepository
import com.example.data.MemoryCategory
import com.example.data.MemoryRepository
import com.example.data.OrbState
import com.example.data.SettingsRepository
import com.example.security.SecurityConfirmationGuard
import com.example.voice.TextToSpeechManager
import com.example.voice.VoiceInputManager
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
 * Handles "Hey Radha" activations and follow-up voice turns directly on the Android Home Screen
 * (or over other apps) via [RadhaFloatingOverlayManager] without launching MainActivity unless
 * the user explicitly requests it or taps the floating avatar.
 */
class BackgroundVoiceCoordinator(
    private val context: Context,
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val aiService: RadhaAiService,
    private val appController: AndroidAppController,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null,
    private val voiceInputManager: VoiceInputManager,
    private val ttsManager: TextToSpeechManager,
    private val wakeWordManager: WakeWordManager,
    private val callAssistantCoordinator: CallAssistantCoordinator,
    private val memoryRepository: MemoryRepository,
    val overlayManager: RadhaFloatingOverlayManager
) {

    companion object {
        private const val TAG = "BgVoiceCoordinator"
        private const val AUTO_MINIMIZE_DELAY_MS = 7_500L
        private val SAVE_MEMORY_REGEX = Regex(
            pattern = "\\[SAVE_MEMORY:\\s*([A-Z_]+)\\s*\\|\\s*(.+?)\\]",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val APP_ACTION_REGEX = Regex(
            pattern = "\\[APP_ACTION:\\s*([A-Z_]+)\\s*\\|\\s*(.+?)\\]",
            options = setOf(RegexOption.IGNORE_CASE)
        )
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _isMainActivityInForeground = MutableStateFlow(false)
    val isMainActivityInForeground: StateFlow<Boolean> = _isMainActivityInForeground.asStateFlow()

    private var wakeCollectorJob: Job? = null
    private var activeTurnJob: Job? = null
    private var autoMinimizeJob: Job? = null
    private var isCollecting = false

    init {
        overlayManager.onOpenMainApp = { openMainApplication() }
        overlayManager.onCloseRequested = { dismissOverlayAndResumeWake() }
        overlayManager.onMicRequested = { triggerFollowUpVoiceTurn() }
        overlayManager.onMinimizeRequested = { autoMinimizeJob?.cancel() }
        overlayManager.onExpandRequested = { scheduleAutoMinimizeIfIdle() }
    }

    fun setMainActivityForeground(inForeground: Boolean) {
        _isMainActivityInForeground.value = inForeground
        if (inForeground) {
            activeTurnJob?.cancel()
            autoMinimizeJob?.cancel()
            overlayManager.hide()
        }
    }

    fun startCollecting() {
        if (isCollecting && wakeCollectorJob?.isActive == true) return
        isCollecting = true
        wakeCollectorJob?.cancel()
        wakeCollectorJob = scope.launch {
            wakeWordManager.wakeEvents.collect { event ->
                if (_isMainActivityInForeground.value) {
                    // MainActivity / RadhaViewModel handles in-app wake directly.
                    return@collect
                }
                if (callAssistantCoordinator.liveCallState.value.isCallConversationActive) {
                    return@collect
                }
                startBackgroundTurn(initialCommand = event.commandText, skipGreeting = false)
            }
        }
    }

    fun triggerFollowUpVoiceTurn() {
        if (_isMainActivityInForeground.value) return
        startBackgroundTurn(initialCommand = null, skipGreeting = true)
    }

    fun openMainApplication() {
        activeTurnJob?.cancel()
        autoMinimizeJob?.cancel()
        voiceInputManager.stopListening()
        ttsManager.stop()
        overlayManager.hide()

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            appContext.startActivity(launchIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to launch MainActivity from overlay", e)
        }
    }

    fun dismissOverlayAndResumeWake() {
        activeTurnJob?.cancel()
        autoMinimizeJob?.cancel()
        voiceInputManager.stopListening()
        ttsManager.stop()
        overlayManager.hide()
        scope.launch {
            val settings = settingsRepository.settings.first()
            if (settings.wakeWordEnabled) {
                wakeWordManager.resumeIfArmed(settings.language)
            }
        }
    }

    fun shutdown() {
        isCollecting = false
        wakeCollectorJob?.cancel()
        activeTurnJob?.cancel()
        autoMinimizeJob?.cancel()
        overlayManager.destroy()
    }

    private fun startBackgroundTurn(initialCommand: String?, skipGreeting: Boolean) {
        activeTurnJob?.cancel()
        autoMinimizeJob?.cancel()

        activeTurnJob = scope.launch {
            val settings = settingsRepository.settings.first()
            var navigatedToMainApp = false
            var userClosedOverlay = false

            wakeWordManager.pauseTemporarily()
            ttsManager.stop()
            voiceInputManager.stopListening()

            val greetingDisplay = appContext.getString(R.string.overlay_greeting_display)
            val greetingSpoken = appContext.getString(R.string.overlay_greeting_spoken)

            if (overlayManager.canDrawOverlays()) {
                overlayManager.showExpanded(
                    orbState = if (initialCommand.isNullOrBlank() && !skipGreeting) {
                        OrbState.SPEAKING
                    } else {
                        OrbState.LISTENING
                    },
                    statusText = if (initialCommand.isNullOrBlank() && !skipGreeting) {
                        greetingDisplay
                    } else {
                        appContext.getString(R.string.status_listening)
                    },
                    transcriptPreview = initialCommand.orEmpty()
                )
            }

            try {
                // 1. Obtain command (either already included in wake phrase, or speak greeting & listen)
                val spokenCommand = if (!initialCommand.isNullOrBlank()) {
                    initialCommand.trim()
                } else {
                    if (!skipGreeting) {
                        overlayManager.updateStatus(
                            orbState = OrbState.SPEAKING,
                            statusText = greetingDisplay,
                            transcriptPreview = ""
                        )
                        ttsManager.speakAndAwait(
                            text = greetingSpoken,
                            preferredLanguage = AssistantLanguage.HINDI,
                            femalePreferred = settings.femaleVoicePreferred,
                            speechRate = settings.speechRate,
                            speechPitch = settings.speechPitch,
                            humanAiVoice = settings.humanAiVoiceEnabled,
                            voicePersona = settings.voicePersona
                        )
                    }

                    if (overlayManager.state.value.mode == FloatingOverlayMode.HIDDEN &&
                        overlayManager.canDrawOverlays()
                    ) {
                        userClosedOverlay = true
                        return@launch
                    }

                    overlayManager.updateStatus(
                        orbState = OrbState.LISTENING,
                        statusText = appContext.getString(R.string.listening_hint),
                        transcriptPreview = ""
                    )

                    val rmsCollector = launch {
                        voiceInputManager.state.collect { voiceState ->
                            overlayManager.updateStatus(
                                orbState = OrbState.LISTENING,
                                rmsLevel = voiceState.rmsDb,
                                transcriptPreview = voiceState.partialTranscript
                            )
                        }
                    }

                    val listenResult = try {
                        voiceInputManager.listenOnce(
                            language = settings.language,
                            timeoutMs = 10_500L
                        )
                    } finally {
                        rmsCollector.cancel()
                    }

                    listenResult.getOrNull()?.trim().orEmpty()
                }

                if (spokenCommand.isBlank()) {
                    overlayManager.updateStatus(
                        orbState = OrbState.IDLE,
                        statusText = "Awaaz nahi sunayi di. Mic tap karein.",
                        transcriptPreview = "",
                        rmsLevel = 0f
                    )
                    scheduleAutoMinimizeIfIdle()
                    return@launch
                }

                // 2. Check explicit request to open main RADHA app
                val parsedCommand = AppControlParser.parseCommand(spokenCommand)
                if (parsedCommand is AppControlCommand.OpenRadhaApp) {
                    overlayManager.updateStatus(
                        orbState = OrbState.SPEAKING,
                        statusText = appContext.getString(R.string.overlay_open_app_spoken),
                        transcriptPreview = spokenCommand
                    )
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
                val historySnapshot = chatRepository.observeMessages(sessionId).first()
                chatRepository.addUserMessage(sessionId, spokenCommand)

                // 2b. Security Confirmation Guard for sensitive / irreversible actions
                val securityCheck = SecurityConfirmationGuard.inspectUserRequest(spokenCommand)
                if (securityCheck != null) {
                    val securityPrompt = appContext.getString(R.string.security_voice_prompt)
                    overlayManager.updateStatus(
                        orbState = OrbState.SPEAKING,
                        statusText = securityCheck.category.title,
                        transcriptPreview = spokenCommand,
                        rmsLevel = 0f
                    )
                    ttsManager.speakAndAwait(
                        text = securityPrompt,
                        preferredLanguage = AssistantLanguage.HINDI,
                        femalePreferred = settings.femaleVoicePreferred,
                        speechRate = settings.speechRate,
                        speechPitch = settings.speechPitch,
                        humanAiVoice = settings.humanAiVoiceEnabled,
                        voicePersona = settings.voicePersona
                    )
                    overlayManager.updateStatus(
                        orbState = OrbState.LISTENING,
                        statusText = "Haan ya Nahi bolein…",
                        transcriptPreview = securityCheck.category.title
                    )
                    val confirmReply = voiceInputManager.listenOnce(
                        language = settings.language,
                        timeoutMs = 6_000L
                    ).getOrNull()?.trim().orEmpty()

                    if (!SecurityConfirmationGuard.isVoiceConfirmationAffirmative(confirmReply)) {
                        val cancelledMsg = appContext.getString(R.string.security_action_cancelled)
                        chatRepository.addAssistantMessage(sessionId, cancelledMsg)
                        overlayManager.updateStatus(
                            orbState = OrbState.SPEAKING,
                            statusText = cancelledMsg,
                            transcriptPreview = ""
                        )
                        ttsManager.speakAndAwait(
                            text = cancelledMsg,
                            preferredLanguage = AssistantLanguage.HINDI,
                            femalePreferred = settings.femaleVoicePreferred,
                            speechRate = settings.speechRate,
                            speechPitch = settings.speechPitch,
                            humanAiVoice = settings.humanAiVoiceEnabled,
                            voicePersona = settings.voicePersona
                        )
                        overlayManager.updateStatus(
                            orbState = OrbState.IDLE,
                            statusText = cancelledMsg,
                            transcriptPreview = ""
                        )
                        scheduleAutoMinimizeIfIdle()
                        return@launch
                    }
                }

                // 3. Direct Android App / Settings / Flashlight / Volume command
                val directResult = appController.tryHandleDirectCommand(spokenCommand)
                if (directResult != null && directResult.handled) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, directResult.feedbackMessage)
                    overlayManager.updateStatus(
                        orbState = if (directResult.success) OrbState.SPEAKING else OrbState.ERROR,
                        statusText = directResult.feedbackMessage,
                        transcriptPreview = spokenCommand,
                        rmsLevel = 0f
                    )
                    ttsManager.speakAndAwait(
                        text = directResult.feedbackMessage,
                        messageId = savedId,
                        preferredLanguage = settings.language,
                        femalePreferred = settings.femaleVoicePreferred,
                        speechRate = settings.speechRate,
                        speechPitch = settings.speechPitch,
                        humanAiVoice = settings.humanAiVoiceEnabled,
                        voicePersona = settings.voicePersona
                    )
                    overlayManager.updateStatus(
                        orbState = OrbState.IDLE,
                        statusText = directResult.feedbackMessage,
                        transcriptPreview = ""
                    )
                    scheduleAutoMinimizeIfIdle()
                    return@launch
                }

                // 3b. Accessibility AI Screen Control (multi-step / scroll / tap / read screen)
                val screenResult = screenAutomationCoordinator?.tryHandleScreenCommand(
                    rawInput = spokenCommand,
                    language = settings.language,
                    onStepProgress = { stepMsg ->
                        overlayManager.updateStatus(
                            orbState = OrbState.THINKING,
                            statusText = stepMsg,
                            transcriptPreview = spokenCommand,
                            rmsLevel = 0f
                        )
                    }
                )
                if (screenResult != null && screenResult.handled) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, screenResult.feedbackMessage)
                    overlayManager.updateStatus(
                        orbState = if (screenResult.success) OrbState.SPEAKING else OrbState.ERROR,
                        statusText = screenResult.feedbackMessage,
                        transcriptPreview = spokenCommand,
                        rmsLevel = 0f
                    )
                    ttsManager.speakAndAwait(
                        text = screenResult.feedbackMessage,
                        messageId = savedId,
                        preferredLanguage = settings.language,
                        femalePreferred = settings.femaleVoicePreferred,
                        speechRate = settings.speechRate,
                        speechPitch = settings.speechPitch,
                        humanAiVoice = settings.humanAiVoiceEnabled,
                        voicePersona = settings.voicePersona
                    )
                    overlayManager.updateStatus(
                        orbState = OrbState.IDLE,
                        statusText = screenResult.feedbackMessage,
                        transcriptPreview = ""
                    )
                    scheduleAutoMinimizeIfIdle()
                    return@launch
                }

                // 4. Conversational / AI query answered directly on Home Screen
                overlayManager.updateStatus(
                    orbState = OrbState.THINKING,
                    statusText = appContext.getString(R.string.status_thinking),
                    transcriptPreview = spokenCommand,
                    rmsLevel = 0f
                )

                val recentMemories = memoryRepository.getRecentMemories(12)
                var rawResponse = ""
                aiService.streamReply(
                    history = historySnapshot,
                    userMessage = spokenCommand,
                    preferredLanguage = settings.language,
                    ownerName = settings.ownerName,
                    memories = recentMemories
                ).collect { partial ->
                    rawResponse = partial
                }

                val cleanResponse = processDirectivesAndStrip(rawResponse)
                if (cleanResponse.isNotBlank()) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, cleanResponse)
                    overlayManager.updateStatus(
                        orbState = OrbState.SPEAKING,
                        statusText = cleanResponse,
                        transcriptPreview = "",
                        rmsLevel = 0f
                    )
                    ttsManager.speakAndAwait(
                        text = cleanResponse,
                        messageId = savedId,
                        preferredLanguage = settings.language,
                        femalePreferred = settings.femaleVoicePreferred,
                        speechRate = settings.speechRate,
                        speechPitch = settings.speechPitch,
                        humanAiVoice = settings.humanAiVoiceEnabled,
                        voicePersona = settings.voicePersona
                    )
                    overlayManager.updateStatus(
                        orbState = OrbState.IDLE,
                        statusText = cleanResponse,
                        transcriptPreview = ""
                    )
                } else {
                    overlayManager.updateStatus(
                        orbState = OrbState.ERROR,
                        statusText = "Kuch samasya aayi. Dobara bolein.",
                        transcriptPreview = ""
                    )
                }
                scheduleAutoMinimizeIfIdle()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Background voice turn failed", e)
                val fallbackMsg = e.localizedMessage ?: "Voice command poora nahi ho saka."
                overlayManager.updateStatus(
                    orbState = OrbState.ERROR,
                    statusText = fallbackMsg,
                    transcriptPreview = "",
                    rmsLevel = 0f
                )
                scheduleAutoMinimizeIfIdle()
            } finally {
                if (!navigatedToMainApp && !userClosedOverlay && !_isMainActivityInForeground.value) {
                    val latestSettings = settingsRepository.settings.first()
                    if (latestSettings.wakeWordEnabled) {
                        wakeWordManager.resumeIfArmed(latestSettings.language)
                    }
                }
            }
        }
    }

    private suspend fun processDirectivesAndStrip(raw: String): String {
        var result = raw
        SAVE_MEMORY_REGEX.findAll(raw).forEach { match ->
            val catName = match.groupValues[1].trim().uppercase()
            val fact = match.groupValues[2].trim()
            val category = MemoryCategory.entries.firstOrNull { it.name == catName }
                ?: MemoryCategory.PERSONAL
            if (fact.isNotBlank()) {
                memoryRepository.addMemory(fact, category)
            }
        }
        result = result.replace(SAVE_MEMORY_REGEX, "")

        APP_ACTION_REGEX.findAll(raw).forEach { match ->
            val actionType = match.groupValues[1].trim()
            val target = match.groupValues[2].trim()
            appController.executeActionTag(actionType, target)
        }
        return result.replace(APP_ACTION_REGEX, "").trim()
    }

    private fun scheduleAutoMinimizeIfIdle() {
        autoMinimizeJob?.cancel()
        autoMinimizeJob = scope.launch {
            delay(AUTO_MINIMIZE_DELAY_MS)
            val current = overlayManager.state.value
            if (current.mode == FloatingOverlayMode.EXPANDED &&
                (current.orbState == OrbState.IDLE || current.orbState == OrbState.ERROR)
            ) {
                overlayManager.showMinimized()
            }
        }
    }
}
