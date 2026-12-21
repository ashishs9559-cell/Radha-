package com.example.ai.brain

import com.example.control.ReminderScheduler
import com.example.data.AssistantLanguage
import com.example.data.MemoryCategory
import com.example.data.PersonalMemory
import com.example.data.WeatherUiState
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class InstantReply(
    val text: String,
    val shouldContinueListening: Boolean = true
)

/**
 * Fast, deterministic on-device reasoning layer inside RADHA AI's independent brain.
 * Resolves real-time device facts, exact quick math, identity, weather, memory lookups,
 * and goodbye acknowledgments in milliseconds without waiting for a cloud round-trip.
 */
object LocalInstantBrain {

    private val TIME_QUERY_REGEX = Regex(
        pattern = "^(?:what(?:'s|\\s+is)?\\s+(?:the\\s+)?time(?:\\s+now|\\s+right\\s+now)?|(?:abhi\\s+)?(?:kitne|kya)\\s+(?:baje|time|samay)(?:\\s+hai|\\s+hua\\s+hai|\\s+ho\\s+raha\\s+hai)?|(?:time|samay)\\s+(?:batao|bata|kya\\s+hai)|अभी\\s*कितने\\s*बजे\\s*(?:हैं|है)?|अभी\\s*(?:क्या\\s*)?(?:समय|टाइम)\\s*है|समय\\s*बताओ|टाइम\\s*बताओ)\\s*[.!?।]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val DATE_QUERY_REGEX = Regex(
        pattern = "^(?:what(?:'s|\\s+is)?\\s+(?:the\\s+)?(?:date|day)(?:\\s+today)?|today(?:'s|\\s+is)?\\s+(?:date|day)|aaj\\s+(?:kya\\s+)?(?:date|tarikh|tareekh|din|vaar)(?:\\s+hai)?|आज\\s*(?:क्या\\s*)?(?:तारीख|दिन|वार)\\s*(?:है)?|तारीख\\s*बताओ)\\s*[.!?।]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val TOMORROW_QUERY_REGEX = Regex(
        pattern = "^(?:what\\s+day\\s+is\\s+tomorrow|kal\\s+(?:kya\\s+)?(?:date|tarikh|tareekh|din|vaar)(?:\\s+hai|\\s+hoga)?|कल\\s*(?:क्या\\s*)?(?:तारीख|दिन|वार)\\s*(?:है|होगा)?)\\s*[.!?।]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val WEATHER_QUERY_REGEX = Regex(
        pattern = "^(?:what(?:'s|\\s+is)?\\s+(?:the\\s+)?(?:weather|temperature|temp)(?:\\s+like)?(?:\\s+today|\\s+now|\\s+outside)?|(?:aaj\\s+(?:ka\\s+)?)?(?:mausam|weather|temperature|tapman)(?:\\s+(?:kaisa|kya|kitna))?(?:\\s+(?:hai|batao|bata|rahega))?|आज\\s*(?:का\\s*)?(?:मौसम|तापमान)\\s*(?:कैसा|क्या|कितना)?\\s*(?:है|बताओ)?)\\s*[.!?।]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val IDENTITY_QUERY_REGEX = Regex(
        pattern = "^(?:who\\s+are\\s+you|what(?:'s|\\s+is)\\s+your\\s+name|tell\\s+me\\s+about\\s+yourself|(?:tum|aap)\\s+kaun\\s+ho|(?:tumhara|aapka|tera)\\s+(?:naam|name)\\s+kya\\s+hai|(?:तुम|आप)\\s*कौन\\s*(?:हो|हैं)|(?:तुम्हारा|आपका)\\s*नाम\\s*क्या\\s*है)\\s*[.!?।]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val MEMORY_LOOKUP_REGEX = Regex(
        pattern = "^(?:(?:show|list|read|tell\\s+me)\\s+(?:my\\s+)?(?:saved\\s+)?(?:memories|reminders)|what\\s+(?:did\\s+i\\s+save|have\\s+i\\s+saved|are\\s+my\\s+reminders)|(?:meri|mere|mera)\\s+(?:saved\\s+)?(?:memory|memories|reminder|reminders)\\s*(?:batao|dikhao|kya\\s+hai)?|maine\\s+kya\\s+(?:save|yaad)\\s+(?:kiya|karwaya)\\s+(?:hai|tha)|मेरी\\s*(?:मेमोरी|यादें|रिमाइंडर)\\s*(?:बताओ|दिखाओ|क्या\\s*हैं)?)\\s*[.!?।]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val PERCENT_OF_REGEX = Regex(
        pattern = "^(?:what\\s+is\\s+|calculate\\s+)?(-?\\d+(?:\\.\\d+)?)\\s*(?:%|percent|प्रतिशत)\\s*(?:of|ka|का)\\s*(-?\\d+(?:\\.\\d+)?)\\s*(?:kitna\\s+hota\\s+hai|kitna\\s+hai|कितना\\s+होता\\s+है|कितना\\s+है)?\\s*[?!=।.]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val NUMBER_FORMAT = DecimalFormat("0.######")

    fun tryResolve(
        understanding: UnderstandingResult,
        ownerName: String,
        preferredLanguage: AssistantLanguage,
        weatherState: WeatherUiState,
        memories: List<PersonalMemory>,
        localReminderScheduled: Boolean,
        localMemorySaved: Pair<MemoryCategory, String>?,
        isGoodbye: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): InstantReply? {
        val text = understanding.normalizedText.trim()
        val owner = ownerName.ifBlank { "Ashish" }
        val useEnglish = shouldUseEnglish(text, preferredLanguage, understanding.detectedLanguage)

        // 1. Instant confirmation for standalone memory save
        if (localMemorySaved != null) {
            val fact = localMemorySaved.second
            val reply = if (useEnglish) {
                "Saved to your memory, $owner: \"$fact\"."
            } else {
                "जी $owner, मैंने यह याद रख लिया है: \"$fact\"।"
            }
            return InstantReply(reply, shouldContinueListening = true)
        }

        // 2. Instant confirmation for standalone timed reminder save
        if (localReminderScheduled && understanding.explicitReminder != null) {
            val (dueAt, label) = understanding.explicitReminder
            val formatted = ReminderScheduler.formatScheduleTime(dueAt)
            val reply = if (useEnglish) {
                "Done, $owner! I'll remind you to $label at $formatted."
            } else {
                "जी $owner, मैंने \"$label\" का रिमाइंडर $formatted के लिए सेव कर लिया है। समय पर याद दिला दूँगी!"
            }
            return InstantReply(reply, shouldContinueListening = false)
        }

        // 3. Instant goodbye / thank you acknowledgment
        if (isGoodbye) {
            val lower = text.lowercase(Locale.ROOT)
            val isThanks = lower.contains("thank") || lower.contains("shukriya") || text.contains("धन्यवाद")
            val reply = if (isThanks) {
                if (useEnglish) "You're always welcome, $owner! I'm right here whenever you need me."
                else "कोई बात नहीं $owner! मैं हमेशा आपके साथ हूँ, जब मन करे बुला लेना।"
            } else {
                if (useEnglish) "Okay $owner, I'll be right here whenever you say Hey RADHA."
                else "ठीक है $owner, जब भी ज़रूरत हो बस 'Hey RADHA' बोल देना।"
            }
            return InstantReply(reply, shouldContinueListening = false)
        }

        // 4. Instant time query
        if (TIME_QUERY_REGEX.matches(text)) {
            val timeStr = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date(nowMillis))
            return InstantReply(
                text = if (useEnglish) "It's $timeStr right now, $owner."
                else "$owner, अभी $timeStr हो रहे हैं।",
                shouldContinueListening = true
            )
        }

        // 5. Instant date / day query
        if (DATE_QUERY_REGEX.matches(text)) {
            val dateStr = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.ENGLISH).format(Date(nowMillis))
            return InstantReply(
                text = if (useEnglish) "Today is $dateStr, $owner."
                else "$owner, आज $dateStr है।",
                shouldContinueListening = true
            )
        }

