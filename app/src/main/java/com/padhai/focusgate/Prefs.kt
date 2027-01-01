package com.padhai.focusgate

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Prefs {
    private const val PREF_NAME = "focusgate_prefs"
    private const val KEY_DAY = "active_day"
    private const val KEY_BASE_GOAL_MIN = "today_base_goal_minutes"
    private const val KEY_TODAY_GOAL_MIN = "today_goal_minutes"
    private const val KEY_GOAL_UPDATED_DAY = "goal_updated_day"

    private const val KEY_HIDDEN_CARRYOVER_MIN = "hidden_carryover_minutes"
    private const val KEY_CARRYOVER_REVEALED_DAY = "carryover_revealed_day"
    private const val KEY_LAST_STUDIED_DAY = "last_studied_day"
    private const val KEY_LAST_STUDIED_MIN = "last_studied_minutes"

    private const val KEY_TRACKING_START_MS = "tracking_start_ms"

    private const val KEY_STUDY_APPS = "study_apps_set"
    private const val KEY_ESSENTIAL_APPS = "essential_apps_set"
    private const val KEY_APPS_LOCKED = "apps_locked_once"
    private const val KEY_SETUP_DONE = "setup_completed"

    // Permanent snapshot of ALL apps that existed on the device at Setup / v8 Update time.
    // Any app in this set can NEVER appear in "+ नया ऐप जोड़ें" (even if uninstalled & reinstalled)!
    private const val KEY_BASELINE_INSTALLED_APPS = "baseline_installed_apps_v8"
    private const val KEY_BASELINE_CAPTURED = "baseline_captured_v8"

    private const val KEY_USER_BOARD = "profile_board"
    private const val KEY_USER_CLASS = "profile_class"

    const val DEFAULT_LOCK_MINUTES = 300 // 5 hours auto-lock
    private const val MAX_CARRYOVER_MINUTES = 480

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getTrackingStartMs(ctx: Context): Long =
        sp(ctx).getLong(KEY_TRACKING_START_MS, 0L)

    /**
     * Collects EVERY package currently installed on the device so old apps
     * (like Gemini, Chrome, Instagram, Games) are permanently excluded from "+ नया ऐप जोड़ें".
     */
    private fun scanAllCurrentDevicePackages(ctx: Context): Set<String> {
        val pkgs = HashSet<String>()
        val pm = ctx.packageManager
        try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA).forEach { ai ->
                if (!ai.packageName.isNullOrBlank()) pkgs.add(ai.packageName)
            }
        } catch (_: Exception) {
        }
        try {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PackageManager.MATCH_ALL else 0
            pm.queryIntentActivities(mainIntent, flags).forEach { ri ->
                ri.activityInfo?.packageName?.takeIf { it.isNotBlank() }?.let { pkgs.add(it) }
            }
        } catch (_: Exception) {
        }
        // Always include self
        pkgs.add(ctx.packageName)
        return pkgs
    }

    /**
     * Ensures baseline snapshot exists once setup is complete (covers both fresh installs & v5/v6/v7 -> v15 updates).
     * Never overwrites an existing snapshot!
     */
    fun ensureBaselineSnapshot(ctx: Context) {
        val p = sp(ctx)
        if (!isSetupCompleted(ctx)) return
        if (p.getBoolean(KEY_BASELINE_CAPTURED, false)) return
        val snapshot = scanAllCurrentDevicePackages(ctx)
        if (snapshot.isNotEmpty()) {
            p.edit()
                .putStringSet(KEY_BASELINE_INSTALLED_APPS, snapshot)
                .putBoolean(KEY_BASELINE_CAPTURED, true)
                .commit()
        }
    }

    fun getBaselineInstalledApps(ctx: Context): Set<String> {
        ensureBaselineSnapshot(ctx)
        return sp(ctx).getStringSet(KEY_BASELINE_INSTALLED_APPS, null)?.toSet() ?: emptySet()
    }

    fun isNewlyDownloadedApp(ctx: Context, pkg: String): Boolean {
        if (pkg == ctx.packageName) return false
        val baseline = getBaselineInstalledApps(ctx)
        if (baseline.contains(pkg)) return false
        if (getStudyApps(ctx).contains(pkg) || getEssentialApps(ctx).contains(pkg)) return false
        return true
    }

    fun recordStudiedMinutesForToday(ctx: Context, studiedMin: Int) {
        val today = todayKey()
        val p = sp(ctx)
        val prevDay = p.getString(KEY_LAST_STUDIED_DAY, "") ?: ""
        val prevMin = if (prevDay == today) p.getInt(KEY_LAST_STUDIED_MIN, 0) else 0
        if (studiedMin >= prevMin || prevDay != today) {
            p.edit()
                .putString(KEY_LAST_STUDIED_DAY, today)
                .putInt(KEY_LAST_STUDIED_MIN, studiedMin.coerceAtLeast(0))
                .apply()
        }
    }

    fun ensureDailyReset(ctx: Context) {
        val p = sp(ctx)
        val today = todayKey()
        val savedDay = p.getString(KEY_DAY, "") ?: ""

        if (savedDay.isEmpty()) {
            p.edit()
                .putString(KEY_DAY, today)
                .putInt(KEY_BASE_GOAL_MIN, DEFAULT_LOCK_MINUTES)
                .putInt(KEY_TODAY_GOAL_MIN, DEFAULT_LOCK_MINUTES)
                .putInt(KEY_HIDDEN_CARRYOVER_MIN, 0)
                .putString(KEY_CARRYOVER_REVEALED_DAY, today)
                .putString(KEY_GOAL_UPDATED_DAY, "")
                .apply()
            UsageHelper.invalidateCache()
            return
        }

        if (savedDay != today) {
            // Only carry over debt on forward day transitions (prevents fake debt if clock moved backward)
            val isForwardRollover = savedDay < today
            val debtMin = if (isForwardRollover && isSetupCompleted(ctx)) {
                val prevGoal = p.getInt(KEY_TODAY_GOAL_MIN, DEFAULT_LOCK_MINUTES)
                val savedLastDay = p.getString(KEY_LAST_STUDIED_DAY, "") ?: ""
                val recordedPrevStudied = if (savedLastDay == savedDay) p.getInt(KEY_LAST_STUDIED_MIN, 0) else 0
                val usagePrevStudied = UsageHelper.getStudiedMinutesForDayKey(ctx, savedDay)
                val prevStudied = maxOf(recordedPrevStudied, usagePrevStudied)
                (prevGoal - prevStudied).coerceIn(0, MAX_CARRYOVER_MINUTES)
            } else {
                0
            }

            val hourNow = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val autoRevealNow = hourNow >= 10

            p.edit()
                .putString(KEY_DAY, today)
                .putInt(KEY_HIDDEN_CARRYOVER_MIN, debtMin)
                .putInt(KEY_BASE_GOAL_MIN, DEFAULT_LOCK_MINUTES)
                .putInt(
                    KEY_TODAY_GOAL_MIN,
                    if (autoRevealNow) DEFAULT_LOCK_MINUTES + debtMin else DEFAULT_LOCK_MINUTES
                )
                .putString(KEY_GOAL_UPDATED_DAY, "")
                .putString(KEY_CARRYOVER_REVEALED_DAY, if (autoRevealNow) today else "")
                .putString(KEY_LAST_STUDIED_DAY, today)
                .putInt(KEY_LAST_STUDIED_MIN, 0)
                .apply()
            UsageHelper.invalidateCache()
            return
        }

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val revealedDay = p.getString(KEY_CARRYOVER_REVEALED_DAY, "") ?: ""
        val updatedDay = p.getString(KEY_GOAL_UPDATED_DAY, "") ?: ""
        if (hour >= 10 && revealedDay != today) {
            val debt = p.getInt(KEY_HIDDEN_CARRYOVER_MIN, 0).coerceIn(0, MAX_CARRYOVER_MINUTES)
            val base = if (updatedDay == today) p.getInt(KEY_BASE_GOAL_MIN, DEFAULT_LOCK_MINUTES) else DEFAULT_LOCK_MINUTES
            p.edit()
                .putInt(KEY_BASE_GOAL_MIN, base)
                .putInt(KEY_TODAY_GOAL_MIN, (base + debt).coerceIn(60, 1200))
                .putString(KEY_CARRYOVER_REVEALED_DAY, today)
                .apply()
        }
    }

    fun isMorningUpdateWindowNow(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour in 4..9
    }

    fun wasGoalUpdatedToday(ctx: Context): Boolean {
        ensureDailyReset(ctx)
        return (sp(ctx).getString(KEY_GOAL_UPDATED_DAY, "") ?: "") == todayKey()
    }

    fun canUpdateGoalToday(ctx: Context): Boolean {
        return isMorningUpdateWindowNow() && !wasGoalUpdatedToday(ctx)
    }

    fun isCarryoverRevealedToday(ctx: Context): Boolean {
        ensureDailyReset(ctx)
        return (sp(ctx).getString(KEY_CARRYOVER_REVEALED_DAY, "") ?: "") == todayKey()
    }

    fun getHiddenCarryoverMinutes(ctx: Context): Int {
        ensureDailyReset(ctx)
        return sp(ctx).getInt(KEY_HIDDEN_CARRYOVER_MIN, 0).coerceIn(0, MAX_CARRYOVER_MINUTES)
    }

    fun getBaseGoalMinutes(ctx: Context): Int {
        ensureDailyReset(ctx)
        return sp(ctx).getInt(KEY_BASE_GOAL_MIN, DEFAULT_LOCK_MINUTES).coerceIn(60, 720)
    }

    fun getGoalMinutes(ctx: Context): Int {
        ensureDailyReset(ctx)
        val p = sp(ctx)
        val revealed = (p.getString(KEY_CARRYOVER_REVEALED_DAY, "") ?: "") == todayKey()
        return if (revealed) {
            p.getInt(KEY_TODAY_GOAL_MIN, DEFAULT_LOCK_MINUTES).coerceIn(60, 1200)
        } else {
            p.getInt(KEY_BASE_GOAL_MIN, DEFAULT_LOCK_MINUTES).coerceIn(60, 720)
        }
    }

    fun commitMorningGoalMinutes(ctx: Context, chosenBaseMins: Int): Pair<Int, Int>? {
        ensureDailyReset(ctx)
        if (!canUpdateGoalToday(ctx)) return null
        val today = todayKey()
        val base = chosenBaseMins.coerceIn(60, 720)
        val debt = sp(ctx).getInt(KEY_HIDDEN_CARRYOVER_MIN, 0).coerceIn(0, MAX_CARRYOVER_MINUTES)
        val total = (base + debt).coerceIn(60, 1200)
        sp(ctx).edit()
            .putString(KEY_DAY, today)
            .putInt(KEY_BASE_GOAL_MIN, base)
            .putInt(KEY_TODAY_GOAL_MIN, total)
            .putString(KEY_GOAL_UPDATED_DAY, today)
            .putString(KEY_CARRYOVER_REVEALED_DAY, today)
            .commit()
        UsageHelper.invalidateCache()
        return total to debt
    }

    fun getUserBoard(ctx: Context): String = sp(ctx).getString(KEY_USER_BOARD, "") ?: ""
    fun setUserBoard(ctx: Context, value: String) = sp(ctx).edit().putString(KEY_USER_BOARD, value).apply()

    fun getUserClass(ctx: Context): String = sp(ctx).getString(KEY_USER_CLASS, "") ?: ""
    fun setUserClass(ctx: Context, value: String) = sp(ctx).edit().putString(KEY_USER_CLASS, value).apply()

    fun isProfileCompleted(ctx: Context): Boolean =
        getUserBoard(ctx).isNotBlank() && getUserClass(ctx).isNotBlank()

    fun getStudyApps(ctx: Context): Set<String> =
        sp(ctx).getStringSet(KEY_STUDY_APPS, null)?.toSet() ?: emptySet()

    fun getEssentialApps(ctx: Context): Set<String> =
        sp(ctx).getStringSet(KEY_ESSENTIAL_APPS, null)?.toSet() ?: emptySet()

    fun areAppsLocked(ctx: Context): Boolean =
        sp(ctx).getBoolean(KEY_APPS_LOCKED, false)

    fun saveAndLockAllAppsOnce(ctx: Context, studyPkgs: Set<String>, essentialPkgs: Set<String>): Boolean {
        if (areAppsLocked(ctx)) return false
        if (studyPkgs.isEmpty()) return false
        val cleanEssential = essentialPkgs.filterNot { studyPkgs.contains(it) }.toSet()
        val now = System.currentTimeMillis()
        val existingStart = sp(ctx).getLong(KEY_TRACKING_START_MS, 0L)
        val baselineSnapshot = scanAllCurrentDevicePackages(ctx)

        sp(ctx).edit()
            .putStringSet(KEY_STUDY_APPS, studyPkgs.toSet())
            .putStringSet(KEY_ESSENTIAL_APPS, cleanEssential)
            .putBoolean(KEY_APPS_LOCKED, true)
            .putBoolean(KEY_SETUP_DONE, true)
            .putStringSet(KEY_BASELINE_INSTALLED_APPS, baselineSnapshot)
            .putBoolean(KEY_BASELINE_CAPTURED, true)
            .putLong(KEY_TRACKING_START_MS, if (existingStart > 0L) existingStart else now)
            .putString(KEY_DAY, todayKey())
            .putString(KEY_LAST_STUDIED_DAY, todayKey())
            .putInt(KEY_LAST_STUDIED_MIN, 0)
            .commit()
        UsageHelper.invalidateCache()
        return true
    }

    /**
     * STRICT NEW-APPS-ONLY ADD:
     * Only apps NOT present in the baseline snapshot can ever be added!
     * Existing apps can NEVER be removed, and pre-existing blocked apps (like Gemini) can NEVER be added!
     */
    fun addNewStudyAppsOnly(ctx: Context, newPkgs: Set<String>): Int {
        if (newPkgs.isEmpty()) return 0
        val baseline = getBaselineInstalledApps(ctx)
        val existingStudy = getStudyApps(ctx)
        val existingEssential = getEssentialApps(ctx)
        val toAdd = newPkgs.filterNot {
            baseline.contains(it) || existingStudy.contains(it) || existingEssential.contains(it)
        }
        if (toAdd.isEmpty()) return 0
        sp(ctx).edit()
            .putStringSet(KEY_STUDY_APPS, (existingStudy + toAdd).toSet())
            .putStringSet(KEY_BASELINE_INSTALLED_APPS, (baseline + toAdd).toSet())
            .commit()
        UsageHelper.invalidateCache()
        return toAdd.size
    }

    fun addNewEssentialAppsOnly(ctx: Context, newPkgs: Set<String>): Int {
        if (newPkgs.isEmpty()) return 0
        val baseline = getBaselineInstalledApps(ctx)
        val existingStudy = getStudyApps(ctx)
        val existingEssential = getEssentialApps(ctx)
        val toAdd = newPkgs.filterNot {
            baseline.contains(it) || existingStudy.contains(it) || existingEssential.contains(it)
        }
        if (toAdd.isEmpty()) return 0
        sp(ctx).edit()
            .putStringSet(KEY_ESSENTIAL_APPS, (existingEssential + toAdd).toSet())
            .putStringSet(KEY_BASELINE_INSTALLED_APPS, (baseline + toAdd).toSet())
            .commit()
        UsageHelper.invalidateCache()
        return toAdd.size
    }

    private const val KEY_YT_BLOCKED_EXPLICIT = "yt_explicitly_blocked"

    fun isYouTubeExplicitlyBlocked(ctx: Context): Boolean =
        sp(ctx).getBoolean(KEY_YT_BLOCKED_EXPLICIT, false)

    /**
     * Safely removes an allowed app so it becomes blocked again (e.g. Instagram/Muse
     * selected by mistake in setup). Refuses to remove the last remaining Study App
     * so the student cannot lock themselves out of all study progress.
     * Removing YouTube marks it explicitly blocked so YouTubeGuard stops allowing it.
     */
    fun removeAllowedApp(ctx: Context, pkg: String): Boolean {
        val currentStudy = getStudyApps(ctx)
        val currentEssential = getEssentialApps(ctx)
        val isInStudy = currentStudy.contains(pkg)
        if (isInStudy && currentStudy.size <= 1) {
            return false
        }
        val study = currentStudy - pkg
        val essential = currentEssential - pkg
        val edit = sp(ctx).edit()
            .putStringSet(KEY_STUDY_APPS, study.toSet())
            .putStringSet(KEY_ESSENTIAL_APPS, essential.toSet())
        if (YouTubeGuard.isYouTubePackage(pkg)) {
            edit.putBoolean(KEY_YT_BLOCKED_EXPLICIT, true)
        }
        edit.commit()
        UsageHelper.invalidateCache()
        return true
    }

    fun isSetupCompleted(ctx: Context): Boolean =
        sp(ctx).getBoolean(KEY_SETUP_DONE, false) && isProfileCompleted(ctx) && areAppsLocked(ctx)
}
