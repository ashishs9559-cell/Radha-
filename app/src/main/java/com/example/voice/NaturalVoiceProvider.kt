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
import com.example.ai.clearAppCheckCooldownOnSuccess
import com.example.ai.isAppCheckErrorMessage
import com.example.ai.isAppCheckInCooldown
import com.example.ai.recordAppCheckFailure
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class VoiceSpeechRequest(
    val cleanedText: String,
    val messageId: Long?,
    val preferredLanguage: AssistantLanguage,
    val femalePreferred: Boolean,
    val speechRate: Float,
    val speechPitch: Float,
    val voicePersona: VoicePersona,
    val forPhoneCall: Boolean
)

/**
 * Replaceable abstraction for generating spoken audio responses cleanly separated from [RadhaBrain].
 */
interface NaturalVoiceProvider {
    val providerId: String
    val isAvailable: Boolean
    val activeVoiceLabel: StateFlow<String?>

    suspend fun speak(
        request: VoiceSpeechRequest,
        scope: CoroutineScope,
        onStateChange: (isSpeaking: Boolean, messageId: Long?, label: String?) -> Unit
    ): Boolean

    fun stop()
    fun release()
}

/**
 * Cloud Natural Female Voice provider backed by Firebase AI Logic Gemini TTS (`Leda`/`Vindemiatrix`/`Aoede`).
 */
