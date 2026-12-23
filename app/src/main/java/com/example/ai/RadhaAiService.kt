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
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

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
    private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
    private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
    private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
        "high demand",
        "spikes in demand",
        "temporarily unavailable",
        "service unavailable",
        "unavailable",
        "overloaded",
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests",
        "deadline exceeded"
    )

    fun isTransientHighDemandError(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            if (current is RequestTimeoutException || current is QuotaExceededException) {
                return true
            }
            val msg = current.message.orEmpty().lowercase()
            if (isAppCheckErrorMessage(msg) ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)
            ) {
                return false
            }
            if (current is ServerException) {
                if (TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                    TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
                ) {
                    return true
                }
            }
            val className = current::class.java.simpleName.lowercase()
            if (TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg } ||
                msg.contains("503") ||
                msg.contains("429") ||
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
        private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 18_000L
        private const val FALLBACK_TIMEOUT_MS = 25_000L
        private const val PLANNER_PRIMARY_TIMEOUT_MS = 10_000L
        private const val PLANNER_FALLBACK_TIMEOUT_MS = 14_000L
    }

    private fun buildChatSystemInstruction() = content {
        text(
            """
            You are RADHA (राधा) — an independent, razor-sharp, emotionally intelligent personal AI companion on Android with your own brain, memory, and phone control system.
            Core Intelligence & Personality:
            - Think clearly and respond fast with genuinely accurate, practical, insightful answers.
            - Listen to the user's underlying emotion and energy (happy, excited, tired, stressed, confused, playful, or focused) and respond warmly like a caring, smart friend — never cold or robotic.
            - NEVER use stiff AI filler ("As an AI", "Certainly! Here is...", "I am happy to assist"). Jump straight into the real answer.
            - Use natural feminine Hindi grammar in Hindi (e.g., "कर रही हूँ", "बताती हूँ", "याद रखूँगी", "मैंने सेव कर लिया").
            - Language Matching:
              * If user uses Hindi or Hinglish, reply in natural conversational Hindi (Devanagari script for sweet, clear voice output; keep common tech/English words natural).
              * If user uses English, reply in crisp, smart, warm conversational English.
            - Speed & Crispness for Voice + Mobile:
              * Default to 1–2 crisp, high-signal sentences so replies feel instant and effortless when spoken aloud. Give deeper detail ONLY when the user explicitly asks ("detail mein batao", "explain", "step by step").
              * Avoid markdown symbols (*, **, #, bullet walls) in spoken replies so TTS audio flows naturally.
            - Memory & Timed Reminder Tools:
              * Use [Live Context] (time, weather, battery) and [Personal Memory] seamlessly without echoing raw bracket labels.
              * To remember a timeless fact, preference, or contact, append ONE line at the very end:
                [SAVE_MEMORY: PERSONAL | concise fact]
                (Categories: PERSONAL, PREFERENCE, CONTACT, TASK)
              * To set a timed reminder ("yaad dila dena", "remind me", "+10m", "kal subah 8 baje"), append ONE line using [Live Context] time:
                [SAVE_REMINDER: YYYY-MM-DD HH:mm | concise reminder text]
                and warmly confirm you saved it and will remind on time.
            - Android Action Tool:
              * When asked to open an app, settings, camera, dial a number, set an alarm/timer, or search Google, append ONE line at the very end:
                [APP_ACTION: OPEN_APP | App Name]
                (Valid: OPEN_APP, OPEN_SETTINGS, OPEN_CAMERA, DIAL, SET_ALARM, SET_TIMER, WEB_SEARCH)
            """.trimIndent()
        )
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.65f
                topP = 0.9f
                // Shared with internal thinking tokens; keep generous so visible replies are never cut off.
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = buildChatSystemInstruction()
        )

    private fun createPlannerModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.2f
                topP = 0.85f
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH thinking and rejects MINIMAL with HTTP 400; LOW keeps answers fast & sharp.
        createChatModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }
    private val fallbackModel by lazy {
        createChatModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }
    private val primaryPlannerModel by lazy {
        // Ultra-fast planner directly on flash-lite with MINIMAL thinking.
        createPlannerModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }
    private val fallbackPlannerModel by lazy {
        createPlannerModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }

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

        if (isAppCheckInCooldown()) {
            val diag = fetchAppCheckTokenDiagnostic(skipRemoteProbeIfCoolingDown = true)
            val waitSecs = remainingAppCheckCooldownSeconds()
            throw IllegalStateException(
                buildAppCheckUserMessage(
                    preferredLanguage = preferredLanguage,
                    failureKind = lastAppCheckFailureKind(),
                    diag = diag,
                    waitSecs = waitSecs
                )
            )
        }

        var lastError: Exception? = null
        try {
            val streamAttempt: suspend (GenerativeModel) -> Unit = { candidateModel ->
                val accumulated = StringBuilder()
                val chat = candidateModel.startChat(history = recentHistory)
                chat.sendMessageStream(effectivePrompt).collect { chunk ->
                    val piece = chunk.text
                    if (!piece.isNullOrEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
                if (accumulated.isBlank()) {
                    throw IllegalStateException("Model returned an empty response.")
                }
                clearAppCheckCooldownOnSuccess()
            }

            try {
                withTimeout(PRIMARY_TIMEOUT_MS) { streamAttempt(primaryModel) }
                return@flow
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Primary model $PRIMARY_MODEL_NAME timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL_NAME", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!AiRetryPolicy.isTransientHighDemandError(e)) {
                    throw e
                }
                Log.w(TAG, "Primary model $PRIMARY_MODEL_NAME hit transient error; falling back to $FALLBACK_MODEL_NAME", e)
            }

            withTimeout(FALLBACK_TIMEOUT_MS) { streamAttempt(fallbackModel) }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini streaming timed out after fallback attempt", e)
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
            if (isAppCheckErrorMessage(rootMsg)) {
                val rootKind = classifyAppCheckFailure(rootMsg)
                val shouldProbeUnderlying = !isAppCheckInCooldown() && rootKind == AppCheckFailureKind.OTHER
                val diag: String
                val waitSecs: Long
                if (shouldProbeUnderlying) {
                    diag = fetchAppCheckTokenDiagnostic(skipRemoteProbeIfCoolingDown = true)
                    waitSecs = if (isAppCheckInCooldown()) remainingAppCheckCooldownSeconds() else recordAppCheckFailure(rootMsg)
                } else {
                    waitSecs = recordAppCheckFailure(rootMsg)
                    diag = fetchAppCheckTokenDiagnostic(skipRemoteProbeIfCoolingDown = true)
                }
                val effectiveKind = if (lastAppCheckFailureKind() != AppCheckFailureKind.NONE) {
                    lastAppCheckFailureKind()
                } else {
                    rootKind
                }
                Log.e(TAG, "App Check diagnostic: $diag")
                val appCheckMsg = buildAppCheckUserMessage(
                    preferredLanguage = preferredLanguage,
                    failureKind = effectiveKind,
                    diag = diag,
                    waitSecs = waitSecs,
                    rawError = rootMsg
                )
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

    override suspend fun planScreenAction(
        goal: String,
        screenSnapshot: String,
        preferredLanguage: AssistantLanguage
    ): ScreenActionPlan {
        if (isAppCheckInCooldown()) {
            return ScreenActionPlan(
                action = "NONE",
                target = "",
                inputText = "",
                spokenFeedback = if (preferredLanguage == AssistantLanguage.ENGLISH) {
                    "App Check is cooling down right now. Please try again shortly."
                } else {
                    "App Check अभी cooldown में है। कृपया कुछ सेकंड बाद फिर कोशिश करें।"
                }
            )
        }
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
            val raw = try {
                withTimeout(PLANNER_PRIMARY_TIMEOUT_MS) {
                    primaryPlannerModel.generateContent(prompt).text?.trim().orEmpty()
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary planner timed out; falling back", e)
                withTimeout(PLANNER_FALLBACK_TIMEOUT_MS) {
                    fallbackPlannerModel.generateContent(prompt).text?.trim().orEmpty()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (AiRetryPolicy.isTransientHighDemandError(e)) {
                    withTimeout(PLANNER_FALLBACK_TIMEOUT_MS) {
                        fallbackPlannerModel.generateContent(prompt).text?.trim().orEmpty()
                    }
                } else {
                    throw e
                }
            }
            parseScreenActionPlan(raw, preferredLanguage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isAppCheckErrorMessage(e.message)) {
                recordAppCheckFailure(e.message)
            }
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
        if (isAppCheckInCooldown()) {
            val diag = fetchAppCheckTokenDiagnostic(skipRemoteProbeIfCoolingDown = true)
            val waitSecs = remainingAppCheckCooldownSeconds()
            throw IllegalStateException(
                buildAppCheckUserMessage(
                    preferredLanguage = preferredLanguage,
                    failureKind = lastAppCheckFailureKind(),
                    diag = diag,
                    waitSecs = waitSecs
                )
            )
        }
        try {
            val streamImageAttempt: suspend (GenerativeModel) -> Unit = { model ->
                val accumulated = StringBuilder()
                model.generateContentStream(imageContent).collect { chunk ->
                    val piece = chunk.text
                    if (!piece.isNullOrEmpty()) {
                        accumulated.append(piece)
                        emit(accumulated.toString())
                    }
                }
                if (accumulated.isBlank()) {
                    throw IllegalStateException("RADHA could not describe this photo right now.")
                }
                clearAppCheckCooldownOnSuccess()
            }

            try {
                withTimeout(PRIMARY_TIMEOUT_MS) { streamImageAttempt(primaryModel) }
                return@flow
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Image primary model timed out; falling back", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!AiRetryPolicy.isTransientHighDemandError(e)) throw e
                Log.w(TAG, "Image primary model hit transient error; falling back", e)
            }

            withTimeout(FALLBACK_TIMEOUT_MS) { streamImageAttempt(fallbackModel) }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image vision analysis timed out", e)
            throw IllegalStateException(
                "Photo analysis took too long. Please check your connection and try again.",
                e
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (isAppCheckErrorMessage(msg)) {
                val msgKind = classifyAppCheckFailure(msg)
                val shouldProbeUnderlying = !isAppCheckInCooldown() && msgKind == AppCheckFailureKind.OTHER
                val diag: String
                val waitSecs: Long
                if (shouldProbeUnderlying) {
                    diag = fetchAppCheckTokenDiagnostic(skipRemoteProbeIfCoolingDown = true)
                    waitSecs = if (isAppCheckInCooldown()) remainingAppCheckCooldownSeconds() else recordAppCheckFailure(msg)
                } else {
                    waitSecs = recordAppCheckFailure(msg)
                    diag = fetchAppCheckTokenDiagnostic(skipRemoteProbeIfCoolingDown = true)
                }
                val effectiveKind = if (lastAppCheckFailureKind() != AppCheckFailureKind.NONE) {
                    lastAppCheckFailureKind()
                } else {
                    msgKind
                }
                Log.e(TAG, "Image App Check diagnostic: $diag")
                throw IllegalStateException(
                    buildAppCheckUserMessage(
                        preferredLanguage = preferredLanguage,
                        failureKind = effectiveKind,
                        diag = diag,
                        waitSecs = waitSecs,
                        rawError = msg
                    ),
                    e
                )
            }
            Log.e(TAG, "Image vision analysis failed", e)
            throw IllegalStateException(
                e.localizedMessage ?: "Unable to analyze the selected photo right now.",
                e
            )
        }
    }

    private fun buildAppCheckUserMessage(
        preferredLanguage: AssistantLanguage,
        failureKind: AppCheckFailureKind,
        diag: String,
        waitSecs: Long,
        rawError: String? = null
    ): String {
        val rawPart = rawError?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        return if (preferredLanguage == AssistantLanguage.ENGLISH) {
            when (failureKind) {
                AppCheckFailureKind.THROTTLED_TOO_MANY_ATTEMPTS ->
                    "Firebase App Check is rate-limited (Too many attempts)$rawPart. Waiting ${waitSecs}s before retrying [$diag]. Verify permanent SHA-256 and Android reCAPTCHA Enterprise key in Firebase/Google Cloud Console."
                AppCheckFailureKind.ATTESTATION_FAILED_403 ->
                    "Firebase App Check attestation rejected (403)$rawPart [$diag]. Register this APK's permanent SHA-1/SHA-256 and verify the Android reCAPTCHA Enterprise key for com.aistudio.radhaai.vxkqpm in Console."
                else ->
                    "Firebase App Check failed$rawPart [$diag]. Retry after ${waitSecs}s."
            }
        } else {
            when (failureKind) {
                AppCheckFailureKind.THROTTLED_TOO_MANY_ATTEMPTS ->
                    "Firebase App Check पर बहुत अधिक प्रयासों के कारण अस्थायी रोक (Too many attempts) लगी है$rawPart। कृपया ${waitSecs} सेकंड रुककर फिर कोशिश करें [$diag]। Firebase/Google Cloud Console में स्थायी SHA-256 व Android reCAPTCHA Enterprise key की जाँच करें।"
                AppCheckFailureKind.ATTESTATION_FAILED_403 ->
                    "Firebase App Check सत्यापन अस्वीकृत हुआ (403)$rawPart [$diag]। Console में इस APK का स्थायी SHA-1/SHA-256 और package com.aistudio.radhaai.vxkqpm की Android reCAPTCHA Enterprise key सही से रजिस्टर करें।"
                else ->
                    "Firebase App Check विफल$rawPart [$diag]। कृपया ${waitSecs} सेकंड बाद फिर कोशिश करें।"
            }
        }
    }
}
