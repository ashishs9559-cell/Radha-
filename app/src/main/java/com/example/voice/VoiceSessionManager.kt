package com.example.voice

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class VoiceSessionPhase {
    IDLE,
    WAKE_WORD_LISTENING,
    RECORDING,
    PROCESSING,
    SPEAKING,
    CONTINUOUS_LISTENING,
    ERROR
}

data class VoiceSessionState(
    val phase: VoiceSessionPhase = VoiceSessionPhase.IDLE,
    val continuousConversationArmed: Boolean = false,
    val activeOwner: String = "NONE",
    val lastSpokeFinishedElapsedMs: Long = 0L,
    val lastError: VoiceError? = null
)

/**
 * Centralized Google Assistant-inspired microphone & voice session state machine.
 * Ensures only one component owns the microphone at a time, manages AudioFocus transitions,
 * prevents TTS-echo self-triggering, and coordinates continuous follow-up conversation turns.
 */
class VoiceSessionManager(
    private val audioFocusManager: AudioFocusManager? = null
) {

    companion object {
        const val DEFAULT_TTS_ECHO_COOLDOWN_MS = 450L
    }

    private val _sessionState = MutableStateFlow(VoiceSessionState())
    val sessionState: StateFlow<VoiceSessionState> = _sessionState.asStateFlow()

    fun enterWakeWordListening(owner: String = "WAKE_WORD") {
        _sessionState.update {
            it.copy(
                phase = VoiceSessionPhase.WAKE_WORD_LISTENING,
                activeOwner = owner,
                lastError = null
            )
        }
    }

    fun enterRecording(
        owner: String = "FOREGROUND_VOICE",
        armContinuousFollowUp: Boolean = true,
        isFollowUpTurn: Boolean = false
    ) {
        audioFocusManager?.requestAssistantFocus(exclusiveForRecording = true)
        _sessionState.update {
            it.copy(
                phase = if (isFollowUpTurn) VoiceSessionPhase.CONTINUOUS_LISTENING else VoiceSessionPhase.RECORDING,
                continuousConversationArmed = armContinuousFollowUp,
                activeOwner = owner,
                lastError = null
            )
        }
    }

    fun enterProcessing(owner: String = "RADHA_BRAIN") {
        _sessionState.update {
            it.copy(
                phase = VoiceSessionPhase.PROCESSING,
                activeOwner = owner,
                lastError = null
            )
        }
    }

    fun enterSpeaking(owner: String = "NATURAL_VOICE") {
        audioFocusManager?.requestAssistantFocus(exclusiveForRecording = false)
        _sessionState.update {
            it.copy(
                phase = VoiceSessionPhase.SPEAKING,
                activeOwner = owner,
                lastError = null
            )
        }
    }

    fun onSpeakingFinished(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        _sessionState.update {
            it.copy(
                phase = VoiceSessionPhase.IDLE,
                activeOwner = "NONE",
                lastSpokeFinishedElapsedMs = nowElapsedMs
            )
        }
        if (!_sessionState.value.continuousConversationArmed) {
            audioFocusManager?.abandonFocus()
        }
    }

    fun endConversationSession(keepWakeArmed: Boolean = false) {
        audioFocusManager?.abandonFocus()
        _sessionState.update {
            it.copy(
                phase = if (keepWakeArmed) VoiceSessionPhase.WAKE_WORD_LISTENING else VoiceSessionPhase.IDLE,
                continuousConversationArmed = false,
                activeOwner = if (keepWakeArmed) "WAKE_WORD" else "NONE",
                lastError = null
            )
        }
    }

    fun reportError(error: VoiceError) {
        audioFocusManager?.abandonFocus()
        _sessionState.update {
            it.copy(
                phase = VoiceSessionPhase.ERROR,
                continuousConversationArmed = false,
                activeOwner = "NONE",
                lastError = error
            )
        }
    }

    fun isWithinTtsEchoCooldown(
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        cooldownMs: Long = DEFAULT_TTS_ECHO_COOLDOWN_MS
    ): Boolean {
        val lastTts = _sessionState.value.lastSpokeFinishedElapsedMs
        return lastTts > 0L && (nowElapsedMs - lastTts) in 0L until cooldownMs
    }

    fun shouldWakeWordPause(): Boolean {
        val phase = _sessionState.value.phase
        return phase == VoiceSessionPhase.RECORDING ||
            phase == VoiceSessionPhase.PROCESSING ||
            phase == VoiceSessionPhase.SPEAKING ||
            phase == VoiceSessionPhase.CONTINUOUS_LISTENING
    }
}
