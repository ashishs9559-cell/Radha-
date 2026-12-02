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

object CallNotificationHelper {

    const val CHANNEL_PROMPT_ID = "radha_call_prompt"
    const val CHANNEL_ACTIVE_ID = "radha_call_active"
    const val CHANNEL_WAKE_ID = "radha_wake_word"
    const val NOTIFICATION_ID_PROMPT = 4001
    const val NOTIFICATION_ID_ACTIVE = 4002
    const val NOTIFICATION_ID_WAKE = 4003

    const val ACTION_ANSWER_WITH_RADHA = "com.example.call.ACTION_ANSWER_WITH_RADHA"
    const val ACTION_IGNORE_PROMPT = "com.example.call.ACTION_IGNORE_PROMPT"
    const val ACTION_STOP_CALL_ASSIST = "com.example.call.ACTION_STOP_CALL_ASSIST"
    const val ACTION_TAKE_OVER_CALL = "com.example.call.ACTION_TAKE_OVER_CALL"
    const val ACTION_END_CALL = "com.example.call.ACTION_END_CALL"
    const val ACTION_PAUSE_WAKE_WORD = "com.example.call.ACTION_PAUSE_WAKE_WORD"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val promptChannel = NotificationChannel(
            CHANNEL_PROMPT_ID,
            context.getString(R.string.call_notif_channel_prompt),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications asking Ashish before RADHA answers a call"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val activeChannel = NotificationChannel(
            CHANNEL_ACTIVE_ID,
            context.getString(R.string.call_notif_channel_active),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Status while RADHA AI is assisting on a call"
        }

        val wakeChannel = NotificationChannel(
            CHANNEL_WAKE_ID,
            context.getString(R.string.wake_notif_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Hands-free Hey RADHA wake word listening status"
        }

        manager.createNotificationChannel(promptChannel)
        manager.createNotificationChannel(activeChannel)
        manager.createNotificationChannel(wakeChannel)
    }

    fun showIncomingCallPrompt(
        context: Context,
        callerLabel: String,
        countdownSeconds: Int?
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerServiceIntent = Intent(context, ActiveCallAssistantService::class.java).apply {
            action = ACTION_ANSWER_WITH_RADHA
        }
        val answerPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                context,
                101,
                answerServiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                context,
                101,
                answerServiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val ignoreIntent = PendingIntent.getBroadcast(
            context,
            102,
            Intent(context, CallActionReceiver::class.java).apply {
                action = ACTION_IGNORE_PROMPT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = if (countdownSeconds != null) {
            "$callerLabel • Asking Ashish (auto-answer in ${countdownSeconds}s)"
        } else {
            "$callerLabel • Asking Ashish: tap Answer with RADHA to pick up & talk"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_PROMPT_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.call_incoming_title))
            .setContentText(bodyText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, context.getString(R.string.call_answer_with_radha), answerPendingIntent)
            .addAction(0, context.getString(R.string.call_ignore_prompt), ignoreIntent)
            .build()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID_PROMPT, notification)
    }

    fun dismissIncomingPrompt(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.cancel(NOTIFICATION_ID_PROMPT)
    }

    fun buildActiveCallNotification(context: Context, statusText: String): Notification {
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            200,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val takeOverIntent = PendingIntent.getBroadcast(
            context,
            201,
            Intent(context, CallActionReceiver::class.java).apply {
                action = ACTION_TAKE_OVER_CALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endCallIntent = PendingIntent.getBroadcast(
            context,
            202,
            Intent(context, CallActionReceiver::class.java).apply {
                action = ACTION_END_CALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ACTIVE_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.call_active_title))
            .setContentText(statusText)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, context.getString(R.string.call_manual_takeover), takeOverIntent)
            .addAction(0, context.getString(R.string.call_end_call), endCallIntent)
            .build()
    }

    fun updateActiveCallNotification(context: Context, statusText: String) {
        if (!canPostNotifications(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID_ACTIVE, buildActiveCallNotification(context, statusText))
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
            .setContentText("Say \"Hey AI\" or \"Hey RADHA\" on Home Screen • Tap to open")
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

        val notification = NotificationCompat.Builder(context, CHANNEL_PROMPT_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RADHA AI Active")
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(12_000L)
            .setContentIntent(openAppIntent)
            .build()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.notify(4004, notification)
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
