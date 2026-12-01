package com.example.control

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.net.toUri
import com.example.data.AppControlResult
import java.util.Locale

sealed interface AppControlCommand {
    data class OpenApp(val appName: String) : AppControlCommand
    data class OpenSettings(val section: String) : AppControlCommand
    data object OpenCamera : AppControlCommand
    data class DialNumber(val phoneNumber: String) : AppControlCommand
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : AppControlCommand
    data class SetTimer(val seconds: Int, val label: String) : AppControlCommand
    data class WebSearch(val query: String) : AppControlCommand
}

data class QuickAppAction(
    val id: String,
    val title: String,
    val subtitle: String,
    val command: AppControlCommand
)

object AppControlParser {

    private val OPEN_PREFIX_REGEX = Regex(
        pattern = "^\\s*(?:please\\s+|radha\\s+|hey\\s+radha\\s+)?(?:open|launch|start)\\s+(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val HINDI_OPEN_REGEX = Regex(
        pattern = "^\\s*(.+?)\\s*(?:खोलो|खोलिए|ओपन करो|चालू करो|चलाओ)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val ALARM_REGEX = Regex(
        pattern = "(?:alarm|अलार्म).*?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|बजे)?",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val TIMER_REGEX = Regex(
        pattern = "(?:timer|टाइमर).*?(\\d+)\\s*(sec|second|seconds|min|minute|minutes|hour|hours|सेकंड|मिनट|घंटे?)",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val DIAL_REGEX = Regex(
        pattern = "^\\s*(?:please\\s+)?(?:dial|call|कॉल करो|डायल करो)\\s+([+\\d][\\d\\s-]{2,})\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SEARCH_REGEX = Regex(
        pattern = "^\\s*(?:google\\s+search|search\\s+(?:on\\s+google\\s+for|for)?|सर्च करो)\\s+(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun parseCommand(rawInput: String): AppControlCommand? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null

        DIAL_REGEX.matchEntire(text)?.let { match ->
            val digits = match.groupValues[1].replace(Regex("[^+\\d]"), "")
            if (digits.length >= 3) {
                return AppControlCommand.DialNumber(digits)
            }
        }

        if (text.contains("alarm", ignoreCase = true) || text.contains("अलार्म")) {
            ALARM_REGEX.find(text)?.let { match ->
                var hour = match.groupValues[1].toIntOrNull() ?: return@let
                val minute = match.groupValues[2].toIntOrNull() ?: 0
                val amPm = match.groupValues[3].lowercase(Locale.ROOT)
                if (amPm == "pm" && hour in 1..11) hour += 12
                if (amPm == "am" && hour == 12) hour = 0
                if (hour in 0..23 && minute in 0..59) {
                    return AppControlCommand.SetAlarm(hour, minute, "RADHA Alarm")
                }
            }
        }

        if (text.contains("timer", ignoreCase = true) || text.contains("टाइमर")) {
            TIMER_REGEX.find(text)?.let { match ->
                val amount = match.groupValues[1].toIntOrNull() ?: return@let
                val unit = match.groupValues[2].lowercase(Locale.ROOT)
                val seconds = when {
                    unit.startsWith("min") || unit.contains("मिनट") -> amount * 60
                    unit.startsWith("hour") || unit.contains("घंट") -> amount * 3600
                    else -> amount
                }
                if (seconds > 0) {
                    return AppControlCommand.SetTimer(seconds, "RADHA Timer")
                }
            }
        }

        SEARCH_REGEX.matchEntire(text)?.let { match ->
            val query = match.groupValues[1].trim()
            if (query.isNotEmpty()) {
                return AppControlCommand.WebSearch(query)
            }
        }

        val openTarget = OPEN_PREFIX_REGEX.matchEntire(text)?.groupValues?.getOrNull(1)?.trim()
            ?: HINDI_OPEN_REGEX.matchEntire(text)?.groupValues?.getOrNull(1)?.trim()

        if (!openTarget.isNullOrBlank()) {
            val normalized = openTarget.lowercase(Locale.ROOT)
                .removeSuffix("app")
                .removeSuffix("ऐप")
                .trim()
            return when {
                normalized.contains("camera") || normalized.contains("कैमरा") ->
                    AppControlCommand.OpenCamera
                normalized.contains("wifi") || normalized.contains("wi-fi") || normalized.contains("वाईफाई") ->
                    AppControlCommand.OpenSettings("wifi")
                normalized.contains("bluetooth") || normalized.contains("ब्लूटूथ") ->
                    AppControlCommand.OpenSettings("bluetooth")
                normalized.contains("display") || normalized.contains("brightness") ->
                    AppControlCommand.OpenSettings("display")
                normalized.contains("sound") || normalized.contains("volume") ->
                    AppControlCommand.OpenSettings("sound")
                normalized == "settings" || normalized == "setting" || normalized == "सेटिंग्स" ->
                    AppControlCommand.OpenSettings("main")
                normalized.length in 2..40 &&
                    !normalized.contains("chat") &&
                    !normalized.contains("history") &&
                    !normalized.contains("memory") ->
                    AppControlCommand.OpenApp(openTarget)
                else -> null
            }
        }

        return null
    }
}

class AndroidAppController(private val context: Context) {

    private val appContext = context.applicationContext

    private val knownPackages = mapOf(
        "whatsapp" to "com.whatsapp",
        "व्हाट्सएप" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "यूट्यूब" to "com.google.android.youtube",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "मैप्स" to "com.google.android.apps.maps",
        "chrome" to "com.android.chrome",
        "क्रोम" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "जीमेल" to "com.google.android.gm",
        "spotify" to "com.spotify.music",
        "calculator" to "com.google.android.calculator",
        "कैलकुलेटर" to "com.google.android.calculator",
        "calendar" to "com.google.android.calendar",
        "कैलेंडर" to "com.google.android.calendar",
        "play store" to "com.android.vending",
        "प्ले स्टोर" to "com.android.vending"
    )

    val quickActions: List<QuickAppAction> = listOf(
        QuickAppAction(
            id = "camera",
            title = "Camera",
            subtitle = "Open camera",
            command = AppControlCommand.OpenCamera
        ),
        QuickAppAction(
            id = "wifi",
            title = "Wi-Fi",
            subtitle = "Wi-Fi settings",
            command = AppControlCommand.OpenSettings("wifi")
        ),
        QuickAppAction(
            id = "bluetooth",
            title = "Bluetooth",
            subtitle = "Bluetooth settings",
            command = AppControlCommand.OpenSettings("bluetooth")
        ),
        QuickAppAction(
            id = "settings",
            title = "Settings",
            subtitle = "System settings",
            command = AppControlCommand.OpenSettings("main")
        ),
        QuickAppAction(
            id = "whatsapp",
            title = "WhatsApp",
            subtitle = "Launch WhatsApp",
            command = AppControlCommand.OpenApp("WhatsApp")
        ),
        QuickAppAction(
            id = "youtube",
            title = "YouTube",
            subtitle = "Launch YouTube",
            command = AppControlCommand.OpenApp("YouTube")
        ),
        QuickAppAction(
            id = "maps",
            title = "Maps",
            subtitle = "Open Google Maps",
            command = AppControlCommand.OpenApp("Maps")
        ),
        QuickAppAction(
            id = "timer_5m",
            title = "5m Timer",
            subtitle = "Set 5-minute timer",
            command = AppControlCommand.SetTimer(300, "RADHA 5m Timer")
        )
    )

    fun tryHandleDirectCommand(rawInput: String): AppControlResult? {
        val cmd = AppControlParser.parseCommand(rawInput) ?: return null
        return executeCommand(cmd)
    }

    fun executeActionTag(actionType: String, target: String): AppControlResult {
        val cleanType = actionType.trim().uppercase(Locale.ROOT)
        val cleanTarget = target.trim()
        val command = when (cleanType) {
            "OPEN_APP" -> AppControlCommand.OpenApp(cleanTarget)
            "OPEN_SETTINGS" -> AppControlCommand.OpenSettings(cleanTarget.lowercase(Locale.ROOT))
            "OPEN_CAMERA" -> AppControlCommand.OpenCamera
            "DIAL" -> AppControlCommand.DialNumber(cleanTarget)
            "WEB_SEARCH" -> AppControlCommand.WebSearch(cleanTarget)
            "SET_TIMER" -> {
                val secs = cleanTarget.toIntOrNull() ?: 300
                AppControlCommand.SetTimer(secs, "RADHA Timer")
            }
            "SET_ALARM" -> {
                val parts = cleanTarget.split(":")
                val hr = parts.getOrNull(0)?.toIntOrNull() ?: 7
                val min = parts.getOrNull(1)?.toIntOrNull() ?: 0
                AppControlCommand.SetAlarm(hr.coerceIn(0, 23), min.coerceIn(0, 59), "RADHA Alarm")
            }
            else -> return AppControlResult(
                handled = false,
                success = false,
                feedbackMessage = "Unsupported action: $actionType"
            )
        }
        return executeCommand(command)
    }

    fun executeCommand(command: AppControlCommand): AppControlResult {
        return when (command) {
            is AppControlCommand.OpenCamera -> {
                launchIntent(
                    Intent(MediaStore.ACTION_IMAGE_CAPTURE),
                    successMessage = "कैमरा खोल दिया गया है (Opened Camera).",
                    failureMessage = "Camera app could not be opened on this device."
                )
            }

            is AppControlCommand.OpenSettings -> {
                val action = when (command.section) {
                    "wifi" -> Settings.ACTION_WIFI_SETTINGS
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                    "display" -> Settings.ACTION_DISPLAY_SETTINGS
                    "sound" -> Settings.ACTION_SOUND_SETTINGS
                    else -> Settings.ACTION_SETTINGS
                }
                launchIntent(
                    Intent(action),
                    successMessage = "Settings (${command.section}) खोल दिया गया है।",
                    failureMessage = "Could not open ${command.section} settings."
                )
            }

            is AppControlCommand.DialNumber -> {
                launchIntent(
                    Intent(Intent.ACTION_DIAL, "tel:${command.phoneNumber}".toUri()),
                    successMessage = "Dialer में ${command.phoneNumber} तैयार है।",
                    failureMessage = "Phone dialer is unavailable on this device."
                )
            }

            is AppControlCommand.SetAlarm -> {
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, command.hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, command.minute)
                    putExtra(AlarmClock.EXTRA_MESSAGE, command.label)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
                val formatted = String.format(Locale.US, "%02d:%02d", command.hour, command.minute)
                launchIntent(
                    intent,
                    successMessage = "$formatted का अलार्म सेट करने के लिए Clock खोल दिया है।",
                    failureMessage = "No Clock/Alarm app found to set the alarm."
                )
            }

            is AppControlCommand.SetTimer -> {
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, command.seconds)
                    putExtra(AlarmClock.EXTRA_MESSAGE, command.label)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
                launchIntent(
                    intent,
                    successMessage = "${command.seconds} सेकंड का टाइमर सेट करने के लिए Clock खोल दिया है।",
                    failureMessage = "No Clock/Timer app found on this device."
                )
            }

            is AppControlCommand.WebSearch -> {
                val uri = "https://www.google.com/search?q=${Uri.encode(command.query)}".toUri()
                launchIntent(
                    Intent(Intent.ACTION_VIEW, uri),
                    successMessage = "\"${command.query}\" के लिए Google सर्च खोल दिया है।",
                    failureMessage = "No web browser found to run search."
                )
            }

            is AppControlCommand.OpenApp -> launchAppByName(command.appName)
        }
    }

