package com.example.control

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.call.RadhaAppGraph
import com.example.data.AssistantLanguage
import com.example.data.PersonalMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object ReminderTimeParser {

    private val RELATIVE_DIRECTIVE_REGEX = Regex(
        pattern = "^\\s*\\+?\\s*(\\d+)\\s*(s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val ISO_DATE_TIME_REGEX = Regex(
        pattern = "^\\s*(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[T\\s]+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?\\s*$"
    )
    private val CLOCK_ONLY_REGEX = Regex(
        pattern = "^\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val REMINDER_INTENT_REGEX = Regex(
        pattern = "(?:remind|reminder|remember|yaad|yad|याद|bata\\s*dena|बता\\s*देना|save\\s+kar\\s*(?:lo|lena)|सेव\\s+कर)",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val HALF_HOUR_REGEX = Regex(
        pattern = "(?:aadhe|adhe|half)\\s*(?:ghante|hour)|आधे\\s*घंटे",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val RELATIVE_NATURAL_REGEX = Regex(
        pattern = "(?:(?:in|after)\\s+)?(\\d+)\\s*(sec|secs|second|seconds|सेकंड|min|mins|minute|minutes|मिनट|hr|hrs|hour|hours|ghante|ghanta|घंटे|घंटा)(?:\\s*(?:baad|bad|me|mein|ke\\s*baad|बाद|में))?",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val CLOCK_NATURAL_REGEX = Regex(
        pattern = "(?:(?:at|@)\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?|baje|बजे)?|(\\d{1,2}):(\\d{2})\\s*(a\\.?m\\.?|p\\.?m\\.?|baje|बजे)?|(\\d{1,2})\\s*(a\\.?m\\.?|p\\.?m\\.?|baje|बजे))",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun parseDirectiveTime(
        timeSpec: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val trimmed = timeSpec.trim()
        if (trimmed.isEmpty()) return null

        RELATIVE_DIRECTIVE_REGEX.matchEntire(trimmed)?.let { match ->
            val value = match.groupValues[1].toLongOrNull() ?: return null
            val unit = match.groupValues[2].lowercase(Locale.ROOT)
            val deltaMillis = when {
                unit.startsWith("s") -> value * 1_000L
                unit.startsWith("m") -> value * 60_000L
                unit.startsWith("h") -> value * 3_600_000L
                unit.startsWith("d") -> value * 86_400_000L
                else -> return null
            }
            return (nowMillis + deltaMillis).coerceAtLeast(nowMillis + 5_000L)
        }

        ISO_DATE_TIME_REGEX.matchEntire(trimmed)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = (match.groupValues[2].toIntOrNull() ?: return null) - 1
            val day = match.groupValues[3].toIntOrNull() ?: return null
            val hour = match.groupValues[4].toIntOrNull() ?: 9
            val minute = match.groupValues[5].toIntOrNull() ?: 0
            val second = match.groupValues[6].toIntOrNull() ?: 0
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, second.coerceIn(0, 59))
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }

        CLOCK_ONLY_REGEX.matchEntire(trimmed)?.let { match ->
            val rawHour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val amPm = match.groupValues[3].replace(".", "").lowercase(Locale.ROOT)
            val hour24 = resolveHour24(rawHour, amPm, periodHint = "")
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, hour24)
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            return cal.timeInMillis
        }

        return extractReminderFromNaturalText(
            rawText = "remind me $trimmed",
            nowMillis = nowMillis,
            timeZone = timeZone
        )?.first
    }

    fun extractReminderFromNaturalText(
        rawText: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<Long, String>? {
        val text = rawText.trim()
        if (text.isEmpty() || !REMINDER_INTENT_REGEX.containsMatchIn(text)) {
            return null
        }

        // 1. Half-hour relative expression
        HALF_HOUR_REGEX.find(text)?.let { match ->
            val triggerAt = nowMillis + 30 * 60_000L
            val content = cleanReminderLabel(text, match.value)
            return triggerAt to content
        }

        // 2. Explicit relative duration (e.g., "10 min baad", "2 ghante baad", "in 15 minutes")
        RELATIVE_NATURAL_REGEX.find(text)?.let { match ->
            val amount = match.groupValues[1].toLongOrNull()
            val unit = match.groupValues[2].lowercase(Locale.ROOT)
            if (amount != null && amount > 0) {
                val deltaMillis = when {
                    unit.contains("sec") || unit.contains("सेकंड") -> amount * 1_000L
                    unit.contains("min") || unit.contains("मिनट") -> amount * 60_000L
                    unit.contains("h") || unit.contains("ghant") || unit.contains("घंट") -> amount * 3_600_000L
                    else -> 0L
                }
                if (deltaMillis > 0L) {
                    val triggerAt = nowMillis + deltaMillis
                    val content = cleanReminderLabel(text, match.value)
                    return triggerAt to content
                }
            }
        }

        // 3. Explicit clock time (e.g., "shaam 6 baje", "kal subah 8 baje", "at 7:30 pm")
        CLOCK_NATURAL_REGEX.find(text)?.let { match ->
            val rawHour = (match.groupValues[1].ifEmpty {
                match.groupValues[4].ifEmpty { match.groupValues[7] }
            }).toIntOrNull() ?: return null
            val minute = (match.groupValues[2].ifEmpty {
                match.groupValues[5]
            }).toIntOrNull() ?: 0
            val suffix = (match.groupValues[3].ifEmpty {
                match.groupValues[6].ifEmpty { match.groupValues[8] }
            }).replace(".", "").lowercase(Locale.ROOT)

            val lower = text.lowercase(Locale.ROOT)
            val dayOffset = when {
                lower.contains("parso") || text.contains("परसों") -> 2
                lower.contains("kal") || lower.contains("tomorrow") || text.contains("कल") -> 1
                else -> 0
            }
            val periodHint = when {
                lower.contains("subah") || lower.contains("morning") || text.contains("सुबह") -> "am"
                lower.contains("dopahar") || lower.contains("afternoon") || text.contains("दोपहर") -> "afternoon"
                lower.contains("shaam") || lower.contains("sham") || lower.contains("evening") || text.contains("शाम") -> "pm"
                lower.contains("raat") || lower.contains("night") || text.contains("रात") -> "pm"
                else -> ""
            }

            val hour24 = resolveHour24(rawHour, suffix, periodHint)
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                if (dayOffset > 0) {
                    add(Calendar.DAY_OF_YEAR, dayOffset)
                }
                set(Calendar.HOUR_OF_DAY, hour24)
                set(Calendar.MINUTE, minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (dayOffset == 0 && timeInMillis <= nowMillis) {
                    if (suffix != "am" && suffix != "pm" && periodHint.isEmpty() && hour24 in 1..11) {
                        add(Calendar.HOUR_OF_DAY, 12)
                        if (timeInMillis <= nowMillis) {
                            add(Calendar.DAY_OF_YEAR, 1)
                            set(Calendar.HOUR_OF_DAY, hour24)
                        }
                    } else {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
            }
            val content = cleanReminderLabel(text, match.value)
            return cal.timeInMillis to content
        }

        return null
    }

    private fun resolveHour24(rawHour: Int, amPmSuffix: String, periodHint: String): Int {
        val clamped = rawHour.coerceIn(0, 23)
        return when {
            amPmSuffix == "pm" -> if (clamped in 1..11) clamped + 12 else clamped
            amPmSuffix == "am" -> if (clamped == 12) 0 else clamped
            periodHint == "pm" -> if (clamped in 1..11) clamped + 12 else clamped
            periodHint == "afternoon" -> if (clamped in 1..7) clamped + 12 else clamped
            periodHint == "am" -> if (clamped == 12) 0 else clamped
            else -> clamped
        }
    }

    private fun cleanReminderLabel(rawText: String, timeSnippet: String): String {
        var cleaned = rawText
            .replace(timeSnippet, " ", ignoreCase = true)
            .replace(
                Regex("(?i)\\b(?:hey\\s+radha|radha|please|pls|mujhe|ko|ki|ke|ka|par|pe|mein|me|baad|aaj|kal|parso|tomorrow|today|subah|shaam|sham|raat|dopahar|morning|evening|night|afternoon)\\b"),
                " "
            )
            .replace(
                Regex("(?i)\\b(?:remind\\s+me(?:\\s+to|\\s+that)?|remember(?:\\s+that)?|yaad\\s+dila\\s*(?:dena|de|do|na)|yad\\s+dila\\s*(?:dena|de|do|na)|yaad\\s+rakh(?:na|o|iye)|save\\s+kar\\s*(?:lo|lena|do)|note\\s+kar\\s*(?:lo|lena))\\b"),
                " "
            )
            .replace(Regex("याद\\s+दिला\\s*(?:देना|दो|दें)?|याद\\s+रख(?:ना|ो|िए)|सेव\\s+कर\\s*(?:लो|लेना|दो)|आज|कल|परसों|सुबह|शाम|रात|दोपहर|मुझे|राधा"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', '!', '?', '।', '-', ':')
        if (cleaned.length < 3) {
            cleaned = rawText.trim()
        }
        return cleaned.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }
}

class ReminderScheduler(private val context: Context) {

    companion object {
        private const val TAG = "ReminderScheduler"
        const val CHANNEL_REMINDER_ID = "radha_reminders"
        const val EXTRA_MEMORY_ID = "extra_memory_id"
        const val EXTRA_REMINDER_TEXT = "extra_reminder_text"
        private const val REQUEST_CODE_BASE = 30_000
        private const val NOTIFICATION_ID_BASE = 5_000

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_REMINDER_ID,
                context.getString(R.string.reminder_notif_channel),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled personal memory and task reminders from RADHA AI"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }

        fun showReminderNotification(
            context: Context,
            memoryId: Long,
            content: String
        ) {
            val canPost = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            if (!canPost) return

            ensureChannel(context)

            val openAppIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID_BASE + (memoryId % 1000).toInt(),
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_REMINDER_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(context.getString(R.string.reminder_notif_title))
                .setContentText(content)
                .setStyle(NotificationCompat.BigTextStyle().bigText(content))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent)
                .build()

            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID_BASE + (memoryId % 1000).toInt(), notification)
        }

        fun formatScheduleTime(epochMillis: Long): String {
            val formatter = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
            return formatter.format(java.util.Date(epochMillis))
        }
    }

    private val appContext = context.applicationContext

    fun scheduleReminder(
        memoryId: Long,
        content: String,
        triggerAtMillis: Long
    ) {
        if (triggerAtMillis <= System.currentTimeMillis()) return
        ensureChannel(appContext)
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildPendingIntent(memoryId, content) ?: return

        try {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
            Log.d(TAG, "Scheduled reminder id=$memoryId at=${formatScheduleTime(triggerAtMillis)}")
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm restricted; using inexact allow-while-idle fallback", e)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule reminder id=$memoryId", e)
        }
    }

    fun cancelReminder(memoryId: Long) {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(appContext, ReminderBroadcastReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_BASE + (memoryId % 10_000).toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun reschedulePending(memories: List<PersonalMemory>) {
        val now = System.currentTimeMillis()
        memories.forEach { memory ->
            val dueAt = memory.remindAtMillis
            if (dueAt != null && dueAt > now && memory.id > 0L) {
                scheduleReminder(memory.id, memory.content, dueAt)
            }
        }
    }

    private fun buildPendingIntent(memoryId: Long, content: String): PendingIntent? {
        val intent = Intent(appContext, ReminderBroadcastReceiver::class.java).apply {
            putExtra(EXTRA_MEMORY_ID, memoryId)
            putExtra(EXTRA_REMINDER_TEXT, content)
        }
        return PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_BASE + (memoryId % 10_000).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class ReminderBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val memoryId = intent.getLongExtra(ReminderScheduler.EXTRA_MEMORY_ID, 0L)
        val reminderText = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_TEXT)
            ?.takeIf { it.isNotBlank() } ?: return

        ReminderScheduler.showReminderNotification(context, memoryId, reminderText)

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                withTimeoutOrNull(18_000L) {
                    RadhaAppGraph.ensureInitialized(context.applicationContext)
                    val settings = RadhaAppGraph.settingsRepository.settings.first()
                    val onCall = RadhaAppGraph.callAssistantCoordinator.liveCallState.value.isCallConversationActive
                    if (settings.autoSpeak && !onCall) {
                        val spoken = if (settings.language == AssistantLanguage.ENGLISH) {
                            "Hey ${settings.ownerName}, gentle reminder: $reminderText"
                        } else {
                            "${settings.ownerName}, याद दिला रही हूँ — $reminderText"
                        }
                        RadhaAppGraph.ttsManager.speakAndAwait(
                            text = spoken,
                            preferredLanguage = settings.language,
                            femalePreferred = settings.femaleVoicePreferred,
                            speechRate = settings.speechRate,
                            speechPitch = settings.speechPitch,
                            humanAiVoice = settings.humanAiVoiceEnabled,
                            voicePersona = settings.voicePersona
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w("ReminderReceiver", "Unable to speak reminder aloud", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
