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
import com.example.ai.brain.BrainOutputEvent
import com.example.ai.brain.ContextManager
import com.example.ai.brain.MemoryEngine
import com.example.ai.brain.RadhaBrain
import com.example.ai.providers.GeminiProvider
import com.example.ai.providers.ProviderManager
import com.example.call.WakeWordService
import com.example.commands.CommandRouter
import com.example.control.AndroidAppController
import com.example.control.AppControlCommand
import com.example.control.ConnectedAppStatus
import com.example.control.InstalledAppInfo
import com.example.control.InstalledAppsRepository
import com.example.control.QuickAppAction
import com.example.control.RadhaAccessibilityService
import com.example.control.ReminderScheduler
import com.example.control.ReminderTimeParser
import com.example.control.ScreenAutomationCoordinator
import com.example.data.AssistantLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRepository
import com.example.data.ChatSessionSummary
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
import com.example.voice.TextToSpeechManager
import com.example.voice.VoiceInputManager
import com.example.voice.VoiceSessionManager
import com.example.voice.WakeWordManager
import com.example.voice.WakeWordState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isDefaultLauncher: Boolean = false,
    val pendingSecurityConfirmation: PendingSecurityConfirmation? = null,
    val weatherState: WeatherUiState = WeatherUiState.Loading
) {
    val orbState: OrbState
        get() = when {
            isListening -> OrbState.LISTENING
            isThinking -> OrbState.THINKING
            isSpeaking -> OrbState.SPEAKING
            errorMessage != null -> OrbState.ERROR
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
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isDefaultLauncher: Boolean = false,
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
    private val wakeWordManager: WakeWordManager? = null,
    private val memoryRepository: MemoryRepository? = null,
    private val appController: AndroidAppController? = null,
    private val releaseAudioManagersOnClear: Boolean = true,
    private val isAppForegroundFlow: StateFlow<Boolean>? = null,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null,
    private val weatherService: LiveWeatherService = OpenMeteoWeatherService(),
    private val reminderScheduler: ReminderScheduler? = null,
    private val radhaBrain: RadhaBrain? = null,
    private val voiceSessionManager: VoiceSessionManager? = null,
    private val installedAppsRepository: InstalledAppsRepository? = null
) : ViewModel() {

    companion object {
        private const val TAG = "RadhaViewModel"
    }

    private val effectiveBrain: RadhaBrain by lazy {
        radhaBrain ?: RadhaBrain(
            contextManager = ContextManager(),
            memoryEngine = MemoryEngine(memoryRepository, reminderScheduler),
            commandRouter = CommandRouter(null, appController, screenAutomationCoordinator),
            providerManager = ProviderManager(
                context = null,
                primaryProvider = GeminiProvider(aiService)
            )
        )
    }

    private val activeSessionIdFlow = MutableStateFlow<Long?>(null)
    private val transientState = MutableStateFlow(
        InternalTransientState(
            connectedAppStatuses = appController?.getConnectedAppStatuses().orEmpty()
        )
    )
    private var generationJob: Job? = null
    private var startListeningJob: Job? = null
    @Volatile
    private var handlingWakePrompt = false
    @Volatile
    private var voiceTurnInitiatedSession = false
    @Volatile
    private var pendingSecurityFromVoice = false

    private val messagesFlow = activeSessionIdFlow
        .filterNotNull()
        .flatMapLatest { sessionId -> chatRepository.observeMessages(sessionId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val sessionsFlow = chatRepository.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val settingsFlow = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val wakeStateFlow = wakeWordManager?.state
        ?: MutableStateFlow(WakeWordState())

    private val memoriesFlow = memoryRepository?.observeMemories()
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
        ?: MutableStateFlow(emptyList())

    val installedApps: StateFlow<List<InstalledAppInfo>> =
        installedAppsRepository?.apps ?: MutableStateFlow(emptyList())

    val isLoadingInstalledApps: StateFlow<Boolean> =
        installedAppsRepository?.isLoading ?: MutableStateFlow(false)

    val openAllAppsDrawerEvents: SharedFlow<Unit> =
        installedAppsRepository?.openDrawerEvents ?: MutableSharedFlow<Unit>().asSharedFlow()

    val uiState: StateFlow<RadhaUiState> = combine(
        activeSessionIdFlow,
        messagesFlow,
        sessionsFlow,
        settingsFlow,
        voiceInputManager.state,
        ttsManager.state,
        transientState,
        wakeStateFlow,
        memoriesFlow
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
        val wakeState = values[7] as WakeWordState
        @Suppress("UNCHECKED_CAST")
        val memories = values[8] as List<PersonalMemory>

        val combinedError = transient.errorMessage ?: voice.errorMessage ?: wakeState.errorMessage

        RadhaUiState(
            activeSessionId = sessionId,
            messages = messages,
            sessions = sessions,
            memories = memories,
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
            isIgnoringBatteryOptimizations = transient.isIgnoringBatteryOptimizations,
            isAccessibilityEnabled = transient.isAccessibilityEnabled,
            isDefaultLauncher = transient.isDefaultLauncher,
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
            effectiveBrain.memoryEngine.rescheduleAllPending()
        }

        refreshWeather(speakSummary = false)

        viewModelScope.launch {
            voiceInputManager.finalTranscripts.collect { spokenText ->
                if (com.example.ai.brain.UnderstandingEngine.isStopVoicePhrase(spokenText)) {
                    handleStopVoiceCommand(spokenText)
                } else {
                    sendMessageInternal(spokenText, skipSecurityCheck = false, fromVoice = true)
                }
            }
        }

        if (wakeWordManager != null) {
            viewModelScope.launch {
                wakeWordManager.wakeEvents.collect { event ->
                    // When MainActivity is in background, BackgroundVoiceCoordinator handles
                    // voice commands silently via notification without launching a popup overlay.
                    if (isAppForegroundFlow != null && !isAppForegroundFlow.value) {
                        return@collect
                    }
                    handlingWakePrompt = true
                    try {
                        ttsManager.stop()
                        voiceInputManager.stopListening()
                        wakeWordManager.pauseTemporarily()

                        val cmd = event.commandText?.trim()
                        if (!cmd.isNullOrBlank() &&
                            com.example.ai.brain.UnderstandingEngine.isStopVoicePhrase(cmd)
                        ) {
                            handleStopVoiceCommand(cmd)
                        } else if (!cmd.isNullOrBlank()) {
                            sendMessageInternal(cmd, skipSecurityCheck = false, fromVoice = true)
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
                            delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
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
                    settingsFlow
                ) { voice, tts, transient, settings ->
                    val busy = voice.isListening ||
                        tts.isSpeaking ||
                        transient.isThinking
                    Triple(settings.wakeWordEnabled, settings.language, busy)
                }
                    .distinctUntilChanged()
                    .collect { (wakeEnabled, lang, busy) ->
                        if (!wakeEnabled) return@collect
                        if (isAppForegroundFlow != null && !isAppForegroundFlow.value) return@collect
                        if (busy) {
                            wakeWordManager.pauseTemporarily()
                        } else if (!handlingWakePrompt) {
                            delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
                            val stillIdle = !voiceInputManager.state.value.isListening &&
                                !ttsManager.state.value.isSpeaking &&
                                !transientState.value.isThinking &&
                                !handlingWakePrompt &&
                                settingsFlow.value.wakeWordEnabled &&
                                (isAppForegroundFlow == null || isAppForegroundFlow.value)
                            if (stillIdle) {
                                wakeWordManager.resumeIfArmed(lang)
                            }
                        }
                    }
            }
        }
    }

    fun sendMessage(rawText: String, skipSecurityCheck: Boolean = false) {
        sendMessageInternal(rawText = rawText, skipSecurityCheck = skipSecurityCheck, fromVoice = false)
    }

    private fun sendMessageInternal(
        rawText: String,
        skipSecurityCheck: Boolean,
        fromVoice: Boolean
    ) {
        val text = rawText.trim()
        if (text.isEmpty() || transientState.value.isThinking) return

        voiceTurnInitiatedSession = fromVoice
        ttsManager.stop()
        voiceInputManager.clearError()

        if (!skipSecurityCheck) {
            val securityCheck = effectiveBrain.inspectSafety(text)
            if (securityCheck != null) {
                pendingSecurityFromVoice = fromVoice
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
            voiceSessionManager?.enterProcessing()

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
                var actionEvent: BrainOutputEvent.ActionCompleted? = null
                var replyEvent: BrainOutputEvent.CompletedReply? = null

                effectiveBrain.processTurn(
                    rawInput = text,
                    history = historySnapshot,
                    preferredLanguage = currentSettings.language,
                    ownerName = currentSettings.ownerName,
                    weatherState = transientState.value.weatherState,
                    skipSecurityCheck = skipSecurityCheck
                ).collect { event ->
                    when (event) {
                        is BrainOutputEvent.RequireSecurityConfirmation -> {
                            pendingSecurityFromVoice = fromVoice
                            transientState.update {
                                it.copy(
                                    isThinking = false,
                                    streamingText = "",
                                    pendingSecurityConfirmation = event.confirmation
                                )
                            }
                        }
                        is BrainOutputEvent.ActionCompleted -> {
                            actionEvent = event
                        }
                        is BrainOutputEvent.StreamingPartial -> {
                            transientState.update {
                                it.copy(
                                    isThinking = true,
                                    streamingText = event.partialText,
                                    orbFocusExpanded = false
                                )
                            }
                        }
                        is BrainOutputEvent.CompletedReply -> {
                            replyEvent = event
                        }
                    }
                }

                val completedAction = actionEvent
                if (completedAction != null) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, completedAction.result.feedbackMessage)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            actionStatusMessage = completedAction.result.feedbackMessage,
                            errorMessage = if (completedAction.result.success) null else completedAction.result.feedbackMessage,
                            lastFailedPrompt = null,
                            orbFocusExpanded = false
                        )
                    }
                    speakAndMaybeContinueVoice(
                        text = completedAction.result.feedbackMessage,
                        messageId = savedId,
                        settings = currentSettings,
                        fromVoice = fromVoice,
                        shouldContinueListening = completedAction.shouldContinueListening
                    )
                    return@launch
                }

                val completedReply = replyEvent
                if (completedReply != null && completedReply.text.isNotBlank()) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, completedReply.text)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            actionStatusMessage = completedReply.statusMessage ?: it.actionStatusMessage,
                            errorMessage = null,
                            lastFailedPrompt = null
                        )
                    }
                    speakAndMaybeContinueVoice(
                        text = completedReply.text,
                        messageId = savedId,
                        settings = currentSettings,
                        fromVoice = fromVoice,
                        shouldContinueListening = completedReply.shouldContinueListening
                    )
                } else {
                    voiceSessionManager?.endConversationSession(keepWakeArmed = false)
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
                voiceSessionManager?.endConversationSession(keepWakeArmed = false)
                transientState.update { it.copy(isThinking = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error generating AI reply", e)
                voiceSessionManager?.endConversationSession(keepWakeArmed = false)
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

    private suspend fun speakAndMaybeContinueVoice(
        text: String,
        messageId: Long,
        settings: UserSettings,
        fromVoice: Boolean,
        shouldContinueListening: Boolean
    ) {
        if (!settings.autoSpeak) {
            voiceSessionManager?.endConversationSession(keepWakeArmed = false)
            return
        }
        if (!fromVoice) {
            ttsManager.speak(
                text = text,
                messageId = messageId,
                preferredLanguage = settings.language,
                femalePreferred = settings.femaleVoicePreferred,
                speechRate = settings.speechRate,
                speechPitch = settings.speechPitch,
                humanAiVoice = settings.humanAiVoiceEnabled,
                voicePersona = settings.voicePersona
            )
            return
        }

        ttsManager.speakAndAwait(
            text = text,
            messageId = messageId,
            preferredLanguage = settings.language,
            femalePreferred = settings.femaleVoicePreferred,
            speechRate = settings.speechRate,
            speechPitch = settings.speechPitch,
            humanAiVoice = settings.humanAiVoiceEnabled,
            voicePersona = settings.voicePersona
        )

        val foregroundActive = isAppForegroundFlow?.value != false
        if (shouldContinueListening && voiceTurnInitiatedSession && foregroundActive) {
            delay(VoiceSessionManager.DEFAULT_TTS_ECHO_COOLDOWN_MS)
            if (voiceTurnInitiatedSession &&
                !transientState.value.isThinking &&
                !ttsManager.state.value.isSpeaking &&
                (isAppForegroundFlow?.value != false)
            ) {
                voiceSessionManager?.enterRecording(
                    owner = "FOREGROUND_VOICE",
                    armContinuousFollowUp = true,
                    isFollowUpTurn = true
                )
                voiceInputManager.startListening(settings.language)
                return
            }
        }
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
    }

    fun analyzePhotoWithPrompt(
        bitmap: Bitmap,
        prompt: String = "Describe what is in this photo clearly and helpfully."
    ) {
        if (transientState.value.isThinking) return
        voiceTurnInitiatedSession = false
        ttsManager.stop()
        voiceInputManager.clearError()

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val sessionId = activeSessionIdFlow.value ?: chatRepository.ensureInitialSession().also {
                activeSessionIdFlow.value = it
            }
            val currentSettings = settingsFlow.value
            chatRepository.addUserMessage(sessionId, "[Photo] $prompt")
            voiceSessionManager?.enterProcessing()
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
                        it.copy(
                            isThinking = true,
                            streamingText = effectiveBrain.stripStreamingDirectives(partial)
                        )
                    }
                }
                val toolSummary = effectiveBrain.executeToolDirectives(rawResponse)
                val clean = toolSummary.cleanedResponse
                if (clean.isNotBlank()) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, clean)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            actionStatusMessage = toolSummary.statusMessage ?: it.actionStatusMessage,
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
                    voiceSessionManager?.endConversationSession(keepWakeArmed = false)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            errorMessage = "RADHA could not inspect this photo right now."
                        )
                    }
                }
            } catch (e: CancellationException) {
                voiceSessionManager?.endConversationSession(keepWakeArmed = false)
                transientState.update { it.copy(isThinking = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo analysis failed", e)
                voiceSessionManager?.endConversationSession(keepWakeArmed = false)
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
            voiceSessionManager?.enterProcessing()

            transientState.update {
                it.copy(
                    isThinking = true,
                    streamingText = "",
                    errorMessage = null,
                    lastFailedPrompt = null
                )
            }

            try {
                var actionEvent: BrainOutputEvent.ActionCompleted? = null
                var replyEvent: BrainOutputEvent.CompletedReply? = null

                effectiveBrain.processTurn(
                    rawInput = prompt,
                    history = historyWithoutLastUser,
                    preferredLanguage = currentSettings.language,
                    ownerName = currentSettings.ownerName,
                    weatherState = transientState.value.weatherState,
                    skipSecurityCheck = true
                ).collect { event ->
                    when (event) {
                        is BrainOutputEvent.RequireSecurityConfirmation -> Unit
                        is BrainOutputEvent.ActionCompleted -> {
                            actionEvent = event
                        }
                        is BrainOutputEvent.StreamingPartial -> {
                            transientState.update {
                                it.copy(isThinking = true, streamingText = event.partialText)
                            }
                        }
                        is BrainOutputEvent.CompletedReply -> {
                            replyEvent = event
                        }
                    }
                }

                val completedAction = actionEvent
                if (completedAction != null) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, completedAction.result.feedbackMessage)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            actionStatusMessage = completedAction.result.feedbackMessage,
                            errorMessage = if (completedAction.result.success) null else completedAction.result.feedbackMessage,
                            lastFailedPrompt = null
                        )
                    }
                    if (currentSettings.autoSpeak) {
                        ttsManager.speak(
                            text = completedAction.result.feedbackMessage,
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

                val completedReply = replyEvent
                if (completedReply != null && completedReply.text.isNotBlank()) {
                    val savedId = chatRepository.addAssistantMessage(sessionId, completedReply.text)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            actionStatusMessage = completedReply.statusMessage ?: it.actionStatusMessage,
                            errorMessage = null,
                            lastFailedPrompt = null
                        )
                    }
                    if (currentSettings.autoSpeak) {
                        ttsManager.speak(
                            text = completedReply.text,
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
                    voiceSessionManager?.endConversationSession(keepWakeArmed = false)
                    transientState.update {
                        it.copy(
                            isThinking = false,
                            streamingText = "",
                            errorMessage = "RADHA returned an empty response. Please try again.",
                            lastFailedPrompt = prompt
                        )
                    }
                }
            } catch (e: CancellationException) {
                voiceSessionManager?.endConversationSession(keepWakeArmed = false)
                transientState.update { it.copy(isThinking = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Retry failed", e)
                voiceSessionManager?.endConversationSession(keepWakeArmed = false)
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

    fun startListening() {
        startListeningJob?.cancel()
        voiceTurnInitiatedSession = true
        val manager = wakeWordManager
        val wakeState = manager?.state?.value
        val needMicHandoff = manager != null && wakeState != null &&
            (wakeState.isListeningForWakeWord || (settingsFlow.value.wakeWordEnabled && !wakeState.isPaused))
        ttsManager.stop()
        transientState.update { it.copy(errorMessage = null, orbFocusExpanded = true) }
        if (needMicHandoff) {
            startListeningJob = viewModelScope.launch {
                manager.pauseAndAwaitRelease()
                voiceSessionManager?.enterRecording(owner = "FOREGROUND_VOICE", armContinuousFollowUp = true)
                voiceInputManager.startListening(settingsFlow.value.language)
            }
        } else {
            manager?.pauseTemporarily()
            voiceSessionManager?.enterRecording(owner = "FOREGROUND_VOICE", armContinuousFollowUp = true)
            voiceInputManager.startListening(settingsFlow.value.language)
        }
    }

    fun stopListening() {
        startListeningJob?.cancel()
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = settingsFlow.value.wakeWordEnabled)
        voiceInputManager.stopListening()
    }

    private fun handleStopVoiceCommand(rawText: String) {
        startListeningJob?.cancel()
        generationJob?.cancel()
        voiceTurnInitiatedSession = false
        voiceInputManager.stopListening()
        voiceInputManager.clearError()
        ttsManager.stop()

        val s = settingsFlow.value
        val owner = s.ownerName.ifBlank { "Ashish" }
        val isEnglish = s.language == AssistantLanguage.ENGLISH ||
            (s.language == AssistantLanguage.AUTO &&
                !rawText.contains(Regex("[\\u0900-\\u097F]")) &&
                rawText.lowercase().matches(Regex(".*\\b(stop|off|sleep|bye|goodbye|thanks|thank you)\\b.*")) &&
                !rawText.lowercase().contains("radha") &&
                !rawText.lowercase().contains("band") &&
                !rawText.lowercase().contains("ruko") &&
                !rawText.lowercase().contains("chup") &&
                !rawText.lowercase().contains("bas"))

        val stopReply = if (isEnglish) {
            "Okay $owner, I'm off. Say 'Hey RADHA' or 'Hey AI' anytime to wake me up."
        } else {
            "ठीक है $owner, मैं बंद हो गई। ज़रूरत हो तो 'Hey RADHA' या 'Hey AI' बोलें।"
        }

        val statusLabel = if (s.wakeWordEnabled) {
            "Voice off • Say \"Hey RADHA\" or \"Hey AI\""
        } else {
            "Voice off"
        }

        transientState.update {
            it.copy(
                isThinking = false,
                streamingText = "",
                orbFocusExpanded = false,
                actionStatusMessage = statusLabel,
                errorMessage = null
            )
        }
        voiceSessionManager?.endConversationSession(keepWakeArmed = s.wakeWordEnabled)

        if (s.autoSpeak) {
            ttsManager.speak(
                text = stopReply,
                preferredLanguage = if (isEnglish) AssistantLanguage.ENGLISH else AssistantLanguage.HINDI,
                femalePreferred = s.femaleVoicePreferred,
                speechRate = s.speechRate,
                speechPitch = s.speechPitch,
                humanAiVoice = s.humanAiVoiceEnabled,
                voicePersona = s.voicePersona
            )
        }
    }

    fun reportError(message: String) {
        transientState.update { it.copy(errorMessage = message) }
    }

    fun dismissError() {
        voiceInputManager.clearError()
        wakeWordManager?.clearError()
        transientState.update { it.copy(errorMessage = null) }
    }

    fun clearMicPermissionError(micErrorText: String) {
        val currentTransient = transientState.value.errorMessage
        if (currentTransient == micErrorText ||
            currentTransient?.contains("microphone", ignoreCase = true) == true
        ) {
            transientState.update { it.copy(errorMessage = null) }
        }
        val currentWake = wakeWordManager?.state?.value?.errorMessage
        if (currentWake?.contains("microphone", ignoreCase = true) == true) {
            wakeWordManager.clearError()
        }
        val currentVoice = voiceInputManager.state.value.errorMessage
        if (currentVoice?.contains("microphone", ignoreCase = true) == true ||
            currentVoice?.contains("permission", ignoreCase = true) == true
        ) {
            voiceInputManager.clearError()
        }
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
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
        ttsManager.stop()
    }

    fun clearCurrentChat() {
        generationJob?.cancel()
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
        effectiveBrain.contextManager.clearShortTermState()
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
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
        effectiveBrain.contextManager.clearShortTermState()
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
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
        effectiveBrain.contextManager.clearShortTermState()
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
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
        effectiveBrain.contextManager.clearShortTermState()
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

    suspend fun shouldPromptLocationOnStartup(context: Context): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return false
        return !settingsRepository.hasPromptedLocationPermission.first()
    }

    fun markLocationPermissionPrompted() {
        viewModelScope.launch {
            settingsRepository.markLocationPermissionPrompted()
        }
    }

    fun refreshWeatherIfLocationGranted(context: Context) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val current = transientState.value.weatherState
        val isFreshDeviceWeather = current is WeatherUiState.Ready &&
            current.info.isFromDeviceLocation &&
            (System.currentTimeMillis() - current.info.updatedAtMillis) < 10 * 60 * 1000L
        if (!isFreshDeviceWeather) {
            refreshWeather(speakSummary = false)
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
                val micGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!micGranted) {
                    Log.w(TAG, "RECORD_AUDIO not granted; deferring WakeWordService start until permission is granted")
                    return@launch
                }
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
        val powerManager = context.getSystemService(PowerManager::class.java)
        val ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        val appsStatus = appController?.getConnectedAppStatuses().orEmpty()
        val accessibilityActive = screenAutomationCoordinator?.isAccessibilityEnabled()
            ?: RadhaAccessibilityService.isServiceEnabled(context)
        val defaultLauncher = InstalledAppsRepository.isDefaultLauncher(context)
        transientState.update {
            it.copy(
                isIgnoringBatteryOptimizations = ignoringBattery,
                isAccessibilityEnabled = accessibilityActive,
                isDefaultLauncher = defaultLauncher,
                connectedAppStatuses = appsStatus
            )
        }
    }

    // --- All Apps Drawer & Launcher Controls ---

    fun refreshInstalledApps() {
        installedAppsRepository?.refresh()
    }

    fun launchInstalledApp(app: InstalledAppInfo) {
        val launched = installedAppsRepository?.launchApp(app) ?: false
        if (!launched) {
            transientState.update {
                it.copy(errorMessage = "Could not launch ${app.label}.")
            }
        }
    }

    fun openInstalledAppInfo(packageName: String) {
        installedAppsRepository?.openAppInfo(packageName)
    }

    fun confirmPendingSecurityAction() {
        val pending = transientState.value.pendingSecurityConfirmation ?: return
        val wasFromVoice = pendingSecurityFromVoice
        pendingSecurityFromVoice = false
        transientState.update { it.copy(pendingSecurityConfirmation = null) }
        sendMessageInternal(pending.originalPrompt, skipSecurityCheck = true, fromVoice = wasFromVoice)
    }

    fun cancelPendingSecurityAction() {
        pendingSecurityFromVoice = false
        voiceTurnInitiatedSession = false
        voiceSessionManager?.endConversationSession(keepWakeArmed = false)
        transientState.update {
            it.copy(
                pendingSecurityConfirmation = null,
                actionStatusMessage = "सुरक्षा के लिए यह कार्य रद्द कर दिया गया है।"
            )
        }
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
            effectiveBrain.memoryEngine.deleteMemory(id)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            effectiveBrain.memoryEngine.clearAllMemories()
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
    private val wakeWordManager: WakeWordManager? = null,
    private val memoryRepository: MemoryRepository? = null,
    private val appController: AndroidAppController? = null,
    private val releaseAudioManagersOnClear: Boolean = true,
    private val isAppForegroundFlow: StateFlow<Boolean>? = null,
    private val screenAutomationCoordinator: ScreenAutomationCoordinator? = null,
    private val weatherService: LiveWeatherService = OpenMeteoWeatherService(),
    private val reminderScheduler: ReminderScheduler? = null,
    private val radhaBrain: RadhaBrain? = null,
    private val voiceSessionManager: VoiceSessionManager? = null,
    private val installedAppsRepository: InstalledAppsRepository? = null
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
                wakeWordManager = wakeWordManager,
                memoryRepository = memoryRepository,
                appController = appController,
                releaseAudioManagersOnClear = releaseAudioManagersOnClear,
                isAppForegroundFlow = isAppForegroundFlow,
                screenAutomationCoordinator = screenAutomationCoordinator,
                weatherService = weatherService,
                reminderScheduler = reminderScheduler,
                radhaBrain = radhaBrain,
                voiceSessionManager = voiceSessionManager,
                installedAppsRepository = installedAppsRepository
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
