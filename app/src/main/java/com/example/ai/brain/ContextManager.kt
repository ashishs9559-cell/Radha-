package com.example.ai.brain

import android.content.Context
import android.os.BatteryManager
import com.example.data.ChatMessage
import com.example.data.WeatherUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Manages short-term conversation context, environmental telemetry (time, date, weather, battery),
 * and multi-turn clarification state for [RadhaBrain].
 */
class ContextManager(
    private val context: Context? = null
) {

    @Volatile
    var pendingReminderDraft: PendingReminderDraft? = null
        private set

    fun setPendingReminderDraft(draft: PendingReminderDraft?) {
        pendingReminderDraft = draft
    }

    fun clearShortTermState() {
        pendingReminderDraft = null
    }

    fun buildLiveContext(
        weatherState: WeatherUiState = WeatherUiState.Loading,
        extraContext: String = ""
    ): String {
        val now = SimpleDateFormat("EEEE, dd MMM yyyy, hh:mm a", Locale.ENGLISH).format(Date())
        val weatherPart = when (weatherState) {
            is WeatherUiState.Ready ->
                ", Weather in ${weatherState.info.locationLabel}: ${weatherState.info.temperatureCelsius.roundToInt()}°C ${weatherState.info.conditionLabel}"
            else -> ""
        }
        val batteryPart = readBatteryLevel()?.let { ", Battery: $it%" }.orEmpty()
        val extraPart = if (extraContext.isNotBlank()) ", $extraContext" else ""
        return "Current time: $now$weatherPart$batteryPart$extraPart"
    }

    fun trimConversationWindow(history: List<ChatMessage>, maxTurns: Int = 10): List<ChatMessage> {
        return history.takeLast(maxTurns)
    }

    private fun readBatteryLevel(): Int? {
        val ctx = context ?: return null
        return try {
            val bm = ctx.getSystemService(BatteryManager::class.java) ?: return null
            bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
        } catch (_: Exception) {
            null
        }
    }
}
