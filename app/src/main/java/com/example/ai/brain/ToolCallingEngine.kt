package com.example.ai.brain

import com.example.commands.CommandRouter
import com.example.control.ReminderScheduler
import com.example.control.ReminderTimeParser
import com.example.data.MemoryCategory

data class ToolExecutionSummary(
    val cleanedResponse: String,
    val statusMessage: String?
)

/**
 * Executes structured tool directives produced during reasoning ([SAVE_REMINDER], [SAVE_MEMORY],
 * [APP_ACTION]) through Radha AI's authorized [MemoryEngine] and [CommandRouter].
 */
class ToolCallingEngine(
    private val memoryEngine: MemoryEngine,
    private val commandRouter: CommandRouter? = null
) {

    companion object {
        private val SAVE_MEMORY_REGEX = Regex(
            pattern = "\\[SAVE_MEMORY:\\s*([A-Z_]+)\\s*\\|\\s*(.+?)\\]",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val SAVE_REMINDER_REGEX = Regex(
            pattern = "\\[SAVE_REMINDER:\\s*(.+?)\\s*\\|\\s*(.+?)\\]",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val APP_ACTION_REGEX = Regex(
            pattern = "\\[APP_ACTION:\\s*([A-Z_]+)\\s*\\|\\s*(.+?)\\]",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val PARTIAL_DIRECTIVE_REGEX = Regex("\\[(?:SAVE_MEMORY|SAVE_REMINDER|APP_ACTION)[^\\]]*$")
    }

    fun stripPartialDirectives(raw: String): String {
        return raw
            .replace(SAVE_MEMORY_REGEX, "")
            .replace(SAVE_REMINDER_REGEX, "")
            .replace(APP_ACTION_REGEX, "")
            .replace(PARTIAL_DIRECTIVE_REGEX, "")
            .trimEnd()
    }

    suspend fun processAndExecute(
        raw: String,
        skipReminderSave: Boolean = false
    ): ToolExecutionSummary {
        var result = raw
        var statusNote: String? = null

        SAVE_REMINDER_REGEX.findAll(raw).forEach { match ->
            val timeSpec = match.groupValues[1].trim()
            val reminderText = match.groupValues[2].trim()
            if (!skipReminderSave && reminderText.isNotBlank()) {
                val triggerAt = ReminderTimeParser.parseDirectiveTime(timeSpec)
                if (triggerAt != null) {
                    val savedId = memoryEngine.saveAndScheduleReminder(reminderText, triggerAt)
                    if (savedId != null) {
                        statusNote = "Reminder set (${ReminderScheduler.formatScheduleTime(triggerAt)}): $reminderText"
                    }
                } else {
                    val savedId = memoryEngine.saveFact(reminderText, MemoryCategory.TASK)
                    if (savedId != null) {
                        statusNote = "Memory saved: $reminderText"
                    }
                }
            }
        }
        result = result.replace(SAVE_REMINDER_REGEX, "")

        SAVE_MEMORY_REGEX.findAll(raw).forEach { match ->
            val catName = match.groupValues[1].trim().uppercase()
            val fact = match.groupValues[2].trim()
            val category = MemoryCategory.entries.firstOrNull { it.name == catName }
                ?: MemoryCategory.PERSONAL
            if (fact.isNotBlank()) {
                memoryEngine.saveFact(fact, category)
                if (statusNote == null) {
                    statusNote = "Memory saved: $fact"
                }
            }
        }
        result = result.replace(SAVE_MEMORY_REGEX, "")

        APP_ACTION_REGEX.findAll(raw).forEach { match ->
            val actionType = match.groupValues[1].trim()
            val target = match.groupValues[2].trim()
            val appResult = commandRouter?.executeActionTag(actionType, target)
            if (appResult != null) {
                statusNote = appResult.feedbackMessage
            }
        }
        result = result.replace(APP_ACTION_REGEX, "").trim()

        return ToolExecutionSummary(
            cleanedResponse = result,
            statusMessage = statusNote
        )
    }
}
