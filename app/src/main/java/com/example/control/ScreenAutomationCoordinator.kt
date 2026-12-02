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
        val service = RadhaAccessibilityService.instance

        if (command is ScreenCommand.OpenAndSearchPlay) {
            return executeOpenAndSearchPlay(command, service, preferredLanguage)
        }

        if (service == null) {
            return AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "Screen Control requires Accessibility permission. Enable 'RADHA AI Screen Control' in Settings."
                } else {
                    "स्क्रीन कंट्रोल के लिए Accessibility अनुमति चालू करना ज़रूरी है। कृपया Settings में 'RADHA AI Screen Control' ऑन करें।"
                }
            )
        }

        return when (command) {
            is ScreenCommand.NavigateBack -> {
                val ok = service.navigateBack()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) "पीछे (Back) नेविगेट कर दिया है।" else "Back navigation could not run."
                )
            }

            is ScreenCommand.NavigateHome -> {
                val ok = service.navigateHome()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) "Home screen par aa gaye hain." else "Could not navigate to Home."
                )
            }

            is ScreenCommand.Scroll -> {
                val ok = service.scrollScreen(directionUp = command.up)
                val dirLabel = if (command.up) "ऊपर (up)" else "नीचे (down)"
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) "स्क्रीन $dirLabel स्क्रॉल कर दी है।" else "No scrollable area found on screen."
                )
            }

            is ScreenCommand.TapTarget -> {
                val snap = service.captureScreenSnapshot()
                if (snap.isProtectedContext) {
                    return AppControlResult(
                        handled = true,
                        success = false,
                        feedbackMessage = "सुरक्षा नियम: Permission dialog, PIN या पासवर्ड स्क्रीन पर RADHA ऑटो-टैप नहीं करती।"
                    )
                }
                val ok = service.tapNodeByQuery(command.target)
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        "\"${command.target}\" पर टैप कर दिया है।"
                    } else {
                        "स्क्रीन पर \"${command.target}\" बटन नहीं मिला।"
                    }
                )
            }

            is ScreenCommand.EnterText -> {
                val snap = service.captureScreenSnapshot()
                if (snap.isProtectedContext) {
                    return AppControlResult(
                        handled = true,
                        success = false,
                        feedbackMessage = "सुरक्षा नियम: संवेदनशील स्क्रीन पर RADHA ऑटो-टाइप नहीं करती।"
                    )
                }
                val ok = service.enterTextInSearchOrFocusedField(command.text, submitSearch = command.submit)
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        "\"${command.text}\" टाइप कर दिया है।"
                    } else {
                        "स्क्रीन पर कोई टेक्स्ट बॉक्स नहीं मिला। पहले सर्च बॉक्स पर टैप करें।"
                    }
                )
            }

            is ScreenCommand.DescribeScreen -> {
                val snap = service.captureScreenSnapshot()
                if (snap.isProtectedContext) {
                    return AppControlResult(
                        handled = true,
                        success = true,
                        feedbackMessage = "अभी एक सुरक्षित सिस्टम/पासवर्ड स्क्रीन खुली है, जिसे RADHA गोपनीयता के लिए नहीं पढ़ती।"
                    )
                }
                val summary = snap.toPromptSummary(maxElements = 35)
                val plan = aiService.planScreenAction(
                    goal = "Summarize concisely in 1-2 spoken sentences what is visible on the user's current screen.",
                    screenSnapshot = summary,
                    preferredLanguage = preferredLanguage
                )
                AppControlResult(
                    handled = true,
                    success = true,
                    feedbackMessage = plan.spokenFeedback
                )
            }

            is ScreenCommand.OpenAndSearchPlay -> error("Handled above")
        }
    }

    private suspend fun executeOpenAndSearchPlay(
        cmd: ScreenCommand.OpenAndSearchPlay,
        service: RadhaAccessibilityService?,
        preferredLanguage: AssistantLanguage
    ): AppControlResult {
        // Fast intent launch for target app
        val openResult = appController.executeCommand(AppControlCommand.OpenApp(cmd.appName))
        if (!openResult.success) {
            return openResult
        }

        // If Accessibility isn't enabled, try YouTube search URL fallback honestly & tell user about Accessibility
        if (service == null) {
            if (cmd.appName.equals("YouTube", ignoreCase = true)) {
                val ytSearchIntent = Intent(
                    Intent.ACTION_VIEW,
                    "https://www.youtube.com/results?search_query=${Uri.encode(cmd.query)}".toUri()
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                try {
                    context.startActivity(ytSearchIntent)
                } catch (_: Exception) {
                }
            }
            return AppControlResult(
                handled = true,
                success = true,
                feedbackMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "Opened ${cmd.appName} with \"${cmd.query}\". Enable Accessibility Service in Settings for full auto-tap & playback."
                } else {
                    "${cmd.appName} में \"${cmd.query}\" खोल दिया है। अपने-आप वीडियो चलाने के लिए Settings में Accessibility Service ऑन करें।"
                }
            )
        }

        // Multi-step Accessibility automation:
        // 1. Wait for app window
        delay(1_250L)

        // 2. Find & tap Search button
        var searchOpened = service.tapSearchButton()
        if (!searchOpened) {
            // Ask Gemini to locate search element if app uses custom labels
            val snap = service.captureScreenSnapshot()
            if (!snap.isProtectedContext && snap.elements.isNotEmpty()) {
                val plan = runCatching {
                    aiService.planScreenAction(
                        goal = "Find and tap the search bar or search icon in ${cmd.appName}",
                        screenSnapshot = snap.toPromptSummary(),
                        preferredLanguage = preferredLanguage
                    )
                }.getOrNull()
                if (plan != null && plan.action.equals("TAP", ignoreCase = true) && plan.target.isNotBlank()) {
                    searchOpened = service.tapNodeByQuery(plan.target)
                }
            }
        }
        if (searchOpened) {
            delay(550L)
        }

        // 3. Enter search query and submit
        val typed = service.enterTextInSearchOrFocusedField(cmd.query, submitSearch = true)
        if (!typed && cmd.appName.equals("YouTube", ignoreCase = true)) {
            // Reliable fallback if custom search bar wasn't editable directly
            val ytSearchIntent = Intent(
                Intent.ACTION_VIEW,
                "https://www.youtube.com/results?search_query=${Uri.encode(cmd.query)}".toUri()
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            try {
                context.startActivity(ytSearchIntent)
            } catch (_: Exception) {
            }
        }

        if (!cmd.autoPlayFirst) {
            return AppControlResult(
                handled = true,
                success = true,
                feedbackMessage = "${cmd.appName} पर \"${cmd.query}\" सर्च कर दिया है।"
            )
        }

        // 4. Wait for search results and tap first playable result
        delay(1_600L)
        var played = service.tapFirstPlayableResult(cmd.query)
        if (!played) {
            // Retry once after brief settle or ask AI for first result label
            delay(700L)
            val snap = service.captureScreenSnapshot()
            if (!snap.isProtectedContext && snap.elements.isNotEmpty()) {
                val plan = runCatching {
                    aiService.planScreenAction(
                        goal = "Tap the first relevant result for \"${cmd.query}\" to play it (skip search box and ads).",
                        screenSnapshot = snap.toPromptSummary(),
                        preferredLanguage = preferredLanguage
                    )
                }.getOrNull()
                if (plan != null && plan.action.equals("TAP", ignoreCase = true) && plan.target.isNotBlank()) {
                    played = service.tapNodeByQuery(plan.target)
                }
            }
        }

        return if (played) {
            AppControlResult(
                handled = true,
                success = true,
                feedbackMessage = "${cmd.appName} पर \"${cmd.query}\" सर्च करके चला दिया है।"
            )
        } else {
            Log.d(TAG, "Displayed search results on ${cmd.appName}, manual tap needed for playback")
            AppControlResult(
                handled = true,
                success = true,
                feedbackMessage = "${cmd.appName} पर \"${cmd.query}\" के रिज़ल्ट दिखा दिए हैं। कृपया पसंदीदा वीडियो/गाना चुनें।"
            )
        }
    }
}
