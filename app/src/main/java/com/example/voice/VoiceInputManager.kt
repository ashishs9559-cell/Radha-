package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.data.AssistantLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

data class VoiceInputState(
    val isAvailable: Boolean = true,
    val isListening: Boolean = false,
    val rmsDb: Float = 0f,
    val partialTranscript: String = "",
    val errorMessage: String? = null
)

class VoiceInputManager(
    context: Context,
    private val voiceSessionManager: VoiceSessionManager? = null
) {

    companion object {
        private const val TAG = "VoiceInputManager"
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var preferOfflineForSession = false

    private val _state = MutableStateFlow(
        VoiceInputState(isAvailable = SpeechRecognizer.isRecognitionAvailable(appContext))
    )
    val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

    @Volatile
    private var pendingOneShot: CompletableDeferred<Result<String>>? = null

    private var activeLanguage = AssistantLanguage.AUTO
    private var listenStartElapsedMs = 0L
    private var speechDetectedInSession = false
    private var prematureRetryCount = 0
    @Volatile
    private var isManuallyStopped = false
    @Volatile
    private var lastPartialTranscript = ""

    private val retryStartRunnable = Runnable {
        startRecognizerInternal(activeLanguage, resetRetryCount = false)
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            listenStartElapsedMs = SystemClock.elapsedRealtime()
            _state.update {
                it.copy(isListening = true, partialTranscript = "", errorMessage = null)
            }
        }

        override fun onBeginningOfSpeech() {
            speechDetectedInSession = true
            _state.update { it.copy(isListening = true) }
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (normalized > 0.25f) {
                speechDetectedInSession = true
            }
            _state.update { it.copy(rmsDb = normalized) }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.update { it.copy(rmsDb = 0f) }
        }

        override fun onError(error: Int) {
            if (isManuallyStopped) {
                isManuallyStopped = false
                destroyRecognizerOnMain()
                _state.update { it.copy(isListening = false, rmsDb = 0f, partialTranscript = "", errorMessage = null) }
                return
            }

            val elapsed = SystemClock.elapsedRealtime() - listenStartElapsedMs
            val isNetworkFailure = error == SpeechRecognizer.ERROR_NETWORK ||
                error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
            if (isNetworkFailure && !preferOfflineForSession && prematureRetryCount == 0 && pendingOneShot == null) {
                preferOfflineForSession = true
                prematureRetryCount = 1
                Log.w(TAG, "Speech network error=$error; retrying with EXTRA_PREFER_OFFLINE=true")
                destroyRecognizerOnMain()
                mainHandler.removeCallbacks(retryStartRunnable)
                mainHandler.postDelayed(retryStartRunnable, 220L)
                return
            }

            val isTransientHandoff = (
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_CLIENT ||
                    (error == SpeechRecognizer.ERROR_NO_MATCH && !speechDetectedInSession && elapsed < 1_000L) ||
                    (error == SpeechRecognizer.ERROR_AUDIO && !speechDetectedInSession && elapsed < 800L)
                )

            if (isTransientHandoff && prematureRetryCount == 0 && pendingOneShot == null) {
                prematureRetryCount = 1
                Log.w(TAG, "Transient SpeechRecognizer error=$error (${elapsed}ms); recreating & retrying once")
                destroyRecognizerOnMain()
                mainHandler.removeCallbacks(retryStartRunnable)
                mainHandler.postDelayed(retryStartRunnable, 260L)
                return
            }

            // If we already captured usable partial speech and hit NO_MATCH/TIMEOUT, deliver it cleanly.
            val salvagedPartial = lastPartialTranscript.trim()
            lastPartialTranscript = ""
            if (salvagedPartial.isNotEmpty() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                destroyRecognizerOnMain()
                val deferred = pendingOneShot
                pendingOneShot = null
                _state.update { it.copy(isListening = false, rmsDb = 0f, partialTranscript = "", errorMessage = null) }
                if (deferred != null) {
                    deferred.complete(Result.success(salvagedPartial))
                } else {
                    _finalTranscripts.tryEmit(salvagedPartial)
                }
                return
            }

            if (error == SpeechRecognizer.ERROR_AUDIO ||
                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                error == SpeechRecognizer.ERROR_CLIENT ||
                error == SpeechRecognizer.ERROR_SERVER
            ) {
                destroyRecognizerOnMain()
            }

            val mappedVoiceError = VoiceErrorHandler.fromSpeechRecognizerCode(error)
            val message = if (error == SpeechRecognizer.ERROR_CLIENT) null else mappedVoiceError.messageFor(activeLanguage)
            Log.w(TAG, "SpeechRecognizer error code=$error ($message)")
            _state.update {
                it.copy(
                    isListening = false,
                    rmsDb = 0f,
                    partialTranscript = "",
                    errorMessage = if (pendingOneShot != null) null else message
                )
            }
            if (pendingOneShot == null) {
                voiceSessionManager?.reportError(mappedVoiceError)
            }
            val deferred = pendingOneShot
            if (deferred != null) {
                pendingOneShot = null
                deferred.complete(
                    Result.failure(IllegalStateException(message ?: "Speech recognition cancelled"))
                )
            }
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
                .ifEmpty { lastPartialTranscript.trim() }
            lastPartialTranscript = ""
            val manualStop = isManuallyStopped
            isManuallyStopped = false
            val deferred = pendingOneShot
            pendingOneShot = null
            _state.update {
                it.copy(
                    isListening = false,
                    rmsDb = 0f,
                    partialTranscript = "",
                    errorMessage = if (best.isEmpty() && deferred == null && !manualStop) {
                        "I couldn't hear anything. Please try again."
                    } else {
                        null
                    }
                )
            }
            if (deferred != null) {
                if (best.isNotEmpty()) {
                    deferred.complete(Result.success(best))
                } else {
                    deferred.complete(Result.failure(IllegalStateException("No speech detected.")))
                }
            } else if (best.isNotEmpty()) {
                _finalTranscripts.tryEmit(best)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
                speechDetectedInSession = true
                lastPartialTranscript = partial
                _state.update { it.copy(partialTranscript = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun startListening(language: AssistantLanguage) {
        pendingOneShot?.cancel()
        pendingOneShot = null
        mainHandler.removeCallbacks(retryStartRunnable)
        startRecognizerInternal(language, resetRetryCount = true)
    }

    suspend fun listenOnce(
        language: AssistantLanguage,
        timeoutMs: Long = 12_000L
    ): Result<String> {
        pendingOneShot?.cancel()
        mainHandler.removeCallbacks(retryStartRunnable)
        val deferred = CompletableDeferred<Result<String>>()
        pendingOneShot = deferred
        startRecognizerInternal(language, resetRetryCount = true)

        val result = withTimeoutOrNull(timeoutMs) {
            deferred.await()
        }
        if (result == null) {
            pendingOneShot = null
            stopListening()
            return Result.failure(IllegalStateException("Caller speech timed out."))
        }
        return result
    }

    private fun startRecognizerInternal(
        language: AssistantLanguage,
        resetRetryCount: Boolean
    ) {
        activeLanguage = language
        isManuallyStopped = false
        lastPartialTranscript = ""
        if (resetRetryCount) {
            prematureRetryCount = 0
            preferOfflineForSession = false
        }
        speechDetectedInSession = false
        listenStartElapsedMs = SystemClock.elapsedRealtime()

        val launch: () -> Unit = {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _state.update {
                    it.copy(
                        isAvailable = false,
                        isListening = false,
                        errorMessage = "Speech recognition service is unavailable on this device."
                    )
                }
                pendingOneShot?.let {
                    pendingOneShot = null
                    it.complete(Result.failure(IllegalStateException("Speech recognition unavailable.")))
                }
            } else {
                try {
                    if (speechRecognizer == null) {
                        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                            setRecognitionListener(recognitionListener)
                        }
                    } else {
                        speechRecognizer?.cancel()
                    }

                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                        )
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechTag)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechTag)
                        putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && language == AssistantLanguage.AUTO) {
                            putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                            putStringArrayListExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                                arrayListOf("hi-IN", "en-IN")
                            )
                        }
                        if (preferOfflineForSession) {
                            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        }
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_600L)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4_000L)
                    }

                    _state.update {
                        it.copy(
                            isAvailable = true,
                            isListening = true,
                            partialTranscript = "",
                            errorMessage = null
                        )
                    }
                    voiceSessionManager?.enterRecording()
                    speechRecognizer?.startListening(intent)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start SpeechRecognizer", e)
                    _state.update {
                        it.copy(
                            isListening = false,
                            rmsDb = 0f,
                            errorMessage = e.localizedMessage ?: "Could not start voice input."
                        )
                    }
                    pendingOneShot?.let {
                        pendingOneShot = null
                        it.complete(Result.failure(e))
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            launch()
        } else {
            mainHandler.post(launch)
        }
    }

    fun stopListening() {
        isManuallyStopped = true
        lastPartialTranscript = ""
        mainHandler.removeCallbacks(retryStartRunnable)
        pendingOneShot?.let {
            pendingOneShot = null
            it.complete(Result.failure(IllegalStateException("Stopped listening.")))
        }
        mainHandler.post {
            destroyRecognizerOnMain()
            _state.update { it.copy(isListening = false, rmsDb = 0f, partialTranscript = "", errorMessage = null) }
        }
    }

    private fun destroyRecognizerOnMain() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying SpeechRecognizer", e)
        }
        speechRecognizer = null
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun release() {
        isManuallyStopped = true
        mainHandler.removeCallbacks(retryStartRunnable)
        mainHandler.post {
            destroyRecognizerOnMain()
        }
    }
}
