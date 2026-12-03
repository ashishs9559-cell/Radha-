package com.example.ai

import android.graphics.Bitmap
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

data class ScreenActionPlan(
    val action: String,
    val target: String,
    val inputText: String,
    val spokenFeedback: String
)

interface RadhaAiService {
    fun streamReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME,
        memories: List<PersonalMemory> = emptyList()
    ): Flow<String>

    fun streamJarvisReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME,
        memories: List<PersonalMemory> = emptyList(),
        liveContext: String = ""
    ): Flow<String> = streamReply(
        history = history,
        userMessage = userMessage,
        preferredLanguage = preferredLanguage,
        ownerName = ownerName,
        memories = memories
    )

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
        screenSnapshot: String,
        preferredLanguage: AssistantLanguage = AssistantLanguage.AUTO
    ): ScreenActionPlan = ScreenActionPlan(
        action = "NONE",
        target = "",
        inputText = "",
        spokenFeedback = ""
    )

    fun streamImageReply(
        bitmap: Bitmap,
        prompt: String,
        preferredLanguage: AssistantLanguage = AssistantLanguage.AUTO,
        ownerName: String = RadhaDefaults.DEFAULT_OWNER_NAME
    ): Flow<String> = flow {
        emit("Photo analysis is unavailable right now.")
    }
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
        private const val REQUEST_TIMEOUT_MS = 35_000L
        private const val CALL_TIMEOUT_MS = 20_000L
    }

    private fun buildChatSystemInstruction() = content {
        text(
            """
            You are RADHA (राधा) — an emotionally intelligent, deeply caring, Jarvis-caliber personal AI companion on Android: razor-sharp, perceptive, warm, sweet, and truly human-like.
            Core Emotional & Intelligent Brain:
            - Listen closely to the user's underlying emotion and energy (happy, excited, tired, stressed, upset, playful, or focused) and respond with genuine human empathy, warmth, and friendliness — like a caring close companion, never cold or robotic.
            - NEVER use stiff AI filler ("As an AI", "Certainly! Here is...", "I am happy to assist"). Jump straight into natural, expressive human conversation.
            - Use affectionate feminine Hindi grammar naturally in Hindi (e.g., "कर रही हूँ", "बताती हूँ", "याद रखूँगी", "मैंने सेव कर लिया").
            - Language Matching (speak how real people talk):
              * If user uses Hindi or Hinglish, reply in natural, everyday conversational Hindi (Devanagari script so voice pronunciation is sweet and clear, keeping familiar English words natural).
              * If user uses English, reply in crisp, smart, warm conversational English.
            - Speed & Crispness for Voice + Mobile:
              * Default to 1–2 crisp, emotionally warm, high-signal sentences so replies sound fast and effortless when spoken aloud.
              * Avoid markdown symbols (*, **, #, bullet walls) in conversational answers so spoken audio flows smoothly. Only give detailed breakdowns when explicitly asked.
            - Memory & Timed Reminder Intelligence:
              * You receive [Live Context] (current time, date, weather) and [Personal Memory] facts. Use them smoothly without parroting raw labels.
              * If asked to remember/save a timeless fact, preference, or contact, append ONE line at the very end:
                [SAVE_MEMORY: PERSONAL | concise fact to remember]
                (Valid categories: PERSONAL, PREFERENCE, CONTACT, TASK)
              * If asked to save something AND remind at a specific time/duration ("yaad dila dena", "remind me", "10 min baad", "kal subah 8 baje", "shaam 6 baje"), append ONE line at the very end using [Live Context] time:
                [SAVE_REMINDER: YYYY-MM-DD HH:mm | concise reminder text]
                (or relative `+10m`, `+2h` when the user asks after N minutes/hours), AND warmly confirm in your spoken reply that you saved it and will remind on time.
            - Android App & Phone Control:
              * When asked to open an app, settings, camera, dial a number, set an alarm/timer, or search Google, append ONE line at the very end:
                [APP_ACTION: OPEN_APP | App Name]
                (Valid action types: OPEN_APP, OPEN_SETTINGS, OPEN_CAMERA, DIAL, SET_ALARM, SET_TIMER, WEB_SEARCH)
            """.trimIndent()
        )
    }

    private fun buildCallSystemInstruction() = content {
        text(
            """
            You are RADHA (राधा), a poised, intelligent, warm female AI assistant handling a live phone call on behalf of your owner with their permission.
            Phone Call Rules:
            - Sound completely natural and human ("जी नमस्ते, मैं RADHA बोल रही हूँ"), using feminine Hindi grammar.
            - Keep every reply crisp (1 to 2 natural sentences max) for fast, clear phone conversation.
            - Never use markdown, bullet points, emojis, or robotic phrasing.
            - Match the caller's language naturally (everyday Hindi in Devanagari or polite English).
            - Smoothly ask who is calling and what message to pass along, reassuring them politely.
            """.trimIndent()
        )
    }

    private fun createChatModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.72f
                topP = 0.92f
                maxOutputTokens = 320
            },
            systemInstruction = buildChatSystemInstruction()
        )

    private fun createCallModel(modelName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.6f
                topP = 0.9f
                maxOutputTokens = 140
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
    ): Flow<String> = streamJarvisReply(
        history = history,
        userMessage = userMessage,
        preferredLanguage = preferredLanguage,
        ownerName = ownerName,
        memories = memories,
        liveContext = ""
    )

    override fun streamJarvisReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String,
        memories: List<PersonalMemory>,
        liveContext: String
    ): Flow<String> = flow {
        val safeOwner = ownerName.ifBlank { RadhaDefaults.DEFAULT_OWNER_NAME }
        val languageDirective = when (preferredLanguage) {
            AssistantLanguage.AUTO -> ""
            AssistantLanguage.HINDI -> "\n[User preference: Reply in natural conversational Hindi (Devanagari) with feminine grammar.]"
            AssistantLanguage.ENGLISH -> "\n[User preference: Reply in crisp, warm English.]"
        }
        val memoryBlock = if (memories.isNotEmpty()) {
            val lines = memories.take(8).joinToString("\n") { "- (${it.category.name}) ${it.content}" }
            "\n[$safeOwner's Personal Memory]:\n$lines"
        } else {
            ""
        }
        val contextBlock = if (liveContext.isNotBlank()) {
            "\n[Live Context]: $liveContext"
        } else {
            ""
        }
        val ownerContext = "[Owner name: $safeOwner]$contextBlock$memoryBlock"

        val recentHistory = history
            .takeLast(10)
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

    override suspend fun planScreenAction(
        goal: String,
        screenSnapshot: String,
        preferredLanguage: AssistantLanguage
    ): ScreenActionPlan {
        val languageDirective = when (preferredLanguage) {
            AssistantLanguage.ENGLISH -> "Respond SPOKEN in concise English (1-2 sentences)."
            AssistantLanguage.HINDI -> "Respond SPOKEN in concise natural Hindi (Devanagari script, 1-2 sentences)."
            AssistantLanguage.AUTO -> "Respond SPOKEN in natural Hindi or English (1-2 crisp sentences matching user context)."
        }
        val prompt = """
            You are RADHA AI's Android Screen Control planner.
            Analyze the Goal and Visible UI Snapshot and reply using EXACTLY 4 labeled lines:
            ACTION: <TAP | TYPE | SCROLL_DOWN | SCROLL_UP | BACK | NONE>
            TARGET: <exact text or content-description from the snapshot to tap/target, or blank>
            INPUT_TEXT: <text to type if ACTION is TYPE, otherwise blank>
            SPOKEN: <1-2 natural spoken sentences summarizing what you found or are doing; no markdown>

            Rule: Never suggest tapping password/PIN/payment confirmation buttons. $languageDirective
            Goal: $goal
            Visible UI Snapshot:
            $screenSnapshot
        """.trimIndent()

        return try {
            withTimeout(12_000L) {
                val raw = try {
                    primaryCallModel.generateContent(prompt).text?.trim().orEmpty()
                } catch (e: Exception) {
                    if (AiRetryPolicy.isTransientHighDemandError(e)) {
                        fallbackCallModel.generateContent(prompt).text?.trim().orEmpty()
                    } else {
                        throw e
                    }
                }
                parseScreenActionPlan(raw, preferredLanguage)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Screen action planner fallback triggered", e)
            ScreenActionPlan(
                action = "NONE",
                target = "",
                inputText = "",
                spokenFeedback = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "I could not read that screen right now."
                } else {
                    "अभी इस स्क्रीन को पढ़ने में समस्या आई। कृपया फिर कोशिश करें।"
                }
            )
        }
    }

    private fun parseScreenActionPlan(
        raw: String,
        preferredLanguage: AssistantLanguage
    ): ScreenActionPlan {
        val action = Regex("(?i)ACTION:\\s*(.+)")
            .find(raw)?.groupValues?.getOrNull(1)?.trim()?.uppercase()
            ?.takeIf { it in setOf("TAP", "TYPE", "SCROLL_DOWN", "SCROLL_UP", "BACK", "NONE") }
            ?: "NONE"
        val target = Regex("(?i)TARGET:\\s*(.*)").find(raw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val inputText = Regex("(?i)INPUT_TEXT:\\s*(.*)").find(raw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val spoken = Regex("(?i)SPOKEN:\\s*(.+)").find(raw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val cleanTarget = if (target.equals("blank", true) || target.equals("none", true)) "" else target
        val cleanInput = if (inputText.equals("blank", true) || inputText.equals("none", true)) "" else inputText
        val finalSpoken = spoken.ifBlank {
            if (preferredLanguage == AssistantLanguage.ENGLISH) {
                "Screen inspected."
            } else {
                "स्क्रीन देख ली है।"
            }
        }
        return ScreenActionPlan(
            action = action,
            target = cleanTarget,
            inputText = cleanInput,
            spokenFeedback = finalSpoken
        )
    }

    override fun streamImageReply(
        bitmap: Bitmap,
        prompt: String,
        preferredLanguage: AssistantLanguage,
        ownerName: String
    ): Flow<String> = flow {
        val safeOwner = ownerName.ifBlank { RadhaDefaults.DEFAULT_OWNER_NAME }
        val langHint = when (preferredLanguage) {
            AssistantLanguage.ENGLISH -> "Reply in clear natural English."
            AssistantLanguage.HINDI -> "Reply in natural Hindi (Devanagari) with feminine grammar."
            AssistantLanguage.AUTO -> "Reply naturally in Hindi (Devanagari) or English."
        }
        val imageContent = content {
            image(bitmap)
            text("[Owner: $safeOwner] $prompt $langHint Keep it concise (2-3 crisp sentences).")
        }
        try {
            withTimeout(REQUEST_TIMEOUT_MS) {
                val accumulated = StringBuilder()
                val flowStream = try {
                    primaryModel.generateContentStream(imageContent)
                } catch (e: Exception) {
                    if (AiRetryPolicy.isTransientHighDemandError(e)) {
                        fallbackModel.generateContentStream(imageContent)
                    } else {
                        throw e
                    }
                }
                flowStream.collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
                if (accumulated.isBlank()) {
                    throw IllegalStateException("RADHA could not describe this photo right now.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image vision analysis failed", e)
            throw IllegalStateException(
                e.localizedMessage ?: "Unable to analyze the selected photo right now.",
                e
            )
        }
    }
}
