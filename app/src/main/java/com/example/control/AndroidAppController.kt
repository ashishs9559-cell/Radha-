package com.example.control

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.net.toUri
import com.example.data.AppControlResult
import java.util.Locale

enum class VolumeDirection {
    UP,
    DOWN,
    MUTE,
    UNMUTE
}

sealed interface AppControlCommand {
    data class OpenApp(val appName: String) : AppControlCommand
    data object OpenRadhaApp : AppControlCommand
    data class OpenSettings(val section: String) : AppControlCommand
    data object OpenCamera : AppControlCommand
    data class FlashlightControl(val enable: Boolean) : AppControlCommand
    data class VolumeControl(val direction: VolumeDirection) : AppControlCommand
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

data class ConnectedAppStatus(
    val id: String,
    val displayName: String,
    val packageName: String,
    val installed: Boolean
)

object AppControlParser {

    private val TRAILING_PUNCTUATION_REGEX = Regex("[\\s.!?।,]+$")
    private val LEADING_WAKE_PREFIX_REGEX = Regex(
        pattern = "^\\s*(?:hey\\s+radha|ok\\s+radha|radha|हे\\s+राधा|राधा|please|कृपया)[\\s,.:-]+",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val COMPOUND_CONNECTOR_REGEX = Regex(
        pattern = "\\b(?:and\\s+(?:search|play|type|scroll|open|click|tap)|aur\\s+|karke\\s+|और\\s+|करके\\s+)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val FLASHLIGHT_ON_REGEX = Regex(
        pattern = "^\\s*(?:flashlight|torch|फ्लैशलाइट|टॉर्च)\\s*(?:on|enable|start|chalu|jalao|on\\s+karo|चालू|जलाओ)(?:\\s+(?:karo|kar\\s+do|करो|कीजिए))?\\s*$|^\\s*(?:turn\\s+on|switch\\s+on|enable)\\s+(?:the\\s+)?(?:flashlight|torch)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val FLASHLIGHT_OFF_REGEX = Regex(
        pattern = "^\\s*(?:flashlight|torch|फ्लैशलाइट|टॉर्च)\\s*(?:off|disable|stop|band|bujhao|off\\s+karo|बंद)(?:\\s+(?:karo|kar\\s+do|करो|कीजिए))?\\s*$|^\\s*(?:turn\\s+off|switch\\s+off|disable)\\s+(?:the\\s+)?(?:flashlight|torch)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val VOLUME_UP_REGEX = Regex(
        pattern = "^\\s*(?:(?:volume|sound|awaz|आवाज़|वॉल्यूम)\\s*(?:up|increase|badhao|badha\\s+do|tez\\s+karo|तेज़\\s+करो|बढ़ाओ)|(?:increase|raise|turn\\s+up)\\s+(?:the\\s+)?volume)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val VOLUME_DOWN_REGEX = Regex(
        pattern = "^\\s*(?:(?:volume|sound|awaz|आवाज़|वॉल्यूम)\\s*(?:down|decrease|lower|kam\\s+karo|ghatao|कम\\s+करो|घटाओ)|(?:decrease|lower|turn\\s+down)\\s+(?:the\\s+)?volume)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val VOLUME_MUTE_REGEX = Regex(
        pattern = "^\\s*(?:mute(?:\\s+(?:volume|sound|phone|karo))?|म्यूट\\s+करो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val VOLUME_UNMUTE_REGEX = Regex(
        pattern = "^\\s*(?:unmute(?:\\s+(?:volume|sound|phone|karo))?|अनम्यूट\\s+करो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val OPEN_PREFIX_REGEX = Regex(
        pattern = "^\\s*(?:open|launch|start|kholo|kholiye)\\s+(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val HINDI_OPEN_REGEX = Regex(
        pattern = "^\\s*(.+?)\\s*(?:खोलो|खोलिए|ओपन करो|चालू करो|चलाओ|kholo|kholiye|khol\\s+do|open\\s+karo|chalu\\s+karo|chalao)\\s*$",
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
        pattern = "^\\s*(?:dial|call|कॉल करो|डायल करो)\\s+([+\\d][\\d\\s-]{2,})\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SEARCH_REGEX = Regex(
        pattern = "^\\s*(?:google\\s+search|search\\s+(?:on\\s+google\\s+for|for)?|सर्च करो)\\s+(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun stripLeadingWakePrefix(rawInput: String): String {
        var cleaned = rawInput.trim().replace(TRAILING_PUNCTUATION_REGEX, "").trim()
        // Strip repeated wake/polite prefixes e.g., "Hey Radha please ..."
        repeat(2) {
            cleaned = cleaned.replace(LEADING_WAKE_PREFIX_REGEX, "").trim()
        }
        return cleaned
    }

    fun isCompoundScreenTask(rawInput: String): Boolean {
        val text = stripLeadingWakePrefix(rawInput)
        return COMPOUND_CONNECTOR_REGEX.containsMatchIn(text)
    }

    fun parseCommand(rawInput: String): AppControlCommand? {
        val text = stripLeadingWakePrefix(rawInput)
        if (text.isEmpty()) return null

        // Compound multi-step requests (e.g., "YouTube kholo aur latest songs search karke chalao")
        // are routed to ScreenAutomationCoordinator rather than ending after app launch.
        if (COMPOUND_CONNECTOR_REGEX.containsMatchIn(text)) {
            return null
        }

        if (FLASHLIGHT_ON_REGEX.matches(text)) {
            return AppControlCommand.FlashlightControl(enable = true)
        }
        if (FLASHLIGHT_OFF_REGEX.matches(text)) {
            return AppControlCommand.FlashlightControl(enable = false)
        }
        if (VOLUME_UP_REGEX.matches(text)) {
            return AppControlCommand.VolumeControl(VolumeDirection.UP)
        }
        if (VOLUME_DOWN_REGEX.matches(text)) {
            return AppControlCommand.VolumeControl(VolumeDirection.DOWN)
        }
        if (VOLUME_MUTE_REGEX.matches(text)) {
            return AppControlCommand.VolumeControl(VolumeDirection.MUTE)
        }
        if (VOLUME_UNMUTE_REGEX.matches(text)) {
            return AppControlCommand.VolumeControl(VolumeDirection.UNMUTE)
        }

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
                normalized == "radha" || normalized == "राधा" || normalized == "radha ai" ->
                    AppControlCommand.OpenRadhaApp
                normalized.contains("camera") || normalized.contains("कैमरा") ->
                    AppControlCommand.OpenCamera
                normalized.contains("wifi") || normalized.contains("wi-fi") || normalized.contains("वाईफाई") || normalized.contains("वाई-फाई") ->
                    AppControlCommand.OpenSettings("wifi")
                normalized.contains("bluetooth") || normalized.contains("ब्लूटूथ") ->
                    AppControlCommand.OpenSettings("bluetooth")
                normalized.contains("display") || normalized.contains("brightness") ->
                    AppControlCommand.OpenSettings("display")
                normalized.contains("sound") || normalized.contains("volume") ->
                    AppControlCommand.OpenSettings("sound")
                normalized.contains("accessibility") ->
                    AppControlCommand.OpenSettings("accessibility")
                normalized.contains("location") || normalized.contains("gps") ->
                    AppControlCommand.OpenSettings("location")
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
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "इंस्टाग्राम" to "com.instagram.android",
        "facebook" to "com.facebook.katana",
        "फेसबुक" to "com.facebook.katana",
        "telegram" to "org.telegram.messenger",
        "टेलीग्राम" to "org.telegram.messenger",
        "snapchat" to "com.snapchat.android",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "मैप्स" to "com.google.android.apps.maps",
        "chrome" to "com.android.chrome",
        "क्रोम" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "जीमेल" to "com.google.android.gm",
        "spotify" to "com.spotify.music",
        "स्पॉटीफाई" to "com.spotify.music",
        "calculator" to "com.google.android.calculator",
        "कैलकुलेटर" to "com.google.android.calculator",
        "calendar" to "com.google.android.calendar",
        "कैलेंडर" to "com.google.android.calendar",
        "clock" to "com.google.android.deskclock",
        "alarm" to "com.google.android.deskclock",
        "photos" to "com.google.android.apps.photos",
        "gallery" to "com.google.android.apps.photos",
        "गैलरी" to "com.google.android.apps.photos",
        "play store" to "com.android.vending",
        "प्ले स्टोर" to "com.android.vending",
        "paytm" to "net.one97.paytm",
        "phonepe" to "com.phonepe.app",
        "google pay" to "com.google.android.apps.nbu.paisa.user",
        "gpay" to "com.google.android.apps.nbu.paisa.user",
        "amazon" to "in.amazon.mShop.android.shopping",
        "flipkart" to "com.flipkart.android"
    )

    private val connectedAppsCatalog = listOf(
        Triple("youtube", "YouTube", "com.google.android.youtube"),
        Triple("whatsapp", "WhatsApp", "com.whatsapp"),
        Triple("instagram", "Instagram", "com.instagram.android"),
        Triple("chrome", "Chrome", "com.android.chrome"),
        Triple("maps", "Google Maps", "com.google.android.apps.maps"),
        Triple("spotify", "Spotify", "com.spotify.music"),
        Triple("gmail", "Gmail", "com.google.android.gm"),
        Triple("telegram", "Telegram", "org.telegram.messenger")
    )

    val quickActions: List<QuickAppAction> = listOf(
        QuickAppAction(
            id = "flashlight_on",
            title = "Torch ON",
            subtitle = "Turn flashlight on",
            command = AppControlCommand.FlashlightControl(true)
        ),
        QuickAppAction(
            id = "flashlight_off",
            title = "Torch OFF",
            subtitle = "Turn flashlight off",
            command = AppControlCommand.FlashlightControl(false)
        ),
        QuickAppAction(
            id = "volume_up",
            title = "Volume +",
            subtitle = "Increase media volume",
            command = AppControlCommand.VolumeControl(VolumeDirection.UP)
        ),
        QuickAppAction(
            id = "volume_down",
            title = "Volume -",
            subtitle = "Lower media volume",
            command = AppControlCommand.VolumeControl(VolumeDirection.DOWN)
        ),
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
            id = "instagram",
            title = "Instagram",
            subtitle = "Launch Instagram",
            command = AppControlCommand.OpenApp("Instagram")
        ),
        QuickAppAction(
            id = "timer_5m",
            title = "5m Timer",
            subtitle = "Set 5-minute timer",
            command = AppControlCommand.SetTimer(300, "RADHA 5m Timer")
        )
    )

