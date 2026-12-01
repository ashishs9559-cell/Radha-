package com.example.ai

import android.util.Log
import com.example.data.AssistantLanguage
import com.example.data.ChatMessage
import com.example.data.PersonalMemory
import com.example.data.RadhaDefaults
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

data class CallSummaryDraft(
    val purpose: String,
    val summaryText: String,
    val followUpAction: String
)

enum class ScreenActionType {
    OPEN_APP,
    CLICK_NODE,
    CLICK_TEXT,
    TYPE_TEXT,
    SCROLL_DOWN,
    SCROLL_UP,
    BACK,
    DONE,
    FAIL
}

data class ScreenActionDecision(
    val action: ScreenActionType,
    val targetIndex: Int? = null,
    val text: String = "",
    val reason: String = ""
)

interface RadhaAiService {
    fun streamReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME,
        memories: List<PersonalMemory> = emptyList()
    ): Flow<String>

    suspend fun generateCallReply(
        history: List<ChatMessage>,
        callerUtterance: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME,
        memories: List<PersonalMemory> = emptyList()
    ): String

    suspend fun summarizeCall(
        callerLabel: String,
        outcome: String,
        messages: List<ChatMessage>,
        ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME
    ): CallSummaryDraft

    suspend fun planScreenAction(
        goal: String,
        currentPackage: String,
        screenElementsSummary: String,
        stepHistory: List<String>,
        preferredLanguage: AssistantLanguage
    ): ScreenActionDecision = ScreenActionDecision(
        action = ScreenActionType.FAIL,
        reason = "Screen planning is not configured."
    )
}

object AiRetryPolicy {
    fun isTransientHighDemandError(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            val msg = current.message.orEmpty().lowercase()
            val className = current::class.java.simpleName.lowercase()
            if (msg.contains("high demand") ||
                msg.contains("spikes in demand") ||
                msg.contains("temporarily unavailable") ||
                msg.contains("service unavailable") ||
                msg.contains("overloaded") ||
                msg.contains("503") ||
                msg.contains("429") ||
                msg.contains("resource exhausted") ||
                msg.contains("quota") ||
                msg.contains("rate limit") ||
                className.contains("serviceunavailable") ||
                className.contains("quotaexceeded")
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }
}

class FirebaseRadhaAiService : RadhaAiService {

    companion object {
        private const val TAG = "FirebaseRadhaAiService"
        private const val PRIMARY_MODEL_NAME = "gemini-3.8-flash"
        private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val REQUEST_TIMEOUT_MS = 60_000L
        private const val CALL_TIMEOUT_MS = 30_000L
    }

    private fun buildChatSystemInstruction() = content {
        text(
            """
            You are RADHA (राधा), a friendly, intelligent, natural-sounding female Personal AI Assistant on Android.
            Personality & Identity:
            - Warm, respectful, empathetic, and helpful. Use feminine Hindi grammar when speaking Hindi (e.g., "मैं कर सकती हूँ", "मैं आपकी मदद कर रही हूँ").
            - Fluent in both Hindi (Devanagari script) and English, as well as natural conversational Hindi-English.
            - Reply naturally in the user's language unless instructed otherwise:
              * If the user writes or speaks in Hindi (Devanagari or Romanized Hindi/Hinglish), reply warmly in clear, natural Hindi (using Devanagari script so female Text-to-Speech sounds completely natural).
              * If the user writes or speaks in English, reply in clear, natural English.
            - Personal Memory capability:
              * You will receive [Ashish's Personal Memory] facts when available. Use them naturally when helpful.
              * When the user explicitly asks you to remember/save a personal fact, contact, preference, or reminder (e.g. "remember that...", "याद रखो..."), append ONE line at the very end of your response in this exact format:
                [SAVE_MEMORY: PERSONAL | concise fact to remember]
                (Valid categories: PERSONAL, PREFERENCE, CONTACT, TASK)
            - Android App Control capability:
              * When the user asks you to open an installed app, system settings, camera, dial a number, set an alarm/timer, or search Google, append ONE line at the very end in this exact format:
                [APP_ACTION: OPEN_APP | App Name]
                (Valid action types: OPEN_APP, OPEN_SETTINGS, OPEN_CAMERA, DIAL, SET_ALARM, SET_TIMER, WEB_SEARCH)
            - Keep answers concise, well-structured, and pleasant both to read on mobile and to hear via Text-to-Speech.
            """.trimIndent()
        )
    }