        // 6. Instant tomorrow day/date query
        if (TOMORROW_QUERY_REGEX.matches(text)) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, 1)
            }
            val tomorrowStr = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.ENGLISH).format(cal.time)
            return InstantReply(
                text = if (useEnglish) "Tomorrow is $tomorrowStr, $owner."
                else "$owner, कल $tomorrowStr है।",
                shouldContinueListening = true
            )
        }

        // 7. Instant live weather answer when already fetched locally
        if (WEATHER_QUERY_REGEX.matches(text) && weatherState is WeatherUiState.Ready) {
            val info = weatherState.info
            val temp = info.temperatureCelsius.roundToInt()
            val reply = if (useEnglish) {
                "It's $temp°C and ${info.conditionLabel} in ${info.locationLabel} right now, $owner."
            } else {
                "$owner, अभी ${info.locationLabel} में $temp°C तापमान है और मौसम ${info.conditionLabel} है।"
            }
            return InstantReply(reply, shouldContinueListening = true)
        }

        // 8. Instant identity answer
        if (IDENTITY_QUERY_REGEX.matches(text)) {
            val reply = if (useEnglish) {
                "I'm RADHA, your personal AI assistant with my own voice, memory, and phone control brain — always here to help you, $owner."
            } else {
                "मैं राधा हूँ, आपकी अपनी पर्सनल एआई असिस्टेंट! मेरे पास अपना दिमाग, याददाश्त और फ़ोन कंट्रोल सिस्टम है — बताइए $owner, आज क्या मदद करूँ?"
            }
            return InstantReply(reply, shouldContinueListening = true)
        }

        // 9. Instant saved memories / reminders lookup
        if (MEMORY_LOOKUP_REGEX.matches(text)) {
            if (memories.isEmpty()) {
                return InstantReply(
                    text = if (useEnglish) {
                        "You don't have any saved memories or reminders yet, $owner. Just say 'Remember that…' or 'Remind me at…' anytime!"
                    } else {
                        "$owner, अभी कोई मेमोरी या रिमाइंडर सेव नहीं है। बस बोलिए 'याद रखना…' या 'मुझे … बजे याद दिलाना', मैं तुरंत सेव कर लूँगी!"
                    },
                    shouldContinueListening = true
                )
            }
            val topList = memories.take(4).joinToString("; ") { mem ->
                val due = mem.remindAtMillis?.let { " (${ReminderScheduler.formatScheduleTime(it)})" }.orEmpty()
                "${mem.content}$due"
            }
            return InstantReply(
                text = if (useEnglish) {
                    "Here is what I've saved for you, $owner: $topList."
                } else {
                    "$owner, आपकी सेव की गई बातें ये हैं: $topList।"
                },
                shouldContinueListening = true
            )
        }

        // 10. Instant safe arithmetic & percentage solver
        solveQuickMath(text)?.let { (expressionLabel, formattedValue) ->
            val reply = if (useEnglish) {
                "$expressionLabel equals $formattedValue, $owner."
            } else {
                "$expressionLabel का जवाब $formattedValue है, $owner।"
            }
            return InstantReply(reply, shouldContinueListening = true)
        }

        return null
    }

    fun solveQuickMath(rawInput: String): Pair<String, String>? {
        val cleaned = rawInput.trim()
        // Case A: "20% of 500" / "20 percent of 500" / "500 ka 20%"
        PERCENT_OF_REGEX.matchEntire(cleaned)?.let { match ->
            val pct = match.groupValues[1].toDoubleOrNull() ?: return null
            val total = match.groupValues[2].toDoubleOrNull() ?: return null
            val value = (pct / 100.0) * total
            if (!value.isFinite()) return null
            return "${formatNumber(pct)}% of ${formatNumber(total)}" to formatNumber(value)
        }

        // Case B: Basic arithmetic expressions with operators/words
        var expr = cleaned.lowercase(Locale.ROOT)
            .replace(Regex("^(?:what\\s+is|calculate|solve|eval|tell\\s+me|batao)\\s+"), "")
            .replace(Regex("\\s*(?:kitna\\s+hota\\s+hai|kitna\\s+hai|kitna\\s+hua|hota\\s+hai|कितना\\s+होता\\s+है|कितना\\s+है|बराबर|\\?|!|=|।|\\.$)+$"), "")
            .replace("multiply by", "*")
            .replace("multiplied by", "*")
            .replace("divided by", "/")
            .replace("divide by", "/")
            .replace("plus", "+")
            .replace("minus", "-")
            .replace("into", "*")
            .replace("×", "*")
            .replace("÷", "/")
            .replace(Regex("(?<=\\d)\\s*[xX]\\s*(?=\\d)"), "*")
            .replace(Regex("\\s+"), "")

        if (expr.isBlank() || expr.length > 48) return null
        if (!expr.any { it in "+-*/" }) return null
        if (!expr.matches(Regex("^[0-9.+\\-*/()%]+$"))) return null
        // Require at least two digits around an operator so things like "-5" or "2026-" are ignored
        if (!expr.contains(Regex("\\d[+\\-*/]\\d|\\)[+\\-*/]|[+\\-*/]\\("))) return null

        val result = SafeArithmeticParser(expr).parseOrNull() ?: return null
        if (!result.isFinite()) return null
        return expr to formatNumber(result)
    }

    private fun shouldUseEnglish(
        text: String,
        preferredLanguage: AssistantLanguage,
        detectedLanguage: AssistantLanguage
    ): Boolean {
        return when (preferredLanguage) {
            AssistantLanguage.ENGLISH -> true
            AssistantLanguage.HINDI -> false
            AssistantLanguage.AUTO -> detectedLanguage != AssistantLanguage.HINDI &&
                !text.contains(Regex("[\\u0900-\\u097F]"))
        }
    }

    private fun formatNumber(value: Double): String {
        val normalized = if (abs(value) < 1e-12) 0.0 else value
        return NUMBER_FORMAT.format(normalized)
    }

    /**
     * Safe recursive-descent arithmetic evaluator supporting +, -, *, /, %, and parentheses.
     */
    private class SafeArithmeticParser(private val input: String) {
        private var pos = 0

        fun parseOrNull(): Double? {
            return try {
                val value = parseExpression()
                if (pos == input.length) value else null
            } catch (_: Exception) {
                null
            }
        }

        private fun parseExpression(): Double {
            var left = parseTerm()
            while (pos < input.length) {
                left = when (input[pos]) {
                    '+' -> {
                        pos++
                        left + parseTerm()
                    }
                    '-' -> {
                        pos++
                        left - parseTerm()
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseTerm(): Double {
            var left = parseFactor()
            while (pos < input.length) {
                left = when (input[pos]) {
                    '*' -> {
                        pos++
                        left * parseFactor()
                    }
                    '/' -> {
                        pos++
                        val right = parseFactor()
                        if (abs(right) < 1e-12) return Double.NaN
                        left / right
                    }
                    '%' -> {
                        pos++
                        val right = parseFactor()
                        if (abs(right) < 1e-12) return Double.NaN
                        left % right
                    }
                    else -> break
                }
            }
            return left
        }

        private fun parseFactor(): Double {
            if (pos >= input.length) throw IllegalArgumentException("Unexpected end")
            val ch = input[pos]
            if (ch == '+') {
                pos++
                return parseFactor()
            }
            if (ch == '-') {
                pos++
                return -parseFactor()
            }
            if (ch == '(') {
                pos++
                val inner = parseExpression()
                if (pos >= input.length || input[pos] != ')') {
                    throw IllegalArgumentException("Missing closing paren")
                }
                pos++
                return inner
            }
            val start = pos
            while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) {
                pos++
            }
            if (start == pos) throw IllegalArgumentException("Expected number")
            return input.substring(start, pos).toDouble()
        }
    }
}
