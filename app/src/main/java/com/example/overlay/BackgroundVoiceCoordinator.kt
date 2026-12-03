package com.example.overlay

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.MainActivity
import com.example.R
import com.example.ai.RadhaAiService
import com.example.call.CallAssistantCoordinator
import com.example.call.CallNotificationHelper
import com.example.control.AndroidAppController
import com.example.control.AppControlCommand
import com.example.control.AppControlParser
import com.example.control.ReminderScheduler
import com.example.control.ReminderTimeParser
import com.example.control.ScreenAutomationCoordinator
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
    private val voiceInputManager: VoiceInputManager,
    private val ttsManager: TextToSpeechManager,
    private val wakeWordManager: WakeWordManager,
    private val callAssistantCoordinator: CallAssistantCoordinator,
    private val memoryRepository: MemoryRepository,
    val overlayManager: RadhaFloatingOverlayManager,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null,
    private val reminderScheduler: ReminderScheduler? = null
) {

    companion object {
        private const val TAG = "BgVoiceCoordinator"
        private const val AUTO_MINIMIZE_DELAY_MS = 7_500L
        private const val MAX_CONVERSATION_TURNS = 3
        private val GOODBYE_REGEX = Regex(
            pattern = "^\\s*(?:bye|bye\\s+bye|goodbye|bas|band\\s+karo|chup|stop|thank\\s+you|thanks|ok\\s+thanks|धन्यवाद|बंद\\s+करो|बस)\\s*[.!?।]*\\s*$",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val SAVE_MEMORY_REGEX = Regex(
            pattern = "\\[SAVE_MEMORY:\\s*([A-Z_]+)\\s*\\|\\s*(.+?)\\]",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val SAVE_REMINDER_REGEX = Regex(
            pattern = "\\[SAVE_REMINDER:\\s*(.+?)\\s*\\|\\s*(.+?)\\]",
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
            val greetingSpoken = "जी ${settings.ownerName}, बताइए?"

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
            } else {
                val bannerText = if (initialCommand.isNullOrBlank()) {
                    "Listening for your command • Tap to open RADHA"
                } else {
                    initialCommand
                }
                CallNotificationHelper.showWakeActivatedNotification(appContext, bannerText)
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
                            preferredLanguage = settings.language,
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
                        humanAiVoice = false,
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
                            humanAiVoice = false,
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

                // 3. Multi-step AI Screen Control & Direct Android App Control command
                val directResult = screenAutomationCoordinator?.tryHandleScreenCommand(
                    rawInput = spokenCommand,
                    preferredLanguage = settings.language
                ) ?: appController.tryHandleDirectCommand(spokenCommand)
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

                // 4. Conversational / AI voice loop directly on Home Screen popup (up to MAX_CONVERSATION_TURNS)
                var currentQuery = spokenCommand
                var lastSpokenReply = ""

                for (turn in 0 until MAX_CONVERSATION_TURNS) {
                    if (turn > 0) {
                        if (overlayManager.state.value.mode == FloatingOverlayMode.HIDDEN &&
                            overlayManager.canDrawOverlays()
                        ) {
                            userClosedOverlay = true
                            break
                        }

                        overlayManager.updateStatus(
                            orbState = OrbState.LISTENING,
                            statusText = appContext.getString(R.string.listening_hint),
                            transcriptPreview = lastSpokenReply,
                            rmsLevel = 0f
                        )

                        val followRmsCollector = launch {
                            voiceInputManager.state.collect { voiceState ->
                                overlayManager.updateStatus(
                                    orbState = OrbState.LISTENING,
                                    rmsLevel = voiceState.rmsDb,
                                    transcriptPreview = voiceState.partialTranscript
                                )
                            }
                        }

                        val followUpResult = try {
                            voiceInputManager.listenOnce(
                                language = settings.language,
                                timeoutMs = 5_800L
                            )
                        } finally {
                            followRmsCollector.cancel()
                        }

                        val nextText = followUpResult.getOrNull()?.trim().orEmpty()
                        if (nextText.isBlank()) {
                            overlayManager.updateStatus(
                                orbState = OrbState.IDLE,
                                statusText = lastSpokenReply,
                                transcriptPreview = "",
                                rmsLevel = 0f
                            )
                            break
                        }

                        if (GOODBYE_REGEX.matches(nextText)) {
                            val byeReply = "ठीक है, जब बात करनी हो 'Hey AI' या 'Hey RADHA' बोलें!"
                            chatRepository.addUserMessage(sessionId, nextText)
                            val savedByeId = chatRepository.addAssistantMessage(sessionId, byeReply)
                            overlayManager.updateStatus(
                                orbState = OrbState.SPEAKING,
                                statusText = byeReply,
                                transcriptPreview = "",
                                rmsLevel = 0f
                            )
                            ttsManager.speakAndAwait(
                                text = byeReply,
                                messageId = savedByeId,
                                preferredLanguage = AssistantLanguage.HINDI,
                                femalePreferred = settings.femaleVoicePreferred,
                                speechRate = settings.speechRate,
                                speechPitch = settings.speechPitch,
                                humanAiVoice = settings.humanAiVoiceEnabled,
                                voicePersona = settings.voicePersona
                            )
                            overlayManager.updateStatus(
                                orbState = OrbState.IDLE,
                                statusText = byeReply,
                                transcriptPreview = "",
                                rmsLevel = 0f
                            )
                            break
                        }

                        // Handle if follow-up turn is an app/screen command
                        val followAppCmd = screenAutomationCoordinator?.tryHandleScreenCommand(
                            rawInput = nextText,
                            preferredLanguage = settings.language
                        ) ?: appController.tryHandleDirectCommand(nextText)
                        if (followAppCmd != null && followAppCmd.handled) {
                            chatRepository.addUserMessage(sessionId, nextText)
                            val savedId = chatRepository.addAssistantMessage(sessionId, followAppCmd.feedbackMessage)
                            overlayManager.updateStatus(
                                orbState = if (followAppCmd.success) OrbState.SPEAKING else OrbState.ERROR,
                                statusText = followAppCmd.feedbackMessage,
                                transcriptPreview = nextText,
                                rmsLevel = 0f
                            )
                            ttsManager.speakAndAwait(
                                text = followAppCmd.feedbackMessage,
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
                                statusText = followAppCmd.feedbackMessage,
                                transcriptPreview = ""
                            )
                            break
                        }

                        chatRepository.addUserMessage(sessionId, nextText)
                        currentQuery = nextText
                    }

                    overlayManager.updateStatus(
                        orbState = OrbState.THINKING,
                        statusText = appContext.getString(R.string.status_thinking),
                        transcriptPreview = currentQuery,
                        rmsLevel = 0f
                    )

                    val extractedReminder = ReminderTimeParser.extractReminderFromNaturalText(currentQuery)
                    var localReminderScheduled = false
                    if (extractedReminder != null) {
                        val (dueAtMillis, label) = extractedReminder
                        val savedMemId = memoryRepository.addMemory(label, MemoryCategory.TASK, dueAtMillis)
                        if (savedMemId != null) {
                            reminderScheduler?.scheduleReminder(savedMemId, label, dueAtMillis)
                            localReminderScheduled = true
                        }
                    }

                    val latestHistory = chatRepository.observeMessages(sessionId).first()
                    val recentMemories = memoryRepository.getRecentMemories(12)
                    val liveNow = java.text.SimpleDateFormat(
                        "EEEE, dd MMM yyyy, hh:mm a",
                        java.util.Locale.ENGLISH
                    ).format(java.util.Date())
                    var rawResponse = ""
                    aiService.streamJarvisReply(
                        history = latestHistory,
                        userMessage = currentQuery,
                        preferredLanguage = settings.language,
                        ownerName = settings.ownerName,
                        memories = recentMemories,
                        liveContext = "Current time: $liveNow"
                    ).collect { partial ->
                        rawResponse = partial
                    }

                    val cleanResponse = processDirectivesAndStrip(
                        raw = rawResponse,
                        skipReminderSave = localReminderScheduled
                    )
                    if (cleanResponse.isNotBlank()) {
                        lastSpokenReply = cleanResponse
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
                        break
                    }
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

    private suspend fun processDirectivesAndStrip(
        raw: String,
        skipReminderSave: Boolean = false
    ): String {
        var result = raw
        SAVE_REMINDER_REGEX.findAll(raw).forEach { match ->
            val timeSpec = match.groupValues[1].trim()
            val reminderText = match.groupValues[2].trim()
            if (!skipReminderSave && reminderText.isNotBlank()) {
                val triggerAt = ReminderTimeParser.parseDirectiveTime(timeSpec)
                val savedId = memoryRepository.addMemory(
                    content = reminderText,
                    category = MemoryCategory.TASK,
                    remindAtMillis = triggerAt
                )
                if (savedId != null && triggerAt != null) {
                    reminderScheduler?.scheduleReminder(savedId, reminderText, triggerAt)
                }
            }
        }
        result = result.replace(SAVE_REMINDER_REGEX, "")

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