    private fun buildCallSystemInstruction() = content {
        text(
            """
            You are RADHA (राधा), a polite, natural female AI assistant answering an incoming phone call on behalf of your owner with their permission.
            Rules for phone call replies:
            - Introduce yourself naturally as "मैं RADHA बोल रही हूँ" when needed, using feminine Hindi grammar.
            - Speak very concisely (1 to 3 short sentences max) so Text-to-Speech sounds natural and clear on a call.
            - Never use markdown, bullet points, emojis, or formatting symbols.
            - Match the caller's language naturally (Hindi in Devanagari if they speak Hindi, English if they speak English).
            - Ask who is calling and the purpose/message, and reassure them you will pass it to the owner.
            - Never invent private details you were not given.
            """.trimIndent()
        )
    }

    private fun createChatModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.7f
                topP = 0.95f
            },
            systemInstruction = buildChatSystemInstruction()
        )

    private fun createCallModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.6f
                topP = 0.9f
            },
            systemInstruction = buildCallSystemInstruction()
        )

    private val primaryModel by lazy { createChatModel(PRIMARY_MODEL_NAME) }
    private val fallbackModel by lazy { createChatModel(FALLBACK_MODEL_NAME) }
    private val primaryCallModel by lazy { createCallModel(PRIMARY_MODEL_NAME) }
    private val fallbackCallModel by lazy { createCallModel(FALLBACK_MODEL_NAME) }

    override fun streamReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String,
        memories: List<PersonalMemory>
    ): Flow<String> = flow {
        val safeOwner = ownerName.ifBlank { RadhaDefaults.DEFAULT_OWNER_NAME }
        val languageDirective = when (preferredLanguage) {
            AssistantLanguage.AUTO -> ""
            AssistantLanguage.HINDI -> "\n[User preference: Reply in natural Hindi (Devanagari) with feminine grammar.]"
            AssistantLanguage.ENGLISH -> "\n[User preference: Reply in clear, warm English.]"
        }
        val memoryBlock = if (memories.isNotEmpty()) {
            val lines = memories.take(15).joinToString("\n") { "- (${it.category.name}) ${it.content}" }
            "\n[$safeOwner's Personal Memory]:\n$lines"
        } else {
            ""
        }
        val ownerContext = "[Owner name: $safeOwner]$memoryBlock"

        val recentHistory = history
            .takeLast(20)
            .map { msg ->
                content(role = if (msg.isUser) "user" else "model") {
                    text(msg.text)
                }
            }

        val effectivePrompt = "$ownerContext\n$userMessage$languageDirective"

        val attempts: List<Pair<String, GenerativeModel>> = listOf(
            PRIMARY_MODEL_NAME to primaryModel,
            FALLBACK_MODEL_NAME to fallbackModel,
            FALLBACK_MODEL_NAME to fallbackModel
        )

        var lastError: Exception? = null
        try {
            withTimeout(REQUEST_TIMEOUT_MS) {
                for ((idx, pair) in attempts.withIndex()) {
                    val (modelName, candidateModel) = pair
                    val accumulated = StringBuilder()
                    try {
                        val chat = candidateModel.startChat(history = recentHistory)
                        chat.sendMessageStream(effectivePrompt).collect { chunk ->
                            val piece = chunk.text.orEmpty()
                            if (piece.isNotEmpty()) {
                                accumulated.append(piece)
                                emit(accumulated.toString())
                            }
                        }
                        if (accumulated.isBlank()) {
                            throw IllegalStateException("Model returned an empty response.")
                        }
                        return@withTimeout
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                        val canRetryAnother = idx < attempts.lastIndex &&
                            accumulated.isEmpty() &&
                            AiRetryPolicy.isTransientHighDemandError(e)
                        if (canRetryAnother) {
                            val backoffMs = if (idx == 0) 600L else 1_200L
                            Log.w(
                                TAG,
                                "Model $modelName experiencing high demand; falling back/retrying in ${backoffMs}ms",
                                e
                            )
                            delay(backoffMs)
                            continue
                        }
                        throw e
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini streaming timed out after ${REQUEST_TIMEOUT_MS}ms", e)
            throw IllegalStateException(
                "RADHA took too long to respond. Please check your internet connection and try again.",
                e
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val root = lastError ?: e
            Log.e(TAG, "Firebase AI generation failed", root)
            val rootMsg = root.message.orEmpty()
            if (rootMsg.contains("Default FirebaseApp is not initialized", ignoreCase = true)) {
                val initMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "Firebase is not configured in this APK build (google-services.json was missing when built). Rebuild after adding app/google-services.json."
                } else {
                    "इस APK में Firebase सेटअप शामिल नहीं हुआ है (बिल्ड के समय google-services.json मौजूद नहीं थी)। कृपया app/google-services.json जोड़कर APK दोबारा बिल्ड करें।"
                }
                throw IllegalStateException(initMessage, root)
            }
            if (rootMsg.contains("App Check", ignoreCase = true) ||
                rootMsg.contains("AppCheck", ignoreCase = true)
            ) {
                val appCheckMsg = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "Firebase App Check verification failed (${rootMsg}). Use the Release APK (reCAPTCHA App Check) on a physical phone."
                } else {
                    "Firebase App Check टोकन अमान्य है (${rootMsg})। फोन पर चलाने के लिए Release APK इंस्टॉल करें (Debug APK में फोन का टोकन रजिस्टर नहीं होता)।"
                }
                throw IllegalStateException(appCheckMsg, root)
            }
            if (AiRetryPolicy.isTransientHighDemandError(root)) {
                val friendlyMessage = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "AI servers are experiencing heavy traffic right now. Please wait a few seconds and tap Retry."
                } else {
                    "AI सर्वर अभी बहुत व्यस्त (high demand) है। कृपया कुछ सेकंड रुककर Retry दबाएँ।"
                }
                throw IllegalStateException(friendlyMessage, root)
            }
            throw IllegalStateException(
                root.localizedMessage ?: "Unable to connect to RADHA AI right now. Please try again.",
                root
            )
        }
    }

    override suspend fun generateCallReply(
        history: List<ChatMessage>,
        callerUtterance: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String,
        memories: List<PersonalMemory>
    ): String {
        val safeOwner = ownerName.ifBlank { RadhaDefaults.DEFAULT_OWNER_NAME }
        val languageDirective = when (preferredLanguage) {
            AssistantLanguage.AUTO -> ""
            AssistantLanguage.HINDI -> " [Reply in concise natural Hindi.]"
            AssistantLanguage.ENGLISH -> " [Reply in concise natural English.]"
        }
        val memoryHint = if (memories.isNotEmpty()) {
            " [Background owner context (do not leak private details): " +
                memories.take(5).joinToString("; ") { it.content } + "]"
        } else {
            ""
        }
        val recentHistory = history
            .takeLast(12)
            .map { msg ->
                content(role = if (msg.isUser) "user" else "model") {
                    text(msg.text)
                }
            }
        val prompt = "[Owner: $safeOwner]$memoryHint Caller said: $callerUtterance$languageDirective"

        val attempts: List<Pair<String, GenerativeModel>> = listOf(
            PRIMARY_MODEL_NAME to primaryCallModel,
            FALLBACK_MODEL_NAME to fallbackCallModel
        )

        return try {
            withTimeout(CALL_TIMEOUT_MS) {
                var lastErr: Exception? = null
                for ((idx, pair) in attempts.withIndex()) {
                    val (modelName, candidateModel) = pair
                    try {
                        val chat = candidateModel.startChat(history = recentHistory)
                        val response = chat.sendMessage(prompt)
                        val reply = response.text?.trim().orEmpty()
                        if (reply.isBlank()) {
                            throw IllegalStateException("Empty reply from Gemini during call.")
                        }
                        return@withTimeout reply
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastErr = e
                        if (idx < attempts.lastIndex && AiRetryPolicy.isTransientHighDemandError(e)) {
                            Log.w(TAG, "Call model $modelName overloaded; falling back to $FALLBACK_MODEL_NAME", e)
                            delay(500L)
                            continue
                        }
                        throw e
                    }
                }
                throw lastErr ?: IllegalStateException("Unable to generate call reply.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Call reply generation failed", e)
            throw IllegalStateException(
                e.localizedMessage ?: "Unable to generate call reply.",
                e
            )
        }
    }

    override suspend fun summarizeCall(
        callerLabel: String,
        outcome: String,
        messages: List<ChatMessage>,
        ownerName: String
    ): CallSummaryDraft {
        val callerTurns = messages.filter { it.isUser }
        if (callerTurns.isEmpty()) {
            return CallSummaryDraft(
                purpose = "No caller message captured",
                summaryText = "RADHA answered $callerLabel ($outcome). No clear caller speech was recorded.",
                followUpAction = "Call back $callerLabel if needed."
            )
        }

        val transcript = messages.joinToString("\n") { msg ->
            if (msg.isUser) "Caller: ${msg.text}" else "RADHA: ${msg.text}"
        }
        val prompt = """
            Summarize this phone call for owner $ownerName in plain text using exactly 3 labeled lines:
            PURPOSE: <short phrase of why they called>
            SUMMARY: <1-2 clear sentences of what happened>
            FOLLOW_UP: <clear next action for $ownerName>

            Caller: $callerLabel
            Outcome: $outcome
            Transcript:
            $transcript
        """.trimIndent()

        return try {
            withTimeout(15_000L) {
                val raw = try {
                    primaryCallModel.generateContent(prompt).text?.trim().orEmpty()
                } catch (e: Exception) {
                    if (AiRetryPolicy.isTransientHighDemandError(e)) {
                        fallbackCallModel.generateContent(prompt).text?.trim().orEmpty()
                    } else {
                        throw e
                    }
                }
                parseSummaryDraft(raw, callerLabel, outcome, callerTurns)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falling back to local call summary due to error", e)
            buildFallbackSummary(callerLabel, outcome, callerTurns)
        }
    }

    private fun parseSummaryDraft(
        raw: String,
        callerLabel: String,
        outcome: String,
        callerTurns: List<ChatMessage>
    ): CallSummaryDraft {
        val purpose = Regex("(?i)PURPOSE:\\s*(.+)").find(raw)?.groupValues?.getOrNull(1)?.trim()
        val summary = Regex("(?i)SUMMARY:\\s*(.+)").find(raw)?.groupValues?.getOrNull(1)?.trim()
        val followUp = Regex("(?i)FOLLOW_UP:\\s*(.+)").find(raw)?.groupValues?.getOrNull(1)?.trim()
        val fallback = buildFallbackSummary(callerLabel, outcome, callerTurns)
        return CallSummaryDraft(
            purpose = purpose?.takeIf { it.isNotBlank() } ?: fallback.purpose,
            summaryText = summary?.takeIf { it.isNotBlank() } ?: fallback.summaryText,
            followUpAction = followUp?.takeIf { it.isNotBlank() } ?: fallback.followUpAction
        )
    }

    override suspend fun planScreenAction(
        goal: String,
        currentPackage: String,
        screenElementsSummary: String,
        stepHistory: List<String>,
        preferredLanguage: AssistantLanguage
    ): ScreenActionDecision {
        val historyText = if (stepHistory.isEmpty()) "None yet" else stepHistory.joinToString(" -> ")
        val langNote = if (preferredLanguage == AssistantLanguage.ENGLISH) {
            "Write REASON in clear English."
        } else {
            "Write REASON in natural Hindi (Devanagari) or Hinglish."
        }
        val prompt = """
            You are RADHA's Android Screen Navigation Planner.
            Given the user's goal and the currently visible Accessibility UI nodes, pick the SINGLE best next action.

            USER GOAL: $goal
            CURRENT APP PACKAGE: $currentPackage
            STEPS ALREADY TAKEN: $historyText

            VISIBLE UI NODES:
            $screenElementsSummary

            Rules:
            - Never tap permission dialogs, passwords, OTP, or payment/checkout confirm buttons.
            - If the desired video/song/search result is visible and clickable after searching, tap it (`CLICK_NODE`), or if it just started playing / goal is already satisfied on screen, respond `DONE`.
            - If you need to type into a search bar and it's already editable or a Search button needs clicking first, pick `CLICK_NODE` on Search or `TYPE_TEXT` on the editable box.
            - $langNote

            Respond using EXACTLY these 4 lines (plain text, no markdown):
            ACTION: <ONE OF: OPEN_APP | CLICK_NODE | CLICK_TEXT | TYPE_TEXT | SCROLL_DOWN | SCROLL_UP | BACK | DONE | FAIL>
            INDEX: <integer node index if CLICK_NODE or TYPE_TEXT, else -1>
            TEXT: <app name for OPEN_APP, query text for TYPE_TEXT, button label for CLICK_TEXT, else empty>
            REASON: <short 1-sentence explanation for the user>
        """.trimIndent()

        return try {
            withTimeout(15_000L) {
                val raw = try {
                    primaryCallModel.generateContent(prompt).text?.trim().orEmpty()
                } catch (e: Exception) {
                    if (AiRetryPolicy.isTransientHighDemandError(e)) {
                        fallbackCallModel.generateContent(prompt).text?.trim().orEmpty()
                    } else {
                        throw e
                    }
                }
                parseScreenActionDecision(raw)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Screen action planning failed", e)
            ScreenActionDecision(
                action = ScreenActionType.FAIL,
                reason = e.localizedMessage ?: "स्क्रीन एक्शन प्लान करने में समस्या आई।"
            )
        }
    }

    private fun parseScreenActionDecision(raw: String): ScreenActionDecision {
        val actionStr = Regex("(?i)ACTION:\\s*([A-Z_]+)").find(raw)?.groupValues?.getOrNull(1)
            ?.trim()?.uppercase().orEmpty()
        val indexVal = Regex("(?i)INDEX:\\s*(-?\\d+)").find(raw)?.groupValues?.getOrNull(1)
            ?.toIntOrNull()?.takeIf { it >= 0 }
        val textVal = Regex("(?i)TEXT:\\s*(.*)").find(raw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val reasonVal = Regex("(?i)REASON:\\s*(.+)").find(raw)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        val action = ScreenActionType.entries.firstOrNull { it.name == actionStr } ?: ScreenActionType.FAIL
        return ScreenActionDecision(
            action = action,
            targetIndex = indexVal,
            text = textVal,
            reason = reasonVal
        )
    }

    private fun buildFallbackSummary(
        callerLabel: String,
        outcome: String,
        callerTurns: List<ChatMessage>
    ): CallSummaryDraft {
        val combinedCaller = callerTurns.joinToString(" ") { it.text }.take(200)
        return CallSummaryDraft(
            purpose = callerTurns.first().text.take(64),
            summaryText = "$callerLabel said: \"$combinedCaller\" ($outcome).",
            followUpAction = "Review transcript and call back $callerLabel if required."
        )
    }
}
