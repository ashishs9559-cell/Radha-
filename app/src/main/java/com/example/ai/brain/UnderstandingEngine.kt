package com.example.ai.brain

import com.example.commands.CommandRegistry
import com.example.control.AppControlParser
import com.example.control.ReminderTimeParser
import com.example.data.AssistantLanguage
import com.example.data.ChatMessage
import com.example.data.MemoryCategory
import java.util.Locale

enum class BrainIntent {
    QUESTION,
    COMMAND,
    REMINDER,
    MEMORY_SAVE,
    CLARIFICATION_NEEDED,
    CALL_ASSISTANT,
    CONVERSATION
}

enum class DetectedUserEmotion {
    WARM_POSITIVE,
    STRESSED_ANXIOUS,
    TIRED_LOW,
    PLAYFUL,
    FOCUSED,
    NEUTRAL
}

data class PendingReminderDraft(
    val topic: String,
    val dayPeriodPrefix: String
)

data class UnderstandingResult(
    val rawText: String,
    val normalizedText: String,
    val detectedLanguage: AssistantLanguage,
    val intent: BrainIntent,
    val emotion: DetectedUserEmotion,
    val isFollowUp: Boolean,
    val explicitMemory: Pair<MemoryCategory, String>? = null,
    val explicitReminder: Pair<Long, String>? = null,
    val clarificationPrompt: String? = null,
    val pendingReminderDraft: PendingReminderDraft? = null
)

/**
 * Understands incoming Hindi, English, or Hinglish text: detects language, emotional tone,
 * intent category, follow-up continuity, timed reminders, and ambiguous reminder clarifications.
 */
class UnderstandingEngine {

