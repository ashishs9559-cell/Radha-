package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.RadhaAiService
import com.example.call.CallAssistantCoordinator
import com.example.call.WakeWordService
import com.example.control.AndroidAppController
import com.example.control.AppControlCommand
import com.example.control.ConnectedAppStatus
import com.example.control.QuickAppAction
import com.example.control.RadhaAccessibilityService
import com.example.control.ReminderScheduler
import com.example.control.ReminderTimeParser
import com.example.control.ScreenAutomationCoordinator
import com.example.control.ScreenCommandParser
import com.example.data.AssistantLanguage
import com.example.data.CallApprovalMode
import com.example.data.CallPermissionStatus
import com.example.data.CallSummary
import com.example.data.CallSummaryRepository
import com.example.data.ChatMessage
import com.example.data.ChatRepository
import com.example.data.ChatSessionSummary
import com.example.data.LiveCallPhase
import com.example.data.LiveCallState
import com.example.data.LiveWeatherService
import com.example.data.MemoryCategory
import com.example.data.MemoryRepository
import com.example.data.OpenMeteoWeatherService
import com.example.data.OrbState
import com.example.data.PersonalMemory
import com.example.data.SettingsRepository
import com.example.data.UserMood
import com.example.data.UserSettings
import com.example.data.VoicePersona
import com.example.data.WeatherUiState
import kotlin.math.roundToInt
import com.example.security.PendingSecurityConfirmation
import com.example.security.SecurityConfirmationGuard
import com.example.voice.TextToSpeechManager
import com.example.voice.VoiceInputManager
import com.example.voice.WakeWordManager
import com.example.voice.WakeWordState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RadhaUiState(
    val activeSessionId: Long? = null,
    val messages: List<ChatMessage> = emptyList(),
    val sessions: List<ChatSessionSummary> = emptyList(),
    val memories: List<PersonalMemory> = emptyList(),
    val callSummaries: List<CallSummary> = emptyList(),
    val quickAppActions: List<QuickAppAction> = emptyList(),
    val connectedAppStatuses: List<ConnectedAppStatus> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val isThinking: Boolean = false,
    val streamingText: String = "",
    val isListening: Boolean = false,
    val isSpeechAvailable: Boolean = true,
    val rmsLevel: Float = 0f,
    val partialTranscript: String = "",
    val isSpeaking: Boolean = false,
    val speakingMessageId: Long? = null,
    val isTtsReady: Boolean = false,
    val activeVoiceLabel: String? = null,
    val isWakeWordListening: Boolean = false,
    val wakeWordLastDetected: String = "",
    val actionStatusMessage: String? = null,
    val errorMessage: String? = null,
    val canRetryLastPrompt: Boolean = false,
    val orbFocusExpanded: Boolean = true,
    val liveCallState: LiveCallState = LiveCallState(),
    val callPermissionStatus: CallPermissionStatus = CallPermissionStatus(),
    val hasOverlayPermission: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val pendingSecurityConfirmation: PendingSecurityConfirmation? = null,
    val weatherState: WeatherUiState = WeatherUiState.Loading
) {
    val orbState: OrbState
        get() = when {
            liveCallState.phase == LiveCallPhase.ACTIVE_LISTENING_CALLER -> OrbState.LISTENING
            liveCallState.phase == LiveCallPhase.ACTIVE_THINKING_REPLY -> OrbState.THINKING
            liveCallState.phase == LiveCallPhase.ACTIVE_SPEAKING_GREETING ||
                liveCallState.phase == LiveCallPhase.ACTIVE_SPEAKING_REPLY -> OrbState.SPEAKING
            isListening -> OrbState.LISTENING
            isThinking -> OrbState.THINKING
            isSpeaking -> OrbState.SPEAKING
            errorMessage != null || liveCallState.errorMessage != null -> OrbState.ERROR
            else -> OrbState.IDLE
        }
}

private data class InternalTransientState(
    val isThinking: Boolean = false,
    val streamingText: String = "",
    val actionStatusMessage: String? = null,
    val errorMessage: String? = null,
    val lastFailedPrompt: String? = null,
    val orbFocusExpanded: Boolean = true,
    val hasOverlayPermission: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val connectedAppStatuses: List<ConnectedAppStatus> = emptyList(),
    val pendingSecurityConfirmation: PendingSecurityConfirmation? = null,
    val weatherState: WeatherUiState = WeatherUiState.Loading
)

