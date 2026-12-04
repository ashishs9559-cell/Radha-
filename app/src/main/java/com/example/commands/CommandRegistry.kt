package com.example.commands

import com.example.control.AppControlParser
import com.example.control.ScreenCommandParser

sealed interface RegisteredCommand {
    data object BatteryStatus : RegisteredCommand
    data class NavigateToPlace(val destination: String) : RegisteredCommand
    data class PrepareMessage(val recipientHint: String, val messageBody: String) : RegisteredCommand
    data object DelegatedAppOrScreenControl : RegisteredCommand
}

/**
 * Unified command registry extending Radha AI's existing [AppControlParser] and
 * [ScreenCommandParser] with battery checks, navigation, and message drafting.
 */
object CommandRegistry {

    private val BATTERY_REGEX = Regex(
        pattern = "^\\s*(?:hey\\s+(?:radha|ai)\\s+)?(?:what(?:'s|\\s+is)\\s+(?:my\\s+)?(?:phone\\s+)?battery(?:\\s+(?:level|status|percent(?:age)?))?|check\\s+battery|(?:(?:mere|my)\\s+)?(?:phone|mobile)\\s+(?:ki\\s+)?battery(?:\\s+(?:kitni|kya|status|level|percent(?:age)?))?(?:\\s+hai)?|battery\\s+(?:kitni|kya|status|level|percent(?:age)?)(?:\\s+hai)?|फ़ोन\\s+की\\s+बैटरी(?:\\s+कितनी\\s+है)?|बैटरी\\s+कितनी\\s+है)\\s*[?.!।]*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val NAVIGATE_REGEX = Regex(
        pattern = "^\\s*(?:navigate\\s+to|directions\\s+to|take\\s+me\\s+to|route\\s+to|go\\s+to)\\s+(.+?)\\s*$|^\\s*(.+?)\\s+(?:ka\\s+rasta\\s+(?:dikhao|batao)|का\\s+रास्ता\\s+(?:दिखाओ|बताओ)|के\\s+लिए\\s+नेविगेट\\s+करो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val MESSAGE_DRAFT_REGEX = Regex(
        pattern = "^\\s*(?:send\\s+(?:an?\\s+)?(?:sms|text|message)\\s+to|text)\\s+([+\\d][\\d\\s-]{5,})\\s+(?:saying\\s+)?(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun resolveCommand(rawInput: String): RegisteredCommand? {
        val cleaned = AppControlParser.stripLeadingWakePrefix(rawInput)
        if (cleaned.isBlank()) return null

        if (BATTERY_REGEX.matches(rawInput.trim()) || BATTERY_REGEX.matches(cleaned)) {
            return RegisteredCommand.BatteryStatus
        }

        NAVIGATE_REGEX.matchEntire(cleaned)?.let { m ->
            val dest = m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
            if (dest.isNotBlank()) {
                return RegisteredCommand.NavigateToPlace(dest)
            }
        }

        MESSAGE_DRAFT_REGEX.matchEntire(cleaned)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (recipient.isNotBlank() && body.isNotBlank()) {
                return RegisteredCommand.PrepareMessage(recipient, body)
            }
        }

        if (ScreenCommandParser.parseCommand(rawInput) != null ||
            AppControlParser.parseCommand(rawInput) != null
        ) {
            return RegisteredCommand.DelegatedAppOrScreenControl
        }

        return null
    }
}
