package com.example.call

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

class ActiveCallAssistantService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RadhaAppGraph.ensureInitialized(this)
        val coordinator = RadhaAppGraph.callAssistantCoordinator

        if (intent?.action == CallNotificationHelper.ACTION_STOP_CALL_ASSIST) {
            coordinator.stopActiveCallAssistant()
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = CallNotificationHelper.buildActiveCallNotification(
            context = this,
            statusText = "Answering call with your permission…"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                CallNotificationHelper.NOTIFICATION_ID_ACTIVE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(CallNotificationHelper.NOTIFICATION_ID_ACTIVE, notification)
        }

        coordinator.answerRingingCallAndRunConversation {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        RadhaAppGraph.ensureInitialized(this)
        super.onDestroy()
    }
}