    fun getConnectedAppStatuses(): List<ConnectedAppStatus> {
        val pm = appContext.packageManager
        return connectedAppsCatalog.map { (id, name, pkg) ->
            val installed = try {
                pm.getLaunchIntentForPackage(pkg) != null
            } catch (_: Exception) {
                false
            }
            ConnectedAppStatus(
                id = id,
                displayName = name,
                packageName = pkg,
                installed = installed
            )
        }
    }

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
            "FLASHLIGHT_ON" -> AppControlCommand.FlashlightControl(true)
            "FLASHLIGHT_OFF" -> AppControlCommand.FlashlightControl(false)
            "VOLUME_UP" -> AppControlCommand.VolumeControl(VolumeDirection.UP)
            "VOLUME_DOWN" -> AppControlCommand.VolumeControl(VolumeDirection.DOWN)
            "VOLUME_MUTE" -> AppControlCommand.VolumeControl(VolumeDirection.MUTE)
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

            is AppControlCommand.FlashlightControl -> setFlashlightTorch(command.enable)

            is AppControlCommand.VolumeControl -> adjustMediaVolume(command.direction)

            is AppControlCommand.OpenSettings -> {
                val action = when (command.section) {
                    "wifi" -> Settings.ACTION_WIFI_SETTINGS
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                    "display" -> Settings.ACTION_DISPLAY_SETTINGS
                    "sound" -> Settings.ACTION_SOUND_SETTINGS
                    "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
                    "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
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

            is AppControlCommand.OpenRadhaApp -> {
                val mainIntent = pmLaunchSelfIntent()
                if (mainIntent != null) {
                    launchIntent(
                        mainIntent,
                        successMessage = "RADHA ऐप खोल दिया गया है।",
                        failureMessage = "Could not open RADHA app."
                    )
                } else {
                    AppControlResult(
                        handled = true,
                        success = false,
                        feedbackMessage = "Could not open RADHA app."
                    )
                }
            }
        }
    }