    companion object {
        private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
        private val REMINDER_CUE_REGEX = Regex(
            pattern = "(?:remind|reminder|yaad\\s*dila|yad\\s*dila|याद\\s*दिला)",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val AMBIGUOUS_PERIOD_REGEX = Regex(
            pattern = "(kal\\s+subah|kal\\s+shaam|kal\\s+sham|kal\\s+raat|aaj\\s+shaam|aaj\\s+raat|tomorrow\\s+morning|tomorrow\\s+evening|tonight|कल\\s+सुबह|कल\\s+शाम|आज\\s+शाम|सुबह|शाम)",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val TIME_ONLY_FOLLOWUP_REGEX = Regex(
            pattern = "^\\s*(?:subah|shaam|sham|raat|morning|evening|night|at)?\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?|baje|बजे)?\\s*[.!?।]*$",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val QUESTION_START_REGEX = Regex(
            pattern = "(?:\\?$|^(?:what|who|where|when|why|how|which|can|could|is|are|do|does|tell\\s+me|explain|kya|kaun|kab|kaha|kaise|kyun|kitna|batao)\\b|क्या|कौन|कब|कहाँ|कैसे|क्यों|कितना|बताओ)",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val GOODBYE_REGEX = Regex(
            pattern = "^\\s*(?:bye|bye\\s+bye|goodbye|bas|band\\s+karo|chup|stop|thank\\s+you|thanks|ok\\s+thanks|धन्यवाद|बंद\\s+करो|बस)\\s*[.!?।]*\\s*$",
            options = setOf(RegexOption.IGNORE_CASE)
        )
    }

    fun understand(
        rawInput: String,
        preferredLanguage: AssistantLanguage,
        recentHistory: List<ChatMessage>,
        pendingDraft: PendingReminderDraft? = null
    ): UnderstandingResult {
        val trimmed = rawInput.trim()
        val normalized = AppControlParser.stripLeadingWakePrefix(trimmed).ifBlank { trimmed }
        val lang = detectLanguage(trimmed, preferredLanguage)
        val emotion = detectEmotion(trimmed)

        // Check if this is a direct time answer completing an ambiguous reminder clarification
        if (pendingDraft != null && TIME_ONLY_FOLLOWUP_REGEX.matches(normalized)) {
            val combined = "${pendingDraft.dayPeriodPrefix} $normalized ${pendingDraft.topic} yaad dila dena"
            val resolved = ReminderTimeParser.extractReminderFromNaturalText(combined)
            if (resolved != null) {
                return UnderstandingResult(
                    rawText = trimmed,
                    normalizedText = combined,
                    detectedLanguage = lang,
                    intent = BrainIntent.REMINDER,
                    emotion = emotion,
                    isFollowUp = true,
                    explicitReminder = resolved.first to pendingDraft.topic
                )
            }
        }

        // 1. Registered Android / screen / device commands
        if (CommandRegistry.resolveCommand(trimmed) != null) {
            return UnderstandingResult(
                rawText = trimmed,
                normalizedText = normalized,
                detectedLanguage = lang,
                intent = BrainIntent.COMMAND,
                emotion = emotion,
                isFollowUp = false
            )
        }

        // 2. Explicit timed reminder extraction
        val explicitReminder = ReminderTimeParser.extractReminderFromNaturalText(trimmed)
        if (explicitReminder != null) {
            return UnderstandingResult(
                rawText = trimmed,
                normalizedText = normalized,
                detectedLanguage = lang,
                intent = BrainIntent.REMINDER,
                emotion = emotion,
                isFollowUp = false,
                explicitReminder = explicitReminder
            )
        }

        // 3. Ambiguous reminder (e.g., "Radha, kal subah mujhe Prayagraj jaane ki yaad dilana")
        if (REMINDER_CUE_REGEX.containsMatchIn(normalized)) {
            val periodMatch = AMBIGUOUS_PERIOD_REGEX.find(normalized)
            val periodText = periodMatch?.value?.trim().orEmpty().ifBlank { "aaj" }
            val cleanedTopic = cleanReminderTopic(normalized, periodText)
            val clarification = if (lang == AssistantLanguage.ENGLISH) {
                "Sure! I'll set a reminder for $cleanedTopic — what exact time should I remind you?"
            } else {
                "जी, \"$cleanedTopic\" का रिमाइंडर सेट कर दूँगी — बस यह बता दीजिए कितने बजे याद दिलाऊँ?"
            }
            return UnderstandingResult(
                rawText = trimmed,
                normalizedText = normalized,
                detectedLanguage = lang,
                intent = BrainIntent.CLARIFICATION_NEEDED,
                emotion = emotion,
                isFollowUp = false,
                clarificationPrompt = clarification,
                pendingReminderDraft = PendingReminderDraft(
                    topic = cleanedTopic,
                    dayPeriodPrefix = periodText
                )
            )
        }

        // 4. Explicit timeless personal memory save
        val explicitMemory = extractExplicitMemory(trimmed)
        if (explicitMemory != null) {
            return UnderstandingResult(
                rawText = trimmed,
                normalizedText = normalized,
                detectedLanguage = lang,
                intent = BrainIntent.MEMORY_SAVE,
                emotion = emotion,
                isFollowUp = false,
                explicitMemory = explicitMemory
            )
        }

        val isFollowUp = detectFollowUp(normalized, recentHistory)
        val intent = when {
            normalized.contains("call assistant", ignoreCase = true) ||
                normalized.contains("incoming call", ignoreCase = true) -> BrainIntent.CALL_ASSISTANT
            QUESTION_START_REGEX.containsMatchIn(normalized) -> BrainIntent.QUESTION
            else -> BrainIntent.CONVERSATION
        }

        return UnderstandingResult(
            rawText = trimmed,
            normalizedText = normalized,
            detectedLanguage = lang,
            intent = intent,
            emotion = emotion,
            isFollowUp = isFollowUp
        )
    }

    fun isEndConversationPhrase(rawInput: String): Boolean {
        return GOODBYE_REGEX.matches(rawInput.trim())
    }

    private fun detectLanguage(text: String, preferred: AssistantLanguage): AssistantLanguage {
        if (preferred != AssistantLanguage.AUTO) return preferred
        if (DEVANAGARI_REGEX.containsMatchIn(text)) return AssistantLanguage.HINDI
        val lower = text.lowercase(Locale.ROOT)
        val hindiMarkers = listOf("kya", "hai", "kaise", "kaisi", "karo", "yaad", "kal", "aaj", "subah", "shaam", "mujhe", "mera", "batao", "kholo")
        return if (hindiMarkers.any { lower.contains(it) }) {
            AssistantLanguage.HINDI
        } else {
            AssistantLanguage.AUTO
        }
    }

    private fun detectEmotion(text: String): DetectedUserEmotion {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("stressed") || lower.contains("tension") || lower.contains("worried") ||
                lower.contains("pareshan") || text.contains("परेशान") || text.contains("टेंशन") ->
                DetectedUserEmotion.STRESSED_ANXIOUS
            lower.contains("tired") || lower.contains("sleepy") || lower.contains("thak") ||
                lower.contains("sad") || lower.contains("udaas") || text.contains("थक") || text.contains("उदास") ->
                DetectedUserEmotion.TIRED_LOW
            lower.contains("happy") || lower.contains("awesome") || lower.contains("great") ||
                lower.contains("love") || lower.contains("khush") || text.contains("खुश") ->
                DetectedUserEmotion.WARM_POSITIVE
            lower.contains("haha") || lower.contains("joke") || lower.contains("funny") || lower.contains("mazaak") ->
                DetectedUserEmotion.PLAYFUL
            lower.contains("study") || lower.contains("work") || lower.contains("meeting") || lower.contains("plan") ->
                DetectedUserEmotion.FOCUSED
            else -> DetectedUserEmotion.NEUTRAL
        }
    }

    private fun detectFollowUp(normalized: String, history: List<ChatMessage>): Boolean {
        if (history.size < 2) return false
        val lower = normalized.lowercase(Locale.ROOT)
        val wordCount = normalized.split(Regex("\\s+")).size
        return wordCount <= 5 && (
            lower.startsWith("and ") ||
                lower.startsWith("aur ") ||
                lower.startsWith("what about") ||
                lower.startsWith("or ") ||
                lower.contains("iske baad") ||
                lower.contains("uss") ||
                lower.contains("that") ||
                lower.contains("it")
            )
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

    private fun cleanReminderTopic(normalized: String, periodText: String): String {
        val stripped = normalized
            .replace(periodText, " ", ignoreCase = true)
            .replace(
                Regex("(?i)\\b(?:mujhe|ko|ki|ke|ka|yaad\\s*dila(?:na|o|dena)?|yad\\s*dila(?:na|o|dena)?|remind\\s*me(?:\\s*to|\\s*about)?|remember\\s*to)\\b"),
                " "
            )
            .replace(Regex("मुझे|को|की|के|का|याद\\s*दिला(?:ना|ओ|देना)?"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '!', '?', '।', '-', ':')
        return stripped.ifBlank { normalized }
    }
}