@OptIn(ExperimentalCoroutinesApi::class)
class RadhaViewModel(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val aiService: RadhaAiService,
    private val voiceInputManager: VoiceInputManager,
    private val ttsManager: TextToSpeechManager,
    private val callAssistantCoordinator: CallAssistantCoordinator? = null,
    private val wakeWordManager: WakeWordManager? = null,
    private val memoryRepository: MemoryRepository? = null,
    private val callSummaryRepository: CallSummaryRepository? = null,
    private val appController: AndroidAppController? = null,
    private val releaseAudioManagersOnClear: Boolean = true,
    private val isAppForegroundFlow: StateFlow<Boolean>? = null,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null,
    private val weatherService: LiveWeatherService = OpenMeteoWeatherService(),
    private val reminderScheduler: ReminderScheduler? = null
) : ViewModel() {

    companion object {
        private const val TAG = "RadhaViewModel"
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
        private val PARTIAL_DIRECTIVE_REGEX = Regex("\\[(?:SAVE_MEMORY|SAVE_REMINDER|APP_ACTION)[^\\]]*$")
    }

    private val activeSessionIdFlow = MutableStateFlow<Long?>(null)
    private val transientState = MutableStateFlow(
        InternalTransientState(
            connectedAppStatuses = appController?.getConnectedAppStatuses().orEmpty()
        )
    )
    private val permissionStatusFlow = MutableStateFlow(
        callAssistantCoordinator?.checkPermissions() ?: CallPermissionStatus()
    )
    private var generationJob: Job? = null
    private var startListeningJob: Job? = null
    @Volatile
    private var handlingWakePrompt = false

    private val messagesFlow = activeSessionIdFlow
        .filterNotNull()
        .flatMapLatest { sessionId -> chatRepository.observeMessages(sessionId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val sessionsFlow = chatRepository.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val settingsFlow = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val callStateFlow = callAssistantCoordinator?.liveCallState
        ?: MutableStateFlow(LiveCallState())

    private val wakeStateFlow = wakeWordManager?.state
        ?: MutableStateFlow(WakeWordState())

    private val memoriesFlow = memoryRepository?.observeMemories()
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
        ?: MutableStateFlow(emptyList())

    private val callSummariesFlow = callSummaryRepository?.observeCallSummaries()
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
        ?: MutableStateFlow(emptyList())

    val uiState: StateFlow<RadhaUiState> = combine(
        activeSessionIdFlow,
        messagesFlow,
        sessionsFlow,
        settingsFlow,
        voiceInputManager.state,
        ttsManager.state,
        transientState,
        callStateFlow,
        permissionStatusFlow,
        wakeStateFlow,
        memoriesFlow,
        callSummariesFlow
    ) { values ->
        val sessionId = values[0] as Long?
        @Suppress("UNCHECKED_CAST")
        val messages = values[1] as List<ChatMessage>
        @Suppress("UNCHECKED_CAST")
        val sessions = values[2] as List<ChatSessionSummary>
        val settings = values[3] as UserSettings
        val voice = values[4] as com.example.voice.VoiceInputState
        val tts = values[5] as com.example.voice.TtsState
        val transient = values[6] as InternalTransientState
        val callState = values[7] as LiveCallState
        val permStatus = values[8] as CallPermissionStatus
        val wakeState = values[9] as WakeWordState
        @Suppress("UNCHECKED_CAST")
        val memories = values[10] as List<PersonalMemory>
        @Suppress("UNCHECKED_CAST")
        val callSummaries = values[11] as List<CallSummary>

        val combinedError = transient.errorMessage ?: voice.errorMessage ?: wakeState.errorMessage

        RadhaUiState(
            activeSessionId = sessionId,
            messages = messages,
            sessions = sessions,
            memories = memories,
            callSummaries = callSummaries,
            quickAppActions = appController?.quickActions.orEmpty(),
            connectedAppStatuses = transient.connectedAppStatuses.ifEmpty {
                appController?.getConnectedAppStatuses().orEmpty()
            },
            settings = settings,
            isThinking = transient.isThinking,
            streamingText = transient.streamingText,
            isListening = voice.isListening,
            isSpeechAvailable = voice.isAvailable,
            rmsLevel = voice.rmsDb,
            partialTranscript = voice.partialTranscript,
            isSpeaking = tts.isSpeaking,
            speakingMessageId = tts.speakingMessageId,
            isTtsReady = tts.isReady,
            activeVoiceLabel = tts.activeVoiceLabel,
            isWakeWordListening = wakeState.isListeningForWakeWord,
            wakeWordLastDetected = wakeState.lastDetectedText,
            actionStatusMessage = transient.actionStatusMessage,
            errorMessage = combinedError,
            canRetryLastPrompt = transient.lastFailedPrompt != null && !transient.isThinking,
            orbFocusExpanded = transient.orbFocusExpanded,
            liveCallState = callState,
            callPermissionStatus = permStatus,
            hasOverlayPermission = transient.hasOverlayPermission,
            isIgnoringBatteryOptimizations = transient.isIgnoringBatteryOptimizations,
            isAccessibilityEnabled = transient.isAccessibilityEnabled,
            pendingSecurityConfirmation = transient.pendingSecurityConfirmation,
            weatherState = transient.weatherState
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RadhaUiState())

    init {
        viewModelScope.launch {
            val sessionId = chatRepository.ensureInitialSession()
            activeSessionIdFlow.value = sessionId
        }

        viewModelScope.launch {
            val pendingReminders = memoryRepository?.getScheduledReminders().orEmpty()
            reminderScheduler?.reschedulePending(pendingReminders)
        }

        refreshWeather(speakSummary = false)

        viewModelScope.launch {
            voiceInputManager.finalTranscripts.collect { spokenText ->
                sendMessage(spokenText)
            }
        }

        if (wakeWordManager != null) {
            viewModelScope.launch {
                wakeWordManager.wakeEvents.collect { event ->
                    // When MainActivity is in background, BackgroundVoiceCoordinator handles
                    // the Home Screen floating overlay instead of MainActivity/ViewModel.
                    if (isAppForegroundFlow != null && !isAppForegroundFlow.value) {
                        return@collect
                    }
                    handlingWakePrompt = true
                    try {
                        ttsManager.stop()
                        voiceInputManager.stopListening()
                        wakeWordManager.pauseTemporarily()

                        val cmd = event.commandText?.trim()
                        if (!cmd.isNullOrBlank()) {
                            sendMessage(cmd)
                        } else {
                            val s = settingsFlow.value
                            transientState.update {
                                it.copy(orbFocusExpanded = true, errorMessage = null)
                            }
                            ttsManager.speakAndAwait(
                                text = "जी ${s.ownerName}, बताइए?",
                                preferredLanguage = s.language,
                                femalePreferred = s.femaleVoicePreferred,
                                speechRate = s.speechRate,
                                speechPitch = s.speechPitch,
                                humanAiVoice = s.humanAiVoiceEnabled,
                                voicePersona = s.voicePersona
                            )
                            startListening()
                        }
                    } finally {
                        handlingWakePrompt = false
                    }
                }
            }

            viewModelScope.launch {
                combine(
                    voiceInputManager.state,
                    ttsManager.state,
                    transientState,
                    settingsFlow,
                    callStateFlow
                ) { voice, tts, transient, settings, callState ->
                    val busy = voice.isListening ||
                        tts.isSpeaking ||
                        transient.isThinking ||
                        callState.isCallConversationActive
                    Triple(settings.wakeWordEnabled, settings.language, busy)
                }
                    .distinctUntilChanged()
                    .collect { (wakeEnabled, lang, busy) ->
                        if (!wakeEnabled) return@collect
                        if (isAppForegroundFlow != null && !isAppForegroundFlow.value) return@collect
                        if (busy) {
                            wakeWordManager.pauseTemporarily()
                        } else if (!handlingWakePrompt) {
                            wakeWordManager.resumeIfArmed(lang)
                        }
                    }
            }
        }
    }

    fun sendMessage(rawText: String, skipSecurityCheck: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty() || transientState.value.isThinking) return

        ttsManager.stop()
        voiceInputManager.clearError()

        if (!skipSecurityCheck) {
            val securityCheck = SecurityConfirmationGuard.inspectUserRequest(text)
            if (securityCheck != null) {
                transientState.update { it.copy(pendingSecurityConfirmation = securityCheck) }
                return
            }
        }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val sessionId = activeSessionIdFlow.value ?: chatRepository.ensureInitialSession().also {
                activeSessionIdFlow.value = it
            }

            val historySnapshot = messagesFlow.value
            val currentSettings = settingsFlow.value

            chatRepository.addUserMessage(sessionId, text)

            // 1. Multi-step Accessibility Screen Control & Direct Android App Control
            if (ScreenCommandParser.parseCommand(text) != null) {
                transientState.update {
                    it.copy(
                        isThinking = true,
                        streamingText = "",
                        actionStatusMessage = null,
                        errorMessage = null,
                        lastFailedPrompt = null,
                        orbFocusExpanded = false
                    )
                }
            }
            val directAppResult = screenAutomationCoordinator?.tryHandleScreenCommand(
                rawInput = text,
                preferredLanguage = currentSettings.language
            ) ?: appController?.tryHandleDirectCommand(text)
            if (directAppResult != null && directAppResult.handled) {
                val savedId = chatRepository.addAssistantMessage(sessionId, directAppResult.feedbackMessage)
                transientState.update {
                    it.copy(
                        isThinking = false,
                        streamingText = "",
                        actionStatusMessage = directAppResult.feedbackMessage,
                        errorMessage = if (directAppResult.success) null else directAppResult.feedbackMessage,
                        lastFailedPrompt = null,
                        orbFocusExpanded = false
                    )
                }
                if (currentSettings.autoSpeak) {
                    ttsManager.speak(
                        text = directAppResult.feedbackMessage,
                        messageId = savedId,
                        preferredLanguage = currentSettings.language,
                        femalePreferred = currentSettings.femaleVoicePreferred,
                        speechRate = currentSettings.speechRate,
                        speechPitch = currentSettings.speechPitch,
                        humanAiVoice = currentSettings.humanAiVoiceEnabled,
                        voicePersona = currentSettings.voicePersona
                    )
                }
                return@launch
            }

            // 2. Capture explicit timed reminders or memory hints locally right away
            val extractedReminder = ReminderTimeParser.extractReminderFromNaturalText(text)
            var localReminderScheduled = false
            if (extractedReminder != null) {
                val (dueAtMillis, label) = extractedReminder
                val savedId = memoryRepository?.addMemory(label, MemoryCategory.TASK, dueAtMillis)
                if (savedId != null) {
                    reminderScheduler?.scheduleReminder(savedId, label, dueAtMillis)
                    localReminderScheduled = true
                    transientState.update {
                        it.copy(
                            actionStatusMessage = "Reminder set (${ReminderScheduler.formatScheduleTime(dueAtMillis)}): $label"
                        )
                    }
                }
            } else {
                extractExplicitMemory(text)?.let { (cat, fact) ->
                    memoryRepository?.addMemory(fact, cat)
                }
            }

            val recentMemories = memoryRepository?.getRecentMemories(15).orEmpty()

            transientState.update {
                it.copy(
                    isThinking = true,
                    streamingText = "",
                    actionStatusMessage = if (localReminderScheduled) it.actionStatusMessage else null,
                    errorMessage = null,
                    lastFailedPrompt = null,
                    orbFocusExpanded = false
                )
            }

            try {
                var rawResponse = ""
                aiService.streamJarvisReply(
                    history = historySnapshot,
                    userMessage = text,
                    preferredLanguage = currentSettings.language,
                    ownerName = currentSettings.ownerName,
                    memories = recentMemories,
                    liveContext = buildSituationalContext()
                ).collect { partial ->
                    rawResponse = partial
                    val cleanPartial = stripPartialDirectives(partial)
                    transientState.update {
                        it.copy(isThinking = true, streamingText = cleanPartial)
                    }
                }

                val cleanResponse = processDirectivesAndStrip(
                    raw = rawResponse,
                    skipReminderSave = localReminderScheduled
                )

                if (cleanResponse.isNotBlank()) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, cleanResponse)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            errorMessage = null,
                            lastFailedPrompt = null
                        )
                    }
                    if (currentSettings.autoSpeak) {
                        ttsManager.speak(
                            text = cleanResponse,
                            messageId = savedId,
                            preferredLanguage = currentSettings.language,
                            femalePreferred = currentSettings.femaleVoicePreferred,
                            speechRate = currentSettings.speechRate,
                            speechPitch = currentSettings.speechPitch,
                            humanAiVoice = currentSettings.humanAiVoiceEnabled,
                            voicePersona = currentSettings.voicePersona
                        )
                    }
                } else {
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            errorMessage = "RADHA returned an empty response. Please try again.",
                            lastFailedPrompt = text
                        )
                    }
                }
            } catch (e: CancellationException) {
                transientState.update { it.copy(isThinking = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error generating AI reply", e)
                transientState.update {
                    it.copy(
                        isThinking = false,
                        streamingText = "",
                        errorMessage = e.localizedMessage ?: "Something went wrong. Please try again.",
                        lastFailedPrompt = text
                    )
                }
            }
        }
    }

    fun analyzePhotoWithPrompt(
        bitmap: Bitmap,
        prompt: String = "Describe what is in this photo clearly and helpfully."
    ) {
        if (transientState.value.isThinking) return
        ttsManager.stop()
        voiceInputManager.clearError()

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val sessionId = activeSessionIdFlow.value ?: chatRepository.ensureInitialSession().also {
                activeSessionIdFlow.value = it
            }
            val currentSettings = settingsFlow.value
            chatRepository.addUserMessage(sessionId, "[Photo] $prompt")
            transientState.update {
                it.copy(
                    isThinking = true,
                    streamingText = "",
                    actionStatusMessage = null,
                    errorMessage = null,
                    lastFailedPrompt = null,
                    orbFocusExpanded = false
                )
            }
            try {
                var rawResponse = ""
                aiService.streamImageReply(
                    bitmap = bitmap,
                    prompt = prompt,
                    preferredLanguage = currentSettings.language,
                    ownerName = currentSettings.ownerName
                ).collect { partial ->
                    rawResponse = partial
                    transientState.update {
                        it.copy(isThinking = true, streamingText = stripPartialDirectives(partial))
                    }
                }
                val clean = processDirectivesAndStrip(rawResponse)
                if (clean.isNotBlank()) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, clean)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            errorMessage = null,
                            lastFailedPrompt = null
                        )
                    }
                    if (currentSettings.autoSpeak) {
                        ttsManager.speak(
                            text = clean,
                            messageId = savedId,
                            preferredLanguage = currentSettings.language,
                            femalePreferred = currentSettings.femaleVoicePreferred,
                            speechRate = currentSettings.speechRate,
                            speechPitch = currentSettings.speechPitch,
                            humanAiVoice = currentSettings.humanAiVoiceEnabled,
                            voicePersona = currentSettings.voicePersona
                        )
                    }
                } else {
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            errorMessage = "RADHA could not inspect this photo right now."
                        )
                    }
                }
            } catch (e: CancellationException) {
                transientState.update { it.copy(isThinking = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo analysis failed", e)
                transientState.update {
                    it.copy(
                        isThinking = false,
                        streamingText = "",
                        errorMessage = e.localizedMessage ?: "Unable to analyze photo right now."
                    )
                }
            }
        }
    }

    fun retryLastFailedPrompt() {
        val prompt = transientState.value.lastFailedPrompt ?: return
        if (transientState.value.isThinking) return

        ttsManager.stop()
        voiceInputManager.clearError()

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val sessionId = activeSessionIdFlow.value ?: return@launch
            val historyWithoutLastUser = messagesFlow.value.dropLast(1)
            val currentSettings = settingsFlow.value
            val recentMemories = memoryRepository?.getRecentMemories(15).orEmpty()

            transientState.update {
                it.copy(
                    isThinking = true,
                    streamingText = "",
                    errorMessage = null,
                    lastFailedPrompt = null
                )
            }

            try {
                var rawResponse = ""
                aiService.streamJarvisReply(
                    history = historyWithoutLastUser,
                    userMessage = prompt,
                    preferredLanguage = currentSettings.language,
                    ownerName = currentSettings.ownerName,
                    memories = recentMemories,
                    liveContext = buildSituationalContext()
                ).collect { partial ->
                    rawResponse = partial
                    transientState.update {
                        it.copy(isThinking = true, streamingText = stripPartialDirectives(partial))
                    }
                }

                val cleanResponse = processDirectivesAndStrip(rawResponse)
                if (cleanResponse.isNotBlank()) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, cleanResponse)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            errorMessage = null,
                            lastFailedPrompt = null
                        )
                    }
                    if (currentSettings.autoSpeak) {
                        ttsManager.speak(
                            text = cleanResponse,
                            messageId = savedId,
                            preferredLanguage = currentSettings.language,
                            femalePreferred = currentSettings.femaleVoicePreferred,
                            speechRate = currentSettings.speechRate,
                            speechPitch = currentSettings.speechPitch,
                            humanAiVoice = currentSettings.humanAiVoiceEnabled,
                            voicePersona = currentSettings.voicePersona
                        )
                    }
                }
            } catch (e: CancellationException) {
                transientState.update { it.copy(isThinking = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Retry failed", e)
                transientState.update {
                    it.copy(
                        isThinking = false,
                        streamingText = "",
                        errorMessage = e.localizedMessage ?: "Retry failed. Please try again.",
                        lastFailedPrompt = prompt
                    )
                }
            }
        }
    }

    private fun buildSituationalContext(): String {
        val now = java.text.SimpleDateFormat(
            "EEEE, dd MMM yyyy, hh:mm a",
            java.util.Locale.ENGLISH
        ).format(java.util.Date())
        val weatherPart = when (val w = transientState.value.weatherState) {
            is WeatherUiState.Ready ->
                ", Weather in ${w.info.locationLabel}: ${w.info.temperatureCelsius.roundToInt()}°C ${w.info.conditionLabel}"
            else -> ""
        }
        return "Current time: $now$weatherPart"
    }

    private fun extractExplicitMemory(text: String): Pair<MemoryCategory, String>? {
        val enMatch = Regex("(?i)^\\s*(?:please\\s+)?remember\\s+(?:that\\s+)?(.+)").matchEntire(text)
        val hiMatch = Regex("^\\s*(?:कृपया\\s+)?याद\\s+रख(?:ो|ना|िए)\\s*(?:कि\\s+)?(.+)").matchEntire(text)
        val rawFact = enMatch?.groupValues?.getOrNull(1) ?: hiMatch?.groupValues?.getOrNull(1) ?: return null
        val fact = rawFact.trim()
        if (fact.length < 3) return null
        val category = when {
            fact.contains("like", true) || fact.contains("prefer", true) || fact.contains("पसंद") ->
                MemoryCategory.PREFERENCE
            fact.contains("phone", true) || fact.contains("number", true) || fact.contains("नंबर") ->
                MemoryCategory.CONTACT
            fact.contains("meeting", true) || fact.contains("todo", true) || fact.contains("remind", true) ->
                MemoryCategory.TASK
            else -> MemoryCategory.PERSONAL
        }
        return category to fact
    }

    private fun stripPartialDirectives(raw: String): String {
        return raw
            .replace(SAVE_MEMORY_REGEX, "")
            .replace(SAVE_REMINDER_REGEX, "")
            .replace(APP_ACTION_REGEX, "")
            .replace(PARTIAL_DIRECTIVE_REGEX, "")
            .trimEnd()
    }

    private suspend fun processDirectivesAndStrip(
        raw: String,
        skipReminderSave: Boolean = false
    ): String {
        var result = raw
        var statusNote: String? = null

        SAVE_REMINDER_REGEX.findAll(raw).forEach { match ->
            val timeSpec = match.groupValues[1].trim()
            val reminderText = match.groupValues[2].trim()
            if (!skipReminderSave && reminderText.isNotBlank()) {
                val triggerAt = ReminderTimeParser.parseDirectiveTime(timeSpec)
                val savedId = memoryRepository?.addMemory(
                    content = reminderText,
                    category = MemoryCategory.TASK,
                    remindAtMillis = triggerAt
                )
                if (savedId != null && triggerAt != null) {
                    reminderScheduler?.scheduleReminder(savedId, reminderText, triggerAt)
                    statusNote = "Reminder set (${ReminderScheduler.formatScheduleTime(triggerAt)}): $reminderText"
                } else if (savedId != null) {
                    statusNote = "Memory saved: $reminderText"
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
                memoryRepository?.addMemory(fact, category)
                if (statusNote == null) {
                    statusNote = "Memory saved: $fact"
                }
            }
        }
        result = result.replace(SAVE_MEMORY_REGEX, "")

        APP_ACTION_REGEX.findAll(raw).forEach { match ->
            val actionType = match.groupValues[1].trim()
            val target = match.groupValues[2].trim()
            val appResult = appController?.executeActionTag(actionType, target)
            if (appResult != null) {
                statusNote = appResult.feedbackMessage
            }
        }
        result = result.replace(APP_ACTION_REGEX, "").trim()

        if (statusNote != null) {
            transientState.update { it.copy(actionStatusMessage = statusNote) }
        }
        return result
    }

    fun startListening() {
        startListeningJob?.cancel()
        val wakeState = wakeWordManager?.state?.value
        val needMicHandoff = wakeState != null &&
            (wakeState.isListeningForWakeWord || (settingsFlow.value.wakeWordEnabled && !wakeState.isPaused))
        wakeWordManager?.pauseTemporarily()
        ttsManager.stop()
        transientState.update { it.copy(errorMessage = null, orbFocusExpanded = true) }
        if (needMicHandoff) {
            startListeningJob = viewModelScope.launch {
                delay(220L)
                voiceInputManager.startListening(settingsFlow.value.language)
            }
        } else {
            voiceInputManager.startListening(settingsFlow.value.language)
        }
    }

    fun stopListening() {
        startListeningJob?.cancel()
        voiceInputManager.stopListening()
    }

    fun reportError(message: String) {
        transientState.update { it.copy(errorMessage = message) }
    }

    fun dismissError() {
        voiceInputManager.clearError()
        transientState.update { it.copy(errorMessage = null) }
    }

    fun toggleSpeakMessage(message: ChatMessage) {
        val currentTts = ttsManager.state.value
        if (currentTts.isSpeaking && currentTts.speakingMessageId == message.id) {
            ttsManager.stop()
        } else {
            val s = settingsFlow.value
            ttsManager.speak(
                text = message.text,
                messageId = message.id,
                preferredLanguage = s.language,
                femalePreferred = s.femaleVoicePreferred,
                speechRate = s.speechRate,
                speechPitch = s.speechPitch,
                humanAiVoice = s.humanAiVoiceEnabled,
                voicePersona = s.voicePersona
            )
        }
    }

    fun stopSpeaking() {
        ttsManager.stop()
    }

    fun clearCurrentChat() {
        generationJob?.cancel()
        ttsManager.stop()
        voiceInputManager.stopListening()
        viewModelScope.launch {
            val sessionId = activeSessionIdFlow.value ?: return@launch
            chatRepository.clearSession(sessionId)
            transientState.update {
                InternalTransientState(orbFocusExpanded = true)
            }
        }
    }

    fun startNewChat() {
        generationJob?.cancel()
        ttsManager.stop()
        voiceInputManager.stopListening()
        viewModelScope.launch {
            val newId = chatRepository.createNewSession()
            activeSessionIdFlow.value = newId
            transientState.update {
                InternalTransientState(orbFocusExpanded = true)
            }
        }
    }

    fun selectSession(sessionId: Long) {
        generationJob?.cancel()
        ttsManager.stop()
        voiceInputManager.stopListening()
        activeSessionIdFlow.value = sessionId
        transientState.update {
            InternalTransientState(orbFocusExpanded = false)
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            val currentId = activeSessionIdFlow.value ?: return@launch
            val nextId = chatRepository.deleteSession(sessionId, currentId)
            activeSessionIdFlow.value = nextId
        }
    }

    fun deleteAllHistory() {
        generationJob?.cancel()
        ttsManager.stop()
        voiceInputManager.stopListening()
        viewModelScope.launch {
            val newId = chatRepository.deleteAllHistory()
            activeSessionIdFlow.value = newId
            transientState.update { InternalTransientState(orbFocusExpanded = true) }
        }
    }

    fun setOwnerName(name: String) {
        viewModelScope.launch {
            settingsRepository.setOwnerName(name)
        }
    }

    fun setLanguage(language: AssistantLanguage) {
        wakeWordManager?.updateLanguage(language)
        viewModelScope.launch {
            settingsRepository.setLanguage(language)
        }
    }

    fun setAutoSpeak(enabled: Boolean) {
        if (!enabled) {
            ttsManager.stop()
        }
        viewModelScope.launch {
            settingsRepository.setAutoSpeak(enabled)
        }
    }

    fun setFemaleVoicePreferred(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setFemaleVoicePreferred(enabled)
        }
    }

    fun setHumanAiVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHumanAiVoiceEnabled(enabled)
        }
    }

    fun setVoicePersona(persona: VoicePersona) {
        viewModelScope.launch {
            settingsRepository.setVoicePersona(persona)
        }
    }

    fun setUserMood(mood: UserMood) {
        viewModelScope.launch {
            settingsRepository.setUserMood(mood)
        }
    }

    fun cycleUserMood() {
        val current = settingsFlow.value.userMood
        val all = UserMood.entries
        val next = all[(all.indexOf(current) + 1) % all.size]
        setUserMood(next)
    }

    fun refreshWeather(speakSummary: Boolean = false) {
        viewModelScope.launch {
            if (transientState.value.weatherState !is WeatherUiState.Ready) {
                transientState.update { it.copy(weatherState = WeatherUiState.Loading) }
            }
            val result = weatherService.fetchCurrentWeather()
            result.onSuccess { info ->
                transientState.update { it.copy(weatherState = WeatherUiState.Ready(info)) }
                if (speakSummary) {
                    val tempRounded = info.temperatureCelsius.roundToInt()
                    val currentSettings = settingsFlow.value
                    val spokenText = if (currentSettings.language == AssistantLanguage.ENGLISH) {
                        "Right now in ${info.locationLabel}, it is ${tempRounded}°C and ${info.conditionLabel}."
                    } else {
                        "${info.locationLabel} में अभी मौसम ${info.conditionLabel} है और तापमान ${tempRounded}°C है।"
                    }
                    val sessionId = activeSessionIdFlow.value ?: chatRepository.ensureInitialSession().also {
                        activeSessionIdFlow.value = it
                    }
                    val msgId = chatRepository.addAssistantMessage(sessionId, spokenText)
                    if (currentSettings.autoSpeak) {
                        ttsManager.speak(
                            text = spokenText,
                            messageId = msgId,
                            preferredLanguage = currentSettings.language,
                            femalePreferred = currentSettings.femaleVoicePreferred,
                            speechRate = currentSettings.speechRate,
                            speechPitch = currentSettings.speechPitch,
                            humanAiVoice = currentSettings.humanAiVoiceEnabled,
                            voicePersona = currentSettings.voicePersona
                        )
                    }
                }
            }.onFailure { err ->
                if (transientState.value.weatherState !is WeatherUiState.Ready) {
                    transientState.update {
                        it.copy(
                            weatherState = WeatherUiState.Error(
                                err.localizedMessage ?: "Weather unavailable"
                            )
                        )
                    }
                } else if (speakSummary) {
                    transientState.update {
                        it.copy(actionStatusMessage = "Unable to refresh weather right now.")
                    }
                }
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch {
            settingsRepository.setSpeechRate(rate)
        }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch {
            settingsRepository.setSpeechPitch(pitch)
        }
    }

    fun setWakeWordEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setWakeWordEnabled(enabled)
            if (enabled) {
                wakeWordManager?.start(settingsFlow.value.language)
                try {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, WakeWordService::class.java)
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to start WakeWordService", e)
                }
            } else {
                wakeWordManager?.stop()
                try {
                    context.stopService(Intent(context, WakeWordService::class.java))
                } catch (_: Exception) {
                }
            }
        }
    }

    fun syncWakeWordServiceIfNeeded(context: Context) {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) return

        viewModelScope.launch {
            val explicitlyChosen = settingsRepository.hasExplicitWakeWordChoice.first()
            if (!explicitlyChosen) {
                setWakeWordEnabled(context, true)
                return@launch
            }
            if (settingsFlow.value.wakeWordEnabled) {
                val wakeState = wakeWordManager?.state?.value
                if (wakeState != null && !wakeState.isListeningForWakeWord && !wakeState.isPaused) {
                    wakeWordManager.start(settingsFlow.value.language)
                }
                try {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, WakeWordService::class.java)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    fun refreshOverlayAndBatteryStatus(context: Context) {
        val canDraw = Settings.canDrawOverlays(context)
        val powerManager = context.getSystemService(PowerManager::class.java)
        val ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        val appsStatus = appController?.getConnectedAppStatuses().orEmpty()
        val accessibilityActive = screenAutomationCoordinator?.isAccessibilityEnabled()
            ?: RadhaAccessibilityService.isServiceEnabled(context)
        transientState.update {
            it.copy(
                hasOverlayPermission = canDraw,
                isIgnoringBatteryOptimizations = ignoringBattery,
                isAccessibilityEnabled = accessibilityActive,
                connectedAppStatuses = appsStatus
            )
        }
    }

    fun confirmPendingSecurityAction() {
        val pending = transientState.value.pendingSecurityConfirmation ?: return
        transientState.update { it.copy(pendingSecurityConfirmation = null) }
        sendMessage(pending.originalPrompt, skipSecurityCheck = true)
    }

    fun cancelPendingSecurityAction() {
        transientState.update {
            it.copy(
                pendingSecurityConfirmation = null,
                actionStatusMessage = "सुरक्षा के लिए यह कार्य रद्द कर दिया गया है।"
            )
        }
    }

    // --- Call Assistant Controls ---

    fun refreshCallPermissions(context: Context) {
        refreshOverlayAndBatteryStatus(context)
        val status = callAssistantCoordinator?.checkPermissions(context) ?: return
        permissionStatusFlow.value = status
        if (!status.allCoreGranted && settingsFlow.value.callAssistantEnabled) {
            viewModelScope.launch {
                settingsRepository.setCallAssistantEnabled(false)
            }
        }
    }

    fun setCallAssistantEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCallAssistantEnabled(enabled)
        }
    }

    fun setCallApprovalMode(mode: CallApprovalMode) {
        viewModelScope.launch {
            settingsRepository.setCallApprovalMode(mode)
        }
    }

    fun setCallAutoAnswerDelaySec(seconds: Int) {
        viewModelScope.launch {
            settingsRepository.setCallAutoAnswerDelaySec(seconds)
        }
    }

    fun setCallUseSpeakerphone(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCallUseSpeakerphone(enabled)
        }
    }

    fun setCallGreeting(greeting: String) {
        viewModelScope.launch {
            settingsRepository.setCallGreeting(greeting)
        }
    }

    fun approveIncomingCallWithRadha() {
        callAssistantCoordinator?.approveAndStartCallAssistant()
    }

    fun dismissIncomingCallPrompt() {
        callAssistantCoordinator?.dismissIncomingPrompt()
    }

    fun takeOverCallManually() {
        callAssistantCoordinator?.takeOverCallManually()
    }

    fun resumeCallAssistant() {
        callAssistantCoordinator?.resumeCallAssistantOnActiveCall()
    }

    fun endCallAndStopAssistant() {
        callAssistantCoordinator?.endCallAndStopAssistant()
    }

    fun stopActiveCallAssistant() {
        callAssistantCoordinator?.takeOverCallManually()
    }

    fun dismissCallSummary() {
        callAssistantCoordinator?.dismissCallSummary()
    }

    fun deleteCallSummary(summaryId: Long) {
        viewModelScope.launch {
            callSummaryRepository?.deleteSummary(summaryId)
        }
    }

    fun openCallTranscript(sessionId: Long) {
        dismissCallSummary()
        selectSession(sessionId)
    }

    // --- Personal Memory Controls ---

    fun addMemory(content: String, category: MemoryCategory = MemoryCategory.PERSONAL) {
        viewModelScope.launch {
            val extracted = ReminderTimeParser.extractReminderFromNaturalText(content)
            if (extracted != null) {
                val (dueAt, label) = extracted
                val savedId = memoryRepository?.addMemory(label, MemoryCategory.TASK, dueAt)
                if (savedId != null) {
                    reminderScheduler?.scheduleReminder(savedId, label, dueAt)
                    transientState.update {
                        it.copy(
                            actionStatusMessage = "Reminder set (${ReminderScheduler.formatScheduleTime(dueAt)}): $label"
                        )
                    }
                }
            } else {
                memoryRepository?.addMemory(content, category)
                transientState.update { it.copy(actionStatusMessage = "Saved to RADHA Memory") }
            }
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            reminderScheduler?.cancelReminder(id)
            memoryRepository?.deleteMemory(id)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            memoryRepository?.getScheduledReminders().orEmpty().forEach {
                reminderScheduler?.cancelReminder(it.id)
            }
            memoryRepository?.clearAllMemories()
        }
    }

    // --- Android App Control ---

    fun executeAppCommand(command: AppControlCommand) {
        val result = appController?.executeCommand(command) ?: return
        transientState.update {
            it.copy(
                actionStatusMessage = result.feedbackMessage,
                errorMessage = if (result.success) null else result.feedbackMessage
            )
        }
    }

    fun dismissActionBanner() {
        transientState.update { it.copy(actionStatusMessage = null) }
    }

    override fun onCleared() {
        generationJob?.cancel()
        if (releaseAudioManagersOnClear) {
            voiceInputManager.release()
            ttsManager.release()
            wakeWordManager?.stop()
        }
        super.onCleared()
    }
}