    private fun setFlashlightTorch(enable: Boolean): AppControlResult {
        return try {
            val cameraManager = appContext.getSystemService(CameraManager::class.java)
                ?: return AppControlResult(
                    handled = true,
                    success = false,
                    feedbackMessage = "Camera flashlight hardware unavailable on this device."
                )
            val torchCameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (torchCameraId == null) {
                return AppControlResult(
                    handled = true,
                    success = false,
                    feedbackMessage = "इस डिवाइस में फ्लैशलाइट उपलब्ध नहीं है।"
                )
            }
            cameraManager.setTorchMode(torchCameraId, enable)
            AppControlResult(
                handled = true,
                success = true,
                feedbackMessage = if (enable) {
                    "फ्लैशलाइट ऑन कर दी गई है (Flashlight ON)."
                } else {
                    "फ्लैशलाइट बंद कर दी गई है (Flashlight OFF)."
                }
            )
        } catch (e: Exception) {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = e.localizedMessage ?: "Flashlight control unavailable right now."
            )
        }
    }

    private fun adjustMediaVolume(direction: VolumeDirection): AppControlResult {
        return try {
            val audioManager = appContext.getSystemService(AudioManager::class.java)
                ?: return AppControlResult(
                    handled = true,
                    success = false,
                    feedbackMessage = "Audio service unavailable."
                )
            val adjustFlag = when (direction) {
                VolumeDirection.UP -> AudioManager.ADJUST_RAISE
                VolumeDirection.DOWN -> AudioManager.ADJUST_LOWER
                VolumeDirection.MUTE -> AudioManager.ADJUST_MUTE
                VolumeDirection.UNMUTE -> AudioManager.ADJUST_UNMUTE
            }
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                adjustFlag,
                AudioManager.FLAG_SHOW_UI
            )
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val pct = (current * 100) / max
            val msg = when (direction) {
                VolumeDirection.UP -> "मीडिया वॉल्यूम बढ़ा दिया गया है ($pct%)."
                VolumeDirection.DOWN -> "मीडिया वॉल्यूम कम कर दिया गया है ($pct%)."
                VolumeDirection.MUTE -> "मीडिया वॉल्यूम म्यूट कर दिया गया है।"
                VolumeDirection.UNMUTE -> "मीडिया वॉल्यूम अनम्यूट कर दिया गया है ($pct%)."
            }
            AppControlResult(
                handled = true,
                success = true,
                feedbackMessage = msg
            )
        } catch (e: Exception) {
            AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = e.localizedMessage ?: "Unable to adjust volume."
            )
        }
    }

    private fun pmLaunchSelfIntent(): Intent? =
        appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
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
        if (key == "contacts" || key == "contact" || key == "कॉन्टैक्ट्स") {
            return launchIntent(
                Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
                successMessage = "Contacts खोल दिया है।",
                failureMessage = "Contacts app is unavailable."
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
