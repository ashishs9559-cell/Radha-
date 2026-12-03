package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.radhaSettingsDataStore by preferencesDataStore(name = "radha_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val LANGUAGE = stringPreferencesKey("assistant_language")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_tts")
        val FEMALE_VOICE_PREFERRED = booleanPreferencesKey("female_voice_preferred")
        val HUMAN_AI_VOICE_ENABLED = booleanPreferencesKey("human_ai_voice_enabled")
        val VOICE_PERSONA = stringPreferencesKey("voice_persona")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val CALL_ASSISTANT_ENABLED = booleanPreferencesKey("call_assistant_enabled")
        val CALL_APPROVAL_MODE = stringPreferencesKey("call_approval_mode")
        val CALL_AUTO_DELAY_SEC = intPreferencesKey("call_auto_delay_sec")
        val CALL_USE_SPEAKERPHONE = booleanPreferencesKey("call_use_speakerphone")
        val CALL_GREETING = stringPreferencesKey("call_greeting")
        val USER_MOOD = stringPreferencesKey("user_mood")
    }

    val hasExplicitWakeWordChoice: Flow<Boolean> = context.radhaSettingsDataStore.data.map { prefs ->
        prefs.contains(Keys.WAKE_WORD_ENABLED)
    }

    val settings: Flow<UserSettings> = context.radhaSettingsDataStore.data.map { prefs ->
        val languageName = prefs[Keys.LANGUAGE] ?: AssistantLanguage.AUTO.name
        val language = AssistantLanguage.entries.firstOrNull { it.name == languageName }
            ?: AssistantLanguage.AUTO

        val modeName = prefs[Keys.CALL_APPROVAL_MODE] ?: CallApprovalMode.ASK_EVERY_TIME.name
        val approvalMode = CallApprovalMode.entries.firstOrNull { it.name == modeName }
            ?: CallApprovalMode.ASK_EVERY_TIME

        val personaName = prefs[Keys.VOICE_PERSONA] ?: VoicePersona.WARM_SWEET.name
        val voicePersona = VoicePersona.entries.firstOrNull { it.name == personaName }
            ?: VoicePersona.WARM_SWEET

        val moodName = prefs[Keys.USER_MOOD] ?: UserMood.HAPPY.name
        val userMood = UserMood.entries.firstOrNull { it.name == moodName }
            ?: UserMood.HAPPY

        UserSettings(
            assistantName = RadhaDefaults.ASSISTANT_NAME,
            ownerName = prefs[Keys.OWNER_NAME]?.takeIf { it.isNotBlank() }
                ?: RadhaDefaults.DEFAULT_OWNER_NAME,
            language = language,
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
            femaleVoicePreferred = prefs[Keys.FEMALE_VOICE_PREFERRED] ?: true,
            humanAiVoiceEnabled = prefs[Keys.HUMAN_AI_VOICE_ENABLED] ?: true,
            voicePersona = voicePersona,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.06f).coerceIn(0.75f, 1.5f),
            speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.07f).coerceIn(0.8f, 1.25f),
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            wakeWordPhrase = RadhaDefaults.WAKE_WORD_PHRASE,
            callAssistantEnabled = prefs[Keys.CALL_ASSISTANT_ENABLED] ?: false,
            callApprovalMode = approvalMode,
            callAutoAnswerDelaySec = (prefs[Keys.CALL_AUTO_DELAY_SEC] ?: 5).coerceIn(3, 15),
            callUseSpeakerphone = prefs[Keys.CALL_USE_SPEAKERPHONE] ?: true,
            callGreeting = prefs[Keys.CALL_GREETING]?.takeIf { it.isNotBlank() }
                ?: RadhaDefaults.DEFAULT_CALL_GREETING,
            userMood = userMood
        )
    }

    suspend fun setOwnerName(name: String) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.OWNER_NAME] = name.trim().ifBlank { RadhaDefaults.DEFAULT_OWNER_NAME }
        }
    }

    suspend fun setLanguage(language: AssistantLanguage) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = language.name
        }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_SPEAK] = enabled
        }
    }

    suspend fun setFemaleVoicePreferred(enabled: Boolean) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.FEMALE_VOICE_PREFERRED] = enabled
        }
    }

    suspend fun setHumanAiVoiceEnabled(enabled: Boolean) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.HUMAN_AI_VOICE_ENABLED] = enabled
        }
    }

    suspend fun setVoicePersona(persona: VoicePersona) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.VOICE_PERSONA] = persona.name
        }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.SPEECH_RATE] = rate.coerceIn(0.75f, 1.5f)
        }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.SPEECH_PITCH] = pitch.coerceIn(0.8f, 1.25f)
        }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.WAKE_WORD_ENABLED] = enabled
        }
    }

    suspend fun setCallAssistantEnabled(enabled: Boolean) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.CALL_ASSISTANT_ENABLED] = enabled
        }
    }

    suspend fun setCallApprovalMode(mode: CallApprovalMode) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.CALL_APPROVAL_MODE] = mode.name
        }
    }

    suspend fun setCallAutoAnswerDelaySec(seconds: Int) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.CALL_AUTO_DELAY_SEC] = seconds.coerceIn(3, 15)
        }
    }

    suspend fun setCallUseSpeakerphone(enabled: Boolean) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.CALL_USE_SPEAKERPHONE] = enabled
        }
    }

    suspend fun setCallGreeting(greeting: String) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.CALL_GREETING] = greeting.trim().ifBlank { RadhaDefaults.DEFAULT_CALL_GREETING }
        }
    }

    suspend fun setUserMood(mood: UserMood) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.USER_MOOD] = mood.name
        }
    }
}
