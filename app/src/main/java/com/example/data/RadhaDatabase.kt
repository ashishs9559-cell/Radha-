package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "personal_memories")
data class PersonalMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val category: String,
    val createdAt: Long = System.currentTimeMillis(),
    val remindAtMillis: Long? = null
)

@Entity(tableName = "call_summaries")
data class CallSummaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long?,
    val callerLabel: String,
    val outcome: String,
    val purpose: String,
    val summaryText: String,
    val followUpAction: String,
    val durationSeconds: Int,
    val timestamp: Long = System.currentTimeMillis()
)

data class SessionWithPreviewRow(
    val id: Long,
    val title: String,
    val updatedAt: Long,
    val messageCount: Int,
    val lastMessage: String?
)

@Dao
interface ChatDao {
    @Query(
        """
        SELECT s.id AS id,
               s.title AS title,
               s.updatedAt AS updatedAt,
               COUNT(m.id) AS messageCount,
               (
                   SELECT m2.text
                   FROM chat_messages m2
                   WHERE m2.sessionId = s.id
                   ORDER BY m2.timestamp DESC, m2.id DESC
                   LIMIT 1
               ) AS lastMessage
        FROM chat_sessions s
        LEFT JOIN chat_messages m ON m.sessionId = s.id
        GROUP BY s.id
        ORDER BY s.updatedAt DESC, s.id DESC
        """
    )
    fun observeSessionsWithPreview(): Flow<List<SessionWithPreviewRow>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    fun observeMessagesForSession(sessionId: Long): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC, id DESC LIMIT 1")
    suspend fun getLatestSession(): ChatSessionEntity?

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    suspend fun getMessagesForSessionOnce(sessionId: Long): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ChatSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionMetadata(sessionId: Long, title: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun touchSession(sessionId: Long, updatedAt: Long)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM chat_sessions")
    suspend fun deleteAllSessions()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM personal_memories ORDER BY createdAt DESC, id DESC")
    fun observeMemories(): Flow<List<PersonalMemoryEntity>>

    @Query("SELECT * FROM personal_memories ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecentMemories(limit: Int = 20): List<PersonalMemoryEntity>

    @Query("SELECT * FROM personal_memories WHERE remindAtMillis IS NOT NULL AND remindAtMillis > :nowMillis ORDER BY remindAtMillis ASC")
    suspend fun getScheduledReminders(nowMillis: Long): List<PersonalMemoryEntity>

    @Query("SELECT * FROM personal_memories WHERE id = :id LIMIT 1")
    suspend fun getMemoryById(id: Long): PersonalMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: PersonalMemoryEntity): Long

    @Query("DELETE FROM personal_memories WHERE id = :id")
    suspend fun deleteMemory(id: Long)

    @Query("DELETE FROM personal_memories")
    suspend fun deleteAllMemories()
}

@Dao
interface CallSummaryDao {
    @Query("SELECT * FROM call_summaries ORDER BY timestamp DESC, id DESC")
    fun observeCallSummaries(): Flow<List<CallSummaryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSummary(summary: CallSummaryEntity): Long

    @Query("DELETE FROM call_summaries WHERE id = :id")
    suspend fun deleteSummary(id: Long)

    @Query("DELETE FROM call_summaries")
    suspend fun deleteAllSummaries()
}

@Database(
    entities = [
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        PersonalMemoryEntity::class,
        CallSummaryEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class RadhaDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun memoryDao(): MemoryDao
    abstract fun callSummaryDao(): CallSummaryDao

    companion object {
        @Volatile
        private var INSTANCE: RadhaDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `personal_memories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `content` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_summaries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER,
                        `callerLabel` TEXT NOT NULL,
                        `outcome` TEXT NOT NULL,
                        `purpose` TEXT NOT NULL,
                        `summaryText` TEXT NOT NULL,
                        `followUpAction` TEXT NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `personal_memories` ADD COLUMN `remindAtMillis` INTEGER DEFAULT NULL")
            }
        }

        fun getInstance(context: Context): RadhaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RadhaDatabase::class.java,
                    "radha_ai_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
