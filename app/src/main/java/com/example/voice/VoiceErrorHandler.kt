package com.example.voice

import android.speech.SpeechRecognizer
import com.example.data.AssistantLanguage

sealed class VoiceError(
    val code: String,
    val userMessageHi: String,
    val userMessageEn: String,
    val isRecoverable: Boolean
) {
    data object MicPermissionDenied : VoiceError(
        code = "MIC_PERMISSION_DENIED",
        userMessageHi = "माइक्रोफ़ोन अनुमति आवश्यक है। कृपया Settings में जाकर Mic अनुमति दें।",
        userMessageEn = "Microphone permission is required for voice input.",
        isRecoverable = false
    )

    data object MicUnavailable : VoiceError(
        code = "MIC_UNAVAILABLE",
        userMessageHi = "माइक्रोफ़ोन अभी व्यस्त या अनुपलब्ध है। कुछ सेकंड बाद फिर कोशिश करें।",
        userMessageEn = "Microphone is busy or unavailable right now.",
        isRecoverable = true
    )

    data object NetworkFailure : VoiceError(
        code = "NETWORK_FAILURE",
        userMessageHi = "इंटरनेट धीमा या बंद है। ऑफ़लाइन मोड का उपयोग किया जा रहा है।",
        userMessageEn = "Network unavailable. Switching to offline support where available.",
        isRecoverable = true
    )

    data object SpeechTimeoutOrNoMatch : VoiceError(
        code = "SPEECH_NO_MATCH",
        userMessageHi = "आपकी आवाज़ साफ़ नहीं सुनाई दी। कृपया फिर बोलें।",
        userMessageEn = "I couldn't catch that. Please speak clearly and try again.",
        isRecoverable = true
    )

    data class SpeechRecognizerFailure(val rawCode: Int) : VoiceError(
        code = "SPEECH_ERROR_$rawCode",
        userMessageHi = "स्पीच पहचानने में समस्या आई। कृपया फिर प्रयास करें।",
        userMessageEn = "Voice input encountered an error ($rawCode). Please try again.",
        isRecoverable = true
    )

    data object NaturalVoiceFallback : VoiceError(
        code = "VOICE_API_FALLBACK",
        userMessageHi = "क्लाउड आवाज़ उपलब्ध नहीं होने पर डिवाइस की आवाज़ का उपयोग किया गया।",
        userMessageEn = "Cloud voice unavailable; using device voice fallback.",
        isRecoverable = true
    )

    fun messageFor(language: AssistantLanguage): String =
        if (language == AssistantLanguage.ENGLISH) userMessageEn else userMessageHi
}

object VoiceErrorHandler {
    fun fromSpeechRecognizerCode(error: Int): VoiceError = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceError.MicPermissionDenied
        SpeechRecognizer.ERROR_AUDIO,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceError.MicUnavailable
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> VoiceError.NetworkFailure
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceError.SpeechTimeoutOrNoMatch
        else -> VoiceError.SpeechRecognizerFailure(error)
    }
}
