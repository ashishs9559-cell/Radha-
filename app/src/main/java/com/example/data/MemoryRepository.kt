package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MemoryRepository(private val memoryDao: MemoryDao) {

    fun observeMemories(): Flow<List<PersonalMemory>> =
        memoryDao.observeMemories().map { entities ->
            entities.map { entity -> entity.toDomain() }
        }

    suspend fun getRecentMemories(limit: Int = 20): List<PersonalMemory> =
        memoryDao.getRecentMemories(limit).map { entity -> entity.toDomain() }

    suspend fun getScheduledReminders(nowMillis: Long = System.currentTimeMillis()): List<PersonalMemory> =
        memoryDao.getScheduledReminders(nowMillis).map { entity -> entity.toDomain() }

    suspend fun addMemory(
        content: String,
        category: MemoryCategory = MemoryCategory.PERSONAL,
        remindAtMillis: Long? = null
    ): Long? {
        val cleaned = content.trim()
        if (cleaned.isEmpty()) return null
        val existing = memoryDao.getRecentMemories(50)
        val duplicate = existing.firstOrNull { it.content.equals(cleaned, ignoreCase = true) }
        if (duplicate != null) {
            if (remindAtMillis != null && duplicate.remindAtMillis != remindAtMillis) {
                memoryDao.insertMemory(
                    duplicate.copy(
                        category = category.name,
                        remindAtMillis = remindAtMillis
                    )
                )
            }
            return duplicate.id
        }

        return memoryDao.insertMemory(
            PersonalMemoryEntity(
                content = cleaned,
                category = category.name,
                createdAt = System.currentTimeMillis(),
                remindAtMillis = remindAtMillis
            )
        )
    }

    suspend fun deleteMemory(id: Long) {
        memoryDao.deleteMemory(id)
    }

    suspend fun clearAllMemories() {
        memoryDao.deleteAllMemories()
    }

    private fun PersonalMemoryEntity.toDomain(): PersonalMemory = PersonalMemory(
        id = id,
        content = content,
        category = MemoryCategory.entries.firstOrNull { it.name == category }
            ?: MemoryCategory.PERSONAL,
        createdAt = createdAt,
        remindAtMillis = remindAtMillis
    )
}
