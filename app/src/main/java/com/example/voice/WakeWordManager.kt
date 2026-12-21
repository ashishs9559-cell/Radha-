package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.AssistantLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.os.Build
import java.util.Locale
import kotlin.math.max
import kotlin.math.sqrt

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

data class VadFrameStats(
    val acRms: Double,
    val zeroCrossings: Int
)

object VadFrameAnalyzer {
    private const val MIN_VOICE_ZCR = 12
    private const val MAX_VOICE_ZCR = 250

    fun analyze(samples: ShortArray, count: Int): VadFrameStats {
        if (count <= 1) return VadFrameStats(acRms = 0.0, zeroCrossings = 0)

        var sum = 0.0
        for (i in 0 until count) {
            sum += samples[i].toDouble()
        }
        val mean = sum / count

        var sumSq = 0.0
        var zcr = 0
        var prevCentered = samples[0].toDouble() - mean
        sumSq += prevCentered * prevCentered

        for (i in 1 until count) {
            val centered = samples[i].toDouble() - mean
            sumSq += centered * centered
            if ((prevCentered >= 0.0 && centered < 0.0) || (prevCentered < 0.0 && centered >= 0.0)) {
                zcr++
            }
            prevCentered = centered
        }

        return VadFrameStats(
            acRms = sqrt(sumSq / count),
            zeroCrossings = zcr
        )
    }

    fun isVoiceBandEnergy(stats: VadFrameStats, threshold: Double): Boolean {
        return stats.acRms > threshold && stats.zeroCrossings in MIN_VOICE_ZCR..MAX_VOICE_ZCR
    }
}

/**
 * Keeps the microphone steady using continuous low-power [AudioRecord] Voice Activity Detection
 * with DC-offset removal, startup calibration, and voice-band zero-crossing checks.
 * Android's [SpeechRecognizer] is only opened when real voice-band speech occurs, eliminating
 * repeated mic ON/OFF toggling during silence or ambient room noise.
 */
