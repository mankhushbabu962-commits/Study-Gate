package com.padhai.focusgate

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object UsageHelper {

    private const val CACHE_TTL_MS = 10_000L

    @Volatile
    private var cachedDayKey: String = ""

    @Volatile
    private var cachedPkgsHash: Int = 0

    @Volatile
    private var cachedStudiedMin: Int = 0

    @Volatile
    private var cachedAtMs: Long = 0L

    fun invalidateCache() {
        cachedAtMs = 0L
        cachedDayKey = ""
        cachedPkgsHash = 0
    }

    fun hasUsagePermission(ctx: Context): Boolean {
        return try {
            val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    private fun getTrackedStudyPackages(ctx: Context): Set<String> {
        val essential = Prefs.getEssentialApps(ctx)
        // ONLY Study Apps count toward study timer (Essential apps like WhatsApp NEVER count!)
        val study = Prefs.getStudyApps(ctx).toMutableSet()
        // YouTube Smart Study Mode counts as study unless placed in essential or explicitly blocked
        if (!Prefs.isYouTubeExplicitlyBlocked(ctx)) {
            YouTubeGuard.YOUTUBE_PACKAGES.forEach { ytPkg ->
                if (!essential.contains(ytPkg)) study.add(ytPkg)
            }
        }
        study.removeAll(essential)
        return study
    }

    fun getTodayStudiedMinutes(ctx: Context, forceRefresh: Boolean = false): Int {
        if (!hasUsagePermission(ctx)) return 0

        val now = System.currentTimeMillis()
        val today = Prefs.todayKey()
        val pkgsHash = getTrackedStudyPackages(ctx).hashCode()

        if (!forceRefresh &&
            cachedDayKey == today &&
            cachedPkgsHash == pkgsHash &&
            (now - cachedAtMs) in 0 until CACHE_TTL_MS
        ) {
            return cachedStudiedMin
        }

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val midnightToday = cal.timeInMillis
        val installStart = Prefs.getTrackingStartMs(ctx)
        // On installation day, NEVER count usage from before FocusGate setup completed!
        val effectiveStart = if (installStart > midnightToday) installStart else midnightToday
        if (now <= effectiveStart) {
            cachedDayKey = today
            cachedPkgsHash = pkgsHash
            cachedStudiedMin = 0
            cachedAtMs = now
            return 0
        }

        val mins = queryStudiedMinutesRange(ctx, effectiveStart, now)
        cachedDayKey = today
        cachedPkgsHash = pkgsHash
        cachedStudiedMin = mins
        cachedAtMs = now
        Prefs.recordStudiedMinutesForToday(ctx, mins)
        return mins
    }

    fun getStudiedMinutesForDayKey(ctx: Context, dayKey: String): Int {
        if (!hasUsagePermission(ctx) || dayKey.isBlank()) return 0
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val parsed = sdf.parse(dayKey) ?: return 0
            val cal = Calendar.getInstance().apply {
                time = parsed
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startOfDay = cal.timeInMillis
            val installStart = Prefs.getTrackingStartMs(ctx)
            val effectiveStart = if (installStart > startOfDay) installStart else startOfDay
            cal.add(Calendar.DAY_OF_MONTH, 1)
            val end = (cal.timeInMillis - 1L).coerceAtMost(System.currentTimeMillis())
            if (end <= effectiveStart) 0 else queryStudiedMinutesRange(ctx, effectiveStart, end)
        } catch (_: Exception) {
            0
        }
    }

    private fun queryStudiedMinutesRange(ctx: Context, startMs: Long, endMs: Long): Int {
        if (endMs <= startMs) return 0
        val studyPkgs = getTrackedStudyPackages(ctx)
        if (studyPkgs.isEmpty()) return 0

        val events = try {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            usm.queryEvents(startMs, endMs)
        } catch (_: Exception) {
            null
        } ?: return 0

        var totalMs = 0L
        var activeStart = 0L
        var activePkg: String? = null
        var activeClass: String? = null
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val et = event.eventType

            // Close active session when screen turns off, locks, or device shuts down
            val isScreenOffOrLock = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                (et == UsageEvents.Event.SCREEN_NON_INTERACTIVE || et == UsageEvents.Event.KEYGUARD_SHOWN)) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && et == UsageEvents.Event.DEVICE_SHUTDOWN)
            if (isScreenOffOrLock) {
                if (activePkg != null && activeStart > 0L && studyPkgs.contains(activePkg)) {
                    totalMs += (event.timeStamp - activeStart).coerceAtLeast(0L)
                }
                activePkg = null
                activeClass = null
                activeStart = 0L
                continue
            }

            val pkg = event.packageName ?: continue
            val cls = event.className
            val isResumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                et == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                et == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            val isPausedOrStopped = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                et == UsageEvents.Event.ACTIVITY_PAUSED ||
                    et == UsageEvents.Event.ACTIVITY_STOPPED
            } else {
                @Suppress("DEPRECATION")
                et == UsageEvents.Event.MOVE_TO_BACKGROUND
            }

            if (isResumed) {
                if (activePkg != null && activeStart > 0L && studyPkgs.contains(activePkg)) {
                    totalMs += (event.timeStamp - activeStart).coerceAtLeast(0L)
                }
                activePkg = pkg
                activeClass = cls
                activeStart = event.timeStamp
            } else if (isPausedOrStopped) {
                // Only end session if the PAUSED/STOPPED event matches the active activity class
                // so in-app navigation (e.g., CourseList -> VideoPlayer) never drops study time!
                val sameActivity = activeClass == null || cls == null || cls == activeClass
                if (pkg == activePkg && sameActivity && activeStart > 0L) {
                    if (studyPkgs.contains(pkg)) {
                        totalMs += (event.timeStamp - activeStart).coerceAtLeast(0L)
                    }
                    activePkg = null
                    activeClass = null
                    activeStart = 0L
                }
            }
        }
        if (activePkg != null && activeStart > 0L && studyPkgs.contains(activePkg)) {
            totalMs += (endMs - activeStart).coerceAtLeast(0L)
        }
        return (totalMs / 60_000L).toInt()
    }

    fun isGoalCompleted(ctx: Context): Boolean {
        Prefs.ensureDailyReset(ctx)
        val studied = getTodayStudiedMinutes(ctx)
        val goal = Prefs.getGoalMinutes(ctx)
        return studied >= goal
    }
}
