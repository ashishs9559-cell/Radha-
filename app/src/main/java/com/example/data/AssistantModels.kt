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

enum class UserMood(val label: String, val tagline: String) {
    HAPPY("Happy", "Keep Smiling"),
    FOCUSED("Focused", "Stay Sharp"),
    CALM("Calm", "Breathe Easy"),
    INSPIRED("Inspired", "Dream Big")
}

enum class AiMoodTone {
    ATTENTIVE,
    CURIOUS,
    EXPRESSIVE,
    ON_DUTY,
    CONCERNED,
    WARM_HAPPY,
    PLAYFUL_BRIGHT,
    FOCUSED_READY,
    CALM_PEACEFUL
}

data class AiMoodStatus(
    val label: String,
    val tagline: String,
    val tone: AiMoodTone
)

fun resolveAiMood(
    orbState: OrbState,
    voicePersona: VoicePersona = VoicePersona.WARM_SWEET,
    userMood: UserMood = UserMood.HAPPY,
    liveCallState: LiveCallState = LiveCallState(),
    isWakeWordListening: Boolean = false
): AiMoodStatus {
    if (liveCallState.isRingingPrompt) {
        return AiMoodStatus(
            label = "Alert",
            tagline = "Incoming Call",
            tone = AiMoodTone.ON_DUTY
        )
    }
    if (liveCallState.isCallConversationActive) {
        return AiMoodStatus(
            label = "On Duty",
            tagline = "Assisting Call",
            tone = AiMoodTone.ON_DUTY
        )
    }
    return when (orbState) {
        OrbState.LISTENING -> AiMoodStatus(
            label = "Attentive",
            tagline = "Listening to You",
            tone = AiMoodTone.ATTENTIVE
        )
        OrbState.THINKING -> AiMoodStatus(
            label = "Curious",
            tagline = "Thinking Fast",
            tone = AiMoodTone.CURIOUS
        )
        OrbState.SPEAKING -> AiMoodStatus(
            label = "Expressive",
            tagline = "Talking Warmly",
            tone = AiMoodTone.EXPRESSIVE
        )
        OrbState.ERROR -> AiMoodStatus(
            label = "Concerned",
            tagline = "Needs Attention",
            tone = AiMoodTone.CONCERNED
        )
        OrbState.IDLE -> when (userMood) {
            UserMood.HAPPY -> when (voicePersona) {
                VoicePersona.BRIGHT_CHEERFUL -> AiMoodStatus(
                    label = "Cheerful",
                    tagline = "Playful & Bright",
                    tone = AiMoodTone.PLAYFUL_BRIGHT
                )
                VoicePersona.GENTLE_SOFT -> AiMoodStatus(
                    label = "Affectionate",
                    tagline = "Sweet & Gentle",
                    tone = AiMoodTone.WARM_HAPPY
                )
                VoicePersona.WARM_SWEET -> AiMoodStatus(
                    label = "Cheerful",
                    tagline = if (isWakeWordListening) "Always Listening" else "Warm & Loving",
                    tone = AiMoodTone.WARM_HAPPY
                )
            }
            UserMood.FOCUSED -> AiMoodStatus(
                label = "Focused",
                tagline = if (isWakeWordListening) "Hey RADHA Armed" else "Ready to Assist",
                tone = AiMoodTone.FOCUSED_READY
            )
            UserMood.CALM -> AiMoodStatus(
                label = "Peaceful",
                tagline = "Calm & Gentle",
                tone = AiMoodTone.CALM_PEACEFUL
            )
            UserMood.INSPIRED -> AiMoodStatus(
                label = "Inspired",
                tagline = "Creative Energy",
                tone = AiMoodTone.PLAYFUL_BRIGHT
            )
        }
    }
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
    val createdAt: Long = System.currentTimeMillis(),
    val remindAtMillis: Long? = null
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
        geminiVoiceName = "Leda",
        label = "Sweet & Light",
        stylePrompt = "Speak in a light, sweet, youthful, warm feminine human voice with genuine emotional care, soft smiles, and brisk conversational rhythm"
    ),
    GENTLE_SOFT(
        geminiVoiceName = "Vindemiatrix",
        label = "Soft & Gentle",
        stylePrompt = "Speak in a tender, soothing, slender feminine voice with gentle human emotion and smooth relaxed warmth"
    ),
    BRIGHT_CHEERFUL(
        geminiVoiceName = "Aoede",
        label = "Cheerful & Lively",
        stylePrompt = "Speak brightly, sweetly, and expressively like a witty, affectionate young human companion"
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
    val speechRate: Float = 1.06f,
    val speechPitch: Float = 1.07f,
    val wakeWordEnabled: Boolean = false,
    val wakeWordPhrase: String = RadhaDefaults.WAKE_WORD_PHRASE,
    val callAssistantEnabled: Boolean = false,
    val callApprovalMode: CallApprovalMode = CallApprovalMode.ASK_EVERY_TIME,
    val callAutoAnswerDelaySec: Int = 5,
    val callUseSpeakerphone: Boolean = true,
    val callGreeting: String = RadhaDefaults.DEFAULT_CALL_GREETING,
    val userMood: UserMood = UserMood.HAPPY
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