class GeminiNaturalVoiceProvider(
    context: Context
) : NaturalVoiceProvider {

    companion object {
        private const val TAG = "GeminiNaturalVoice"
        private const val GEMINI_TTS_MODEL = "gemini-3.1-flash-tts-preview"
        private const val GEMINI_SAMPLE_RATE_HZ = 24_000
        private const val FIRST_CHUNK_TIMEOUT_MS = 4_500L
        private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
    }

    private val appContext = context.applicationContext
    private val models = ConcurrentHashMap<String, GenerativeModel>()

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    private val _activeVoiceLabel = MutableStateFlow<String?>(
        if (isAvailable) "RADHA Human (${VoicePersona.WARM_SWEET.geminiVoiceName})" else null
    )
    override val activeVoiceLabel: StateFlow<String?> = _activeVoiceLabel.asStateFlow()

    override val providerId: String = "gemini_natural_voice"

    override val isAvailable: Boolean
        get() = try {
            FirebaseApp.getApps(appContext).isNotEmpty()
        } catch (_: Exception) {
            false
        }

    fun prewarmDefaultModel() {
        if (isAvailable) {
            runCatching { getOrCreateModel(VoicePersona.WARM_SWEET.geminiVoiceName) }
        }
    }

    override suspend fun speak(
        request: VoiceSpeechRequest,
        scope: CoroutineScope,
        onStateChange: (isSpeaking: Boolean, messageId: Long?, label: String?) -> Unit
    ): Boolean {
        if (!isAvailable || !request.femalePreferred || isAppCheckInCooldown()) return false

        val voiceName = request.voicePersona.geminiVoiceName
        val label = "RADHA Human ($voiceName)"
        _activeVoiceLabel.value = label
        val isHindiOrHinglish = DEVANAGARI_REGEX.containsMatchIn(request.cleanedText)
        val prompt = buildHumanSpeechPrompt(request.cleanedText, request.voicePersona, isHindiOrHinglish)

        onStateChange(true, request.messageId, label)

        val firstChunkSignal = CompletableDeferred<Boolean>()
        val playbackJob = scope.launch(Dispatchers.IO) {
            var track: AudioTrack? = null
            var receivedAudio = false
            try {
                val model = getOrCreateModel(voiceName)
                model.generateContentStream(prompt).collect { chunk ->
                    val parts = chunk.candidates.firstOrNull()?.content?.parts.orEmpty()
                    for (part in parts) {
                        if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                            val currentTrack = track ?: createStreamingAudioTrack(
                                speechRate = request.speechRate,
                                speechPitch = request.speechPitch,
                                forPhoneCall = request.forPhoneCall
                            ).also {
                                track = it
                                activeAudioTrack = it
                                it.play()
                            }
                            if (!receivedAudio) {
                                receivedAudio = true
                                clearAppCheckCooldownOnSuccess()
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

                if (receivedAudio) {
                    delay(120L)
                }
            } catch (e: CancellationException) {
                if (!firstChunkSignal.isCompleted) {
                    firstChunkSignal.complete(false)
                }
                throw e
            } catch (e: Exception) {
                if (isAppCheckErrorMessage(e.message)) {
                    recordAppCheckFailure(e.message)
                }
                Log.w(TAG, "Gemini natural TTS unavailable; falling back to device TTS: ${e.message}")
                if (!firstChunkSignal.isCompleted) {
                    firstChunkSignal.complete(receivedAudio)
                }
            } finally {
                releaseAudioTrackSafely(track)
                if (activeAudioTrack === track) {
                    activeAudioTrack = null
                }
                if (receivedAudio) {
                    onStateChange(false, null, label)
                }
            }
        }

        val firstChunkArrived = withTimeoutOrNull(FIRST_CHUNK_TIMEOUT_MS) {
            firstChunkSignal.await()
        } ?: false

        if (!firstChunkArrived) {
            playbackJob.cancel()
            playbackJob.join()
            return false
        }

        playbackJob.join()
        return true
    }

    override fun stop() {
        releaseAudioTrackSafely(activeAudioTrack)
        activeAudioTrack = null
    }

    override fun release() {
        stop()
        models.clear()
    }

    private fun buildHumanSpeechPrompt(
        cleanedText: String,
        persona: VoicePersona,
        isHindiOrHinglish: Boolean
    ): String {
        val languageNote = if (isHindiOrHinglish) {
            "Speak at a balanced medium conversational pace (neither slow nor dragged out), using fluent everyday Indian Hindi/Hinglish pronunciation with soft, warm feminine emotion."
        } else {
            "Speak at a balanced medium conversational pace (neither slow nor rushed) with soft feminine sweetness and genuine human warmth."
        }
        return "${persona.stylePrompt}. $languageNote Reply:\n$cleanedText"
    }

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateModel(voiceName: String): GenerativeModel {
        return models.getOrPut(voiceName) {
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
}

/**
 * Offline/Device fallback voice provider using Android's native [TextToSpeech] engine
 * with neural female voice prioritization for Hindi (`hi-IN`) and English (`en-IN`/`en-US`).
 */
class AndroidTtsFallbackProvider(
    context: Context
) : NaturalVoiceProvider, TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "AndroidTtsFallback"
        private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
        private val FEMALE_HINTS = listOf(
            "female", "woman", "hia", "hie", "hid", "hif", "enc", "ene", "iob", "inf",
            "sfg", "tpf", "samantha", "lekha", "neerja", "swara", "kalpana", "aditi", "kajal", "raveena"
        )
        private val MALE_HINTS = listOf(
            "male", "man", "hib", "hic", "end", "iom", "rishi", "prabhat", "madhur"
        )
    }

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var isDestroyed = false

    private val _isEngineReady = MutableStateFlow(false)
    val isEngineReady: StateFlow<Boolean> = _isEngineReady.asStateFlow()

    private val _initError = MutableStateFlow<String?>(null)
    val initError: StateFlow<String?> = _initError.asStateFlow()

    private val _activeVoiceLabel = MutableStateFlow<String?>(null)
    override val activeVoiceLabel: StateFlow<String?> = _activeVoiceLabel.asStateFlow()

    private var onStateCallback: ((Boolean, Long?, String?) -> Unit)? = null
    private val _isSpeaking = MutableStateFlow(false)

    override val providerId: String = "android_tts_fallback"
    override val isAvailable: Boolean
        get() = _isEngineReady.value

    init {
        try {
            tts = TextToSpeech(appContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
            _initError.value = "Text-to-Speech unavailable on this device."
        }
    }

    override fun onInit(status: Int) {
        if (isDestroyed) return
        if (status == TextToSpeech.SUCCESS) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    val msgId = utteranceId?.toLongOrNull()
                    _isSpeaking.value = true
                    onStateCallback?.invoke(true, msgId, _activeVoiceLabel.value)
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                    onStateCallback?.invoke(false, null, _activeVoiceLabel.value)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                    onStateCallback?.invoke(false, null, _activeVoiceLabel.value)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _isSpeaking.value = false
                    onStateCallback?.invoke(false, null, _activeVoiceLabel.value)
                }
            })
            val defaultHindiLocale = Locale.Builder().setLanguage("hi").setRegion("IN").build()
            val previewVoice = selectBestVoice(tts, defaultHindiLocale, femalePreferred = true)
            _activeVoiceLabel.value = previewVoice?.name ?: tts?.voice?.name
            _initError.value = null
            _isEngineReady.value = true
        } else {
            _initError.value = "Text-to-Speech engine failed to initialize."
            _isEngineReady.value = false
        }
    }

    override suspend fun speak(
        request: VoiceSpeechRequest,
        scope: CoroutineScope,
        onStateChange: (isSpeaking: Boolean, messageId: Long?, label: String?) -> Unit
    ): Boolean {
        onStateCallback = onStateChange
        if (!_isEngineReady.value) {
            withTimeoutOrNull(2_500L) {
                _isEngineReady.first { it || _initError.value != null }
            }
        }
        val engine = tts
        if (engine == null || !_isEngineReady.value) {
            onStateChange(false, null, _activeVoiceLabel.value)
            return false
        }

        val targetLocale = selectLocale(request.cleanedText, request.preferredLanguage)
        val availability = engine.isLanguageAvailable(targetLocale)
        val effectiveLocale = if (availability >= TextToSpeech.LANG_AVAILABLE) {
            targetLocale
        } else {
            Locale.US
        }
        engine.language = effectiveLocale

        val chosenVoice = selectBestVoice(engine, effectiveLocale, request.femalePreferred)
        if (chosenVoice != null) {
            engine.voice = chosenVoice
        }

        val effectiveRate = request.speechRate.coerceIn(0.90f, 1.50f)
        val effectivePitch = if (request.femalePreferred) {
            request.speechPitch.coerceIn(1.02f, 1.20f)
        } else {
            request.speechPitch.coerceIn(0.85f, 1.16f)
        }
        engine.setSpeechRate(effectiveRate)
        engine.setPitch(effectivePitch)

        val voiceLabel = chosenVoice?.name ?: engine.voice?.name
        _activeVoiceLabel.value = voiceLabel
        _isSpeaking.value = true
        onStateChange(true, request.messageId, voiceLabel)

        val utteranceId = request.messageId?.toString() ?: System.currentTimeMillis().toString()
        val result = engine.speak(request.cleanedText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            _isSpeaking.value = false
            onStateChange(false, null, voiceLabel)
            return false
        }

        delay(60L)
        withTimeoutOrNull(28_000L) {
            _isSpeaking.first { !it }
        }
        return true
    }

    fun speakAsync(
        request: VoiceSpeechRequest,
        onStateChange: (isSpeaking: Boolean, messageId: Long?, label: String?) -> Unit
    ): Boolean {
        onStateCallback = onStateChange
        val engine = tts
        if (engine == null || !_isEngineReady.value) {
            onStateChange(false, null, _activeVoiceLabel.value)
            return false
        }

        val targetLocale = selectLocale(request.cleanedText, request.preferredLanguage)
        val availability = engine.isLanguageAvailable(targetLocale)
        val effectiveLocale = if (availability >= TextToSpeech.LANG_AVAILABLE) targetLocale else Locale.US
        engine.language = effectiveLocale

        val chosenVoice = selectBestVoice(engine, effectiveLocale, request.femalePreferred)
        if (chosenVoice != null) engine.voice = chosenVoice

        engine.setSpeechRate(request.speechRate.coerceIn(0.90f, 1.50f))
        engine.setPitch(
            if (request.femalePreferred) request.speechPitch.coerceIn(1.02f, 1.20f)
            else request.speechPitch.coerceIn(0.85f, 1.16f)
        )

        val voiceLabel = chosenVoice?.name ?: engine.voice?.name
        _activeVoiceLabel.value = voiceLabel
        _isSpeaking.value = true
        onStateChange(true, request.messageId, voiceLabel)

        val utteranceId = request.messageId?.toString() ?: System.currentTimeMillis().toString()
        val result = engine.speak(request.cleanedText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            _isSpeaking.value = false
            onStateChange(false, null, voiceLabel)
            return false
        }
        return true
    }

    override fun stop() {
        _isSpeaking.value = false
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop TTS", e)
        }
    }

    override fun release() {
        isDestroyed = true
        stop()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing TTS", e)
        }
        tts = null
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
        val langMatches = voices.filter { it.locale.language.equals(targetLocale.language, ignoreCase = true) }
        if (langMatches.isEmpty()) return null
        return langMatches.maxByOrNull { scoreVoice(it, targetLocale, femalePreferred) }
    }

    private fun scoreVoice(voice: Voice, targetLocale: Locale, femalePreferred: Boolean): Int {
        var score = 0
        val nameLower = voice.name.lowercase(Locale.ROOT)
        val featuresLower = voice.features.orEmpty().joinToString(" ").lowercase(Locale.ROOT)
        val combined = "$nameLower $featuresLower"

        if (voice.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 30
        if (!voice.isNetworkConnectionRequired) score += 5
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
        if (combined.contains("neural") || combined.contains("wavenet") || combined.contains("natural") || combined.contains("studio")) {
            score += 45
        }
        if (combined.contains("notinstalled")) score -= 80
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
}