class WakeWordManager(
    context: Context,
    private val voiceSessionManager: VoiceSessionManager? = null
) {

    companion object {
        private const val TAG = "WakeWordManager"
        private const val PARTIAL_COMMIT_DELAY_MS = 280L
        private const val SAMPLE_RATE_HZ = 16_000
        private const val VAD_FRAME_SAMPLES = 640 // 40ms @ 16kHz
        private const val WARMUP_DISCARD_FRAMES = 4 // ~160ms hardware click discard
        private const val WARMUP_CALIBRATION_FRAMES = 14 // ~560ms total warmup before triggers
        private const val SPEECH_CONSECUTIVE_FRAMES = 5 // ~200ms sustained voice-band speech
        private const val MIN_SPEECH_RMS = 820.0
        private const val MIN_SPEECH_CHECK_COOLDOWN_MS = 2_400L
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val recorderLock = Any()
    private var recognizer: SpeechRecognizer? = null
    private var vadJob: Job? = null

    @Volatile
    private var activeAudioRecord: AudioRecord? = null

    @Volatile
    private var isRecorderReleased = true

    @Volatile
    private var shouldRun = false

    @Volatile
    private var isPausedExternally = false

    @Volatile
    private var isVerifyingSpeech = false

    @Volatile
    private var triggerLock = false

    @Volatile
    private var calibratedNoiseFloor = 240.0

    @Volatile
    private var lastSpeechCheckFinishedMs = 0L

    private var activeLanguage = AssistantLanguage.AUTO
    private var consecutiveErrors = 0
    private var pendingPartialWakeText: String? = null

    private val _state = MutableStateFlow(WakeWordState())
    val state: StateFlow<WakeWordState> = _state.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<WakeWordEvent>(extraBufferCapacity = 4)
    val wakeEvents: SharedFlow<WakeWordEvent> = _wakeEvents.asSharedFlow()

    private val speechCheckRunnable = Runnable {
        if (shouldRun && !isPausedExternally && !triggerLock) {
            startSpeechCheckOnMain()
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
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            mainHandler.removeCallbacks(partialCommitRunnable)
            pendingPartialWakeText = null
            isVerifyingSpeech = false
            lastSpeechCheckFinishedMs = SystemClock.elapsedRealtime()
            destroyRecognizerOnMain()

            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                shouldRun = false
                _state.update {
                    it.copy(
                        isListeningForWakeWord = false,
                        errorMessage = "Microphone permission needed for Hey AI / Hey RADHA wake word."
                    )
                }
                return
            }
            if (triggerLock || isPausedExternally || !shouldRun) return

            consecutiveErrors = (consecutiveErrors + 1).coerceAtMost(5)
            val resumeDelayMs = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_AUDIO -> 1_400L
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 260L
                else -> 700L
            }
            resumeVadAfterDelay(resumeDelayMs)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (triggerLock || isPausedExternally || !shouldRun) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            for (text in matches) {
                val clean = text.trim()
                if (clean.isEmpty()) continue
                val cmd = WakeWordMatcher.extractCommandAfterWakeWord(clean)
                if (cmd != null) {
                    pendingPartialWakeText = clean
                    mainHandler.removeCallbacks(partialCommitRunnable)
                    mainHandler.postDelayed(
                        partialCommitRunnable,
                        if (cmd.isNotBlank()) 420L else PARTIAL_COMMIT_DELAY_MS
                    )
                    Log.d(TAG, "Partial wake word detected: $clean")
                    break
                }
            }
        }

        override fun onResults(results: Bundle?) {
            mainHandler.removeCallbacks(partialCommitRunnable)
            pendingPartialWakeText = null
            isVerifyingSpeech = false
            lastSpeechCheckFinishedMs = SystemClock.elapsedRealtime()
            consecutiveErrors = 0
            destroyRecognizerOnMain()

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
                resumeVadAfterDelay(220L)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun emitWakeEvent(matchedText: String, commandText: String?) {
        if (triggerLock) return
        triggerLock = true
        isVerifyingSpeech = false
        mainHandler.removeCallbacks(partialCommitRunnable)
        mainHandler.removeCallbacks(speechCheckRunnable)
        pendingPartialWakeText = null
        releaseVadAndRecognizer()
        _state.update {
            it.copy(isListeningForWakeWord = false, lastDetectedText = matchedText)
        }
        _wakeEvents.tryEmit(
            WakeWordEvent(
                commandText = commandText,
                detectedPhrase = matchedText
            )
        )
    }

    fun start(language: AssistantLanguage) {
        if (!hasMicPermission()) {
            shouldRun = false
            _state.update {
                it.copy(
                    isListeningForWakeWord = false,
                    errorMessage = "Microphone permission needed for Hey AI / Hey RADHA wake word."
                )
            }
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            shouldRun = false
            _state.update {
                it.copy(
                    isListeningForWakeWord = false,
                    errorMessage = "Speech recognition unavailable on this device."
                )
            }
            return
        }

        val alreadyRunning = shouldRun && !isPausedExternally && (vadJob?.isActive == true || isVerifyingSpeech)
        activeLanguage = language
        shouldRun = true
        isPausedExternally = false
        triggerLock = false
        consecutiveErrors = 0
        _state.update { it.copy(isPaused = false, errorMessage = null) }

        if (!alreadyRunning) {
            startVadLoop()
        }
    }

    fun pauseTemporarily() {
        isPausedExternally = true
        isVerifyingSpeech = false
        triggerLock = false
        pendingPartialWakeText = null
        mainHandler.removeCallbacks(speechCheckRunnable)
        mainHandler.removeCallbacks(partialCommitRunnable)
        releaseVadAndRecognizer()
        _state.update { it.copy(isPaused = true, isListeningForWakeWord = false) }
    }

    /**
     * Pauses wake-word listening and waits cleanly until [AudioRecord] and [SpeechRecognizer]
     * are actually stopped and released so foreground voice input never contends for the mic.
     */
    suspend fun pauseAndAwaitRelease(timeoutMs: Long = 600L) {
        val jobToJoin = vadJob
        pauseTemporarily()
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val vadDone = jobToJoin == null || !jobToJoin.isActive
            if (vadDone && isRecorderReleased && activeAudioRecord == null) {
                break
            }
            delay(25L)
        }
        // Small hardware settle cushion for AudioFlinger handoff
        delay(60L)
    }

    fun resumeIfArmed(language: AssistantLanguage = activeLanguage) {
        activeLanguage = language
        if (!shouldRun || !hasMicPermission()) return
        if (voiceSessionManager?.shouldWakeWordPause() == true) {
            return
        }
        if (!isPausedExternally && (vadJob?.isActive == true || isVerifyingSpeech)) {
            return
        }
        isPausedExternally = false
        triggerLock = false
        _state.update { it.copy(isPaused = false, errorMessage = null) }
        val cooldownExtra = if (voiceSessionManager?.isWithinTtsEchoCooldown() == true) 520L else 320L
        resumeVadAfterDelay(cooldownExtra)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun stop() {
        shouldRun = false
        isPausedExternally = false
        isVerifyingSpeech = false
        triggerLock = false
        pendingPartialWakeText = null
        mainHandler.removeCallbacks(speechCheckRunnable)
        mainHandler.removeCallbacks(partialCommitRunnable)
        releaseVadAndRecognizer()
        _state.update {
            it.copy(isListeningForWakeWord = false, isPaused = false)
        }
    }

    fun updateLanguage(language: AssistantLanguage) {
        activeLanguage = language
    }

    private fun resumeVadAfterDelay(delayMs: Long) {
        if (!shouldRun || isPausedExternally || triggerLock) return
        vadJob?.cancel()
        vadJob = scope.launch {
            delay(delayMs)
            while (scope.isActive && shouldRun && !isPausedExternally && !triggerLock &&
                voiceSessionManager?.shouldWakeWordPause() == true
            ) {
                delay(150L)
            }
            if (shouldRun && !isPausedExternally && !triggerLock && !isVerifyingSpeech) {
                runVadMonitor()
            }
        }
    }

    private fun startVadLoop() {
        vadJob?.cancel()
        vadJob = scope.launch {
            runVadMonitor()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createInitializedRecorder(bufferSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            val candidate = try {
                AudioRecord(
                    source,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            } catch (_: Exception) {
                null
            }
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            try {
                candidate?.release()
            } catch (_: Exception) {
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun runVadMonitor() {
        if (!shouldRun || isPausedExternally || triggerLock || !hasMicPermission()) return

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            delay(2_500L)
            return
        }

        val bufferSize = max(minBuf * 2, VAD_FRAME_SAMPLES * 4)
        var recorder: AudioRecord? = null
        try {
            recorder = createInitializedRecorder(bufferSize)
            if (recorder == null) {
                _state.update { it.copy(isListeningForWakeWord = false) }
                delay(2_500L)
                if (shouldRun && !isPausedExternally && !triggerLock) {
                    startVadLoop()
                }
                return
            }

            synchronized(recorderLock) {
                if (!shouldRun || isPausedExternally || triggerLock) {
                    stopRecorderSafely(recorder)
                    return
                }
                activeAudioRecord = recorder
                isRecorderReleased = false
            }
            recorder.startRecording()
            voiceSessionManager?.enterWakeWordListening()
            _state.update { it.copy(isListeningForWakeWord = true, isPaused = false) }

            val frame = ShortArray(VAD_FRAME_SAMPLES)
            var frameIndex = 0
            var consecutiveSpeech = 0
            var dipTolerance = 0
            var speechDetected = false

            while (scope.isActive && shouldRun && !isPausedExternally && !triggerLock) {
                if (voiceSessionManager?.shouldWakeWordPause() == true) {
                    delay(90L)
                    continue
                }
                val read = recorder.read(frame, 0, frame.size)
                if (read <= 0) {
                    delay(40L)
                    continue
                }

                frameIndex++
                if (frameIndex <= WARMUP_DISCARD_FRAMES) {
                    // Skip initial microphone hardware / AGC startup pop
                    continue
                }

                val stats = VadFrameAnalyzer.analyze(frame, read)
                if (frameIndex <= WARMUP_CALIBRATION_FRAMES) {
                    // Calibrate ambient noise floor quietly before arming triggers
                    calibratedNoiseFloor = (calibratedNoiseFloor * 0.65 + stats.acRms * 0.35)
                        .coerceIn(120.0, 1_400.0)
                    continue
                }

                val threshold = max(MIN_SPEECH_RMS, calibratedNoiseFloor * 3.0)
                val inCooldown =
                    (SystemClock.elapsedRealtime() - lastSpeechCheckFinishedMs) < MIN_SPEECH_CHECK_COOLDOWN_MS ||
                        voiceSessionManager?.isWithinTtsEchoCooldown() == true

                if (!inCooldown && VadFrameAnalyzer.isVoiceBandEnergy(stats, threshold)) {
                    consecutiveSpeech++
                    dipTolerance = 1
                    if (consecutiveSpeech >= SPEECH_CONSECUTIVE_FRAMES) {
                        speechDetected = true
                        break
                    }
                } else {
                    if (consecutiveSpeech >= 2 && dipTolerance > 0) {
                        dipTolerance--
                    } else {
                        consecutiveSpeech = 0
                        calibratedNoiseFloor = (calibratedNoiseFloor * 0.96 + stats.acRms * 0.04)
                            .coerceIn(120.0, 1_400.0)
                    }
                }
            }

            stopRecorderSafely(recorder)
            synchronized(recorderLock) {
                if (activeAudioRecord === recorder) {
                    activeAudioRecord = null
                }
                isRecorderReleased = activeAudioRecord == null
            }

            if (speechDetected && shouldRun && !isPausedExternally && !triggerLock) {
                isVerifyingSpeech = true
                // Wait briefly so AudioFlinger cleanly releases AudioRecord before SpeechRecognizer opens
                mainHandler.removeCallbacks(speechCheckRunnable)
                mainHandler.postDelayed(speechCheckRunnable, 130L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "VAD monitor interrupted: ${e.message}")
            stopRecorderSafely(recorder)
            synchronized(recorderLock) {
                if (activeAudioRecord === recorder) {
                    activeAudioRecord = null
                }
                isRecorderReleased = activeAudioRecord == null
            }
            if (shouldRun && !isPausedExternally && !triggerLock) {
                delay(1_800L)
                startVadLoop()
            }
        }
    }

    private fun startSpeechCheckOnMain() {
        if (!shouldRun || isPausedExternally || triggerLock) {
            isVerifyingSpeech = false
            return
        }
        try {
            destroyRecognizerOnMain()
            val freshRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                setRecognitionListener(listener)
            }
            recognizer = freshRecognizer

            val langTag = when (activeLanguage) {
                AssistantLanguage.AUTO -> Locale.Builder().setLanguage("hi").setRegion("IN").build().toLanguageTag()
                AssistantLanguage.HINDI -> "hi-IN"
                AssistantLanguage.ENGLISH -> "en-IN"
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && activeLanguage == AssistantLanguage.AUTO) {
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                    putStringArrayListExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                        arrayListOf("hi-IN", "en-IN")
                    )
                }
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_050L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1_200L)
            }
            freshRecognizer.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Wake speech check error", e)
            isVerifyingSpeech = false
            lastSpeechCheckFinishedMs = SystemClock.elapsedRealtime()
            destroyRecognizerOnMain()
            resumeVadAfterDelay(1_500L)
        }
    }

    private fun releaseVadAndRecognizer() {
        vadJob?.cancel()
        vadJob = null
        val rec: AudioRecord?
        synchronized(recorderLock) {
            rec = activeAudioRecord
            activeAudioRecord = null
        }
        stopRecorderSafely(rec)
        synchronized(recorderLock) {
            isRecorderReleased = activeAudioRecord == null
        }
        destroyRecognizerOnMain()
    }

    private fun destroyRecognizerOnMain() {
        val action = {
            try {
                recognizer?.cancel()
                recognizer?.destroy()
            } catch (_: Exception) {
            }
            recognizer = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    private fun stopRecorderSafely(recorder: AudioRecord?) {
        if (recorder == null) return
        try {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                recorder.stop()
            }
        } catch (_: Exception) {
        }
        try {
            recorder.release()
        } catch (_: Exception) {
        }
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }
}
