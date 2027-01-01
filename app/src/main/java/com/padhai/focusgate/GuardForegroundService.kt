package com.padhai.focusgate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class GuardForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "focusgate_silent_guard"
        private const val NOTIF_ID = 2042

        fun start(ctx: Context) {
            if (!Prefs.isSetupCompleted(ctx)) return
            // Start even if battery/admin/usage permission is missing so the guard
            // notification remains visible and helps the student fix it.
            try {
                val intent = Intent(ctx, GuardForegroundService::class.java)
                ContextCompat.startForegroundService(ctx, intent)
            } catch (_: Exception) {
            }
        }
    }

    private var powerSaveReceiverRegistered = false

    // Dynamic registration required on Android 8.0+ (API 26+) for POWER_SAVE_MODE_CHANGED
    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                try {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIF_ID, buildNotification())
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        registerPowerSaveReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Prefs.ensureDailyReset(this)
        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun registerPowerSaveReceiver() {
        if (powerSaveReceiverRegistered) return
        try {
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(powerSaveReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(powerSaveReceiver, filter)
            }
            powerSaveReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        if (powerSaveReceiverRegistered) {
            try {
                unregisterReceiver(powerSaveReceiver)
            } catch (_: Exception) {
            }
            powerSaveReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "FocusGate बैकग्राउंड सुरक्षा",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "बैटरी सेवर में FocusGate को चालू रखने के लिए साइलेंट सेवा"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getActivity(this, 0, openIntent, piFlags)

        val accOn = PermissionHelper.isAccessibilityEnabled(this)
        val studied = UsageHelper.getTodayStudiedMinutes(this)
        val goal = Prefs.getGoalMinutes(this)
        val title = when {
            !accOn -> "FocusGate Accessibility बंद है — टैप करें"
            studied >= goal -> "आज का लक्ष्य पूरा — सभी ऐप्स खुले हैं"
            else -> "FocusGate सुरक्षा सक्रिय"
        }
        val body = if (accOn) {
            "आज की पढ़ाई: ${studied / 60}h ${studied % 60}m / ${goal / 60}h ${goal % 60}m लक्ष्य"
        } else {
            "बैटरी सेवर से सुरक्षा रुकी — 1 टैप में दोबारा चालू करें"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
