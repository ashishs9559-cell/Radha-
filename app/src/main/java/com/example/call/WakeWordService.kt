package com.example.call

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.ai.ensureReleaseAppCheckConfigured
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WakeWordService : Service() {

    companion object {
        private const val TAG = "WakeWordService"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureReleaseAppCheckConfigured(this)
        RadhaAppGraph.ensureInitialized(this)

        if (intent?.action == WakeWordNotificationHelper.ACTION_PAUSE_WAKE_WORD) {
            serviceScope.launch {
                RadhaAppGraph.settingsRepository.setWakeWordEnabled(false)
                RadhaAppGraph.backgroundVoiceCoordinator.cancelActiveTurn()
                RadhaAppGraph.wakeWordManager.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val micGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micGranted) {
            Log.w(TAG, "RECORD_AUDIO not granted; stopping WakeWordService safely")
            RadhaAppGraph.wakeWordManager.stop()
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = WakeWordNotificationHelper.buildWakeWordNotification(this)
        val startedForeground = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    WakeWordNotificationHelper.NOTIFICATION_ID_WAKE,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(WakeWordNotificationHelper.NOTIFICATION_ID_WAKE, notification)
            }
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Microphone foreground service restricted by system", e)
            false
        } catch (e: Exception) {
            // Handles Android 12+ ForegroundServiceStartNotAllowedException cleanly
            Log.w(TAG, "Unable to start foreground WakeWordService", e)
            false
        }

        if (!startedForeground) {
            RadhaAppGraph.wakeWordManager.stop()
            stopSelf()
            return START_NOT_STICKY
        }

        RadhaAppGraph.backgroundVoiceCoordinator.startCollecting()

        serviceScope.launch {
            val settings = RadhaAppGraph.settingsRepository.settings.first()
            if (settings.wakeWordEnabled) {
                RadhaAppGraph.wakeWordManager.start(settings.language)
            } else {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        RadhaAppGraph.wakeWordManager.stop()
        serviceScope.cancel()
        super.onDestroy()
    }
}
