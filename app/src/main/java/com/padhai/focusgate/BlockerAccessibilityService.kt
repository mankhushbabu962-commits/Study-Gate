package com.padhai.focusgate

import android.accessibilityservice.AccessibilityService
import android.animation.AnimatorSet
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * FocusGate v15 — Zero-Flash, Instant WindowManager Blocker Engine
 *
 * Key guarantees:
 * 1. Direct WindowManager overlay (TYPE_APPLICATION_OVERLAY) -> ZERO white flash, <80ms response.
 * 2. Detects TYPE_WINDOW_STATE_CHANGED, throttled TYPE_WINDOW_CONTENT_CHANGED, Assistant sheets,
 *    and Split-Screen / Freeform / PiP secondary windows so Gemini/Chrome/Instagram can't bypass.
 * 3. Strictly respects Notification Shade, Quick Settings, Volume, Keyboard IME, Calls, SMS,
 *    Screen Rotation, Lockscreen, POCO Home/App Vault, and Recents app-clearing.
 * 4. Keeps normal Settings open while surgically blocking FocusGate tamper & uninstall screens.
 * 5. Caches permission checks briefly & leverages UsageHelper TTL cache to eliminate main-thread jank.
 */
class BlockerAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var activeInstance: BlockerAccessibilityService? = null

        fun dismissActiveBlockOverlays() {
            val svc = activeInstance ?: return
            svc.mainHandler.post {
                svc.cancelPendingLock()
                svc.cancelPendingTamperHome()
                svc.appLockOverlay?.dismiss()
                svc.reelOverlay?.dismiss()
                svc.ytClearStreak = 0
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingLockRunnable: Runnable? = null
    private var pendingLockPkg: String? = null
    private var pendingTamperHomeRunnable: Runnable? = null

    private var lastContentCheckTime = 0L
    private var lastYtCheckTime = 0L
    private var lastUnlockTimeMs = 0L
    private var lastDismissToHomeMs = 0L
    private var suppressAutoDismissUntilMs = 0L
    private var lastLockShownMs = 0L
    private var lastLockWasTamper = false
    private var lastLaunchableRefreshMs = 0L
    private var lastPermCheckMs = 0L
    private var cachedPermsOk = false
    private var ytClearStreak = 0

    private var defaultDialerPkg: String? = null
    private var launcherPkgs: Set<String> = emptySet()
    private var keyboardPkgs: Set<String> = emptySet()
    private var systemSafePkgs: Set<String> = emptySet()
    private var launchableAppPkgs: Set<String> = emptySet()

    private var appLockOverlay: InstantAppLockOverlay? = null
    private var reelOverlay: ReelBlockOverlayManager? = null
    private var watchdogRunning = false
    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (!watchdogRunning) return
            try {
                enforceForegroundBlock()
            } catch (_: Exception) {
            }
            mainHandler.postDelayed(this, 900L)
        }
    }
    private var lastMotivationTimeMs = 0L
    private var lastAngryBubbleMs = 0L
    private var screenReceiverRegistered = false

    private val screenUnlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    cancelPendingLock()
                    cancelPendingTamperHome()
                    appLockOverlay?.dismiss()
                    reelOverlay?.dismiss()
                    FloatingPetOverlayManager.dismiss()
                    ytClearStreak = 0
                    lastPermCheckMs = 0L
                }
                Intent.ACTION_USER_PRESENT -> {
                    cancelPendingLock()
                    cancelPendingTamperHome()
                    appLockOverlay?.dismiss()
                    lastUnlockTimeMs = System.currentTimeMillis()
                    lastPermCheckMs = 0L
                    if (Prefs.isSetupCompleted(this@BlockerAccessibilityService) &&
                        PermissionHelper.hasOverlayPermission(this@BlockerAccessibilityService) &&
                        FocusPetManager.isFloatingBuddyEnabled(this@BlockerAccessibilityService)
                    ) {
                        FloatingPetOverlayManager.showPersistentPet(
                            this@BlockerAccessibilityService,
                            showGreetingBubble = false
                        )
                    }
                }
            }
        }
    }

    // Apps that MUST ALWAYS be treated as blockable (even via Assistant gesture, overlay sheet, or widget!)
    private val alwaysBlockableApps = setOf(
        "com.google.android.apps.bard",             // Google Gemini
        "com.google.android.googlequicksearchbox",  // Google App / Gemini Assistant host
        "com.google.android.apps.googleassistant",  // Google Assistant
        "com.google.android.apps.searchlite",       // Google Go
        "com.openai.chatgpt",                       // ChatGPT
        "com.anthropic.claude",                     // Claude
        "ai.perplexity.app.android",                // Perplexity
        "com.microsoft.copilot",                    // Copilot
        "com.deepseek.chat",                        // DeepSeek
        "com.android.chrome",                       // Chrome
        "com.instagram.android",                    // Instagram
        "com.instagram.lite",
        "com.facebook.aura",                        // Muse from Meta (AI agent)
        "com.facebook.katana",                      // Facebook
        "com.facebook.lite",
        "com.snapchat.android",
        "com.twitter.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    // Settings packages: normal settings stay OPEN, ONLY FocusGate tamper screens get blocked
    private val tamperWatchSettingsPkgs = setOf(
        "com.android.settings",
        "com.android.settings.intelligence",
        "com.miui.securitycenter",
        "com.miui.powerkeeper",
        "com.lbe.security.miui",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.oneplus.security",
        "com.realme.securitycenter",
        "com.iqoo.secure",
        "com.vivo.permissionmanager",
        "com.samsung.android.lool",
        "com.samsung.android.sm",
        "com.samsung.android.sm_cn",
        "com.samsung.android.app.settings",
        "com.huawei.systemmanager",
        "com.transsion.phonemanager"
    )

    // Package Installer: allow installing/updating apps, block ONLY FocusGate uninstall
    private val installerPkgs = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.oplus.appdetail",
        "com.oplus.packageinstaller",
        "com.coloros.packageinstaller",
        "com.vivo.appinstaller"
    )

    // Home screens, App Drawer & App Vault (POCO / HyperOS / MIUI / Samsung / Oppo / Vivo / Google)
    private val knownHomeAndVaultPkgs = setOf(
        "com.mi.android.globallauncher",
        "com.miui.home",
        "com.poco.launcher",
        "com.mi.globalminusscreen",
        "com.mi.android.globalminusscreen",
        "com.miui.personalassistant",
        "com.mi.global.search",
        "com.miui.globalsearch",
        "com.sec.android.app.launcher",
        "com.oppo.launcher",
        "com.bbk.launcher2",
        "com.oneplus.launcher",
        "com.realme.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.android.launcher3"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        appLockOverlay?.dismiss()
        reelOverlay?.dismiss()
        activeInstance = this

        appLockOverlay = InstantAppLockOverlay(
            ctx = this,
            onGoHome = {
                suppressAutoDismissUntilMs = 0L
                lastDismissToHomeMs = System.currentTimeMillis()
                cancelPendingLock()
                cancelPendingTamperHome()
                performGlobalAction(GLOBAL_ACTION_HOME)
                appLockOverlay?.dismissDelayed(140L)
            },
            onLaunchStudyPkg = { studyPkg ->
                suppressAutoDismissUntilMs = 0L
                lastDismissToHomeMs = System.currentTimeMillis()
                cancelPendingLock()
                cancelPendingTamperHome()
                var launched = false
                try {
                    val launch = packageManager.getLaunchIntentForPackage(studyPkg)?.apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    if (launch != null) {
                        startActivity(launch)
                        launched = true
                    } else {
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    }
                } catch (_: Exception) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }
                appLockOverlay?.dismissDelayed(if (launched) 160L else 120L)
            }
        )
        reelOverlay = ReelBlockOverlayManager(this)
        startWatchdog()
        refreshDynamicSafePackages()
        refreshLaunchableAppsCache(force = true)
        registerScreenUnlockReceiver()
        Prefs.ensureDailyReset(this)
        Prefs.ensureBaselineSnapshot(this)

        if (!Prefs.isSetupCompleted(this)) {
            try {
                val backToWizard = Intent(this, SetupWizardActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                startActivity(backToWizard)
            } catch (_: Exception) {
            }
        } else {
            GuardForegroundService.start(this)
            startWatchdog()
            if (!isPhoneLockedOrScreenOff() &&
                PermissionHelper.hasOverlayPermission(this) &&
                FocusPetManager.isFloatingBuddyEnabled(this)
            ) {
                FloatingPetOverlayManager.showPersistentPet(this, showGreetingBubble = false)
            }
        }
    }

    private fun startWatchdog() {
        if (watchdogRunning) return
        watchdogRunning = true
        mainHandler.postDelayed(watchdogRunnable, 600L)
    }

    private fun stopWatchdog() {
        watchdogRunning = false
        mainHandler.removeCallbacks(watchdogRunnable)
    }

    /**
     * Periodic foreground safety net: catches missed/throttled accessibility events
     * while respecting screen lock, notification shade, unlock grace, and Recents.
     */
    private fun enforceForegroundBlock() {
        if (!Prefs.isSetupCompleted(this)) return
        if (isPhoneLockedOrScreenOff()) return
        if (isNotificationShadeExpanded()) return
        if (appLockOverlay?.isShowing == true && appLockOverlay?.isAttachedOrPending == true) return
        if (appLockOverlay?.isShowing == true) appLockOverlay?.dismiss()
        val now = System.currentTimeMillis()
        if (now - lastDismissToHomeMs < 1200L || now - lastUnlockTimeMs < 900L) return
        if (UsageHelper.isGoalCompleted(this) || FocusPetManager.isBonusTimeActive(this)) return

        val root = rootInActiveWindow ?: return
        val rootPkg = try { root.packageName?.toString() } catch (_: Exception) { null } ?: return
        if (rootPkg == packageName) return
        if (launcherPkgs.contains(rootPkg)) return
        if (isSafeSystemOrTransientPackage(rootPkg)) return
        if (installerPkgs.contains(rootPkg) || tamperWatchSettingsPkgs.contains(rootPkg)) return

        if (YouTubeGuard.isYouTubePackage(rootPkg) && !Prefs.isYouTubeExplicitlyBlocked(this)) {
            val outcome = YouTubeGuard.evaluate(
                root,
                resources.displayMetrics.heightPixels,
                resources.displayMetrics.widthPixels
            )
            if (outcome.result != YouTubeGuard.Result.ALLOW) {
                showYouTubeBlock(outcome)
            } else if (outcome.verifiedStudy) {
                reelOverlay?.dismiss()
            }
            return
        }

        val allowed = Prefs.getStudyApps(this).contains(rootPkg) ||
            Prefs.getEssentialApps(this).contains(rootPkg)
        if (allowed) return

        refreshLaunchableAppsCache(force = false)
        if (isBlockablePackage(rootPkg)) {
            reelOverlay?.dismiss()
            showInstantLockNow(rootPkg, isTamper = false)
        }
    }

    private fun showYouTubeBlock(outcome: YouTubeGuard.EvalOutcome) {
        val wasAlreadyShowing = reelOverlay?.isShowing == true
        reelOverlay?.show(
            outcome = outcome,
            onBackClicked = {
                ytClearStreak = 0
                performGlobalAction(GLOBAL_ACTION_BACK)
            },
            onHomeClicked = {
                ytClearStreak = 0
                lastDismissToHomeMs = System.currentTimeMillis()
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        )
        val nowYtAngry = System.currentTimeMillis()
        if (!wasAlreadyShowing && nowYtAngry - lastAngryBubbleMs >= 2800L) {
            lastAngryBubbleMs = nowYtAngry
            FocusPetManager.onDistractionBlocked(this)
        }
    }

    private fun areAllPermissionsGrantedCached(force: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        if (!force && (now - lastPermCheckMs) in 0 until 2000L) {
            return cachedPermsOk
        }
        cachedPermsOk = PermissionHelper.areAllMandatoryPermissionsGranted(this)
        lastPermCheckMs = now
        return cachedPermsOk
    }

    private fun registerScreenUnlockReceiver() {
        if (screenReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenUnlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenUnlockReceiver, filter)
            }
            screenReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun isPhoneLockedOrScreenOff(): Boolean {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) return true
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.isKeyguardLocked
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshLaunchableAppsCache(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastLaunchableRefreshMs) < 30_000L && launchableAppPkgs.isNotEmpty()) {
            return
        }
        lastLaunchableRefreshMs = now
        try {
            val pm = packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PackageManager.MATCH_ALL else 0
            val resolved = pm.queryIntentActivities(mainIntent, flags)
            val pkgs = HashSet<String>(resolved.size)
            for (ri in resolved) {
                val p = ri.activityInfo?.packageName
                if (!p.isNullOrBlank()) pkgs.add(p)
            }
            launchableAppPkgs = pkgs
        } catch (_: Exception) {
        }
    }

    private fun refreshDynamicSafePackages() {
        val pm = packageManager

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNull { it.activityInfo?.packageName }
            .toMutableSet()
        pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.let { launchers.add(it) }
        launchers.addAll(knownHomeAndVaultPkgs)
        launcherPkgs = launchers

        val imes = mutableSetOf<String>()
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.inputMethodList.forEach { imes.add(it.packageName) }
        } catch (_: Exception) {
        }
        keyboardPkgs = imes

        // NOTE: Gemini / Google App are STRICTLY NOT HERE so they are always blocked unless allowed!
        val safe = mutableSetOf(
            "android",
            "com.android.systemui",
            "com.miui.systemui",
            "com.miui.notification",
            "com.miui.freeform",
            "com.miui.touchassistant",
            "com.miui.securityadd",
            "com.miui.cleanmaster",
            "com.miui.miwallpaper",
            "com.miui.wallpaper",
            "com.miui.android.fashiongallery",
            "com.mfashiongallery.emag",
            "com.glance.internet",
            "com.miui.face",
            "com.miui.keyguard",
            "com.miui.aod",
            "com.miui.contentextension",
            "com.miui.phrase",
            "com.miui.cloudservice",
            "com.miui.cloudbackup",
            "com.miui.greenguard",
            "com.miui.screenrecorder",
            "com.miui.screenshot",
            "com.miui.miservice",
            "com.miui.tsmclient",
            "com.xiaomi.xmsf",
            "com.xiaomi.misettings",
            "com.xiaomi.bluetooth",
            "com.xiaomi.account",
            "com.xiaomi.mirror",
            "com.xiaomi.discover",
            "com.xiaomi.barrage",
            "com.android.updater",
            "com.android.thememanager",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.incallui",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.contacts",
            "com.google.android.contacts",
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.samsung.android.incallui",
            "com.samsung.android.dialer",
            "com.android.bluetooth",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.google.android.gms",
            "com.google.android.apps.wellbeing",
            "com.google.android.apps.safetyhub",
            "com.android.networkstack",
            "com.android.captiveportallogin"
        )
        try {
            Telephony.Sms.getDefaultSmsPackage(this)?.let { safe.add(it) }
        } catch (_: Exception) {
        }
        try {
            val tm = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            defaultDialerPkg = tm.defaultDialerPackage
            defaultDialerPkg?.let { safe.add(it) }
        } catch (_: Exception) {
        }
        systemSafePkgs = safe
    }

    private fun isCallOrDialerPackage(pkg: String): Boolean {
        if (pkg == defaultDialerPkg) return true
        val low = pkg.lowercase(Locale.ROOT)
        // Strict matching — NEVER use generic contains("phone") (which would falsely allow PhonePe / phone clone apps!)
        return low == "com.android.phone" ||
            low == "com.android.server.telecom" ||
            low.contains("dialer") ||
            low.contains("incallui") ||
            low.contains("telecom")
    }

    private fun isSafeSystemOrTransientPackage(pkg: String): Boolean {
        if (pkg == packageName) return true
        if (alwaysBlockableApps.contains(pkg)) return false
        if (keyboardPkgs.contains(pkg)) return true
        if (systemSafePkgs.contains(pkg)) return true
        if (isCallOrDialerPackage(pkg)) return true

        val low = pkg.lowercase(Locale.ROOT)
        return low.contains(".systemui") ||
            low == "com.android.systemui" ||
            low.contains(".inputmethod") ||
            low.contains("gboard") ||
            low.contains("swiftkey") ||
            low.contains("latinime") ||
            low == "com.android.mms" ||
            low == "com.google.android.apps.messaging" ||
            low.endsWith(".mms") ||
            low.endsWith(".messaging") ||
            low.contains("keyguard") ||
            low.contains("lockscreen") ||
            low.contains("minusscreen") ||
            low.contains("fashiongallery") ||
            low.contains("biometric")
    }

    private fun isTransientOrRecentsUiClass(eventPkg: String?, className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        val low = className.lowercase(Locale.ROOT)
        val isDefinitelyTransient = low.contains("toast") ||
            low.contains("volumedialog") ||
            low.contains("inputmethod") ||
            low.contains("softinput") ||
            low.contains("statusbar") ||
            low.contains("notificationshade") ||
            low.contains("quicksettings") ||
            low.contains("headsup") ||
            low.contains("pipmenu") ||
            low.contains("controlcenter") ||
            low.contains("recents") ||
            low.contains("overview") ||
            low.contains("taskview") ||
            low.contains("keyguard") ||
            low.contains("lockscreen") ||
            low.contains("bouncer") ||
            low.contains("screenshot") ||
            low.contains("cleanmaster")
        if (isDefinitelyTransient) return true

        // Only treat freeform/floating class names as transient if emitted by a trusted system/launcher package
        if ((low.contains("freeform") || low.contains("floating")) && eventPkg != null) {
            return systemSafePkgs.contains(eventPkg) || launcherPkgs.contains(eventPkg)
        }
        return false
    }

    /**
     * Checks if SystemUI Notification Shade / Control Center is pulled down over >45% of the screen.
     * Prevents false triggers when user toggles Wi-Fi, Bluetooth, Data, Brightness, or Notifications.
     */
    private fun isNotificationShadeExpanded(): Boolean {
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(800)
        val rect = Rect()
        return try {
            val wins = windows ?: return false
            for (w in wins) {
                if (w.type == AccessibilityWindowInfo.TYPE_SYSTEM) {
                    val pkg = w.root?.packageName?.toString()?.lowercase(Locale.ROOT) ?: ""
                    if (pkg.contains("systemui") || pkg.contains("notification")) {
                        w.getBoundsInScreen(rect)
                        if (rect.height() > (screenH * 0.45f).toInt()) {
                            return true
                        }
                    }
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Detects if Gemini / Google Assistant is currently popped up as an overlay sheet
     * OR if a blocked app is open alongside a Study App in Split-Screen / Freeform / PiP!
     */
    private fun detectVisibleBlockedOverlayOrSplitWindow(
        studyApps: Set<String>,
        essentialApps: Set<String>
    ): String? {
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(720)
        val screenH = dm.heightPixels.coerceAtLeast(800)
        val rect = Rect()
        return try {
            val wins = windows ?: return null
            // Never trigger assistant/split popup while user is swiping on Home Screen / Launcher!
            val activeRootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
            if (activeRootPkg != null && launcherPkgs.contains(activeRootPkg)) return null
            for (w in wins) {
                if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD ||
                    w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY ||
                    w.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER ||
                    w.type == AccessibilityWindowInfo.TYPE_SYSTEM
                ) {
                    continue
                }
                val root = w.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (pkg == packageName) continue
                if (studyApps.contains(pkg) || essentialApps.contains(pkg)) continue
                if (launcherPkgs.contains(pkg) || tamperWatchSettingsPkgs.contains(pkg) || installerPkgs.contains(pkg)) {
                    continue
                }
                if (YouTubeGuard.isYouTubePackage(pkg)) continue
                if (isSafeSystemOrTransientPackage(pkg)) continue

                w.getBoundsInScreen(rect)
                if (alwaysBlockableApps.contains(pkg)) {
                    val activelyInteracting = w.isActive || w.isFocused
                    val isLargeAppWindow = w.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                        rect.height() > (screenH * 0.45f).toInt()
                    if ((activelyInteracting && rect.height() >= 220 && rect.width() >= 220) || isLargeAppWindow) {
                        return pkg
                    }
                } else if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION && launchableAppPkgs.contains(pkg)) {
                    // Catches Split-Screen / Freeform / Floating secondary windows running a blocked app
                    if (rect.width() >= (screenW * 0.30f).toInt() && rect.height() >= (screenH * 0.25f).toInt()) {
                        return pkg
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun getActiveApplicationPackage(): String? {
        val root = rootInActiveWindow ?: return null
        val rootPkg = root.packageName?.toString()
        if (rootPkg.isNullOrBlank()) return null
        if (isSafeSystemOrTransientPackage(rootPkg)) return null
        return rootPkg
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            type != AccessibilityEvent.TYPE_VIEW_SCROLLED
        ) {
            return
        }

        // 0. Screen OFF or Phone Lock Screen -> NEVER show any lock overlay!
        if (isPhoneLockedOrScreenOff()) {
            cancelPendingLock()
            cancelPendingTamperHome()
            appLockOverlay?.dismiss()
            reelOverlay?.dismiss()
            FloatingPetOverlayManager.dismiss()
            ytClearStreak = 0
            return
        }

        val eventPkgStr = event.packageName?.toString()

        // Ignore transient UI / Recents / Control Center / Keyboard classes
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            isTransientOrRecentsUiClass(eventPkgStr, event.className?.toString())
        ) {
            val clsLow = event.className?.toString()?.lowercase(Locale.ROOT) ?: ""
            if (clsLow.contains("recents") || clsLow.contains("overview") || clsLow.contains("taskview")) {
                appLockOverlay?.dismiss()
                reelOverlay?.dismiss()
            }
            return
        }

        // Setup not finished yet -> stay completely passive.
        // Do NOT require battery/admin/usage permissions here so revoking an exemption
        // never silently disables app blocking.
        if (!Prefs.isSetupCompleted(this)) {
            cancelPendingLock()
            cancelPendingTamperHome()
            appLockOverlay?.dismiss()
            reelOverlay?.dismiss()
            return
        }

        if (appLockOverlay?.isShowing == true && appLockOverlay?.isAttachedOrPending != true) {
            appLockOverlay?.dismiss()
        }

        if (appLockOverlay?.isShowing == true) {
            val nowMs = System.currentTimeMillis()
            val curRootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
            val checkPkg = if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                eventPkgStr ?: curRootPkg
            } else {
                curRootPkg
            }
            if (UsageHelper.isGoalCompleted(this) || FocusPetManager.isBonusTimeActive(this)) {
                cancelPendingTamperHome()
                appLockOverlay?.dismiss()
                return
            }
            if (checkPkg != null) {
                val isCallOrDialer = isCallOrDialerPackage(checkPkg)
                val isAllowedApp = checkPkg == packageName ||
                    Prefs.getStudyApps(this).contains(checkPkg) ||
                    Prefs.getEssentialApps(this).contains(checkPkg)
                val isYouTubeHandoff = YouTubeGuard.isYouTubePackage(checkPkg) &&
                    !Prefs.isYouTubeExplicitlyBlocked(this) &&
                    nowMs >= suppressAutoDismissUntilMs
                if (isCallOrDialer || isAllowedApp || isYouTubeHandoff) {
                    cancelPendingTamperHome()
                    appLockOverlay?.dismiss()
                    return
                }
                if (!lastLockWasTamper && nowMs >= suppressAutoDismissUntilMs && (nowMs - lastLockShownMs) >= 450L && launcherPkgs.contains(checkPkg)) {
                    appLockOverlay?.dismiss()
                    return
                }
            }
            return
        }

        // If Notification Shade / Control Center is pulled down -> do nothing!
        if (isNotificationShadeExpanded()) {
            return
        }

        Prefs.ensureDailyReset(this)
        Prefs.ensureBaselineSnapshot(this)

        // Check Home Screen / Launcher FIRST so swiping on display NEVER flashes popup!
        val rawRootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
        if (rawRootPkg != null && launcherPkgs.contains(rawRootPkg)) {
            cancelPendingLock()
            reelOverlay?.dismiss()
            ytClearStreak = 0
            YouTubeGuard.resetSession()
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                isExplicitFocusGateUninstallDialog(rootInActiveWindow)
            ) {
                triggerTamperBlock("अनइंस्टॉल सुरक्षा सक्रिय है")
                return
            }
            appLockOverlay?.dismiss()
            return
        }

        val goalDone = UsageHelper.isGoalCompleted(this) || FocusPetManager.isBonusTimeActive(this)
        val studyApps = Prefs.getStudyApps(this)
        val essentialApps = Prefs.getEssentialApps(this)

        val activePkg = getActiveApplicationPackage() ?: return

        // Ignore scroll events outside YouTube so swiping screens never triggers false popups
        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && !YouTubeGuard.isYouTubePackage(activePkg)) {
            return
        }

        if (!goalDone && !launcherPkgs.contains(activePkg)) {
            val now = System.currentTimeMillis()
            if ((now - lastDismissToHomeMs) > 950L && (now - lastUnlockTimeMs) > 1000L) {
                refreshLaunchableAppsCache(force = false)
                val blockedOverlayPkg = detectVisibleBlockedOverlayOrSplitWindow(studyApps, essentialApps)
                if (blockedOverlayPkg != null) {
                    reelOverlay?.dismiss()
                    showInstantLockNow(blockedOverlayPkg, isTamper = false)
                    return
                }
            }
        }

        // 2. Package Installer -> Allow installs/updates; block ONLY FocusGate uninstall!
        if (installerPkgs.contains(activePkg)) {
            cancelPendingLock()
            reelOverlay?.dismiss()
            if (isExplicitFocusGateUninstallDialog(rootInActiveWindow)) {
                triggerTamperBlock("अनइंस्टॉल सुरक्षा सक्रिय है")
            }
            return
        }

        // 3. Settings / Security / Battery -> Normal settings stay 100% OPEN;
        //    ONLY FocusGate tamper screens get blocked!
        if (tamperWatchSettingsPkgs.contains(activePkg)) {
            cancelPendingLock()
            reelOverlay?.dismiss()
            if (isFocusGateTamperScreen(rootInActiveWindow)) {
                triggerTamperBlock("सेटिंग्स सुरक्षा सक्रिय है")
            }
            return
        }

        // 4. Daily Study Goal Completed -> ALL apps & YouTube unlock automatically!
        if (goalDone) {
            cancelPendingLock()
            appLockOverlay?.dismiss()
            reelOverlay?.dismiss()
            ytClearStreak = 0
            return
        }

        // 5. YouTube Smart Study Mode (unless explicitly blocked by user from dashboard)
        if (YouTubeGuard.isYouTubePackage(activePkg) && !Prefs.isYouTubeExplicitlyBlocked(this)) {
            cancelPendingLock()
            appLockOverlay?.dismiss()
            val now = System.currentTimeMillis()
            if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && now - lastYtCheckTime < 100L) {
                return
            }
            lastYtCheckTime = now

            val screenH = resources.displayMetrics.heightPixels
            val outcome = YouTubeGuard.evaluate(rootInActiveWindow, screenH, resources.displayMetrics.widthPixels)
            when (outcome.result) {
                YouTubeGuard.Result.ALLOW -> {
                    if (outcome.verifiedStudy) {
                        reelOverlay?.dismiss()
                        ytClearStreak = 0
                    } else if (reelOverlay?.isShowing == true) {
                        if (!outcome.isOnWatchScreen) {
                            ytClearStreak++
                            if (ytClearStreak >= 2) {
                                reelOverlay?.dismiss()
                                ytClearStreak = 0
                            }
                        } else {
                            ytClearStreak = 0
                        }
                    } else {
                        ytClearStreak = 0
                    }
                }
                YouTubeGuard.Result.BLOCK_SHORTS,
                YouTubeGuard.Result.BLOCK_NON_STUDY_VIDEO -> {
                    ytClearStreak = 0
                    showYouTubeBlock(outcome)
                }
            }
            return
        }

        reelOverlay?.dismiss()
        ytClearStreak = 0
        YouTubeGuard.resetSession()

        // 6. Chosen study/essential apps run smoothly; every unchosen app is blocked below.
        if (studyApps.contains(activePkg) || essentialApps.contains(activePkg)) {
            cancelPendingLock()
            appLockOverlay?.dismiss()
            if (studyApps.contains(activePkg)) {
                val nowStudy = System.currentTimeMillis()
                if (nowStudy - lastMotivationTimeMs >= 900_000L) {
                    lastMotivationTimeMs = nowStudy
                    FocusPetManager.setFocusedMood(this)
                    FloatingPetOverlayManager.showCornerBubble(
                        this,
                        FocusPetManager.MOOD_FOCUSED,
                        FocusPetManager.getRandomMotivation(this),
                        5500L
                    )
                }
            }
            return
        }

        // 7. Blockable App Check: Launchable Apps OR Explicit AI/Social Apps (Gemini, Chrome, Instagram, Muse, etc.)
        refreshLaunchableAppsCache(force = false)
        if (!isBlockablePackage(activePkg)) {
            cancelPendingLock()
            return
        }

        val now = System.currentTimeMillis()
        if ((now - lastUnlockTimeMs) < 900L || (now - lastDismissToHomeMs) < 650L) {
            return
        }

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            scheduleConfirmedAppLock(activePkg, delayMs = 50L)
        } else if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && (now - lastContentCheckTime) >= 220L) {
            lastContentCheckTime = now
            scheduleConfirmedAppLock(activePkg, delayMs = 75L)
        }
    }

    private fun isBlockablePackage(pkg: String): Boolean {
        if (alwaysBlockableApps.contains(pkg)) return true
        if (launchableAppPkgs.contains(pkg)) return true
        if (YouTubeGuard.isYouTubePackage(pkg) && Prefs.isYouTubeExplicitlyBlocked(this)) return true
        return try {
            packageManager.getLaunchIntentForPackage(pkg) != null
        } catch (_: Exception) {
            false
        }
    }

    private fun triggerTamperBlock(labelMsg: String) {
        lastLockWasTamper = true
        suppressAutoDismissUntilMs = System.currentTimeMillis() + 2500L
        showInstantLockNow(labelMsg, isTamper = true)
        cancelPendingTamperHome()
        val r = Runnable {
            pendingTamperHomeRunnable = null
            if (activeInstance !== this || isPhoneLockedOrScreenOff()) return@Runnable
            val curPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
            val stillOnTamperHost = curPkg == null ||
                tamperWatchSettingsPkgs.contains(curPkg) ||
                installerPkgs.contains(curPkg) ||
                launcherPkgs.contains(curPkg)
            if (stillOnTamperHost) {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }
        pendingTamperHomeRunnable = r
        mainHandler.postDelayed(r, 400L)
    }

    private fun cancelPendingTamperHome() {
        pendingTamperHomeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingTamperHomeRunnable = null
    }

    private fun scheduleConfirmedAppLock(targetPkg: String, delayMs: Long) {
        if (appLockOverlay?.isShowing == true) return
        if (pendingLockPkg == targetPkg && pendingLockRunnable != null) return
        cancelPendingLock()

        pendingLockPkg = targetPkg
        val runnable = Runnable {
            pendingLockRunnable = null
            pendingLockPkg = null

            if (isPhoneLockedOrScreenOff() || isNotificationShadeExpanded()) return@Runnable
            if (appLockOverlay?.isShowing == true) return@Runnable
            if (UsageHelper.isGoalCompleted(this) || FocusPetManager.isBonusTimeActive(this)) return@Runnable

            val currentRootPkg = rootInActiveWindow?.packageName?.toString() ?: return@Runnable
            if (currentRootPkg != targetPkg) return@Runnable
            if (launcherPkgs.contains(currentRootPkg) || isSafeSystemOrTransientPackage(currentRootPkg)) return@Runnable
            if (Prefs.getStudyApps(this).contains(currentRootPkg) ||
                Prefs.getEssentialApps(this).contains(currentRootPkg)
            ) {
                return@Runnable
            }

            showInstantLockNow(targetPkg, isTamper = false)
        }
        pendingLockRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingLock() {
        pendingLockRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingLockRunnable = null
        pendingLockPkg = null
    }

    private fun showInstantLockNow(blockedPkgOrMsg: String, isTamper: Boolean = false) {
        lastLockWasTamper = isTamper
        FocusPetManager.onDistractionBlocked(this)
        lastLockShownMs = System.currentTimeMillis()
        val appLabel = try {
            if (blockedPkgOrMsg.contains(".")) {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(blockedPkgOrMsg, 0)).toString()
            } else {
                blockedPkgOrMsg
            }
        } catch (_: Exception) {
            "फालतू ऐप"
        }
        if (PermissionHelper.hasOverlayPermission(this)) {
            val nowAngry = System.currentTimeMillis()
            val shouldAnimate = (nowAngry - lastAngryBubbleMs) >= 2800L
            if (shouldAnimate) lastAngryBubbleMs = nowAngry
            val scoldText = FocusPetManager.getRandomAngryScold(appLabel)
            appLockOverlay?.show(blockedPkgOrMsg, scoldText, animateBubble = shouldAnimate)
        } else {
            val intent = Intent(this, LockOverlayActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                putExtra("blocked_pkg", blockedPkgOrMsg)
            }
            try {
                startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * True only for a real, visible uninstall confirmation dialog close to FocusGate text.
     */
    private fun isExplicitFocusGateUninstallDialog(root: AccessibilityNodeInfo?): Boolean {
        if (root == null) return false
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(800)
        val focusGateRects = mutableListOf<Rect>()
        val confirmRects = mutableListOf<Rect>()
        var count = 0

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || count > 400) return
            count++
            val rect = visibleOnScreenRect(node)
            if (rect != null) {
                val txt = node.text?.toString()?.lowercase(Locale.ROOT) ?: ""
                val desc = node.contentDescription?.toString()?.lowercase(Locale.ROOT) ?: ""
                val combined = "$txt $desc"
                if (combined.contains("focusgate") || combined.contains("com.padhai.focusgate")) {
                    focusGateRects.add(rect)
                }
                if (combined.contains("do you want to uninstall") ||
                    combined.contains("do you want to delete") ||
                    combined.contains("want to uninstall this app") ||
                    combined.contains("uninstall this app") ||
                    combined.contains("delete this app") ||
                    combined.contains("इस ऐप को अनइंस्टॉल") ||
                    combined.contains("अनइंस्टॉल करना चाहते") ||
                    combined.contains("अनइंस्टॉल करने पर") ||
                    combined.contains("uninstall focusgate")
                ) {
                    confirmRects.add(rect)
                }
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        scan(root, 0)
        if (focusGateRects.isEmpty() || confirmRects.isEmpty()) return false
        val maxGap = (screenH * 0.55f).toInt()
        return focusGateRects.any { f ->
            confirmRects.any { c -> kotlin.math.abs(f.centerY() - c.centerY()) <= maxGap }
        }
    }

    /** Bounds of a node only if the user can actually see it on screen. */
    private fun visibleOnScreenRect(node: AccessibilityNodeInfo): Rect? {
        val visible = try { node.isVisibleToUser } catch (_: Exception) { false }
        if (!visible) return null
        val rect = Rect()
        try {
            node.getBoundsInScreen(rect)
        } catch (_: Exception) {
            return null
        }
        val dm = resources.displayMetrics
        if (rect.width() <= 0 || rect.height() <= 0) return null
        if (rect.bottom <= 0 || rect.top >= dm.heightPixels) return null
        if (rect.right <= 0 || rect.left >= dm.widthPixels) return null
        return rect
    }

    /**
     * Visible-only + proximity check so a FocusGate row in a Settings list alongside
     * another app's "App info" / "Turn off" button does not falsely flash the lock screen.
     */
    private fun isFocusGateTamperScreen(root: AccessibilityNodeInfo?): Boolean {
        if (root == null) return false
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(800)
        val focusGateRects = mutableListOf<Rect>()
        val tamperRects = mutableListOf<Rect>()
        var count = 0

        fun scan(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 32 || count > 450) return
            count++
            val rect = visibleOnScreenRect(node)
            if (rect != null) {
                val txt = node.text?.toString()?.lowercase(Locale.ROOT) ?: ""
                val desc = node.contentDescription?.toString()?.lowercase(Locale.ROOT) ?: ""
                val combined = "$txt $desc"

                if (combined.contains("focusgate") || combined.contains("com.padhai.focusgate")) {
                    focusGateRects.add(rect)
                }

                val isHeaderOrControl =
                    combined.contains("डाउनलोड किए गए ऐप्लिकेशन") ||
                        combined.contains("डाउनलोड किए गए ऐप्स") ||
                        combined.contains("downloaded apps") ||
                        combined.contains("downloaded services") ||
                        combined.contains("installed services") ||
                        combined.contains("device admin") ||
                        combined.contains("डिवाइस एडमिन") ||
                        combined.contains("डिवाइस व्यवस्थापक") ||
                        combined.contains("सक्रिय एडमिन") ||
                        combined.contains("का इस्तेमाल करें") ||
                        combined.contains("use focusgate") ||
                        combined.contains("बंद करनी है") ||
                        combined.contains("turn off") ||
                        combined.contains("बलपूर्वक रोकें") ||
                        combined.contains("जबरन रोकें") ||
                        combined.contains("ज़बरन रोकें") ||
                        combined.contains("force stop") ||
                        combined.contains("अनइंस्टॉल") ||
                        combined.contains("अनइंस्टाल") ||
                        combined.contains("uninstall") ||
                        combined.contains("डेटा साफ़") ||
                        combined.contains("डेटा साफ") ||
                        combined.contains("डेटा मिटा") ||
                        combined.contains("clear data") ||
                        combined.contains("clear storage") ||
                        combined.contains("deactivate") ||
                        combined.contains("remove active admin") ||
                        combined.contains("निष्क्रिय") ||
                        combined.contains("डिसेबल") ||
                        combined.contains("बैटरी बचतकर्ता") ||
                        combined.contains("बैकग्राउंड ऐप्स प्रतिबंधित") ||
                        combined.contains("restrict background") ||
                        combined.contains("ऐप्लिकेशन की जानकारी") ||
                        combined.contains("ऐप जानकारी") ||
                        combined.contains("app info") ||
                        combined.contains("usage access") ||
                        combined.contains("उपयोग डेटा पहुँच") ||
                        combined.contains("उपयोग पहुँच") ||
                        combined.contains("display over other apps") ||
                        combined.contains("अन्य ऐप्स पर") ||
                        combined.contains("allow restricted settings") ||
                        combined.contains("restricted settings") ||
                        combined.contains("प्रतिबंधित सेटिंग")

                if (isHeaderOrControl) {
                    tamperRects.add(rect)
                }
            }
            for (i in 0 until node.childCount) {
                scan(node.getChild(i), depth + 1)
            }
        }

        scan(root, 0)
        if (focusGateRects.isEmpty() || tamperRects.isEmpty()) return false
        val maxGap = (screenH * 0.65f).toInt()
        return focusGateRects.any { f ->
            tamperRects.any { t -> kotlin.math.abs(f.centerY() - t.centerY()) <= maxGap }
        }
    }

    override fun onInterrupt() {
        stopWatchdog()
        cancelPendingLock()
        cancelPendingTamperHome()
        appLockOverlay?.dismiss()
        reelOverlay?.dismiss()
        FloatingPetOverlayManager.dismiss()
        ytClearStreak = 0
    }

    override fun onDestroy() {
        stopWatchdog()
        if (activeInstance === this) activeInstance = null
        cancelPendingLock()
        cancelPendingTamperHome()
        appLockOverlay?.dismiss()
        reelOverlay?.dismiss()
        FloatingPetOverlayManager.dismiss()
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenUnlockReceiver)
            } catch (_: Exception) {
            }
            screenReceiverRegistered = false
        }
        super.onDestroy()
    }
}

