package com.example.call

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService

class RadhaCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection == Call.Details.DIRECTION_INCOMING
        ) {
            RadhaAppGraph.ensureInitialized(this)
            val callerLabel = callDetails.handle?.schemeSpecificPart
            RadhaAppGraph.callAssistantCoordinator.onIncomingCallRinging(callerLabel)
        }

        // Allow the call through normally so the user/Radha can decide whether to pick up.
        val builder = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setSilenceCall(false)
        }
        respondToCall(callDetails, builder.build())
    }
}
