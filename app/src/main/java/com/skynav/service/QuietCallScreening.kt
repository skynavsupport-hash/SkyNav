package com.skynav.service

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService

/** Rejects incoming calls while flying with "Quiet in flight" on (see [FlyQuiet]). Android 10+, once the pilot has
 *  chosen SkyNav as the call screening app. Calls are logged and notified as missed calls as usual. */
class QuietCallScreening : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val incoming = Build.VERSION.SDK_INT < 29 || details.callDirection == Call.Details.DIRECTION_INCOMING
        val reject = incoming && FlyQuiet.shouldReject(applicationContext, details.handle?.schemeSpecificPart)
        respondToCall(details, CallResponse.Builder()
            .setDisallowCall(reject).setRejectCall(reject)
            .setSkipCallLog(false).setSkipNotification(false)
            .build())
    }
}
