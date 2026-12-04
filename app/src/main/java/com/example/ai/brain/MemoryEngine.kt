package com.example.ai.brain

import com.example.control.ReminderScheduler
import com.example.data.MemoryCategory
import com.example.data.MemoryRepository
import com.example.data.PersonalMemory
import java.util.Locale

/**
 * Controls long-term memory retrieval, storage, relevance ranking, and scheduled reminders.
 * Never fabricates unsaved memories.
 */
class MemoryEngine(
    private val memoryRepository: MemoryRepository? = null,
    private val reminderScheduler: ReminderScheduler? = null
) {

    suspend fun retrieveRelevantMemories(
        query: String,
        limit: Int = 12
    ): List<PersonalMemory> {
        val all = memoryRepository?.getRecentMemories(40).orEmpty()
        if (all.isEmpty()) return emptyList()

        val tokens = query.lowercase(Locale.ROOT)
            .split(Regex("[\\s,?.!।]+"))
            .filter { it.length >= 3 }
            .toSet()

        if (tokens.isEmpty()) return all.take(limit)

        return all.sortedByDescending { mem ->
            val lowerContent = mem.content.lowercase(Locale.ROOT)
            var score = tokens.count { lowerContent.contains(it) } * 10
            if (mem.remindAtMillis != null && mem.remindAtMillis > System.currentTimeMillis()) {
                score += 4
            }
            score
        }.take(limit)
    }

    suspend fun saveFact(
        content: String,
        category: MemoryCategory = MemoryCategory.PERSONAL
    ): Long? {
        return memoryRepository?.addMemory(content = content, category = category, remindAtMillis = null)
    }

    suspend fun saveAndScheduleReminder(
        content: String,
        triggerAtMillis: Long
    ): Long? {
        val savedId = memoryRepository?.addMemory(
            content = content,
            category = MemoryCategory.TASK,
            remindAtMillis = triggerAtMillis
        ) ?: return null
        reminderScheduler?.scheduleReminder(savedId, content, triggerAtMillis)
        return savedId
    }

    suspend fun rescheduleAllPending() {
        val pending = memoryRepository?.getScheduledReminders().orEmpty()
        reminderScheduler?.reschedulePending(pending)
    }

    suspend fun deleteMemory(id: Long) {
        reminderScheduler?.cancelReminder(id)
        memoryRepository?.deleteMemory(id)
    }

    suspend fun clearAllMemories() {
        memoryRepository?.getScheduledReminders().orEmpty().forEach {
            reminderScheduler?.cancelReminder(it.id)
        }
        memoryRepository?.clearAllMemories()
    }
}
