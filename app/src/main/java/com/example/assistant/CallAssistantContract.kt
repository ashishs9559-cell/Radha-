package com.example.assistant

/**
 * Contract for permission-gated incoming call assistant capabilities.
 *
 * Radha AI only monitors/answers calls when the user explicitly enables Call Assistant,
 * grants the required Android runtime permissions (READ_PHONE_STATE, ANSWER_PHONE_CALLS,
 * RECORD_AUDIO, and POST_NOTIFICATIONS on Android 13+), and either approves each call
 * or explicitly enables delayed auto-answer.
 */
enum class CallAssistantAvailability {
    PERMISSION_GATED_ACTIVE
}

data class IncomingCallContext(
    val callerDisplayName: String?,
    val isKnownContact: Boolean,
    val preferredLanguageTag: String
)

interface IncomingCallAssistantPort {
    val availability: CallAssistantAvailability
        get() = CallAssistantAvailability.PERMISSION_GATED_ACTIVE

    suspend fun handleIncomingCall(context: IncomingCallContext): Result<Unit>
}
