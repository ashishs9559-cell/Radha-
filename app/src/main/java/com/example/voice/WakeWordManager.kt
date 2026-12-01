package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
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
    private val WAKE_PREFIX_REGEX = Regex(
        pattern = "^\\s*(?:hey|he|hi|ok|okay|हे|हेय)\\s+(?:radha|rada|radhaa|राधा|रादा)[,!?.:\\-\\s]*(.*)$",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val WAKE_CONTAINS_REGEX = Regex(
        pattern = "(?:hey|he|ok|okay|हे)\\s+(?:radha|rada|radhaa|राधा|रादा)[,!?.:\\-\\s]*(.*)$",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /**
     * Returns null if no wake word was matched.
     * Returns "" if only the wake word was spoken (e.g. "Hey RADHA").
     * Returns the trailing command if spoken in one breath (e.g. "Hey RADHA open my schedule").
     */
    fun extractCommandAfterWakeWord(transcript: String): String? {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return null

        val prefixMatch = WAKE_PREFIX_REGEX.matchEntire(cleaned)
        if (prefixMatch != null) {
            return prefixMatch.groupValues.getOrNull(1)?.trim().orEmpty()
        }

        val containsMatch = WAKE_CONTAINS_REGEX.find(cleaned)
        if (containsMatch != null) {
            return containsMatch.groupValues.getOrNull(1)?.trim().orEmpty()
        }
        return null
    }
}

class WakeWordManager(context: Context) {

    companion object {
        private const val TAG = "WakeWordManager"
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var shouldRun = false
    private var isPausedExternally = false
    private var activeLanguage = AssistantLanguage.AUTO
    private var triggerLock = false

    private val _state = MutableStateFlow(WakeWordState())
    val state: StateFlow<WakeWordState> = _state.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<WakeWordEvent>(extraBufferCapacity = 4)
    val wakeEvents: SharedFlow<WakeWordEvent> = _wakeEvents.asSharedFlow()

    private val restartRunnable = Runnable {
        if (shouldRun && !isPausedExternally) {
            startCycleOnMain()
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            triggerLock = false
            _state.update { it.copy(isListeningForWakeWord = true, errorMessage = null) }
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            _state.update { it.copy(isListeningForWakeWord = false) }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                shouldRun = false
                _state.update {
                    it.copy(errorMessage = "Microphone permission needed for Hey RADHA wake word.")
                }
                return
            }
            val delayMs = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 2_200L
                else -> 450L
            }
            scheduleRestart(delayMs)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isEmpty() || triggerLock) return

            val command = WakeWordMatcher.extractCommandAfterWakeWord(text)
            if (command != null && command.isEmpty()) {
                // Only wake word spoken; wait briefly or trigger immediately if exact match
                Log.d(TAG, "Partial wake word detected: $text")
            }
        }

        override fun onResults(results: Bundle?) {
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

            if (matchedText != null && !triggerLock) {
                triggerLock = true
                _state.update {
                    it.copy(isListeningForWakeWord = false, lastDetectedText = matchedText)
                }
                _wakeEvents.tryEmit(
                    WakeWordEvent(
                        commandText = extractedCommand?.takeIf { it.isNotBlank() },
                        detectedPhrase = matchedText
                    )
                )
                // Pause slightly while active assistant handles the request
                scheduleRestart(2_500L)
            } else {
                scheduleRestart(400L)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun start(language: AssistantLanguage) {
        activeLanguage = language
        shouldRun = true
        isPausedExternally = false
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
        _state.update { it.copy(isPaused = true, isListeningForWakeWord = false) }
        mainHandler.removeCallbacks(restartRunnable)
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
        _state.update { it.copy(isPaused = false) }
        scheduleRestart(600L)
    }

    fun stop() {
        shouldRun = false
        isPausedExternally = false
        mainHandler.removeCallbacks(restartRunnable)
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
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Wake cycle restart error", e)
            scheduleRestart(2_000L)
        }
    }
}
