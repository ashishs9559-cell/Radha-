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

class VoiceInputManager(context: Context) {

    companion object {
        private const val TAG = "VoiceInputManager"
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow(
        VoiceInputState(isAvailable = SpeechRecognizer.isRecognitionAvailable(appContext))
    )
    val state: StateFlow<VoiceInputState> = _state.asStateFlow()

    private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

    @Volatile
    private var pendingOneShot: CompletableDeferred<Result<String>>? = null

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.update {
                it.copy(isListening = true, partialTranscript = "", errorMessage = null)
            }
        }

        override fun onBeginningOfSpeech() {
            _state.update { it.copy(isListening = true) }
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _state.update { it.copy(rmsDb = normalized) }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.update { it.copy(rmsDb = 0f) }
        }

        override fun onError(error: Int) {
            val message = mapSpeechError(error)
            Log.w(TAG, "SpeechRecognizer error code=$error ($message)")
            _state.update {
                it.copy(
                    isListening = false,
                    rmsDb = 0f,
                    partialTranscript = "",
                    errorMessage = if (pendingOneShot != null) null else message
                )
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
            val deferred = pendingOneShot
            pendingOneShot = null
            _state.update {
                it.copy(
                    isListening = false,
                    rmsDb = 0f,
                    partialTranscript = "",
                    errorMessage = if (best.isEmpty() && deferred == null) {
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
                _state.update { it.copy(partialTranscript = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun startListening(language: AssistantLanguage) {
        pendingOneShot?.cancel()
        pendingOneShot = null
        startRecognizerInternal(language)
    }

    suspend fun listenOnce(
        language: AssistantLanguage,
        timeoutMs: Long = 12_000L
    ): Result<String> {
        pendingOneShot?.cancel()
        val deferred = CompletableDeferred<Result<String>>()
        pendingOneShot = deferred
        startRecognizerInternal(language)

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

    private fun startRecognizerInternal(language: AssistantLanguage) {
        mainHandler.post {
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
                return@post
            }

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
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 750L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
                }

                _state.update {
                    it.copy(
                        isAvailable = true,
                        isListening = true,
                        partialTranscript = "",
                        errorMessage = null
                    )
                }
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

    fun stopListening() {
        pendingOneShot?.let {
            pendingOneShot = null
            it.complete(Result.failure(IllegalStateException("Stopped listening.")))
        }
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping SpeechRecognizer", e)
            }
            _state.update { it.copy(isListening = false, rmsDb = 0f) }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun release() {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
            } catch (e: Exception) {
                Log.w(TAG, "Error destroying SpeechRecognizer", e)
            }
            speechRecognizer = null
        }
    }

    private fun mapSpeechError(error: Int): String? = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Please check your microphone."
        SpeechRecognizer.ERROR_CLIENT -> null
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission is required for voice input."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition needs an internet connection."
        SpeechRecognizer.ERROR_NO_MATCH ->
            "I couldn't catch that. Please speak clearly and try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Voice input is busy. Please wait a moment and try again."
        SpeechRecognizer.ERROR_SERVER ->
            "Speech recognition server error. Please try again."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "No speech detected. Tap the mic when you're ready to speak."
        else -> "Voice input encountered an error ($error). Please try again."
    }
}
