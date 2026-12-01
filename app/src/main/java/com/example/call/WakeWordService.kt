package com.example.call

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WakeWordService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RadhaAppGraph.ensureInitialized(this)

        if (intent?.action == CallNotificationHelper.ACTION_PAUSE_WAKE_WORD) {
            serviceScope.launch {
                RadhaAppGraph.settingsRepository.setWakeWordEnabled(false)
                RadhaAppGraph.backgroundVoiceCoordinator.dismissOverlayAndResumeWake()
                RadhaAppGraph.wakeWordManager.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        val notification = CallNotificationHelper.buildWakeWordNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                CallNotificationHelper.NOTIFICATION_ID_WAKE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(CallNotificationHelper.NOTIFICATION_ID_WAKE, notification)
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
        RadhaAppGraph.backgroundVoiceCoordinator.shutdown()
        RadhaAppGraph.wakeWordManager.stop()
        serviceScope.cancel()
        super.onDestroy()
    }
}