/**
 * Instant Zero-Flash Full-Screen App Lock Overlay rendered directly via WindowManager.
 * - Zero Android Activity transition animation -> ZERO white flash!
 * - Status Bar & Volume keys stay 100% responsive!
 * - Back key cleanly dismisses overlay and returns to Home!
 * - Supports in-place label updates and delayed dismiss past Home/Study launch transitions!
 * - "पढ़ाई वाले ऐप पर लौटें" opens an inline picker listing ONLY Study Apps (NEVER Essential/WhatsApp!).
 */
private class InstantAppLockOverlay(
    private val ctx: Context,
    private val onGoHome: () -> Unit,
    private val onLaunchStudyPkg: (String) -> Unit
) {
    companion object {
        private const val HIDE_OWNER = "app_lock"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: View? = null
    private var inlineAvatar: AvatarVisualView? = null
    private var inlineAnim: AnimatorSet? = null
    private var blockedTagTv: TextView? = null
    private var scoldPillTv: TextView? = null
    private var remPillTv: TextView? = null
    private var footerTvRef: TextView? = null
    private var pendingDismissRunnable: Runnable? = null

    @Volatile
    var isShowing: Boolean = false
        private set

    @Volatile
    private var pendingShow: Boolean = false

    val isAttachedOrPending: Boolean
        get() = pendingShow || rootView?.isAttachedToWindow == true

    @Volatile
    private var showGeneration = 0

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    fun show(blockedPkgOrMsg: String, scoldText: String = "", animateBubble: Boolean = false) {
        val generation = ++showGeneration
        pendingShow = true
        isShowing = true
        runOnMain block@{
            if (generation != showGeneration) return@block
            pendingShow = false
            if (!PermissionHelper.hasOverlayPermission(ctx)) {
                if (rootView != null) dismissInternal() else isShowing = false
                return@block
            }
            cancelPendingDismiss()
            if (rootView != null && rootView?.isAttachedToWindow != true) {
                dismissInternal()
                isShowing = true
            }

            Prefs.ensureDailyReset(ctx)
            val studied = UsageHelper.getTodayStudiedMinutes(ctx)
            val goal = Prefs.getGoalMinutes(ctx)
            val remaining = (goal - studied).coerceAtLeast(0)
            val blockedLabel = resolveBlockedLabel(blockedPkgOrMsg)
            val displayScold = scoldText.ifBlank { FocusPetManager.getRandomAngryScold(blockedLabel) }

            // In-place update when already showing -> ZERO flicker!
            if (rootView != null) {
                blockedTagTv?.text = blockedLabel
                scoldPillTv?.text = "${FocusPetManager.getCustomName(ctx)}: $displayScold"
                remPillTv?.text = "${remaining / 60}h ${remaining % 60}m बाकी"
                footerTvRef?.text = "लक्ष्य: ${goal / 60}h ${goal % 60}m  •  पूरा: ${studied / 60}h ${studied % 60}m"
                if (animateBubble) {
                    inlineAvatar?.playMessageMotion(2800L)
                    scoldPillTv?.let { b ->
                        b.alpha = 0.6f
                        b.scaleX = 0.96f
                        b.scaleY = 0.96f
                        b.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180L).start()
                    }
                }
                return@block
            }

            val container = object : FrameLayout(ctx) {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                        if (event.action == KeyEvent.ACTION_UP) {
                            onGoHome()
                        }
                        return true
                    }
                    return super.dispatchKeyEvent(event)
                }
            }.apply {
                isFocusableInTouchMode = true
            }

            // Clean White #F8FAFC canvas with subtle Royal Blue ambient circles
            container.addView(
                UiKit.makeLightBackdropView(ctx),
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            val shell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }

            // Clean White Header Bar
            val headerBar = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.WHITE)
                setPadding(UiKit.dp(ctx, 20), UiKit.dp(ctx, 16), UiKit.dp(ctx, 20), UiKit.dp(ctx, 14))
            }
            val logoSmall = ImageView(ctx).apply {
                setImageResource(R.drawable.app_logo_img)
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 28), UiKit.dp(ctx, 28)).apply {
                    rightMargin = UiKit.dp(ctx, 10)
                }
            }
            val brandTv = TextView(ctx).apply {
                text = "FocusGate"
                textSize = 18f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.ROYAL_BLUE_DARK)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val blockedTag = TextView(ctx).apply {
                text = blockedLabel
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.RED_WARN)
                background = UiKit.roundedBox(ctx, UiKit.RED_SOFT, Color.TRANSPARENT, 999, 0)
                setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 4), UiKit.dp(ctx, 10), UiKit.dp(ctx, 4))
            }
            headerBar.addView(logoSmall)
            headerBar.addView(brandTv)
            headerBar.addView(blockedTag)

            val divider = View(ctx).apply { setBackgroundColor(UiKit.BORDER_SUBTLE) }

            // Centered Inline Animated Buddy + Speech Bubble + Lock Content (Silent / Zero Voice)
            val mainColumn = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                clipChildren = false
                clipToPadding = false
                val ph = UiKit.dp(ctx, 24)
                val pv = UiKit.dp(ctx, 18)
                setPadding(ph, pv, ph, pv)
            }

            val pet = FocusPetManager.getSelectedPet(ctx)
            val avView = AvatarVisualView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 124), UiKit.dp(ctx, 124))
                setAvatar(pet)
            }

            val scoldPill = TextView(ctx).apply {
                text = "${FocusPetManager.getCustomName(ctx)}: $displayScold"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.RED_WARN)
                gravity = Gravity.CENTER
                background = UiKit.speechBubbleDrawable(
                    ctx = ctx,
                    fillColor = UiKit.RED_SOFT,
                    strokeColor = UiKit.RED_WARN,
                    tailSide = SpeechBubbleDrawable.TailSide.TOP,
                    radiusDp = 16,
                    strokeDp = 1.5f
                )
                setPadding(UiKit.dp(ctx, 14), UiKit.dp(ctx, 18), UiKit.dp(ctx, 14), UiKit.dp(ctx, 10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiKit.dp(ctx, 4) }
            }

            val titleTv = TextView(ctx).apply {
                text = "पढ़ाई का समय सक्रिय है"
                textSize = 23f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.INK_DARK)
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(ctx, 14), 0, UiKit.dp(ctx, 10))
            }

            val remPill = TextView(ctx).apply {
                text = "${remaining / 60}h ${remaining % 60}m बाकी"
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.ROYAL_BLUE_DEEP)
                background = UiKit.roundedBox(ctx, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
                setPadding(UiKit.dp(ctx, 18), UiKit.dp(ctx, 7), UiKit.dp(ctx, 18), UiKit.dp(ctx, 7))
            }

            val subTv = TextView(ctx).apply {
                text = "आज का लक्ष्य पूरा होने तक सभी गैर-पढ़ाई ऐप्स बंद हैं। समय पूरा होते ही फोन अपने-आप पूरी तरह खुल जाएगा।"
                textSize = 13f
                setTextColor(UiKit.INK_BODY)
                gravity = Gravity.CENTER
                setLineSpacing(UiKit.dpf(ctx, 2f), 1.15f)
                setPadding(0, UiKit.dp(ctx, 12), 0, UiKit.dp(ctx, 20))
            }

            val studyPickerWrap = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                background = UiKit.roundedBox(ctx, Color.WHITE, UiKit.BORDER_LIGHT, 18, 1)
                val p = UiKit.dp(ctx, 12)
                setPadding(p, p, p, p)
            }

            val openStudyBtn = UiKit.primaryButton(ctx, "पढ़ाई वाले ऐप पर लौटें").apply {
                setOnClickListener { handleOpenStudyApp(studyPickerWrap) }
            }

            val homeBtn = UiKit.outlineButton(ctx, "होम स्क्रीन पर जाएँ", UiKit.INK_DARK).apply {
                setOnClickListener { onGoHome() }
            }

            val matchLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiKit.dp(ctx, 10) }

            mainColumn.addView(avView)
            mainColumn.addView(scoldPill)
            mainColumn.addView(titleTv)
            mainColumn.addView(remPill)
            mainColumn.addView(subTv)
            mainColumn.addView(
                openStudyBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            mainColumn.addView(studyPickerWrap, matchLp)
            mainColumn.addView(homeBtn, matchLp)

            val footerTv = TextView(ctx).apply {
                text = "लक्ष्य: ${goal / 60}h ${goal % 60}m  •  पूरा: ${studied / 60}h ${studied % 60}m"
                textSize = 12.5f
                setTextColor(UiKit.INK_MUTED)
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(ctx, 8), 0, UiKit.dp(ctx, 20))
            }

            shell.addView(
                headerBar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            shell.addView(
                divider,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    UiKit.dp(ctx, 1)
                )
            )
            shell.addView(
                mainColumn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )
            shell.addView(footerTv)

            UiKit.applySafeSystemInsets(shell)
            container.addView(
                shell,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                windowType,
                WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE
            ).apply {
                gravity = Gravity.CENTER
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            try {
                FloatingPetOverlayManager.setTemporarilyHidden(HIDE_OWNER, true)
                wm.addView(container, params)
                container.requestFocus()
                rootView = container
                inlineAvatar = avView
                inlineAnim = FocusPetManager.applyStateAnimation(avView, FocusPetManager.MOOD_ANGRY)
                blockedTagTv = blockedTag
                scoldPillTv = scoldPill
                remPillTv = remPill
                footerTvRef = footerTv
                isShowing = true
                if (animateBubble) {
                    avView.playMessageMotion(2800L)
                }
            } catch (_: Exception) {
                avView.release()
                FloatingPetOverlayManager.setTemporarilyHidden(HIDE_OWNER, false)
                rootView = null
                inlineAvatar = null
                inlineAnim = null
                blockedTagTv = null
                scoldPillTv = null
                remPillTv = null
                footerTvRef = null
                isShowing = false
            }
        }
    }

    private fun handleOpenStudyApp(pickerWrap: LinearLayout) {
        val pm = ctx.packageManager
        val essential = Prefs.getEssentialApps(ctx)
        val studyList = Prefs.getStudyApps(ctx)
            .filterNot { essential.contains(it) }
            .mapNotNull { pkg ->
                if (pm.getLaunchIntentForPackage(pkg) == null) return@mapNotNull null
                val name = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
                name to pkg
            }
            .sortedBy { it.first.lowercase(Locale.ROOT) }

        when {
            studyList.isEmpty() -> onGoHome()
            studyList.size == 1 -> onLaunchStudyPkg(studyList[0].second)
            else -> {
                if (pickerWrap.visibility == View.VISIBLE) {
                    pickerWrap.visibility = View.GONE
                    return
                }
                pickerWrap.removeAllViews()
                val hdr = TextView(ctx).apply {
                    text = "पढ़ाई वाला ऐप चुनें"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiKit.ROYAL_BLUE_DEEP)
                    setPadding(0, 0, 0, UiKit.dp(ctx, 8))
                }
                pickerWrap.addView(hdr)

                val scroll = ScrollView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        UiKit.dp(ctx, 165)
                    )
                }
                val listCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val rowLp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = UiKit.dp(ctx, 6) }

                for ((name, pkg) in studyList) {
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = UiKit.roundedBox(ctx, UiKit.BG_SURFACE_SOFT, UiKit.BORDER_BLUE, 12, 1)
                        val p = UiKit.dp(ctx, 9)
                        setPadding(p, p, p, p)
                        setOnClickListener { onLaunchStudyPkg(pkg) }
                    }
                    val icon = try {
                        pm.getApplicationIcon(pkg)
                    } catch (_: Exception) {
                        pm.defaultActivityIcon
                    }
                    val iv = ImageView(ctx).apply {
                        setImageDrawable(icon)
                        layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 28), UiKit.dp(ctx, 28))
                    }
                    val tv = TextView(ctx).apply {
                        text = name
                        textSize = 13.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(UiKit.INK_DARK)
                        setPadding(UiKit.dp(ctx, 10), 0, 0, 0)
                    }
                    row.addView(iv)
                    row.addView(tv)
                    listCol.addView(row, rowLp)
                }
                scroll.addView(listCol)
                pickerWrap.addView(scroll)
                pickerWrap.visibility = View.VISIBLE
            }
        }
    }

    private fun resolveBlockedLabel(blockedPkg: String): String {
        if (blockedPkg.isBlank()) return "लॉक सक्रिय"
        if (!blockedPkg.contains(".")) return blockedPkg
        return try {
            val ai = ctx.packageManager.getApplicationInfo(blockedPkg, 0)
            val label = ctx.packageManager.getApplicationLabel(ai).toString().trim()
            if (label.isNotBlank()) "$label लॉक" else "ऐप लॉक"
        } catch (_: Exception) {
            "ऐप लॉक"
        }
    }

    private fun cancelPendingDismiss() {
        pendingDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingDismissRunnable = null
    }

    fun dismissDelayed(delayMs: Long) {
        val generation = showGeneration
        runOnMain block@{
            cancelPendingDismiss()
            if (rootView == null) return@block
            val r = Runnable {
                pendingDismissRunnable = null
                if (generation == showGeneration) dismissInternal()
            }
            pendingDismissRunnable = r
            mainHandler.postDelayed(r, delayMs)
        }
    }

    fun dismiss() {
        showGeneration++
        pendingShow = false
        isShowing = false
        runOnMain { dismissInternal() }
    }

    private fun dismissInternal() {
        cancelPendingDismiss()
        inlineAnim?.cancel()
        inlineAnim = null
        inlineAvatar?.release()
        inlineAvatar = null
        val v = rootView
        if (v != null) {
            try {
                wm.removeViewImmediate(v)
            } catch (_: Exception) {
                try {
                    wm.removeView(v)
                } catch (_: Exception) {
                }
            }
        }
        rootView = null
        blockedTagTv = null
        scoldPillTv = null
        remPillTv = null
        footerTvRef = null
        isShowing = false
        pendingShow = false
        FloatingPetOverlayManager.setTemporarilyHidden(HIDE_OWNER, false)
    }
}
