package com.example.control

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.example.ai.RadhaAiService
import com.example.data.AppControlResult
import com.example.data.AssistantLanguage
import kotlinx.coroutines.delay
import java.util.Locale

sealed interface ScreenCommand {
    data object NavigateBack : ScreenCommand
    data object NavigateHome : ScreenCommand
    data object OpenRecents : ScreenCommand
    data object OpenNotifications : ScreenCommand
    data object OpenQuickSettings : ScreenCommand
    data object LockScreen : ScreenCommand
    data object TakeScreenshot : ScreenCommand
    data object ToggleSplitScreen : ScreenCommand
    data class Scroll(val up: Boolean) : ScreenCommand
    data class TapTarget(val target: String) : ScreenCommand
    data class EnterText(val text: String, val submit: Boolean) : ScreenCommand
    data object DescribeScreen : ScreenCommand
    data class OpenAndSearchPlay(
        val appName: String,
        val query: String,
        val autoPlayFirst: Boolean
    ) : ScreenCommand
}

object ScreenCommandParser {

    private val BACK_REGEX = Regex(
        pattern = "^\\s*(?:go\\s+back|navigate\\s+back|back\\s+(?:karo|jao|button)|piche\\s+(?:jao|karo)|पीछे\\s+(?:जाओ|करो)|वापस\\s+(?:जाओ|करो)|बैक\\s+(?:जाओ|करो))\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val HOME_REGEX = Regex(
        pattern = "^\\s*(?:go\\s+(?:to\\s+)?home(?:\\s+screen)?|home\\s+screen\\s+(?:par\\s+jao|kholo)|होम\\s+स्क्रीन(?:\\s+पर\\s+जाओ)?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val RECENTS_REGEX = Regex(
        pattern = "^\\s*(?:(?:open|show)\\s+(?:recents?|recent\\s+apps?)|recent\\s+apps?\\s*(?:kholo|dikhao)|रीसेंट\\s+ऐप्स?\\s*(?:खोलो|दिखाओ))\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val NOTIFICATIONS_REGEX = Regex(
        pattern = "^\\s*(?:(?:open|show)\\s+notifications?|notification\\s*(?:panel|shade)?\\s*(?:kholo|dikhao)|नोटिफिकेशन\\s*(?:पैनल\\s*)?(?:खोलो|दिखाओ))\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val QUICK_SETTINGS_REGEX = Regex(
        pattern = "^\\s*(?:(?:open|show)\\s+quick\\s+settings?|control\\s+center\\s*(?:kholo|open\\s+karo)|क्विक\\s+सेटिंग्स\\s*(?:खोलो|दिखाओ))\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val LOCK_SCREEN_REGEX = Regex(
        pattern = "^\\s*(?:lock\\s+(?:the\\s+)?(?:phone|screen|device)|(?:phone|screen)\\s+lock\\s+(?:karo|kar\\s+do)|(?:फ़ोन|फोन|स्क्रीन)\\s+लॉक\\s+(?:करो|कर\\s+दो))\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SCREENSHOT_REGEX = Regex(
        pattern = "^\\s*(?:take\\s+(?:a\\s+)?screenshot|capture\\s+screen|screenshot\\s+(?:lo|le\\s+lo|kheecho|khicho)|स्क्रीनशॉट\\s+(?:लो|ले\\s+लो|खींचो))\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SPLIT_SCREEN_REGEX = Regex(
        pattern = "^\\s*(?:split\\s+screen(?:\\s+(?:on|kholo|karo))?|स्प्लिट\\s+स्क्रीन\\s*(?:खोलो|चालू\\s+करो)?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SCROLL_DOWN_REGEX = Regex(
        pattern = "^\\s*(?:scroll\\s+down|niche\\s+scroll(?:\\s+karo)?|scroll\\s+niche|नीचे\\s+स्क्रॉल(?:\\s+करो)?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SCROLL_UP_REGEX = Regex(
        pattern = "^\\s*(?:scroll\\s+up|upar\\s+scroll(?:\\s+karo)?|scroll\\s+upar|ऊपर\\s+स्क्रॉल(?:\\s+करो)?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val DESCRIBE_SCREEN_REGEX = Regex(
        pattern = "^\\s*(?:what(?:'s|\\s+is)\\s+on\\s+(?:my\\s+|the\\s+)?screen|read\\s+(?:the\\s+)?screen|describe\\s+(?:the\\s+)?screen|screen\\s+(?:par|pe)\\s+kya\\s+hai|स्क्रीन\\s+(?:पर|पे)\\s+क्या\\s+है|स्क्रीन\\s+पढ़ो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val TAP_PREFIX_REGEX = Regex(
        pattern = "^\\s*(?:tap|click|press|select|dabao)\\s+(?:on\\s+)?(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val TAP_SUFFIX_REGEX = Regex(
        pattern = "^\\s*(.+?)\\s+(?:par|pe|को|पर)\\s+(?:tap|click|dabao|टैप\\s+करो|क्लिक\\s+करो|दबाओ)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val TYPE_PREFIX_REGEX = Regex(
        pattern = "^\\s*(?:type|enter|write)\\s+[\"']?(.+?)[\"']?\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val TYPE_SUFFIX_REGEX = Regex(
        pattern = "^\\s*[\"']?(.+?)[\"']?\\s+(?:type\\s+karo|likho|टाइप\\s+करो|लिखो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    // Multi-step e.g. "YouTube kholo aur latest songs search karke chalao"
    private val COMPOUND_YOUTUBE_OR_APP_SEARCH_PLAY = Regex(
        pattern = "^\\s*(?:open\\s+)?(youtube|spotify|chrome|instagram|play\\s+store|amazon|flipkart|यूट्यूब|स्पॉटीफाई|क्रोम)\\s+(?:kholo|kholiye|open\\s+karo|open|par|pe|on|खोलो)?\\s*(?:aur|and|,)?\\s*(.+?)\\s*(?:search\\s+(?:karke|and)?\\s*(?:chalao|play(?:\\s+karo)?)|search\\s+karo|play\\s+karo|chalao|चलाओ|सर्च\\s+करके\\s+चलाओ|सर्च\\s+करो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val DIRECT_PLAY_ON_YOUTUBE = Regex(
        pattern = "^\\s*play\\s+(.+?)\\s+on\\s+(youtube|spotify)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun parseCommand(rawInput: String): ScreenCommand? {
        val text = AppControlParser.stripLeadingWakePrefix(rawInput)
        if (text.isBlank()) return null

        if (BACK_REGEX.matches(text)) return ScreenCommand.NavigateBack
        if (HOME_REGEX.matches(text)) return ScreenCommand.NavigateHome
        if (RECENTS_REGEX.matches(text)) return ScreenCommand.OpenRecents
        if (NOTIFICATIONS_REGEX.matches(text)) return ScreenCommand.OpenNotifications
        if (QUICK_SETTINGS_REGEX.matches(text)) return ScreenCommand.OpenQuickSettings
        if (LOCK_SCREEN_REGEX.matches(text)) return ScreenCommand.LockScreen
        if (SCREENSHOT_REGEX.matches(text)) return ScreenCommand.TakeScreenshot
        if (SPLIT_SCREEN_REGEX.matches(text)) return ScreenCommand.ToggleSplitScreen
        if (SCROLL_DOWN_REGEX.matches(text)) return ScreenCommand.Scroll(up = false)
        if (SCROLL_UP_REGEX.matches(text)) return ScreenCommand.Scroll(up = true)
        if (DESCRIBE_SCREEN_REGEX.matches(text)) return ScreenCommand.DescribeScreen

        DIRECT_PLAY_ON_YOUTUBE.matchEntire(text)?.let { m ->
            val query = m.groupValues[1].trim()
            val app = m.groupValues[2].trim()
            if (query.isNotBlank()) {
                return ScreenCommand.OpenAndSearchPlay(
                    appName = app,
                    query = query,
                    autoPlayFirst = true
                )
            }
        }

        COMPOUND_YOUTUBE_OR_APP_SEARCH_PLAY.matchEntire(text)?.let { m ->
            val appRaw = m.groupValues[1].trim()
            val appName = when {
                appRaw.contains("यूट्यूब") || appRaw.equals("youtube", ignoreCase = true) -> "YouTube"
                appRaw.contains("स्पॉटीफाई") || appRaw.equals("spotify", ignoreCase = true) -> "Spotify"
                appRaw.contains("क्रोम") || appRaw.equals("chrome", ignoreCase = true) -> "Chrome"
                appRaw.equals("instagram", ignoreCase = true) -> "Instagram"
                appRaw.contains("play", ignoreCase = true) -> "Play Store"
                appRaw.equals("amazon", ignoreCase = true) -> "Amazon"
                appRaw.equals("flipkart", ignoreCase = true) -> "Flipkart"
                else -> appRaw
            }
            val query = m.groupValues[2].trim()
                .removePrefix("search")
                .removePrefix("for")
                .trim()
            val wantsPlay = text.contains("chalao", ignoreCase = true) ||
                text.contains("play", ignoreCase = true) ||
                text.contains("चलाओ")
            if (query.isNotBlank()) {
                return ScreenCommand.OpenAndSearchPlay(
                    appName = appName,
                    query = query,
                    autoPlayFirst = wantsPlay
                )
            }
        }

        TAP_PREFIX_REGEX.matchEntire(text)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.length in 1..60) return ScreenCommand.TapTarget(target)
        }
        TAP_SUFFIX_REGEX.matchEntire(text)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.length in 1..60) return ScreenCommand.TapTarget(target)
        }

        TYPE_PREFIX_REGEX.matchEntire(text)?.let { m ->
            val value = m.groupValues[1].trim()
            if (value.isNotEmpty()) return ScreenCommand.EnterText(value, submit = false)
        }
        TYPE_SUFFIX_REGEX.matchEntire(text)?.let { m ->
            val value = m.groupValues[1].trim()
            if (value.isNotEmpty()) return ScreenCommand.EnterText(value, submit = false)
        }

        return null
    }
}