    private fun launchAppByName(rawName: String): AppControlResult {
        val cleaned = rawName.trim()
        val key = cleaned.lowercase(Locale.ROOT)
        val pm = appContext.packageManager

        // Special system shortcuts
        if (key == "dialer" || key == "phone" || key == "फोन") {
            return launchIntent(
                Intent(Intent.ACTION_DIAL),
                successMessage = "Phone Dialer खोल दिया है।",
                failureMessage = "Phone app is unavailable."
            )
        }
        if (key == "messages" || key == "sms" || key == "मैसेज") {
            return launchIntent(
                Intent(Intent.ACTION_SENDTO, "smsto:".toUri()),
                successMessage = "Messages खोल दिया है।",
                failureMessage = "Messages app is unavailable."
            )
        }

        // 1. Direct known package lookup
        knownPackages[key]?.let { pkg ->
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                return launchIntent(
                    launchIntent,
                    successMessage = "$cleaned खोल दिया गया है।",
                    failureMessage = "$cleaned is not installed on this device."
                )
            }
        }

        // 2. Launcher activity label match among queryable apps
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val activities = try {
            pm.queryIntentActivities(mainIntent, PackageManager.MATCH_DEFAULT_ONLY)
        } catch (_: Exception) {
            emptyList()
        }
        val matched = activities.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase(Locale.ROOT)
            label == key || label.contains(key)
        }
        if (matched != null) {
            val pkg = matched.activityInfo.packageName
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                val displayName = matched.loadLabel(pm).toString()
                return launchIntent(
                    launchIntent,
                    successMessage = "$displayName खोल दिया गया है।",
                    failureMessage = "Could not launch $displayName."
                )
            }
        }

        return AppControlResult(
            handled = true,
            success = false,
            feedbackMessage = "$cleaned ऐप इस डिवाइस पर उपलब्ध नहीं है या सिस्टम द्वारा लॉन्च नहीं किया जा सका।"
        )
    }

    private fun launchIntent(
        intent: Intent,
        successMessage: String,
        failureMessage: String
    ): AppControlResult {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            AppControlResult(
                handled = true,
                success = true,
                feedbackMessage = successMessage
            )
        } catch (_: ActivityNotFoundException) {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = failureMessage
            )
        } catch (_: SecurityException) {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = failureMessage
            )
        } catch (e: Exception) {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = e.localizedMessage ?: failureMessage
            )
        }
    }
}
