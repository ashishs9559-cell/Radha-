package com.example.call

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object WakeWordNotificationHelper {

    const val CHANNEL_WAKE_ID = "radha_wake_word"
    const val CHANNEL_WAKE_ALERT_ID = "radha_wake_alert"
    const val NOTIFICATION_ID_WAKE = 4003
    const val NOTIFICATION_ID_WAKE_ALERT = 4004

    const val ACTION_PAUSE_WAKE_WORD = "com.example.call.ACTION_PAUSE_WAKE_WORD"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val wakeChannel = NotificationChannel(
            CHANNEL_WAKE_ID,
            context.getString(R.string.wake_notif_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Hands-free Hey RADHA wake word listening status"
        }

        val wakeAlertChannel = NotificationChannel(
            CHANNEL_WAKE_ALERT_ID,
            context.getString(R.string.wake_notif_channel),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications when RADHA wakes up in the background"
        }

        manager.createNotificationChannel(wakeChannel)
        manager.createNotificationChannel(wakeAlertChannel)
    }

    fun buildWakeWordNotification(context: Context): Notification {
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            300,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = PendingIntent.getService(
            context,
            301,
            Intent(context, WakeWordService::class.java).apply {
                action = ACTION_PAUSE_WAKE_WORD
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_WAKE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.status_wake_armed))
            .setContentText("Say \"Hey RADHA\" or \"Hey AI\" • Say \"Stop\" to turn off")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, context.getString(R.string.wake_pause_action), pauseIntent)
            .build()
    }

    fun showWakeActivatedNotification(context: Context, subtitle: String) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            302,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_WAKE_ALERT_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RADHA AI Active")
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(12_000L)
            .setContentIntent(openAppIntent)
            .build()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID_WAKE_ALERT, notification)
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
