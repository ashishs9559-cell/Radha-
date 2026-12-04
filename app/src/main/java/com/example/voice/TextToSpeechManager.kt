package com.example.voice

import android.content.Context
import com.example.data.AssistantLanguage
import com.example.data.VoicePersona
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class TtsState(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val speakingMessageId: Long? = null,
    val activeVoiceLabel: String? = null,
    val errorMessage: String? = null
)

/**
 * Coordinates natural female spoken output across replaceable [NaturalVoiceProvider]s
 * (Cloud Gemini Natural Voice primary -> Android Neural TTS offline fallback) and
 * reports lifecycle transitions to [VoiceSessionManager].
 */
class TextToSpeechManager(
    context: Context,
    private val primaryProvider: NaturalVoiceProvider = GeminiNaturalVoiceProvider(context),
    private val fallbackProvider: AndroidTtsFallbackProvider = AndroidTtsFallbackProvider(context),
    private val voiceSessionManager: VoiceSessionManager? = null
) {

    companion object {
        private val MARKDOWN_REGEX = Regex("(\\*\\*|__|\\*|_|`|#+\\s?|\\[SAVE_MEMORY:[^\\]]*\\]|\\[SAVE_REMINDER:[^\\]]*\\]|\\[APP_ACTION:[^\\]]*\\])")
        private val URL_REGEX = Regex("https?://\\S+")
        private val EMOJI_REGEX = Regex("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeSpeechJob: Job? = null

    private val _state = MutableStateFlow(
        TtsState(
            isReady = primaryProvider.isAvailable,
            activeVoiceLabel = primaryProvider.activeVoiceLabel.value
        )
    )
    val state: StateFlow<TtsState> = _state.asStateFlow()

    init {
        if (primaryProvider is GeminiNaturalVoiceProvider) {
            scope.launch(Dispatchers.IO) {
                primaryProvider.prewarmDefaultModel()
            }
        }
        scope.launch {
            fallbackProvider.isEngineReady.collect { engineReady ->
                val ready = engineReady || primaryProvider.isAvailable
                val label = if (primaryProvider.isAvailable) {
                    primaryProvider.activeVoiceLabel.value
                } else {
                    fallbackProvider.activeVoiceLabel.value
                }
                _state.update { current ->
                    current.copy(
                        isReady = ready,
                        activeVoiceLabel = current.activeVoiceLabel ?: label,
                        errorMessage = if (ready) null else fallbackProvider.initError.value
                    )
                }
            }
        }
        scope.launch {
            fallbackProvider.initError.collect { err ->
                if (err != null && !primaryProvider.isAvailable && !fallbackProvider.isEngineReady.value) {
                    _state.update { it.copy(isReady = false, errorMessage = err) }
                }
            }
        }
    }

    fun speak(
        text: String,
        messageId: Long? = null,
        preferredLanguage: AssistantLanguage = AssistantLanguage.AUTO,
        femalePreferred: Boolean = true,
        speechRate: Float = 1.06f,
        speechPitch: Float = 1.07f,
        humanAiVoice: Boolean = true,
        voicePersona: VoicePersona = VoicePersona.WARM_SWEET,
        forPhoneCall: Boolean = false
    ) {
        val cleanedText = cleanForSpeech(text)
        if (cleanedText.isBlank()) return

        stopInternal(resetState = false)

        val request = VoiceSpeechRequest(
            cleanedText = cleanedText,
            messageId = messageId,
            preferredLanguage = preferredLanguage,
            femalePreferred = femalePreferred,
            speechRate = speechRate,
            speechPitch = speechPitch,
            voicePersona = voicePersona,
            forPhoneCall = forPhoneCall
        )

        activeSpeechJob = scope.launch {
            runSpeechPipeline(
                request = request,
                humanAiVoice = humanAiVoice,
                awaitDeviceCompletion = false
            )
        }
    }

    suspend fun speakAndAwait(
        text: String,
        messageId: Long? = null,
        preferredLanguage: AssistantLanguage = AssistantLanguage.AUTO,
        femalePreferred: Boolean = true,
        speechRate: Float = 1.06f,
        speechPitch: Float = 1.07f,
        humanAiVoice: Boolean = true,
        voicePersona: VoicePersona = VoicePersona.WARM_SWEET,
        forPhoneCall: Boolean = false
    ) {
        val cleanedText = cleanForSpeech(text)
        if (cleanedText.isBlank()) return

        if (!_state.value.isReady && !primaryProvider.isAvailable) {
            withTimeoutOrNull(3_000L) {
                state.first { it.isReady || it.errorMessage != null }
            }
        }

        stopInternal(resetState = false)

        val request = VoiceSpeechRequest(
            cleanedText = cleanedText,
            messageId = messageId,
            preferredLanguage = preferredLanguage,
            femalePreferred = femalePreferred,
            speechRate = speechRate,
            speechPitch = speechPitch,
            voicePersona = voicePersona,
            forPhoneCall = forPhoneCall
        )

        val job = scope.launch {
            runSpeechPipeline(
                request = request,
                humanAiVoice = humanAiVoice,
                awaitDeviceCompletion = true
            )
        }
        activeSpeechJob = job
        try {
            job.join()
        } catch (e: CancellationException) {
            job.cancel()
            throw e
        }
    }

    private suspend fun runSpeechPipeline(
        request: VoiceSpeechRequest,
        humanAiVoice: Boolean,
        awaitDeviceCompletion: Boolean
    ) {
        voiceSessionManager?.enterSpeaking()

        val stateCallback: (Boolean, Long?, String?) -> Unit = { speaking, msgId, label ->
            _state.update {
                it.copy(
                    isSpeaking = speaking,
                    speakingMessageId = msgId,
                    activeVoiceLabel = label ?: it.activeVoiceLabel
                )
            }
            if (!speaking) {
                voiceSessionManager?.onSpeakingFinished()
            }
        }

        if (humanAiVoice && request.femalePreferred && primaryProvider.isAvailable) {
            val playedPrimary = primaryProvider.speak(
                request = request,
                scope = scope,
                onStateChange = stateCallback
            )
            if (playedPrimary) return
        }

        if (!fallbackProvider.isEngineReady.value) {
            withTimeoutOrNull(2_500L) {
                fallbackProvider.isEngineReady.first { it || fallbackProvider.initError.value != null }
            }
        }
        if (!fallbackProvider.isEngineReady.value) {
            _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
            voiceSessionManager?.onSpeakingFinished()
            return
        }

        if (awaitDeviceCompletion) {
            fallbackProvider.speak(request, scope, stateCallback)
        } else {
            val started = fallbackProvider.speakAsync(request, stateCallback)
            if (!started) {
                voiceSessionManager?.onSpeakingFinished()
            }
        }
    }

    fun stop() {
        stopInternal(resetState = true)
    }

    private fun stopInternal(resetState: Boolean) {
        activeSpeechJob?.cancel()
        activeSpeechJob = null
        primaryProvider.stop()
        fallbackProvider.stop()
        if (resetState) {
            _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
            voiceSessionManager?.onSpeakingFinished()
        }
    }

    fun release() {
        stopInternal(resetState = true)
        scope.cancel()
        primaryProvider.release()
        fallbackProvider.release()
    }

    private fun cleanForSpeech(raw: String): String {
        return raw
            .replace(URL_REGEX, "")
            .replace(MARKDOWN_REGEX, "")
            .replace(EMOJI_REGEX, "")
            .replace("•", ", ")
            .replace("।", "। ")
            .replace("\n", ". ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