@Suppress("unused")
class ScreenAutomationCoordinator(
    private val context: Context,
    private val appController: AndroidAppController,
    private val aiService: RadhaAiService
) {

    companion object {
        private const val TAG = "ScreenAutomation"
    }

    fun isAccessibilityEnabled(): Boolean = RadhaAccessibilityService.isServiceEnabled(context)

    suspend fun tryHandleScreenCommand(
        rawInput: String,
        preferredLanguage: AssistantLanguage = AssistantLanguage.AUTO
    ): AppControlResult? {
        val command = ScreenCommandParser.parseCommand(rawInput) ?: return null

        return when (command) {
            is ScreenCommand.OpenAndSearchPlay -> executeOpenAndSearchPlay(command, preferredLanguage)

            is ScreenCommand.NavigateHome -> {
                val service = RadhaAccessibilityService.instance
                if (service != null && service.navigateHome()) {
                    return AppControlResult(
                        handled = true,
                        success = true,
                        feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Navigated to the Home screen."
                        } else {
                            "होम स्क्रीन पर आ गए हैं।"
                        }
                    )
                }
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                return try {
                    context.startActivity(homeIntent)
                    AppControlResult(
                        handled = true,
                        success = true,
                        feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Navigated to the Home screen."
                        } else {
                            "होम स्क्रीन पर आ गए हैं।"
                        }
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to navigate Home", e)
                    AppControlResult(
                        handled = true,
                        success = false,
                        feedbackMessage = "Could not navigate to Home."
                    )
                }
            }

            is ScreenCommand.NavigateBack -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.navigateBack()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) "Went back." else "पिछली स्क्रीन पर आ गए हैं।"
                    } else {
                        "Could not go back right now."
                    }
                )
            }

            is ScreenCommand.OpenRecents -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.openRecents()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) "Opened recent apps." else "रीसेंट ऐप्स खोल दिए हैं।"
                    } else {
                        "Could not open recent apps right now."
                    }
                )
            }

            is ScreenCommand.OpenNotifications -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.openNotifications()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) "Opened notifications." else "नोटिफिकेशन पैनल खोल दिया है।"
                    } else {
                        "Could not open notifications right now."
                    }
                )
            }

            is ScreenCommand.OpenQuickSettings -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.openQuickSettings()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) "Opened Quick Settings." else "क्विक सेटिंग्स खोल दी हैं।"
                    } else {
                        "Could not open Quick Settings right now."
                    }
                )
            }

            is ScreenCommand.LockScreen -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.lockScreen()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) "Locked the screen." else "स्क्रीन लॉक कर दी है।"
                    } else {
                        "Screen lock requires Android 9+ and Accessibility enabled."
                    }
                )
            }

            is ScreenCommand.TakeScreenshot -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.takeScreenshotAction()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) "Screenshot captured." else "स्क्रीनशॉट ले लिया है।"
                    } else {
                        "Screenshot requires Android 9+ and Accessibility enabled."
                    }
                )
            }

            is ScreenCommand.ToggleSplitScreen -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.toggleSplitScreen()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) "Toggled split screen." else "स्प्लिट स्क्रीन चालू/बंद कर दिया है।"
                    } else {
                        "Split screen is not available on this screen."
                    }
                )
            }

            is ScreenCommand.Scroll -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val ok = service.scrollScreen(up = command.up)
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            if (command.up) "Scrolled up." else "Scrolled down."
                        } else {
                            if (command.up) "ऊपर स्क्रॉल कर दिया है।" else "नीचे स्क्रॉल कर दिया है।"
                        }
                    } else {
                        "Could not scroll on this screen."
                    }
                )
            }

            is ScreenCommand.TapTarget -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val res = service.tapByTextOrDescription(command.target)
                if (res.isSuccess) {
                    val label = res.getOrNull() ?: command.target
                    AppControlResult(
                        handled = true,
                        success = true,
                        feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Tapped \"$label\"."
                        } else {
                            "\"$label\" पर टैप कर दिया है।"
                        }
                    )
                } else {
                    val err = res.exceptionOrNull()
                    val msg = if (err is SecurityException) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Blocked for your security: cannot auto-tap protected system, payment, or PIN screens."
                        } else {
                            "सुरक्षा के लिए पासवर्ड, PIN, पेमेंट या सिस्टम अनुमति स्क्रीन पर ऑटो-टैप बंद है।"
                        }
                    } else {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Could not find \"${command.target}\" on the current screen."
                        } else {
                            "अभी की स्क्रीन पर \"${command.target}\" नहीं मिला।"
                        }
                    }
                    AppControlResult(handled = true, success = false, feedbackMessage = msg)
                }
            }

            is ScreenCommand.EnterText -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val res = service.enterText(command.text, submit = command.submit)
                if (res.isSuccess) {
                    AppControlResult(
                        handled = true,
                        success = true,
                        feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Typed \"${command.text}\"."
                        } else {
                            "\"${command.text}\" टाइप कर दिया है।"
                        }
                    )
                } else {
                    val err = res.exceptionOrNull()
                    val msg = if (err is SecurityException) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Blocked for security on password/PIN fields."
                        } else {
                            "पासवर्ड या PIN फ़ील्ड में टाइप करना सुरक्षा के लिए बंद है।"
                        }
                    } else {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "Please focus a text box first before asking me to type."
                        } else {
                            "पहले किसी टेक्स्ट बॉक्स पर टैप करें, फिर मैं टाइप कर दूँगी।"
                        }
                    }
                    AppControlResult(handled = true, success = false, feedbackMessage = msg)
                }
            }

            is ScreenCommand.DescribeScreen -> {
                val service = RadhaAccessibilityService.instance
                    ?: return accessibilityRequiredResult(preferredLanguage)
                val res = service.collectVisibleScreenSummary()
                if (res.isSuccess) {
                    val (pkg, items) = res.getOrThrow()
                    val preview = if (items.isEmpty()) {
                        if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "The active screen ($pkg) has no readable text right now."
                        } else {
                            "अभी की स्क्रीन पर पढ़ने लायक टेक्स्ट नहीं मिला।"
                        }
                    } else {
                        val joined = items.take(12).joinToString(" • ")
                        if (preferredLanguage == AssistantLanguage.ENGLISH) {
                            "On screen right now: $joined"
                        } else {
                            "स्क्रीन पर अभी यह दिख रहा है: $joined"
                        }
                    }
                    AppControlResult(handled = true, success = true, feedbackMessage = preview)
                } else {
                    val msg = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                        "Screen reading is paused on protected system, permission, or PIN screens."
                    } else {
                        "सुरक्षा के लिए PIN, पासवर्ड या सिस्टम अनुमति स्क्रीन को नहीं पढ़ा जा सकता।"
                    }
                    AppControlResult(handled = true, success = false, feedbackMessage = msg)
                }
            }
        }
    }

    private fun accessibilityRequiredResult(preferredLanguage: AssistantLanguage): AppControlResult {
        return AppControlResult(
            handled = true,
            success = false,
            feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                "Please enable RADHA AI Screen Control in Android Accessibility Settings first."
            } else {
                "यह काम करने के लिए कृपया Android Accessibility Settings में RADHA AI Screen Control चालू करें।"
            }
        )
    }

    private suspend fun executeOpenAndSearchPlay(
        cmd: ScreenCommand.OpenAndSearchPlay,
        preferredLanguage: AssistantLanguage
    ): AppControlResult {
        if (cmd.appName.equals("YouTube", ignoreCase = true)) {
            val ytSearchIntent = Intent(
                Intent.ACTION_VIEW,
                "https://www.youtube.com/results?search_query=${Uri.encode(cmd.query)}".toUri()
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            return try {
                context.startActivity(ytSearchIntent)
                var playedFirst = false
                if (cmd.autoPlayFirst) {
                    val service = RadhaAccessibilityService.instance
                    if (service != null) {
                        delay(1_800L)
                        playedFirst = service.tapFirstPlayableSearchResult(cmd.query)
                    }
                }
                AppControlResult(
                    handled = true,
                    success = true,
                    feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                        if (playedFirst) {
                            "Opened YouTube and playing \"${cmd.query}\"."
                        } else {
                            "Opened YouTube search for \"${cmd.query}\"."
                        }
                    } else {
                        if (playedFirst) {
                            "YouTube पर \"${cmd.query}\" चला दिया है।"
                        } else {
                            "YouTube पर \"${cmd.query}\" खोल दिया है।"
                        }
                    }
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to launch YouTube search intent", e)
                appController.executeCommand(AppControlCommand.OpenApp(cmd.appName))
            }
        }

        if (cmd.appName.equals("Spotify", ignoreCase = true)) {
            val spotifyIntent = Intent(
                Intent.ACTION_VIEW,
                "https://open.spotify.com/search/${Uri.encode(cmd.query)}".toUri()
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            return try {
                context.startActivity(spotifyIntent)
                var playedFirst = false
                if (cmd.autoPlayFirst) {
                    val service = RadhaAccessibilityService.instance
                    if (service != null) {
                        delay(1_800L)
                        playedFirst = service.tapFirstPlayableSearchResult(cmd.query)
                    }
                }
                AppControlResult(
                    handled = true,
                    success = true,
                    feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                        if (playedFirst) {
                            "Opened Spotify and playing \"${cmd.query}\"."
                        } else {
                            "Opened Spotify search for \"${cmd.query}\"."
                        }
                    } else {
                        if (playedFirst) {
                            "Spotify पर \"${cmd.query}\" चला दिया है।"
                        } else {
                            "Spotify पर \"${cmd.query}\" सर्च खोल दिया है।"
                        }
                    }
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to launch Spotify search intent", e)
                appController.executeCommand(AppControlCommand.OpenApp(cmd.appName))
            }
        }

        val openResult = appController.executeCommand(AppControlCommand.OpenApp(cmd.appName))
        if (!openResult.success) return openResult

        return AppControlResult(
            handled = true,
            success = true,
            feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                "Opened ${cmd.appName} for \"${cmd.query}\"."
            } else {
                "${cmd.appName} खोल दिया है।"
            }
        )
    }
}
