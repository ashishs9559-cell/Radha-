package com.example.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        RadhaAppGraph.ensureInitialized(context)
        val coordinator = RadhaAppGraph.callAssistantCoordinator

        when (intent.action) {
            CallNotificationHelper.ACTION_IGNORE_PROMPT -> {
                coordinator.dismissIncomingPrompt()
            }
            CallNotificationHelper.ACTION_TAKE_OVER_CALL,
            CallNotificationHelper.ACTION_STOP_CALL_ASSIST -> {
                coordinator.takeOverCallManually()
            }
            CallNotificationHelper.ACTION_END_CALL -> {
                coordinator.endCallAndStopAssistant()
            }
        }
    }
}