class RadhaViewModelFactory(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val aiService: RadhaAiService,
    private val voiceInputManager: VoiceInputManager,
    private val ttsManager: TextToSpeechManager,
    private val callAssistantCoordinator: CallAssistantCoordinator? = null,
    private val wakeWordManager: WakeWordManager? = null,
    private val memoryRepository: MemoryRepository? = null,
    private val callSummaryRepository: CallSummaryRepository? = null,
    private val appController: AndroidAppController? = null,
    private val releaseAudioManagersOnClear: Boolean = true,
    private val isAppForegroundFlow: StateFlow<Boolean>? = null,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null,
    private val weatherService: LiveWeatherService = OpenMeteoWeatherService(),
    private val reminderScheduler: ReminderScheduler? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(RadhaViewModel::class.java)) {
            return RadhaViewModel(
                chatRepository = chatRepository,
                settingsRepository = settingsRepository,
                aiService = aiService,
                voiceInputManager = voiceInputManager,
                ttsManager = ttsManager,
                callAssistantCoordinator = callAssistantCoordinator,
                wakeWordManager = wakeWordManager,
                memoryRepository = memoryRepository,
                callSummaryRepository = callSummaryRepository,
                appController = appController,
                releaseAudioManagersOnClear = releaseAudioManagersOnClear,
                isAppForegroundFlow = isAppForegroundFlow,
                screenAutomationCoordinator = screenAutomationCoordinator,
                weatherService = weatherService,
                reminderScheduler = reminderScheduler
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
