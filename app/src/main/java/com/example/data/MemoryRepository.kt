package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MemoryRepository(private val memoryDao: MemoryDao) {

    fun observeMemories(): Flow<List<PersonalMemory>> =
        memoryDao.observeMemories().map { entities ->
            entities.map { entity ->
                PersonalMemory(
                    id = entity.id,
                    content = entity.content,
                    category = MemoryCategory.entries.firstOrNull { it.name == entity.category }
                        ?: MemoryCategory.PERSONAL,
                    createdAt = entity.createdAt
                )
            }
        }

    suspend fun getRecentMemories(limit: Int = 20): List<PersonalMemory> =
        memoryDao.getRecentMemories(limit).map { entity ->
            PersonalMemory(
                id = entity.id,
                content = entity.content,
                category = MemoryCategory.entries.firstOrNull { it.name == entity.category }
                    ?: MemoryCategory.PERSONAL,
                createdAt = entity.createdAt
            )
        }

    suspend fun addMemory(content: String, category: MemoryCategory = MemoryCategory.PERSONAL): Long? {
        val cleaned = content.trim()
        if (cleaned.isEmpty()) return null
        val existing = memoryDao.getRecentMemories(50)
        val duplicate = existing.any { it.content.equals(cleaned, ignoreCase = true) }
        if (duplicate) return existing.first { it.content.equals(cleaned, ignoreCase = true) }.id

        return memoryDao.insertMemory(
            PersonalMemoryEntity(
                content = cleaned,
                category = category.name,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteMemory(id: Long) {
        memoryDao.deleteMemory(id)
    }

    suspend fun clearAllMemories() {
        memoryDao.deleteAllMemories()
    }
}
