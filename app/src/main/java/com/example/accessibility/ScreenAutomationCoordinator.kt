package com.example.accessibility

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.ai.RadhaAiService
import com.example.ai.ScreenActionType
import com.example.control.AndroidAppController
import com.example.control.AppControlCommand
import com.example.control.AppControlParser
import com.example.data.AppControlResult
import com.example.data.AssistantLanguage
import kotlinx.coroutines.delay
import java.util.Locale

sealed interface ScreenCommandIntent {
    data object ScrollDown : ScreenCommandIntent
    data object ScrollUp : ScreenCommandIntent
    data object GoBack : ScreenCommandIntent
    data object ReadScreen : ScreenCommandIntent
    data class TapText(val target: String) : ScreenCommandIntent
    data class TypeText(val text: String) : ScreenCommandIntent
    data class MultiStepGoal(val goal: String, val initialAppToOpen: String? = null) : ScreenCommandIntent
}

object ScreenCommandParser {

    private val SCROLL_DOWN_REGEX = Regex(
        pattern = "^\\s*(?:scroll\\s+down|neeche\\s+scroll\\s+karo|niche\\s+scroll\\s+karo|नीचे\\s+स्क्रॉल\\s+करो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SCROLL_UP_REGEX = Regex(
        pattern = "^\\s*(?:scroll\\s+up|upar\\s+scroll\\s+karo|ऊपर\\s+स्क्रॉल\\s+करो)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val BACK_REGEX = Regex(
        pattern = "^\\s*(?:go\\s+back|navigate\\s+back|back\\s+jao|peeche\\s+jao|पीछे\\s+जाओ|बैक\\s+जाओ)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val READ_SCREEN_REGEX = Regex(
        pattern = "^\\s*(?:read\\s+(?:this\\s+)?screen|what(?:'s|\\s+is)\\s+on\\s+(?:my\\s+|the\\s+)?screen|screen\\s+padho|screen\\s+par\\s+kya\\s+hai|स्क्रीन\\s+पढ़ो|स्क्रीन\\s+पर\\s+क्या\\s+है)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val TAP_TEXT_REGEX = Regex(
        pattern = "^\\s*(?:tap|click|press|दबाओ)\\s+(?:on\\s+)?(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val TYPE_TEXT_REGEX = Regex(
        pattern = "^\\s*(?:type|enter|likho|लिखो)\\s+(.+?)\\s*$",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val COMPOUND_APP_PREFIX_REGEX = Regex(
        pattern = "(?:open|launch)\\s+([A-Za-z0-9\\s]{2,24}?)\\s+(?:and|then)|([A-Za-z0-9\\s]{2,24}?)\\s+(?:kholo|kholein|खोलो)\\s+(?:aur|और|then|fir|फिर)",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun parse(rawInput: String): ScreenCommandIntent? {
        val text = AppControlParser.stripLeadingWakePrefix(rawInput)
        if (text.isEmpty()) return null

        if (SCROLL_DOWN_REGEX.matches(text)) return ScreenCommandIntent.ScrollDown
        if (SCROLL_UP_REGEX.matches(text)) return ScreenCommandIntent.ScrollUp
        if (BACK_REGEX.matches(text)) return ScreenCommandIntent.GoBack
        if (READ_SCREEN_REGEX.matches(text)) return ScreenCommandIntent.ReadScreen

        TAP_TEXT_REGEX.matchEntire(text)?.let { match ->
            val target = match.groupValues[1].trim()
            if (target.length in 2..60 && !AppControlParser.isCompoundScreenTask(text)) {
                return ScreenCommandIntent.TapText(target)
            }
        }

        TYPE_TEXT_REGEX.matchEntire(text)?.let { match ->
            val value = match.groupValues[1].trim()
            if (value.isNotEmpty() && !AppControlParser.isCompoundScreenTask(text)) {
                return ScreenCommandIntent.TypeText(value)
            }
        }

        if (AppControlParser.isCompoundScreenTask(text)) {
            val match = COMPOUND_APP_PREFIX_REGEX.find(text)
            val appName = match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: match?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() }
            return ScreenCommandIntent.MultiStepGoal(
                goal = text,
                initialAppToOpen = appName?.trim()
            )
        }

        val lower = text.lowercase(Locale.ROOT)
        if ((lower.contains("youtube") || lower.contains("यूट्यूब") ||
                lower.contains("instagram") || lower.contains("whatsapp") ||
                lower.contains("chrome") || lower.contains("screen")) &&
            (lower.contains("search") || lower.contains("play") || lower.contains("chalao") ||
                lower.contains("scroll") || lower.contains("click") || lower.contains("tap"))
        ) {
            val appHint = when {
                lower.contains("youtube") || lower.contains("यूट्यूब") -> "YouTube"
                lower.contains("instagram") -> "Instagram"
                lower.contains("whatsapp") -> "WhatsApp"
                lower.contains("chrome") -> "Chrome"
                else -> null
            }
            return ScreenCommandIntent.MultiStepGoal(goal = text, initialAppToOpen = appHint)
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
        private const val MAX_AI_STEPS = 7
    }

    fun isAccessibilityEnabled(): Boolean = RadhaAccessibilityService.isConnected.value

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    suspend fun tryHandleScreenCommand(
        rawInput: String,
        language: AssistantLanguage,
        onStepProgress: ((String) -> Unit)? = null
    ): AppControlResult? {
        val intent = ScreenCommandParser.parse(rawInput) ?: return null

        val service = RadhaAccessibilityService.currentInstance()
        if (service == null || !RadhaAccessibilityService.isConnected.value) {
            return AppControlResult(
                handled = true,
                success = false,
                feedbackMessage = "स्क्रीन कंट्रोल करने के लिए कृपया Android Accessibility Settings में 'RADHA AI Screen Control' चालू करें।"
            )
        }

        return when (intent) {
            ScreenCommandIntent.ScrollDown -> {
                val ok = service.scrollScreen(forward = true)
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) "नीचे स्क्रॉल कर दिया है।" else "यह स्क्रीन स्क्रॉल नहीं हो सकी।"
                )
            }

            ScreenCommandIntent.ScrollUp -> {
                val ok = service.scrollScreen(forward = false)
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) "ऊपर स्क्रॉल कर दिया है।" else "यह स्क्रीन ऊपर स्क्रॉल नहीं हो सकी।"
                )
            }

