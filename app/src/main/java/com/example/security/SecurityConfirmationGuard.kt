package com.example.security

import java.util.Locale

enum class SensitiveActionCategory(
    val title: String,
    val warningMessage: String
) {
    SEND_MESSAGE(
        title = "Confirm Sending Message",
        warningMessage = "RADHA never sends messages automatically without your explicit approval."
    ),
    PAYMENT_TRANSFER(
        title = "Confirm Payment or Money Transfer",
        warningMessage = "Financial transactions require your explicit verification and manual PIN/biometric entry."
    ),
    ONLINE_PURCHASE(
        title = "Confirm Online Purchase / Order",
        warningMessage = "Purchases and orders require your explicit confirmation before proceeding."
    ),
    SENSITIVE_DATA_SHARE(
        title = "Confirm Sharing Sensitive Information",
        warningMessage = "Sharing passwords, OTPs, PINs, or ID details can expose private accounts."
    ),
    DELETE_DATA(
        title = "Confirm Data Deletion",
        warningMessage = "Deleting files, messages, contacts, or accounts may be permanent."
    ),
    IRREVERSIBLE_ACTION(
        title = "Confirm Irreversible Action",
        warningMessage = "This action cannot be easily undone. Please confirm before RADHA proceeds."
    )
}

data class PendingSecurityConfirmation(
    val id: Long = System.currentTimeMillis(),
    val category: SensitiveActionCategory,
    val originalPrompt: String,
    val actionSummary: String
)

object SecurityConfirmationGuard {

    private val PROTECTED_SYSTEM_PACKAGES = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.systemui",
        "com.android.keyguard",
        "com.google.android.gms.auth"
    )

    private val PROTECTED_UI_KEYWORDS = listOf(
        "allow ",
        "while using the app",
        "only this time",
        "don't allow",
        "enter pin",
        "upi pin",
        "mpin",
        "enter password",
        "biometric",
        "fingerprint",
        "face unlock",
        "device admin",
        "factory reset",
        "erase all data"
    )

    private val PAYMENT_PATTERN = Regex(
        pattern = "\\b(pay|payment|upi|gpay|phonepe|paytm|bhim|transfer\\s+money|send\\s+money|paise\\s+bhejo|rupaye\\s+bhejo|पैसे\\s+भेजो|पेमेंट|भुगतान|यूपीआई)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val PURCHASE_PATTERN = Regex(
        pattern = "\\b(buy|purchase|checkout|place\\s+order|order\\s+karo|kharido|खरीदो|ऑर्डर\\s+करो)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val DELETE_PATTERN = Regex(
        pattern = "\\b(delete|erase|wipe|format|uninstall|remove\\s+all|hataye|hatao|मिटाओ|डिलीट)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val SENSITIVE_DATA_PATTERN = Regex(
        pattern = "\\b(otp|password|passcode|pin|cvv|aadhaar|aadhar|pan\\s+number|bank\\s+account|card\\s+number|पासवर्ड|ओटीपी)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val SEND_MESSAGE_PATTERN = Regex(
        pattern = "\\b(send\\s+(?:a\\s+)?(?:message|msg|sms|whatsapp|email|mail)|message\\s+bhejo|whatsapp\\s+bhejo|sms\\s+bhejo|bhej\\s+do|मैसेज\\s+भेजो|संदेश\\s+भेजो)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val IRREVERSIBLE_PATTERN = Regex(
        pattern = "\\b(factory\\s+reset|deactivate|permanently\\s+close|revoke\\s+access|reset\\s+phone|रीसेट\\s+करो)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    /**
     * Evaluates whether a user prompt / automation request falls into a high-risk category
     * requiring explicit user confirmation before executing.
     */
    fun inspectUserRequest(rawInput: String): PendingSecurityConfirmation? {
        val text = rawInput.trim()
        if (text.isBlank()) return null

        // Never block simple local inquiries like "what is UPI payment?" or "how does OTP work"
        val lower = text.lowercase(Locale.ROOT)
        val hasActionVerb = Regex("\\b(send|pay|bhejo|delete|transfer)\\b").containsMatchIn(lower)
        val isInformationalQuestion = (
            lower.startsWith("what is ") ||
                lower.startsWith("how does ") ||
                lower.startsWith("explain ") ||
                lower.startsWith("tell me about ") ||
                lower.contains("kya hota hai") ||
                lower.contains("kya hai") ||
                lower.contains("समझाओ") ||
                lower.contains("क्या है")
            ) && !hasActionVerb
        if (isInformationalQuestion) return null

        val category = when {
            PAYMENT_PATTERN.containsMatchIn(text) -> SensitiveActionCategory.PAYMENT_TRANSFER
            PURCHASE_PATTERN.containsMatchIn(text) -> SensitiveActionCategory.ONLINE_PURCHASE
            SENSITIVE_DATA_PATTERN.containsMatchIn(text) -> SensitiveActionCategory.SENSITIVE_DATA_SHARE
            DELETE_PATTERN.containsMatchIn(text) -> SensitiveActionCategory.DELETE_DATA
            IRREVERSIBLE_PATTERN.containsMatchIn(text) -> SensitiveActionCategory.IRREVERSIBLE_ACTION
            SEND_MESSAGE_PATTERN.containsMatchIn(text) -> SensitiveActionCategory.SEND_MESSAGE
            else -> return null
        }

        return PendingSecurityConfirmation(
            category = category,
            originalPrompt = text,
            actionSummary = "${category.title}: \"$text\"\n\n${category.warningMessage}"
        )
    }

    /**
     * Ensures Accessibility automation NEVER clicks permission dialogs, lock screens, or PIN prompts.
     */
    fun isProtectedUiContext(packageName: String, combinedNodeText: String): Boolean {
        val pkgLower = packageName.lowercase(Locale.ROOT)
        if (pkgLower in PROTECTED_SYSTEM_PACKAGES ||
            pkgLower.contains("permissioncontroller") ||
            pkgLower.contains("packageinstaller")
        ) {
            return true
        }
        val textLower = combinedNodeText.lowercase(Locale.ROOT)
        return PROTECTED_UI_KEYWORDS.any { keyword -> textLower.contains(keyword) }
    }

    fun isVoiceConfirmationAffirmative(utterance: String): Boolean {
        val clean = utterance.trim().lowercase(Locale.ROOT)
        val tokens = listOf("yes", "yeah", "haan", "han", "ha", "हाँ", "जी हाँ", "confirm", "proceed", "ok", "okay", "kar do", "कर दो", "theek hai")
        return tokens.any { clean == it || clean.contains(it) } && !isVoiceConfirmationNegative(clean)
    }

    fun isVoiceConfirmationNegative(utterance: String): Boolean {
        val clean = utterance.trim().lowercase(Locale.ROOT)
        val tokens = listOf("no", "nahi", "nahin", "mat", "cancel", "stop", "don't", "नहीं", "मत", "रद्द", "ruk")
        return tokens.any { clean == it || clean.contains(it) }
    }
}
