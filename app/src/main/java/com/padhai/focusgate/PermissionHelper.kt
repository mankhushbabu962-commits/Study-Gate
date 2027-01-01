package com.padhai.focusgate

import android.Manifest
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat

object PermissionHelper {

    fun hasUsageAccess(ctx: Context): Boolean = UsageHelper.hasUsagePermission(ctx)

    fun hasOverlayPermission(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        return try {
            val enabledServices = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val expectedComponent = ComponentName(ctx, BlockerAccessibilityService::class.java)
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val entry = splitter.next()
                val comp = ComponentName.unflattenFromString(entry)
                if (comp != null && comp == expectedComponent) return true
                if (entry.contains(ctx.packageName, ignoreCase = true) &&
                    entry.contains("BlockerAccessibilityService", ignoreCase = true)
                ) {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    fun isBatteryUnrestricted(ctx: Context): Boolean {
        return try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun isDeviceAdminActive(ctx: Context): Boolean {
        return try {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val comp = ComponentName(ctx, AdminReceiver::class.java)
            dpm.isAdminActive(comp)
        } catch (_: Exception) {
            false
        }
    }

    fun removeDeviceAdmin(ctx: Context) {
        try {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val comp = ComponentName(ctx, AdminReceiver::class.java)
            if (dpm.isAdminActive(comp)) {
                dpm.removeActiveAdmin(comp)
            }
        } catch (_: Exception) {
        }
    }

    fun hasNotificationPermission(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun areAllMandatoryPermissionsGranted(ctx: Context): Boolean {
        return hasUsageAccess(ctx) &&
            hasOverlayPermission(ctx) &&
            isAccessibilityEnabled(ctx) &&
            isBatteryUnrestricted(ctx) &&
            isDeviceAdminActive(ctx)
    }

    private fun safeStart(ctx: Context, intent: Intent): Boolean {
        return try {
            if (ctx !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openOverlaySettings(ctx: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${ctx.packageName}")
        )
        if (!safeStart(ctx, intent)) {
            safeStart(ctx, Intent(Settings.ACTION_SETTINGS))
        }
    }

    fun openBatteryUnrestrictedSettings(ctx: Context) {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${ctx.packageName}")
        )
        if (!safeStart(ctx, intent)) {
            if (!safeStart(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
                openAppDetailsSettings(ctx)
            }
        }
    }

    fun openDeviceAdminPrompt(ctx: Context) {
        val comp = ComponentName(ctx, AdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, comp)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "FocusGate को अचानक बंद या अनइंस्टॉल होने से बचाने के लिए आवश्यक।"
            )
        }
        if (!safeStart(ctx, intent)) {
            safeStart(ctx, Intent(Settings.ACTION_SECURITY_SETTINGS))
        }
    }

    fun openAppDetailsSettings(ctx: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${ctx.packageName}")
        )
        if (!safeStart(ctx, intent)) {
            safeStart(ctx, Intent(Settings.ACTION_SETTINGS))
        }
    }
}