            ScreenCommandIntent.GoBack -> {
                val ok = service.navigateBack()
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) "पिछली स्क्रीन पर वापस आ गई हूँ।" else "Back नेविगेशन पूरा नहीं हो सका।"
                )
            }

            ScreenCommandIntent.ReadScreen -> {
                val snapshot = service.captureScreenSnapshot()
                    ?: return AppControlResult(
                        handled = true,
                        success = false,
                        feedbackMessage = "अभी वर्तमान स्क्रीन पढ़ी नहीं जा सकी।"
                    )
                if (snapshot.isProtectedContext) {
                    return AppControlResult(
                        handled = true,
                        success = false,
                        feedbackMessage = "सुरक्षा के कारण RADHA पासवर्ड, पिन या सिस्टम अनुमति स्क्रीन को ऑटोमेट या नहीं पढ़ती।"
                    )
                }
                AppControlResult(
                    handled = true,
                    success = true,
                    feedbackMessage = snapshot.toSpokenOverview()
                )
            }

            is ScreenCommandIntent.TapText -> {
                val ok = service.clickByText(intent.target)
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        "\"${intent.target}\" पर टैप कर दिया है।"
                    } else {
                        "स्क्रीन पर \"${intent.target}\" बटन नहीं मिला।"
                    }
                )
            }

            is ScreenCommandIntent.TypeText -> {
                val ok = service.typeText(nodeIndex = null, textToEnter = intent.text, submitSearch = true)
                AppControlResult(
                    handled = true,
                    success = ok,
                    feedbackMessage = if (ok) {
                        "\"${intent.text}\" टाइप कर दिया है।"
                    } else {
                        "स्क्रीन पर कोई लिखने वाला टेक्स्ट बॉक्स सक्रिय नहीं मिला।"
                    }
                )
            }

            is ScreenCommandIntent.MultiStepGoal -> {
                executeMultiStepGoal(
                    service = service,
                    goal = intent.goal,
                    initialApp = intent.initialAppToOpen,
                    language = language,
                    onStepProgress = onStepProgress
                )
            }
        }
    }

    private suspend fun executeMultiStepGoal(
        service: RadhaAccessibilityService,
        goal: String,
        initialApp: String?,
        language: AssistantLanguage,
        onStepProgress: ((String) -> Unit)?
    ): AppControlResult {
        val stepHistory = mutableListOf<String>()

        if (!initialApp.isNullOrBlank()) {
            onStepProgress?.invoke("Opening $initialApp…")
            val launchResult = appController.executeCommand(AppControlCommand.OpenApp(initialApp))
            if (!launchResult.success) {
                return launchResult
            }
            stepHistory.add("Opened $initialApp")
            delay(1_450L)
        }

        for (step in 1..MAX_AI_STEPS) {
            val snapshot = service.captureScreenSnapshot()
            if (snapshot == null) {
                return AppControlResult(
                    handled = true,
                    success = false,
                    feedbackMessage = "स्क्रीन का लेआउट पढ़ा नहीं जा सका।"
                )
            }
            if (snapshot.isProtectedContext) {
                return AppControlResult(
                    handled = true,
                    success = false,
                    feedbackMessage = "सुरक्षा नीति: RADHA सिस्टम परमिशन, लॉक स्क्रीन या पिन स्क्रीन पर ऑटोमेशन नहीं करती।"
                )
            }

            val decision = aiService.planScreenAction(
                goal = goal,
                currentPackage = snapshot.packageName,
                screenElementsSummary = snapshot.toPromptSummary(),
                stepHistory = stepHistory,
                preferredLanguage = language
            )

            when (decision.action) {
                ScreenActionType.DONE -> {
                    val msg = decision.reason.ifBlank { "काम पूरा हो गया है।" }
                    return AppControlResult(handled = true, success = true, feedbackMessage = msg)
                }

                ScreenActionType.FAIL -> {
                    val msg = decision.reason.ifBlank { "स्क्रीन पर अगला स्टेप स्पष्ट नहीं मिला।" }
                    return AppControlResult(handled = true, success = false, feedbackMessage = msg)
                }

                ScreenActionType.OPEN_APP -> {
                    val appResult = appController.executeCommand(AppControlCommand.OpenApp(decision.text))
                    if (!appResult.success) return appResult
                    stepHistory.add("Opened ${decision.text}")
                    onStepProgress?.invoke("Opened ${decision.text}")
                    delay(1_400L)
                }

                ScreenActionType.CLICK_NODE -> {
                    val idx = decision.targetIndex ?: -1
                    val ok = service.clickNodeByIndex(idx)
                    stepHistory.add("Click[$idx]=${ok}")
                    onStepProgress?.invoke(decision.reason.ifBlank { "Clicking item…" })
                    if (!ok) {
                        return AppControlResult(
                            handled = true,
                            success = false,
                            feedbackMessage = decision.reason.ifBlank { "स्क्रीन के उस हिस्से पर क्लिक नहीं हो पाया।" }
                        )
                    }
                    delay(1_050L)
                }

                ScreenActionType.CLICK_TEXT -> {
                    val ok = service.clickByText(decision.text)
                    stepHistory.add("ClickText(${decision.text})=$ok")
                    onStepProgress?.invoke(decision.reason.ifBlank { "Tapping ${decision.text}…" })
                    if (!ok) {
                        return AppControlResult(
                            handled = true,
                            success = false,
                            feedbackMessage = "\"${decision.text}\" स्क्रीन पर नहीं मिला।"
                        )
                    }
                    delay(1_050L)
                }

                ScreenActionType.TYPE_TEXT -> {
                    val ok = service.typeText(
                        nodeIndex = decision.targetIndex,
                        textToEnter = decision.text,
                        submitSearch = true
                    )
                    stepHistory.add("Type(${decision.text})=$ok")
                    onStepProgress?.invoke("Typing \"${decision.text}\"…")
                    if (!ok) {
                        return AppControlResult(
                            handled = true,
                            success = false,
                            feedbackMessage = "\"${decision.text}\" सर्च बॉक्स में टाइप नहीं हो पाया।"
                        )
                    }
                    delay(1_250L)
                }

                ScreenActionType.SCROLL_DOWN -> {
                    service.scrollScreen(forward = true)
                    stepHistory.add("ScrollDown")
                    onStepProgress?.invoke("Scrolling down…")
                    delay(900L)
                }

                ScreenActionType.SCROLL_UP -> {
                    service.scrollScreen(forward = false)
                    stepHistory.add("ScrollUp")
                    onStepProgress?.invoke("Scrolling up…")
                    delay(900L)
                }

                ScreenActionType.BACK -> {
                    service.navigateBack()
                    stepHistory.add("Back")
                    onStepProgress?.invoke("Going back…")
                    delay(850L)
                }
            }
        }

        return AppControlResult(
            handled = true,
            success = true,
            feedbackMessage = "स्क्रीन स्टेप्स पूरे कर दिए गए हैं (${stepHistory.lastOrNull().orEmpty()})।"
        )
    }
}
