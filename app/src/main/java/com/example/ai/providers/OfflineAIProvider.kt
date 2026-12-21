package com.example.ai.providers

import android.content.Context
import android.os.BatteryManager
import com.example.control.ReminderScheduler
import com.example.data.AssistantLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Honest on-device offline intelligence fallback. Handles local time/date, battery level,
 * saved memories, upcoming reminders, greetings, and transparent offline capability guidance
 * when cloud connectivity or providers are unavailable.
 */
class OfflineAIProvider(
    private val context: Context? = null
) : AIProvider {

    override val providerId: String = "radha_offline_local"
    override val isOnlineRequired: Boolean = false

    override fun isAvailable(): Boolean = true

    override fun streamReply(request: AIRequest): Flow<String> = flow {
        emit(buildOfflineResponse(request))
    }

    fun buildOfflineResponse(request: AIRequest): String {
        val text = request.userMessage.trim()
        val lower = text.lowercase(Locale.ROOT)
        val owner = request.ownerName.ifBlank { "Ashish" }
        val preferEnglish = request.preferredLanguage == AssistantLanguage.ENGLISH ||
            (request.preferredLanguage == AssistantLanguage.AUTO &&
                !text.contains(Regex("[\\u0900-\\u097F]")) &&
                !lower.contains("kya") && !lower.contains("baje") && !lower.contains("kaun") &&
                !lower.contains("kitn") && !lower.contains("hai") && !lower.contains("bat") &&
                !lower.contains("kaise") && !lower.contains("yaad"))

        // 0. Quick math solver works 100% offline
        com.example.ai.brain.LocalInstantBrain.solveQuickMath(text)?.let { (expr, value) ->
            return if (preferEnglish) {
                "$expr equals $value, $owner."
            } else {
                "$expr का जवाब $value है, $owner।"
            }
        }

        // 1. Time / Date queries
        if (lower.contains("time") || lower.contains("samay") || lower.contains("baje") ||
            text.contains("समय") || text.contains("टाइम") || text.contains("बजे")
        ) {
            val nowTime = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date())
            return if (preferEnglish) {
                "$owner, it's $nowTime right now."
            } else {
                "$owner, अभी $nowTime हो रहे हैं।"
            }
        }
        if (lower.contains("date") || lower.contains("today") || lower.contains("tarikh") ||
            text.contains("तारीख") || text.contains("दिन")
        ) {
            val nowDate = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.ENGLISH).format(Date())
            return if (preferEnglish) {
                "Today is $nowDate, $owner."
            } else {
                "$owner, आज $nowDate है।"
            }
        }

        // 1.5 Cached weather from liveContext
        if (lower.contains("weather") || lower.contains("mausam") || lower.contains("temperature") ||
            text.contains("मौसम") || text.contains("तापमान")
        ) {
            val weatherSnippet = Regex("Weather in [^,]+").find(request.liveContext)?.value
            if (weatherSnippet != null) {
                return if (preferEnglish) {
                    "Last known update: $weatherSnippet, $owner."
                } else {
                    "$owner, आखिरी मौसम अपडेट: $weatherSnippet।"
                }
            }
        }

        // 2. Battery query
        if (lower.contains("battery") || text.contains("बैटरी")) {
            val level = readBatteryPercentage()
            return if (level != null) {
                if (preferEnglish) {
                    "Your phone battery is at $level%, $owner."
                } else {
                    "$owner, आपके फ़ोन की बैटरी अभी $level% है।"
                }
            } else {
                if (preferEnglish) {
                    "I can check battery status on a physical Android device."
                } else {
                    "मैं इस डिवाइस पर बैटरी स्टेटस अभी पढ़ नहीं पा रही हूँ।"
                }
            }
        }

        // 3. Saved memories / reminders query
        if (lower.contains("memory") || lower.contains("memories") || lower.contains("reminder") ||
            lower.contains("yaad") || lower.contains("yad") || text.contains("याद") || text.contains("मेमोरी")
        ) {
            val memories = request.memories
            if (memories.isEmpty()) {
                return if (preferEnglish) {
                    "You don't have any saved memories or reminders yet, $owner. Tell me anytime to save one!"
                } else {
                    "$owner, अभी कोई मेमोरी या रिमाइंडर सेव नहीं है। आप बोलें तो मैं अभी सेव कर दूँगी!"
                }
            }
            val topList = memories.take(3).joinToString("; ") { mem ->
                val due = mem.remindAtMillis?.let { " (${ReminderScheduler.formatScheduleTime(it)})" }.orEmpty()
                "${mem.content}$due"
            }
            return if (preferEnglish) {
                "Here is what I have saved for you: $topList."
            } else {
                "$owner, आपकी सेव की गई बातें ये हैं: $topList।"
            }
        }

        // 4. Warm greetings
        if (lower.matches(Regex("^(?:hi|hello|hey|namaste|namaskar|good\\s+(?:morning|afternoon|evening|night)|radha|hey\\s+radha)[!.?\\s]*$")) ||
            text.contains("नमस्ते") || text.contains("कैसी हो") || lower.contains("how are you")
        ) {
            return if (preferEnglish) {
                "Hi $owner! I'm right here with you. Online AI is offline right now, so I can still run your apps, timers, alarms, reminders, quick math, and local memories."
            } else {
                "नमस्ते $owner! मैं यहीं हूँ। अभी इंटरनेट उपलब्ध नहीं है, लेकिन मैं आपके ऐप्स, अलार्म, टाइमर, गणित, मेमोरी और रिमाइंडर ऑफ़लाइन भी संभाल सकती हूँ!"
            }
        }

        // 5. Honest offline fallback for open-ended reasoning
        return if (preferEnglish) {
            "I'm in offline mode right now, $owner, so deep cloud answers aren't available. You can still ask me to open apps, solve quick math, set alarms or timers, check time or battery, and save memories or reminders locally."
        } else {
            "$owner, अभी इंटरनेट उपलब्ध नहीं है इसलिए मैं ऑफ़लाइन मोड में हूँ। आप मुझसे ऐप्स खोलने, हिसाब लगाने, अलार्म या टाइमर लगाने, समय या बैटरी पूछने, और मेमोरी या रिमाइंडर सेव करने के लिए कह सकते हैं।"
        }
    }

    private fun readBatteryPercentage(): Int? {
        val ctx = context ?: return null
        val manager = ctx.getSystemService(BatteryManager::class.java) ?: return null
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return level.takeIf { it in 0..100 }
    }
}
