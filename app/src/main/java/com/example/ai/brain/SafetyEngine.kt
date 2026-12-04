package com.example.ai.brain

import com.example.security.PendingSecurityConfirmation
import com.example.security.SecurityConfirmationGuard

/**
 * Enforces permission and user confirmation checks before any sensitive or irreversible action runs.
 */
class SafetyEngine {

    fun inspectRequest(rawInput: String): PendingSecurityConfirmation? {
        return SecurityConfirmationGuard.inspectUserRequest(rawInput)
    }

    fun isVoiceConfirmed(transcript: String): Boolean {
        return SecurityConfirmationGuard.isVoiceConfirmationAffirmative(transcript)
    }
}
