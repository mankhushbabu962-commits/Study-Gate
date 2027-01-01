package com.padhai.focusgate

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "FocusGate सुरक्षा सक्रिय है — इसे बंद या अनइंस्टॉल नहीं किया जा सकता।"
    }
}
