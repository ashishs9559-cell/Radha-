package com.example.data

enum class AssistantLanguage(val label: String, val speechTag: String) {
    AUTO("Auto (Hindi & English)", "hi-IN"),
    HINDI("Hindi (हिन्दी)", "hi-IN"),
    ENGLISH("English", "en-IN")
}

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

enum class CallApprovalMode(val title: String, val description: String) {
    ASK_EVERY_TIME(
        "पहले Ashish से पूछेगी (Ask First)",
        "Shows a prompt & notification so RADHA only answers when Ashish taps Answer"
    ),
    AUTO_AFTER_DELAY(
        "Auto-Answer After Countdown",
        "Automatically answers after the delay unless Ashish taps Ignore"
    )
}

enum class LiveCallPhase {
    IDLE,
    RINGING_AWAITING_PERMISSION,
    ACTIVE_SPEAKING_GREETING,
    ACTIVE_LISTENING_CALLER,
    ACTIVE_THINKING_REPLY,
    ACTIVE_SPEAKING_REPLY,
    SUMMARY_READY,
    ERROR
}

enum class MemoryCategory(val label: String) {
    PERSONAL("Personal"),
    PREFERENCE("Preferences"),
    CONTACT("Contacts"),
    TASK("Reminders & Tasks")
}

data class PersonalMemory(
    val id: Long = 0,
    val content: String,
    val category: MemoryCategory = MemoryCategory.PERSONAL,
    val createdAt: Long = System.currentTimeMillis()
)

data class CallSummary(
    val id: Long = 0,
    val sessionId: Long?,
    val callerLabel: String,
    val outcome: String,
    val purpose: String,
    val summaryText: String,
    val followUpAction: String,
    val durationSeconds: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

data class AppControlResult(
    val handled: Boolean,
    val success: Boolean,
    val feedbackMessage: String
)

data class LiveCallState(
    val phase: LiveCallPhase = LiveCallPhase.IDLE,
    val callerLabel: String = "Incoming Caller",
    val countdownSeconds: Int? = null,
    val lastCallerTranscript: String = "",
    val lastRadhaReply: String = "",
    val activeCallSessionId: Long? = null,
    val latestSummary: CallSummary? = null,
    val errorMessage: String? = null,
    val isPhoneCallOffhook: Boolean = false,
    val canResumeInActiveCall: Boolean = false
) {
    val isRingingPrompt: Boolean
        get() = phase == LiveCallPhase.RINGING_AWAITING_PERMISSION

    val isCallConversationActive: Boolean
        get() = phase == LiveCallPhase.ACTIVE_SPEAKING_GREETING ||
            phase == LiveCallPhase.ACTIVE_LISTENING_CALLER ||
            phase == LiveCallPhase.ACTIVE_THINKING_REPLY ||
            phase == LiveCallPhase.ACTIVE_SPEAKING_REPLY

    val isSummaryVisible: Boolean
        get() = phase == LiveCallPhase.SUMMARY_READY && latestSummary != null
}

data class CallPermissionStatus(
    val readPhoneState: Boolean = false,
    val answerPhoneCalls: Boolean = false,
    val recordAudio: Boolean = false,
    val postNotifications: Boolean = true,
    val callScreeningRoleHeld: Boolean = false
) {
    val allCoreGranted: Boolean
        get() = readPhoneState && answerPhoneCalls && recordAudio && postNotifications
}

data class ChatMessage(
    val id: Long = 0,
    val sessionId: Long,
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatSessionSummary(
    val id: Long,
    val title: String,
    val preview: String,
    val updatedAt: Long,
    val messageCount: Int
)

enum class VoicePersona(
    val geminiVoiceName: String,
    val label: String,
    val stylePrompt: String
) {
    WARM_SWEET(
        geminiVoiceName = "Sulafat",
        label = "Warm & Sweet",
        stylePrompt = "Speak warmly, gently, and naturally like a kind, caring young Indian woman in a friendly conversation, with natural pauses and soft expression"
    ),
    GENTLE_SOFT(
        geminiVoiceName = "Vindemiatrix",
        label = "Soft & Gentle",
        stylePrompt = "Speak in a calm, sweet, soothing, and polite human female voice with smooth conversational warmth"
    ),
    BRIGHT_CHEERFUL(
        geminiVoiceName = "Aoede",
        label = "Cheerful & Lively",
        stylePrompt = "Speak cheerfully, sweetly, and expressively like a warm, friendly human woman"
    )
}

data class UserSettings(
    val assistantName: String = RadhaDefaults.ASSISTANT_NAME,
    val ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME,
    val language: AssistantLanguage = AssistantLanguage.AUTO,
    val autoSpeak: Boolean = true,
    val femaleVoicePreferred: Boolean = true,
    val humanAiVoiceEnabled: Boolean = true,
    val voicePersona: VoicePersona = VoicePersona.WARM_SWEET,
    val speechRate: Float = 0.96f,
    val speechPitch: Float = 1.05f,
    val wakeWordEnabled: Boolean = false,
    val wakeWordPhrase: String = RadhaDefaults.WAKE_WORD_PHRASE,
    val callAssistantEnabled: Boolean = false,
    val callApprovalMode: CallApprovalMode = CallApprovalMode.ASK_EVERY_TIME,
    val callAutoAnswerDelaySec: Int = 5,
    val callUseSpeakerphone: Boolean = true,
    val callGreeting: String = RadhaDefaults.DEFAULT_CALL_GREETING
)

object RadhaDefaults {
    const val ASSISTANT_NAME = "RADHA"
    const val DEFAULT_OWNER_NAME = "Ashish"
    const val WAKE_WORD_PHRASE = "Hey RADHA"
    const val GREETING_HI =
        "नमस्ते Ashish! मैं RADHA हूँ, आपकी Personal AI Assistant। बताइए, मैं आपकी क्या मदद कर सकती हूँ?"
    const val DEFAULT_CALL_GREETING =
        "नमस्ते! मैं RADHA बोल रही हूँ, Ashish जी की Personal AI Assistant। बताइए, क्या संदेश देना है?"
    const val DEFAULT_SESSION_TITLE = "New Conversation"
}
