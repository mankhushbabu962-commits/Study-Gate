package com.padhai.focusgate

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Prefs.ensureDailyReset(context)
        Prefs.ensureBaselineSnapshot(context)
        if (Prefs.isSetupCompleted(context) &&
            PermissionHelper.areAllMandatoryPermissionsGranted(context)
        ) {
            GuardForegroundService.start(context)
        }
    }
}
