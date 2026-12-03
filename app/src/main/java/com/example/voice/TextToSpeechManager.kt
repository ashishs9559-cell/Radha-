package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.AssistantLanguage
import com.example.data.VoicePersona
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class TtsState(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val speakingMessageId: Long? = null,
    val activeVoiceLabel: String? = null,
    val errorMessage: String? = null
)

class TextToSpeechManager(context: Context) : TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "TextToSpeechManager"
        private const val GEMINI_TTS_MODEL = "gemini-3.1-flash-tts-preview"
        private const val GEMINI_SAMPLE_RATE_HZ = 24_000
        private const val FIRST_CHUNK_TIMEOUT_MS = 4_800L

        private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
        private val MARKDOWN_REGEX = Regex("(\\*\\*|__|\\*|_|`|#+\\s?|\\[SAVE_MEMORY:[^\\]]*\\]|\\[SAVE_REMINDER:[^\\]]*\\]|\\[APP_ACTION:[^\\]]*\\])")
        private val URL_REGEX = Regex("https?://\\S+")
        private val EMOJI_REGEX = Regex("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]")

        // Known Google TTS natural female voice identifiers for Hindi & Indian/US English
        private val FEMALE_HINTS = listOf(
            "female", "woman", "hia", "hie", "hid", "hif", "enc", "ene", "iob", "inf",
            "sfg", "tpf", "samantha", "lekha", "neerja", "swara", "kalpana", "aditi", "kajal", "raveena"
        )
        private val MALE_HINTS = listOf(
            "male", "man", "hib", "hic", "end", "iom", "rishi", "prabhat", "madhur"
        )
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var tts: TextToSpeech? = null
    private var isDestroyed = false

    private val geminiTtsModels = ConcurrentHashMap<String, GenerativeModel>()
    private var activeAiSpeechJob: Job? = null

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    init {
        try {
            tts = TextToSpeech(appContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
            _state.update {
                it.copy(isReady = false, errorMessage = "Text-to-Speech unavailable on this device.")
            }
        }
        if (isFirebaseAiAvailable()) {
            scope.launch(Dispatchers.IO) {
                runCatching { getOrCreateGeminiTtsModel(VoicePersona.WARM_SWEET.geminiVoiceName) }
            }
        }
    }

    override fun onInit(status: Int) {
        if (isDestroyed) return
        if (status == TextToSpeech.SUCCESS) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    val msgId = utteranceId?.toLongOrNull()
                    _state.update { it.copy(isSpeaking = true, speakingMessageId = msgId) }
                }

                override fun onDone(utteranceId: String?) {
                    _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    Log.w(TAG, "TTS utterance errorCode=$errorCode")
                    _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
                }
            })
            val defaultHindiLocale = Locale.Builder().setLanguage("hi").setRegion("IN").build()
            val previewVoice = selectBestVoice(tts, defaultHindiLocale, femalePreferred = true)
            val initialLabel = if (isFirebaseAiAvailable()) {
                "RADHA Human (${VoicePersona.WARM_SWEET.geminiVoiceName})"
            } else {
                previewVoice?.name ?: tts?.voice?.name
            }
            _state.update {
                it.copy(
                    isReady = true,
                    activeVoiceLabel = initialLabel,
                    errorMessage = null
                )
            }
        } else {
            Log.e(TAG, "TextToSpeech initialization failed with status=$status")
            _state.update {
                it.copy(
                    isReady = isFirebaseAiAvailable(),
                    activeVoiceLabel = if (isFirebaseAiAvailable()) {
                        "RADHA Human (${VoicePersona.WARM_SWEET.geminiVoiceName})"
                    } else null,
                    errorMessage = if (isFirebaseAiAvailable()) null else "Text-to-Speech engine failed to initialize."
                )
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

        activeAiSpeechJob = scope.launch {
            runSpeechPipeline(
                cleanedText = cleanedText,
                messageId = messageId,
                preferredLanguage = preferredLanguage,
                femalePreferred = femalePreferred,
                speechRate = speechRate,
                speechPitch = speechPitch,
                humanAiVoice = humanAiVoice,
                voicePersona = voicePersona,
                forPhoneCall = forPhoneCall,
                awaitDeviceTtsCompletion = false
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

        if (!_state.value.isReady && !isFirebaseAiAvailable()) {
            withTimeoutOrNull(3_000L) {
                state.first { it.isReady || it.errorMessage != null }
            }
        }

        stopInternal(resetState = false)

        val job = scope.launch {
            runSpeechPipeline(
                cleanedText = cleanedText,
                messageId = messageId,
                preferredLanguage = preferredLanguage,
                femalePreferred = femalePreferred,
                speechRate = speechRate,
                speechPitch = speechPitch,
                humanAiVoice = humanAiVoice,
                voicePersona = voicePersona,
                forPhoneCall = forPhoneCall,
                awaitDeviceTtsCompletion = true
            )
        }
        activeAiSpeechJob = job
        try {
            job.join()
        } catch (e: CancellationException) {
            job.cancel()
            throw e
        }
    }

    private suspend fun runSpeechPipeline(
        cleanedText: String,
        messageId: Long?,
        preferredLanguage: AssistantLanguage,
        femalePreferred: Boolean,
        speechRate: Float,
        speechPitch: Float,
        humanAiVoice: Boolean,
        voicePersona: VoicePersona,
        forPhoneCall: Boolean,
        awaitDeviceTtsCompletion: Boolean
    ) {
        val canUseHumanAiVoice = humanAiVoice && femalePreferred && isFirebaseAiAvailable()
        if (canUseHumanAiVoice) {
            val playedHumanVoice = speakWithGeminiHumanVoice(
                cleanedText = cleanedText,
                messageId = messageId,
                voicePersona = voicePersona,
                speechRate = speechRate,
                speechPitch = speechPitch,
                forPhoneCall = forPhoneCall
            )
            if (playedHumanVoice) return
        }

        // Instant seamless fallback to enhanced device neural female TTS
        if (!_state.value.isReady) {
            withTimeoutOrNull(2_500L) {
                state.first { it.isReady || it.errorMessage != null }
            }
        }
        if (!_state.value.isReady) {
            _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
            return
        }

        val started = speakWithDeviceTts(
            cleanedText = cleanedText,
            messageId = messageId,
            preferredLanguage = preferredLanguage,
            femalePreferred = femalePreferred,
            speechRate = speechRate,
            speechPitch = speechPitch
        )
        if (started && awaitDeviceTtsCompletion) {
            delay(60)
            withTimeoutOrNull(28_000L) {
                state.first { !it.isSpeaking }
            }
        }
    }

    private suspend fun speakWithGeminiHumanVoice(
        cleanedText: String,
        messageId: Long?,
        voicePersona: VoicePersona,
        speechRate: Float,
        speechPitch: Float,
        forPhoneCall: Boolean
    ): Boolean {
        val voiceName = voicePersona.geminiVoiceName
        val isHindiOrHinglish = DEVANAGARI_REGEX.containsMatchIn(cleanedText)
        val prompt = buildHumanSpeechPrompt(cleanedText, voicePersona, isHindiOrHinglish)

        _state.update {
            it.copy(
                isSpeaking = true,
                speakingMessageId = messageId,
                activeVoiceLabel = "RADHA Human ($voiceName)"
            )
        }

        val firstChunkSignal = CompletableDeferred<Boolean>()
        val playbackJob = scope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            var receivedAudio = false
            try {
                val model = getOrCreateGeminiTtsModel(voiceName)
                model.generateContentStream(prompt).collect { chunk ->
                    val parts = chunk.candidates.firstOrNull()?.content?.parts.orEmpty()
                    for (part in parts) {
                        if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                            val currentTrack = track ?: createStreamingAudioTrack(
                                speechRate = speechRate,
                                speechPitch = speechPitch,
                                forPhoneCall = forPhoneCall
                            ).also {
                                track = it
                                activeAudioTrack = it
                                it.play()
                            }
                            if (!receivedAudio) {
                                receivedAudio = true
                                if (!firstChunkSignal.isCompleted) {
                                    firstChunkSignal.complete(true)
                                }
                            }
                            val pcmBytes = part.inlineData
                            var offset = 0
                            while (offset < pcmBytes.size) {
                                val written = currentTrack.write(
                                    pcmBytes,
                                    offset,
                                    pcmBytes.size - offset
                                )
                                if (written <= 0) break
                                offset += written
                            }
                        }
                    }
                }

                if (!receivedAudio && !firstChunkSignal.isCompleted) {
                    firstChunkSignal.complete(false)
                }

                // Wait briefly so AudioTrack drains the tail of the spoken sentence cleanly
                if (receivedAudio) {
                    delay(180L)
                }
            } catch (e: CancellationException) {
                if (!firstChunkSignal.isCompleted) {
                    firstChunkSignal.complete(false)
                }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini human TTS unavailable; falling back to device TTS: ${e.message}")
                if (!firstChunkSignal.isCompleted) {
                    firstChunkSignal.complete(receivedAudio)
                }
            } finally {
                releaseAudioTrackSafely(track)
                if (activeAudioTrack === track) {
                    activeAudioTrack = null
                }
                if (receivedAudio) {
                    _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
                }
            }
        }

        val firstChunkArrived = withTimeoutOrNull(FIRST_CHUNK_TIMEOUT_MS) {
            firstChunkSignal.await()
        } ?: false

        if (!firstChunkArrived) {
            playbackJob.cancelAndJoin()
            return false
        }

        playbackJob.join()
        return true
    }

    private fun buildHumanSpeechPrompt(
        cleanedText: String,
        persona: VoicePersona,
        isHindiOrHinglish: Boolean
    ): String {
        val languageNote = if (isHindiOrHinglish) {
            "Use fluent everyday Indian Hindi/Hinglish pronunciation with soft, warm feminine emotion."
        } else {
            "Speak swiftly with soft feminine sweetness and genuine human warmth."
        }
        return "${persona.stylePrompt}. $languageNote Reply:\n$cleanedText"
    }

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateGeminiTtsModel(voiceName: String): GenerativeModel {
        return geminiTtsModels.getOrPut(voiceName) {
            val config = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(
                    voice = com.google.firebase.ai.type.Voice(voiceName)
                )
            }
            Firebase.ai(backend = GenerativeBackend.googleAI())
                .generativeModel(
                    modelName = GEMINI_TTS_MODEL,
                    generationConfig = config
                )
        }
    }

    private fun createStreamingAudioTrack(
        speechRate: Float,
        speechPitch: Float,
        forPhoneCall: Boolean
    ): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            GEMINI_SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4_096)

        val usage = when {
            forPhoneCall -> AudioAttributes.USAGE_VOICE_COMMUNICATION
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> AudioAttributes.USAGE_ASSISTANT
            else -> AudioAttributes.USAGE_MEDIA
        }

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(GEMINI_SAMPLE_RATE_HZ)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        val clampedRate = speechRate.coerceIn(0.8f, 1.5f)
        val clampedPitch = speechPitch.coerceIn(0.88f, 1.18f)
        if (abs(clampedRate - 1.0f) > 0.02f || abs(clampedPitch - 1.0f) > 0.02f) {
            try {
                track.playbackParams = PlaybackParams().apply {
                    speed = clampedRate
                    pitch = clampedPitch
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to apply PlaybackParams speed=$clampedRate pitch=$clampedPitch", e)
            }
        }
        return track
    }

    private fun speakWithDeviceTts(
        cleanedText: String,
        messageId: Long?,
        preferredLanguage: AssistantLanguage,
        femalePreferred: Boolean,
        speechRate: Float,
        speechPitch: Float
    ): Boolean {
        val engine = tts
        if (engine == null || !_state.value.isReady) {
            Log.w(TAG, "Device TTS speak ignored because engine is not ready")
            _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
            return false
        }

        val targetLocale = selectLocale(cleanedText, preferredLanguage)
        val availability = engine.isLanguageAvailable(targetLocale)
        val effectiveLocale = if (availability >= TextToSpeech.LANG_AVAILABLE) {
            targetLocale
        } else {
            Locale.US
        }
        engine.language = effectiveLocale

        val chosenVoice = selectBestVoice(engine, effectiveLocale, femalePreferred)
        if (chosenVoice != null) {
            engine.voice = chosenVoice
        }

        // Natural sweet conversational cadence on device neural female fallback
        val effectiveRate = speechRate.coerceIn(0.90f, 1.50f)
        val effectivePitch = if (femalePreferred) {
            speechPitch.coerceIn(1.02f, 1.20f)
        } else {
            speechPitch.coerceIn(0.85f, 1.16f)
        }
        engine.setSpeechRate(effectiveRate)
        engine.setPitch(effectivePitch)

        val utteranceId = messageId?.toString() ?: System.currentTimeMillis().toString()
        _state.update {
            it.copy(
                isSpeaking = true,
                speakingMessageId = messageId,
                activeVoiceLabel = chosenVoice?.name ?: engine.voice?.name
            )
        }
        val result = engine.speak(cleanedText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
            return false
        }
        return true
    }

    fun stop() {
        stopInternal(resetState = true)
    }

    private fun stopInternal(resetState: Boolean) {
        activeAiSpeechJob?.cancel()
        activeAiSpeechJob = null
        releaseAudioTrackSafely(activeAudioTrack)
        activeAudioTrack = null
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop TTS", e)
        }
        if (resetState) {
            _state.update { it.copy(isSpeaking = false, speakingMessageId = null) }
        }
    }

    fun release() {
        isDestroyed = true
        stopInternal(resetState = true)
        scope.cancel()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing TTS", e)
        }
        tts = null
    }

    private fun releaseAudioTrackSafely(track: AudioTrack?) {
        if (track == null) return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
            track.stop()
        } catch (_: Exception) {
        }
        try {
            track.release()
        } catch (_: Exception) {
        }
    }

    private fun isFirebaseAiAvailable(): Boolean {
        return try {
            FirebaseApp.getApps(appContext).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    private fun selectBestVoice(
        engine: TextToSpeech?,
        targetLocale: Locale,
        femalePreferred: Boolean
    ): Voice? {
        val voices = try {
            engine?.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        if (voices.isEmpty()) return null

        val langMatches = voices.filter { voice ->
            voice.locale.language.equals(targetLocale.language, ignoreCase = true)
        }
        if (langMatches.isEmpty()) return null

        return langMatches.maxByOrNull { voice ->
            scoreVoice(voice, targetLocale, femalePreferred)
        }
    }

    private fun scoreVoice(
        voice: Voice,
        targetLocale: Locale,
        femalePreferred: Boolean
    ): Int {
        var score = 0
        val nameLower = voice.name.lowercase(Locale.ROOT)
        val featuresLower = voice.features.orEmpty().joinToString(" ").lowercase(Locale.ROOT)
        val combined = "$nameLower $featuresLower"

        if (voice.locale.country.equals(targetLocale.country, ignoreCase = true)) {
            score += 30
        }
        // Small tiebreaker for offline availability so high-quality neural voices still win
        if (!voice.isNetworkConnectionRequired) {
            score += 5
        }
        score += when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> 45
            voice.quality >= Voice.QUALITY_HIGH -> 30
            voice.quality >= Voice.QUALITY_NORMAL -> 15
            else -> 0
        }
        if (femalePreferred) {
            if (FEMALE_HINTS.any { combined.contains(it) }) score += 55
            if (MALE_HINTS.any { combined.contains(it) }) score -= 60
        }
        if (combined.contains("neural") ||
            combined.contains("wavenet") ||
            combined.contains("natural") ||
            combined.contains("studio")
        ) {
            score += 45
        }
        if (combined.contains("notinstalled")) {
            score -= 80
        }
        return score
    }

    private fun selectLocale(text: String, preferredLanguage: AssistantLanguage): Locale {
        return when {
            DEVANAGARI_REGEX.containsMatchIn(text) ->
                Locale.Builder().setLanguage("hi").setRegion("IN").build()
            preferredLanguage == AssistantLanguage.HINDI ->
                Locale.Builder().setLanguage("hi").setRegion("IN").build()
            else -> Locale.Builder().setLanguage("en").setRegion("IN").build().let { enIn ->
                if ((tts?.isLanguageAvailable(enIn) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE) {
                    enIn
                } else {
                    Locale.US
                }
            }
        }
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
