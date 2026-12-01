package com.example.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ai.RadhaAiService
import com.example.data.AssistantLanguage
import com.example.data.CallApprovalMode
import com.example.data.CallPermissionStatus
import com.example.data.CallSummary
import com.example.data.CallSummaryRepository
import com.example.data.ChatRepository
import com.example.data.LiveCallPhase
import com.example.data.LiveCallState
import com.example.data.MemoryRepository
import com.example.data.RadhaDefaults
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CallAssistantCoordinator(
    private val context: Context,
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val aiService: RadhaAiService,
    private val voiceInputManager: VoiceInputManager,
    private val ttsManager: TextToSpeechManager,
    private val wakeWordManager: WakeWordManager? = null,
    private val memoryRepository: MemoryRepository? = null,
    private val callSummaryRepository: CallSummaryRepository? = null
) {

    companion object {
        private const val TAG = "CallAssistantCoord"
        private const val MAX_CALL_TURNS = 6
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null
    private var voiceApprovalJob: Job? = null
    private var activeCallJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private var activeSessionId: Long? = null
    private var activeCallerLabel: String = "Incoming Caller"
    private var activeOwnerName: String = RadhaDefaults.DEFAULT_OWNER_NAME
    private var activeCallStartMillis: Long = 0L
    private var summarySavedForCurrentCall: Boolean = false
    @Volatile
    private var isCallCurrentlyOffhook: Boolean = false

    private val _liveCallState = MutableStateFlow(LiveCallState())
    val liveCallState: StateFlow<LiveCallState> = _liveCallState.asStateFlow()

    fun checkPermissions(ctx: Context = context): CallPermissionStatus {
        val readPhone = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val answerCalls = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.ANSWER_PHONE_CALLS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val recordAudio = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val postNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val screeningHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = ctx.getSystemService(RoleManager::class.java)
            roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
        } else {
            false
        }

        return CallPermissionStatus(
            readPhoneState = readPhone,
            answerPhoneCalls = answerCalls,
            recordAudio = recordAudio,
            postNotifications = postNotifications,
            callScreeningRoleHeld = screeningHeld
        )
    }

    fun onIncomingCallRinging(callerHint: String?) {
        scope.launch {
            val settings = settingsRepository.settings.first()
            val permissions = checkPermissions()
            if (!settings.callAssistantEnabled || !permissions.allCoreGranted) {
                return@launch
            }
            if (_liveCallState.value.isCallConversationActive) {
                return@launch
            }

            val callerLabel = callerHint?.takeIf { it.isNotBlank() } ?: "Incoming Caller"
            countdownJob?.cancel()
            voiceApprovalJob?.cancel()
            isCallCurrentlyOffhook = false

            if (settings.callApprovalMode == CallApprovalMode.AUTO_AFTER_DELAY) {
                val initialSeconds = settings.callAutoAnswerDelaySec
                _liveCallState.value = LiveCallState(
                    phase = LiveCallPhase.RINGING_AWAITING_PERMISSION,
                    callerLabel = callerLabel,
                    countdownSeconds = initialSeconds,
                    isPhoneCallOffhook = false,
                    canResumeInActiveCall = false
                )
                CallNotificationHelper.showIncomingCallPrompt(context, callerLabel, initialSeconds)

                countdownJob = scope.launch {
                    for (remaining in initialSeconds downTo 1) {
                        _liveCallState.update { it.copy(countdownSeconds = remaining) }
                        CallNotificationHelper.showIncomingCallPrompt(context, callerLabel, remaining)
                        delay(1_000L)
                    }
                    if (_liveCallState.value.isRingingPrompt) {
                        approveAndStartCallAssistant()
                    }
                }
            } else {
                _liveCallState.value = LiveCallState(
                    phase = LiveCallPhase.RINGING_AWAITING_PERMISSION,
                    callerLabel = callerLabel,
                    countdownSeconds = null,
                    isPhoneCallOffhook = false,
                    canResumeInActiveCall = false
                )
                CallNotificationHelper.showIncomingCallPrompt(context, callerLabel, null)
                promptUserVerballyForCallApproval(callerLabel, settings)
            }
        }
    }

    private fun promptUserVerballyForCallApproval(
        callerLabel: String,
        settings: com.example.data.UserSettings
    ) {
        voiceApprovalJob = scope.launch {
            try {
                wakeWordManager?.pauseTemporarily()
                val owner = settings.ownerName.ifBlank { RadhaDefaults.DEFAULT_OWNER_NAME }
                val promptSpeech = if (settings.language == AssistantLanguage.ENGLISH) {
                    "$owner, incoming call from $callerLabel. Should I answer?"
                } else {
                    "$owner जी, $callerLabel का कॉल आ रहा है। क्या मैं कॉल उठाऊँ?"
                }
                ttsManager.speakAndAwait(
                    text = promptSpeech,
                    preferredLanguage = settings.language,
                    femalePreferred = settings.femaleVoicePreferred,
                    speechRate = settings.speechRate,
                    speechPitch = settings.speechPitch,
                    humanAiVoice = settings.humanAiVoiceEnabled,
                    voicePersona = settings.voicePersona
                )
                if (!_liveCallState.value.isRingingPrompt) return@launch

                val authResult = voiceInputManager.listenOnce(
                    language = settings.language,
                    timeoutMs = 5_000L
                ).getOrNull()?.trim().orEmpty()

                if (!_liveCallState.value.isRingingPrompt || authResult.isBlank()) return@launch

                val lower = authResult.lowercase()
                val approveCall = SecurityConfirmationGuard.isVoiceConfirmationAffirmative(authResult) ||
                    lower.contains("uthao") ||
                    lower.contains("answer") ||
                    lower.contains("pick")
                val rejectCall = SecurityConfirmationGuard.isVoiceConfirmationNegative(authResult) ||
                    lower.contains("ignore") ||
                    lower.contains("mat uthao")

                if (approveCall && !rejectCall) {
                    approveAndStartCallAssistant()
                } else if (rejectCall) {
                    dismissIncomingPrompt()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Voice call authorization prompt skipped: ${e.localizedMessage}")
            }
        }
    }

    fun onPhoneCallOffhook() {
        isCallCurrentlyOffhook = true
        countdownJob?.cancel()
        voiceApprovalJob?.cancel()
        _liveCallState.update { state ->
            if (state.phase == LiveCallPhase.RINGING_AWAITING_PERMISSION) {
                state.copy(
                    phase = LiveCallPhase.IDLE,
                    countdownSeconds = null,
                    isPhoneCallOffhook = true,
                    canResumeInActiveCall = true
                )
            } else {
                state.copy(isPhoneCallOffhook = true)
            }
        }
    }

    fun approveAndStartCallAssistant() {
        countdownJob?.cancel()
        voiceApprovalJob?.cancel()
        voiceInputManager.stopListening()
        ttsManager.stop()
        CallNotificationHelper.dismissIncomingPrompt(context)

        val intent = Intent(context, ActiveCallAssistantService::class.java).apply {
            action = CallNotificationHelper.ACTION_ANSWER_WITH_RADHA
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun resumeCallAssistantOnActiveCall() {
        if (!isCallCurrentlyOffhook || activeCallJob?.isActive == true) return
        val intent = Intent(context, ActiveCallAssistantService::class.java).apply {
            action = CallNotificationHelper.ACTION_ANSWER_WITH_RADHA
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun dismissIncomingPrompt() {
        countdownJob?.cancel()
        voiceApprovalJob?.cancel()
        voiceInputManager.stopListening()
        ttsManager.stop()
        CallNotificationHelper.dismissIncomingPrompt(context)
        if (_liveCallState.value.isRingingPrompt) {
            _liveCallState.value = LiveCallState(isPhoneCallOffhook = isCallCurrentlyOffhook)
        }
    }

    @SuppressLint("MissingPermission")
    fun answerRingingCallAndRunConversation(onFinished: () -> Unit) {
        if (activeCallJob?.isActive == true) return

        countdownJob?.cancel()
        voiceApprovalJob?.cancel()
        CallNotificationHelper.dismissIncomingPrompt(context)

        activeCallJob = scope.launch {
            val settings = settingsRepository.settings.first()
            val callerLabel = _liveCallState.value.callerLabel.ifBlank { activeCallerLabel.ifBlank { "Incoming Caller" } }
            val shouldResumeWake = settings.wakeWordEnabled
            val wakeLanguage = settings.language
            val resumingExistingCall = isCallCurrentlyOffhook

            activeCallerLabel = callerLabel
            activeOwnerName = settings.ownerName
            activeCallStartMillis = System.currentTimeMillis()
            summarySavedForCurrentCall = false

            // Pause hands-free wake word while answering and assisting on the call
            wakeWordManager?.pauseTemporarily()

            if (!resumingExistingCall) {
                // 1. Answer the ringing call via TelecomManager with explicit user permission check
                val answered = tryAcceptRingingCall()
                if (!answered) {
                    _liveCallState.update {
                        it.copy(
                            phase = LiveCallPhase.ERROR,
                            errorMessage = "Could not answer the call automatically (missing permission or call already ended)."
                        )
                    }
                    delay(2_000L)
                    cleanupAudioAndReset(resumeWake = shouldResumeWake, language = wakeLanguage)
                    onFinished()
                    return@launch
                }
                isCallCurrentlyOffhook = true
                // Give telecom audio route a brief moment to settle after off-hook transition
                delay(850L)
            }

            requestCallAudioFocus()
            if (settings.callUseSpeakerphone) {
                setSpeakerphoneEnabled(true)
            }

            // 2. Create or reuse local Room session for this call so Ashish can review everything later
            val greeting = if (resumingExistingCall) {
                "जी, मैं RADHA दोबारा सहायता के लिए जुड़ गई हूँ। बताइए?"
            } else {
                settings.callGreeting
            }
            val sessionId = if (resumingExistingCall && activeSessionId != null) {
                activeSessionId!!.also { chatRepository.addAssistantMessage(it, greeting) }
            } else {
                chatRepository.createCallSession(callerLabel, greeting)
            }
            activeSessionId = sessionId
            val memoriesSnapshot = memoryRepository?.getRecentMemories(8).orEmpty()
            var outcomeLabel = "Completed by RADHA"

            try {
                // 3. Speak RADHA's call introduction aloud over speakerphone
                _liveCallState.update {
                    it.copy(
                        phase = LiveCallPhase.ACTIVE_SPEAKING_GREETING,
                        lastRadhaReply = greeting,
                        activeCallSessionId = sessionId,
                        latestSummary = null,
                        errorMessage = null,
                        isPhoneCallOffhook = true,
                        canResumeInActiveCall = false
                    )
                }
                CallNotificationHelper.updateActiveCallNotification(
                    context,
                    "Speaking greeting to $callerLabel…"
                )
                ttsManager.speakAndAwait(
                    text = greeting,
                    preferredLanguage = settings.language,
                    femalePreferred = settings.femaleVoicePreferred,
                    speechRate = settings.speechRate,
                    speechPitch = settings.speechPitch,
                    humanAiVoice = settings.humanAiVoiceEnabled,
                    voicePersona = settings.voicePersona,
                    forPhoneCall = true
                )

                // 4. Multi-turn voice conversation loop
                for (turn in 1..MAX_CALL_TURNS) {
                    if (!isActive) break

                    _liveCallState.update {
                        it.copy(phase = LiveCallPhase.ACTIVE_LISTENING_CALLER)
                    }
                    CallNotificationHelper.updateActiveCallNotification(
                        context,
                        "Listening to $callerLabel…"
                    )

                    val listenResult = voiceInputManager.listenOnce(
                        language = settings.language,
                        timeoutMs = 11_000L
                    )

                    val callerUtterance = listenResult.getOrNull()?.trim()
                    if (callerUtterance.isNullOrEmpty()) {
                        val reason = listenResult.exceptionOrNull()?.localizedMessage
                            ?: "Could not hear caller audio."
                        Log.w(TAG, "Call turn $turn listen ended: $reason")
                        outcomeLabel = if (turn == 1) "No Caller Audio" else "Completed by RADHA"
                        val fallbackMsg =
                            "माफ़ कीजिए, आपकी आवाज़ स्पष्ट नहीं आ पाई। कृपया ${settings.ownerName} जी को बाद में संदेश या कॉल करें, धन्यवाद!"
                        chatRepository.addAssistantMessage(sessionId, "[Call audio note: $reason]\n$fallbackMsg")
                        _liveCallState.update {
                            it.copy(
                                phase = LiveCallPhase.ACTIVE_SPEAKING_REPLY,
                                lastRadhaReply = fallbackMsg,
                                errorMessage = reason
                            )
                        }
                        ttsManager.speakAndAwait(
                            text = fallbackMsg,
                            preferredLanguage = settings.language,
                            femalePreferred = settings.femaleVoicePreferred,
                            speechRate = settings.speechRate,
                            speechPitch = settings.speechPitch,
                            humanAiVoice = settings.humanAiVoiceEnabled,
                            voicePersona = settings.voicePersona,
                            forPhoneCall = true
                        )
                        break
                    }

                    // Persist caller message
                    val historySnapshot = chatRepository.observeMessages(sessionId).first()
                    chatRepository.addUserMessage(sessionId, callerUtterance)

                    _liveCallState.update {
                        it.copy(
                            phase = LiveCallPhase.ACTIVE_THINKING_REPLY,
                            lastCallerTranscript = callerUtterance
                        )
                    }
                    CallNotificationHelper.updateActiveCallNotification(
                        context,
                        "RADHA is replying…"
                    )

                    val reply = aiService.generateCallReply(
                        history = historySnapshot,
                        callerUtterance = callerUtterance,
                        preferredLanguage = settings.language,
                        ownerName = settings.ownerName,
                        memories = memoriesSnapshot
                    )
                    chatRepository.addAssistantMessage(sessionId, reply)

                    _liveCallState.update {
                        it.copy(
                            phase = LiveCallPhase.ACTIVE_SPEAKING_REPLY,
                            lastRadhaReply = reply
                        )
                    }
                    CallNotificationHelper.updateActiveCallNotification(
                        context,
                        "Speaking to $callerLabel…"
                    )

                    ttsManager.speakAndAwait(
                        text = reply,
                        preferredLanguage = settings.language,
                        femalePreferred = settings.femaleVoicePreferred,
                        speechRate = settings.speechRate,
                        speechPitch = settings.speechPitch,
                        humanAiVoice = settings.humanAiVoiceEnabled,
                        voicePersona = settings.voicePersona,
                        forPhoneCall = true
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                outcomeLabel = "Call Assist Interrupted"
                Log.e(TAG, "Error during active call conversation", e)
                _liveCallState.update {
                    it.copy(
                        phase = LiveCallPhase.ERROR,
                        errorMessage = e.localizedMessage ?: "Call assistant error."
                    )
                }
                delay(1_800L)
            } finally {
                val summary = if (!summarySavedForCurrentCall) {
                    finalizeAndSaveCallSummary(outcomeLabel)
                } else {
                    _liveCallState.value.latestSummary
                }
                cleanupAudioAndReset(
                    resumeWake = shouldResumeWake,
                    language = wakeLanguage,
                    summary = summary
                )
                onFinished()
            }
        }
    }

    /**
     * Manual Takeover: Stops RADHA's speech/mic immediately, releases speakerphone & audio focus,
     * and returns full voice control to the user while allowing resume if the call remains offhook.
     */
    fun takeOverCallManually() {
        stopCallAndSummarize(
            outcome = "Manual Takeover ($activeOwnerName took over)",
            disconnectPhoneCall = false,
            keepResumeAvailable = isCallCurrentlyOffhook
        )
    }

    /**
     * End Call: Disconnects the active call via TelecomManager.endCall() (API 28+),
     * stops RADHA's assistant, and saves a Call Summary.
     */
    @SuppressLint("MissingPermission")
    fun endCallAndStopAssistant() {
        isCallCurrentlyOffhook = false
        stopCallAndSummarize(
            outcome = "Ended by $activeOwnerName",
            disconnectPhoneCall = true,
            keepResumeAvailable = false
        )
    }

    fun onPhoneCallEnded() {
        isCallCurrentlyOffhook = false
        if (_liveCallState.value.isRingingPrompt) {
            dismissIncomingPrompt()
        } else if (_liveCallState.value.isCallConversationActive) {
            stopCallAndSummarize(
                outcome = "Caller Hung Up",
                disconnectPhoneCall = false,
                keepResumeAvailable = false
            )
        } else {
            _liveCallState.update {
                it.copy(isPhoneCallOffhook = false, canResumeInActiveCall = false)
            }
        }
    }

    fun stopActiveCallAssistant() {
        takeOverCallManually()
    }

    fun dismissCallSummary() {
        if (_liveCallState.value.isSummaryVisible || _liveCallState.value.canResumeInActiveCall) {
            _liveCallState.value = LiveCallState(isPhoneCallOffhook = isCallCurrentlyOffhook)
        }
    }

    private fun stopCallAndSummarize(
        outcome: String,
        disconnectPhoneCall: Boolean,
        keepResumeAvailable: Boolean
    ) {
        countdownJob?.cancel()
        voiceApprovalJob?.cancel()
        activeCallJob?.cancel()
        CallNotificationHelper.dismissIncomingPrompt(context)

        voiceInputManager.stopListening()
        ttsManager.stop()
        setSpeakerphoneEnabled(false)
        abandonCallAudioFocus()

        if (disconnectPhoneCall) {
            tryEndCall()
        }

        context.stopService(Intent(context, ActiveCallAssistantService::class.java))

        scope.launch {
            val settings = settingsRepository.settings.first()
            val summary = if (!summarySavedForCurrentCall) {
                finalizeAndSaveCallSummary(outcome)
            } else {
                _liveCallState.value.latestSummary
            }
            cleanupAudioAndReset(
                resumeWake = settings.wakeWordEnabled && !keepResumeAvailable,
                language = settings.language,
                summary = summary,
                keepResumeAvailable = keepResumeAvailable
            )
        }
    }

    private suspend fun finalizeAndSaveCallSummary(outcome: String): CallSummary? {
        val sessionId = activeSessionId ?: return null
        summarySavedForCurrentCall = true
        val elapsedSec = ((System.currentTimeMillis() - activeCallStartMillis) / 1_000L)
            .toInt()
            .coerceAtLeast(1)

        val messages = chatRepository.observeMessages(sessionId).first()
        val draft = aiService.summarizeCall(
            callerLabel = activeCallerLabel,
            outcome = outcome,
            messages = messages,
            ownerName = activeOwnerName
        )

        val summary = CallSummary(
            sessionId = sessionId,
            callerLabel = activeCallerLabel,
            outcome = outcome,
            purpose = draft.purpose,
            summaryText = draft.summaryText,
            followUpAction = draft.followUpAction,
            durationSeconds = elapsedSec
        )
        val savedId = callSummaryRepository?.saveSummary(summary) ?: 0L
        val persisted = summary.copy(id = savedId)

        chatRepository.addAssistantMessage(
            sessionId,
            "📋 Call Summary ($outcome):\nPurpose: ${persisted.purpose}\n${persisted.summaryText}\nFollow-up: ${persisted.followUpAction}"
        )
        return persisted
    }

    private fun cleanupAudioAndReset(
        resumeWake: Boolean = false,
        language: AssistantLanguage = AssistantLanguage.AUTO,
        summary: CallSummary? = null,
        keepResumeAvailable: Boolean = false
    ) {
        voiceInputManager.stopListening()
        ttsManager.stop()
        setSpeakerphoneEnabled(false)
        abandonCallAudioFocus()
        _liveCallState.value = if (summary != null) {
            LiveCallState(
                phase = LiveCallPhase.SUMMARY_READY,
                callerLabel = summary.callerLabel,
                activeCallSessionId = summary.sessionId,
                latestSummary = summary,
                isPhoneCallOffhook = isCallCurrentlyOffhook,
                canResumeInActiveCall = keepResumeAvailable && isCallCurrentlyOffhook
            )
        } else {
            LiveCallState(
                isPhoneCallOffhook = isCallCurrentlyOffhook,
                canResumeInActiveCall = keepResumeAvailable && isCallCurrentlyOffhook
            )
        }
        if (resumeWake) {
            wakeWordManager?.resumeIfArmed(language)
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryAcceptRingingCall(): Boolean {
        val perms = checkPermissions()
        if (!perms.answerPhoneCalls) return false

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val telecomManager = context.getSystemService(TelecomManager::class.java)
                @Suppress("DEPRECATION")
                telecomManager?.acceptRingingCall()
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "TelecomManager.acceptRingingCall failed", e)
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryEndCall(): Boolean {
        val perms = checkPermissions()
        if (!perms.answerPhoneCalls) return false

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val telecomManager = context.getSystemService(TelecomManager::class.java)
                @Suppress("DEPRECATION")
                telecomManager?.endCall() ?: false
            } else {
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "TelecomManager.endCall failed", e)
            false
        }
    }

    private fun requestCallAudioFocus() {
        try {
            val audioManager = context.getSystemService(AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS) {
                            voiceInputManager.stopListening()
                            ttsManager.stop()
                        }
                    }
                    .build()
                audioFocusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to request call audio focus", e)
        }
    }

    private fun abandonCallAudioFocus() {
        try {
            val audioManager = context.getSystemService(AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }

    private fun setSpeakerphoneEnabled(enabled: Boolean) {
        try {
            val audioManager = context.getSystemService(AudioManager::class.java) ?: return
            if (enabled) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            } else {
                audioManager.mode = AudioManager.MODE_NORMAL
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enabled) {
                    val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                    }
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = enabled
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to change speakerphone state=$enabled", e)
        }
    }
}
