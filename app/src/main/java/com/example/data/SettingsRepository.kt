package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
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
        val USER_MOOD = stringPreferencesKey("user_mood")
        val LOCATION_PERMISSION_PROMPTED = booleanPreferencesKey("location_permission_prompted")
    }

    val hasExplicitWakeWordChoice: Flow<Boolean> = context.radhaSettingsDataStore.data.map { prefs ->
        prefs.contains(Keys.WAKE_WORD_ENABLED)
    }

    val hasPromptedLocationPermission: Flow<Boolean> = context.radhaSettingsDataStore.data.map { prefs ->
        prefs[Keys.LOCATION_PERMISSION_PROMPTED] ?: false
    }

    val settings: Flow<UserSettings> = context.radhaSettingsDataStore.data.map { prefs ->
        val languageName = prefs[Keys.LANGUAGE] ?: AssistantLanguage.AUTO.name
        val language = AssistantLanguage.entries.firstOrNull { it.name == languageName }
            ?: AssistantLanguage.AUTO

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

    suspend fun setUserMood(mood: UserMood) {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.USER_MOOD] = mood.name
        }
    }

    suspend fun markLocationPermissionPrompted() {
        context.radhaSettingsDataStore.edit { prefs ->
            prefs[Keys.LOCATION_PERMISSION_PROMPTED] = true
        }
    }
}
