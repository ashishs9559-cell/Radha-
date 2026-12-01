package com.example.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log

class IncomingCallReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "IncomingCallReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        RadhaAppGraph.ensureInitialized(context)
        val coordinator = RadhaAppGraph.callAssistantCoordinator
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)

        @Suppress("DEPRECATION")
        val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                Log.d(TAG, "Phone state RINGING")
                coordinator.onIncomingCallRinging(incomingNumber)
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                // User answered manually or Radha answered: dismiss ringing prompt if still shown
                CallNotificationHelper.dismissIncomingPrompt(context)
                coordinator.onPhoneCallOffhook()
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                Log.d(TAG, "Phone state IDLE")
                coordinator.onPhoneCallEnded()
            }
        }
    }
}
