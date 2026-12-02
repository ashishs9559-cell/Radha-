package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.AssistantLanguage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class WakeWordEvent(
    val commandText: String?,
    val detectedPhrase: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class WakeWordState(
    val isListeningForWakeWord: Boolean = false,
    val isPaused: Boolean = false,
    val lastDetectedText: String = "",
    val errorMessage: String? = null
)

object WakeWordMatcher {
    private const val WAKE_PREFIX_WORD = "(?:hey|he|hi|hello|ok|okay|are|arey|हे|हेय|हेलो|हैलो|ओके|अरे|सुनो)"
    private const val WAKE_NAME_GROUP =
        "(?:radha|rada|radhaa|radhe|राधा|रादा|राधे|a\\.\\s*i\\.?|a\\.?i\\.?|a\\s+i|ai|ei|ए\\s*आई|एआई|ए\\.आई\\.)"

    private val WAKE_PREFIX_REGEX = Regex(
        pattern = "^\\s*$WAKE_PREFIX_WORD\\s+$WAKE_NAME_GROUP(?=$|[\\s,!?.।:\\-])[,!?.।:\\-\\s]*(.*)$",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val WAKE_CONTAINS_REGEX = Regex(
        pattern = "(?:hey|he|hi|hello|ok|okay|हे|हेय|हेलो|हैलो|ओके)\\s+$WAKE_NAME_GROUP(?=$|[\\s,!?.।:\\-])[,!?.।:\\-\\s]*(.*)$",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /**
     * Returns null if no wake word was matched.
     * Returns "" if only the wake word was spoken (e.g. "Hey RADHA").
     * Returns the trailing command if spoken in one breath (e.g. "Hey RADHA YouTube kholo").
     */
    fun extractCommandAfterWakeWord(transcript: String): String? {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return null

        val prefixMatch = WAKE_PREFIX_REGEX.matchEntire(cleaned)
        if (prefixMatch != null) {
            return prefixMatch.groupValues.getOrNull(1)?.trim()
                ?.trimEnd('.', ',', '!', '?', '।')
                ?.trim()
                .orEmpty()
        }

        val containsMatch = WAKE_CONTAINS_REGEX.find(cleaned)
        if (containsMatch != null) {
            return containsMatch.groupValues.getOrNull(1)?.trim()
                ?.trimEnd('.', ',', '!', '?', '।')
                ?.trim()
                .orEmpty()
        }
        return null
    }
}

class WakeWordManager(context: Context) {

    companion object {
        private const val TAG = "WakeWordManager"
        private const val PARTIAL_COMMIT_DELAY_MS = 260L
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var shouldRun = false
    private var isPausedExternally = false
    private var activeLanguage = AssistantLanguage.AUTO
    private var triggerLock = false
    private var consecutiveErrors = 0
    private var pendingPartialWakeText: String? = null

    private val _state = MutableStateFlow(WakeWordState())
    val state: StateFlow<WakeWordState> = _state.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<WakeWordEvent>(extraBufferCapacity = 4)
    val wakeEvents: SharedFlow<WakeWordEvent> = _wakeEvents.asSharedFlow()

    private val restartRunnable = Runnable {
        if (shouldRun && !isPausedExternally) {
            startCycleOnMain()
        }
    }

    private val partialCommitRunnable = Runnable {
        val candidate = pendingPartialWakeText ?: return@Runnable
        if (!shouldRun || isPausedExternally || triggerLock) return@Runnable
        val cmd = WakeWordMatcher.extractCommandAfterWakeWord(candidate) ?: return@Runnable
        emitWakeEvent(candidate, cmd.takeIf { it.isNotBlank() })
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            triggerLock = false
            pendingPartialWakeText = null
            consecutiveErrors = 0
            mainHandler.removeCallbacks(partialCommitRunnable)
            _state.update { it.copy(isListeningForWakeWord = true, errorMessage = null) }
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            mainHandler.removeCallbacks(partialCommitRunnable)
            pendingPartialWakeText = null
            _state.update { it.copy(isListeningForWakeWord = false) }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                shouldRun = false
                _state.update {
                    it.copy(errorMessage = "Microphone permission needed for Hey AI / Hey RADHA wake word.")
                }
                return
            }
            if (triggerLock || isPausedExternally || !shouldRun) return

            consecutiveErrors = (consecutiveErrors + 1).coerceAtMost(5)
            if (consecutiveErrors >= 2 && (
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_CLIENT ||
                        error == SpeechRecognizer.ERROR_AUDIO
                    )
            ) {
                try {
                    recognizer?.destroy()
                } catch (_: Exception) {
                }
                recognizer = null
            }
            val delayMs = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_AUDIO -> (1_200L * consecutiveErrors).coerceAtMost(5_000L)
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 450L
                else -> (600L * consecutiveErrors).coerceAtMost(3_000L)
            }
            scheduleRestart(delayMs)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (triggerLock || isPausedExternally || !shouldRun) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            for (text in matches) {
                val clean = text.trim()
                if (clean.isEmpty()) continue
                val cmd = WakeWordMatcher.extractCommandAfterWakeWord(clean)
                if (cmd != null) {
                    // Wait briefly to see if a trailing command ("Hey Radha YouTube kholo") follows;
                    // otherwise fire promptly without waiting for full end-of-speech timeout.
                    pendingPartialWakeText = clean
                    mainHandler.removeCallbacks(partialCommitRunnable)
                    mainHandler.postDelayed(
                        partialCommitRunnable,
                        if (cmd.isNotBlank()) 450L else PARTIAL_COMMIT_DELAY_MS
                    )
                    Log.d(TAG, "Partial wake word detected: $clean")
                    break
                }
            }
        }

        override fun onResults(results: Bundle?) {
            mainHandler.removeCallbacks(partialCommitRunnable)
            pendingPartialWakeText = null
            consecutiveErrors = 0

            if (triggerLock || isPausedExternally || !shouldRun) return

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            var matchedText: String? = null
            var extractedCommand: String? = null

            for (candidate in matches) {
                val cmd = WakeWordMatcher.extractCommandAfterWakeWord(candidate)
                if (cmd != null) {
                    matchedText = candidate
                    extractedCommand = cmd
                    break
                }
            }

            if (matchedText != null) {
                emitWakeEvent(matchedText, extractedCommand?.takeIf { it.isNotBlank() })
            } else {
                scheduleRestart(250L)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun emitWakeEvent(matchedText: String, commandText: String?) {
        if (triggerLock) return
        triggerLock = true
        mainHandler.removeCallbacks(partialCommitRunnable)
        pendingPartialWakeText = null
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
        _state.update {
            it.copy(isListeningForWakeWord = false, lastDetectedText = matchedText)
        }
        _wakeEvents.tryEmit(
            WakeWordEvent(
                commandText = commandText,
                detectedPhrase = matchedText
            )
        )
        // Safety fallback restart in case coordinator doesn't call resumeIfArmed
        scheduleRestart(4_500L)
    }

    fun start(language: AssistantLanguage) {
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            shouldRun = false
            _state.update {
                it.copy(
                    isListeningForWakeWord = false,
                    errorMessage = "Microphone permission needed for Hey AI / Hey RADHA wake word."
                )
            }
            return
        }

        activeLanguage = language
        shouldRun = true
        isPausedExternally = false
        consecutiveErrors = 0
        _state.update { it.copy(isPaused = false, errorMessage = null) }
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                shouldRun = false
                _state.update {
                    it.copy(
                        isListeningForWakeWord = false,
                        errorMessage = "Speech recognition unavailable on this device."
                    )
                }
                return@post
            }
            startCycleOnMain()
        }
    }

    fun pauseTemporarily() {
        isPausedExternally = true
        triggerLock = false
        pendingPartialWakeText = null
        _state.update { it.copy(isPaused = true, isListeningForWakeWord = false) }
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(partialCommitRunnable)
        mainHandler.post {
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun resumeIfArmed(language: AssistantLanguage = activeLanguage) {
        activeLanguage = language
        if (!shouldRun) return
        isPausedExternally = false
        triggerLock = false
        _state.update { it.copy(isPaused = false) }
        scheduleRestart(300L)
    }

    fun stop() {
        shouldRun = false
        isPausedExternally = false
        triggerLock = false
        pendingPartialWakeText = null
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(partialCommitRunnable)
        mainHandler.post {
            try {
                recognizer?.cancel()
                recognizer?.destroy()
            } catch (_: Exception) {
            }
            recognizer = null
            _state.update {
                it.copy(isListeningForWakeWord = false, isPaused = false)
            }
        }
    }

    fun updateLanguage(language: AssistantLanguage) {
        activeLanguage = language
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (shouldRun && !isPausedExternally) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun startCycleOnMain() {
        if (!shouldRun || isPausedExternally) return
        try {
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                    setRecognitionListener(listener)
                }
            } else {
                recognizer?.cancel()
            }

            val langTag = when (activeLanguage) {
                AssistantLanguage.AUTO -> Locale.Builder().setLanguage("en").setRegion("IN").build().toLanguageTag()
                AssistantLanguage.HINDI -> "hi-IN"
                AssistantLanguage.ENGLISH -> "en-IN"
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 550L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 850L)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Wake cycle restart error", e)
            scheduleRestart(2_000L)
        }
    }
}
