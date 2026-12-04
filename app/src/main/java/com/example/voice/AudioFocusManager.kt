package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/**
 * Coordinates transient Android audio focus for Radha AI voice sessions so music/media
 * ducks cleanly while listening or speaking and resumes cleanly afterward.
 */
class AudioFocusManager(context: Context) {

    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private var activeRequest: AudioFocusRequest? = null

    @Volatile
    var hasFocus: Boolean = false
        private set

    fun requestAssistantFocus(
        exclusiveForRecording: Boolean = false,
        onFocusLost: (() -> Unit)? = null
    ): Boolean {
        val manager = audioManager ?: return false
        val focusGain = if (exclusiveForRecording) {
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
        } else {
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        }

        val listener = AudioManager.OnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    hasFocus = false
                    onFocusLost?.invoke()
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasFocus = true
                }
            }
        }

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            abandonFocus()
            val req = AudioFocusRequest.Builder(focusGain)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(listener)
                .build()
            activeRequest = req
            manager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, focusGain)
        }

        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasFocus
    }

    fun abandonFocus() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeRequest?.let { req ->
                try {
                    manager.abandonAudioFocusRequest(req)
                } catch (_: Exception) {
                }
            }
            activeRequest = null
        }
        hasFocus = false
    }
}
