package com.padhai.focusgate

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.util.Locale

class SetupWizardActivity : AppCompatActivity() {

    private data class AppEntry(
        val name: String,
        val pkg: String,
        val icon: Drawable,
        val isDownloadedUserApp: Boolean
    )

    companion object {
        private const val STATE_STUDY_APPS = "state_study_apps"
        private const val STATE_ESSENTIAL_APPS = "state_essential_apps"
        private const val STATE_STUDY_STEP_DONE = "state_study_step_done"
        private const val STATE_NOTIF_PROMPTED = "state_notif_prompted"
    }

    private lateinit var stepCounterTv: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var contentHolder: LinearLayout

    private var cachedApps: List<AppEntry>? = null
    private val selectedStudyApps = mutableSetOf<String>()
    private val selectedEssentialApps = mutableSetOf<String>()
    private var studyStepDone = false
    private var notifPromptedOnce = false
    private var lockCommitInFlight = false

    // Auto-Return Watcher: brings user straight back to next step the moment they toggle a permission ON!
    private val pollHandler = Handler(Looper.getMainLooper())
    private var waitingForStep = -1
    private var pollRunnable: Runnable? = null

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_STUDY_APPS, ArrayList(selectedStudyApps))
        outState.putStringArrayList(STATE_ESSENTIAL_APPS, ArrayList(selectedEssentialApps))
        outState.putBoolean(STATE_STUDY_STEP_DONE, studyStepDone)
        outState.putBoolean(STATE_NOTIF_PROMPTED, notifPromptedOnce)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.ensureDailyReset(this)

        if (savedInstanceState != null) {
            savedInstanceState.getStringArrayList(STATE_STUDY_APPS)?.let { selectedStudyApps.addAll(it) }
            savedInstanceState.getStringArrayList(STATE_ESSENTIAL_APPS)?.let { selectedEssentialApps.addAll(it) }
            studyStepDone = savedInstanceState.getBoolean(STATE_STUDY_STEP_DONE, false)
            notifPromptedOnce = savedInstanceState.getBoolean(STATE_NOTIF_PROMPTED, false)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (studyStepDone && !Prefs.areAppsLocked(this@SetupWizardActivity)) {
                    studyStepDone = false
                    renderCurrentStep()
                } else {
                    moveTaskToBack(true)
                }
            }
        })

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.BG_WHITE)
            setPadding(
                UiKit.dp(this@SetupWizardActivity, 18),
                UiKit.dp(this@SetupWizardActivity, 20),
                UiKit.dp(this@SetupWizardActivity, 18),
                UiKit.dp(this@SetupWizardActivity, 18)
            )
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logoIv = ImageView(this).apply {
            setImageResource(R.drawable.app_logo_img)
            layoutParams = LinearLayout.LayoutParams(
                UiKit.dp(this@SetupWizardActivity, 34),
                UiKit.dp(this@SetupWizardActivity, 34)
            )
        }
        val brandTv = TextView(this).apply {
            text = "FocusGate सेटअप"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.INK_DARK)
            setPadding(UiKit.dp(this@SetupWizardActivity, 10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        stepCounterTv = TextView(this).apply {
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE_DEEP)
            background = UiKit.roundedBox(this@SetupWizardActivity, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
            setPadding(
                UiKit.dp(this@SetupWizardActivity, 10),
                UiKit.dp(this@SetupWizardActivity, 4),
                UiKit.dp(this@SetupWizardActivity, 10),
                UiKit.dp(this@SetupWizardActivity, 4)
            )
        }
        headerRow.addView(logoIv)
        headerRow.addView(brandTv)
        headerRow.addView(stepCounterTv)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 9
            progress = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                UiKit.dp(this@SetupWizardActivity, 8)
            ).apply {
                topMargin = UiKit.dp(this@SetupWizardActivity, 12)
                bottomMargin = UiKit.dp(this@SetupWizardActivity, 14)
            }
        }

        contentHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        root.addView(headerRow)
        root.addView(progressBar)
        root.addView(contentHolder)
        UiKit.applySafeSystemInsets(root, extraLeftDp = 18, extraTopDp = 16, extraRightDp = 18, extraBottomDp = 18)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        stopPermissionAutoReturnWatcher()
        renderCurrentStep()
    }

    override fun onDestroy() {
        stopPermissionAutoReturnWatcher()
        super.onDestroy()
    }

    private fun startPermissionAutoReturnWatcher(stepWaiting: Int) {
        stopPermissionAutoReturnWatcher()
        waitingForStep = stepWaiting
        val startAt = System.currentTimeMillis()
        val r = object : Runnable {
            override fun run() {
                if (waitingForStep != stepWaiting || isFinishing || isDestroyed) {
                    stopPermissionAutoReturnWatcher()
                    return
                }
                // Stop polling after 3 minutes to save battery
                if (System.currentTimeMillis() - startAt > 180_000L) {
                    stopPermissionAutoReturnWatcher()
                    return
                }
                val grantedNow = when (stepWaiting) {
                    3 -> PermissionHelper.hasOverlayPermission(this@SetupWizardActivity)
                    4 -> PermissionHelper.hasUsageAccess(this@SetupWizardActivity)
                    5 -> PermissionHelper.isAccessibilityEnabled(this@SetupWizardActivity)
                    6 -> PermissionHelper.isBatteryUnrestricted(this@SetupWizardActivity)
                    7 -> PermissionHelper.isDeviceAdminActive(this@SetupWizardActivity)
                    else -> false
                }
                if (grantedNow) {
                    stopPermissionAutoReturnWatcher()
                    try {
                        val backIntent = Intent(this@SetupWizardActivity, SetupWizardActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(backIntent)
                    } catch (_: Exception) {
                    }
                } else {
                    pollHandler.postDelayed(this, 550L)
                }
            }
        }
        pollRunnable = r
        pollHandler.postDelayed(r, 700L)
    }

    private fun stopPermissionAutoReturnWatcher() {
        waitingForStep = -1
        pollRunnable?.let { pollHandler.removeCallbacks(it) }
        pollRunnable = null
    }

    private fun openSettingsSafely(action: String) {
        try {
            startActivity(Intent(action))
        } catch (_: Exception) {
            PermissionHelper.openAppDetailsSettings(this)
        }
    }

    private fun determineStep(): Int {
        if (Prefs.getUserClass(this).isBlank()) return 1
        if (Prefs.getUserBoard(this).isBlank()) return 2
        if (!PermissionHelper.hasOverlayPermission(this)) return 3
        if (!PermissionHelper.hasUsageAccess(this)) return 4
        if (!PermissionHelper.isAccessibilityEnabled(this)) return 5
        if (!PermissionHelper.isBatteryUnrestricted(this)) return 6
        if (!PermissionHelper.isDeviceAdminActive(this)) return 7
        if (!Prefs.areAppsLocked(this)) {
            return if (!studyStepDone) 8 else 9
        }
        return 10
    }

    private fun renderCurrentStep() {
        val step = determineStep()
        if (step >= 10) {
            goToDashboard()
            return
        }

        stepCounterTv.text = "स्टेप $step / 9"
        progressBar.progress = step
        progressBar.progressTintList = android.content.res.ColorStateList.valueOf(UiKit.ROYAL_BLUE)
        progressBar.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(UiKit.ROYAL_BLUE_SOFT)
        contentHolder.removeAllViews()

        when (step) {
            1 -> renderChoiceStep(
                title = "आप किस क्लास में हैं?",
                subtitle = "अपनी कक्षा चुनें ताकि सुबह के 5 ऑब्जेक्टिव प्रश्न सही स्तर के आएँ।",
                options = listOf(
                    "कक्षा 8",
                    "कक्षा 9",
                    "कक्षा 10",
                    "कक्षा 11",
                    "कक्षा 12",
                    "JEE / NEET",
                    "SSC / प्रतियोगी परीक्षा"
                )
            ) { chosen ->
                Prefs.setUserClass(this, chosen)
                renderCurrentStep()
            }

            2 -> renderChoiceStep(
                title = "आप कौन से बोर्ड / सिलेबस से पढ़ाई करते हैं?",
                subtitle = "बस अपना बोर्ड या सिलेबस चुनें — इसके बाद सीधे अनुमति सेटअप खुलेगा।",
                options = listOf(
                    "BSEB (बिहार बोर्ड)",
                    "CBSE",
                    "NCERT",
                    "ICSE",
                    "UP Board",
                    "अन्य बोर्ड",
                    "प्रतियोगी सिलेबस"
                )
            ) { chosen ->
                Prefs.setUserBoard(this, chosen)
                renderCurrentStep()
            }

            3 -> renderPermissionStep(
                badge = "अनुमति 1 / 5",
                title = "Display Over Apps चालू करें",
                desc = "लॉक स्क्रीन और YouTube Shorts ब्लॉक दिखाने के लिए यह अनुमति दें। इसके बाद हर अगली अनुमति देते ही आप अपने-आप अगले स्टेप पर लौट आएँगे।",
                btnText = "Display Over Apps खोलें",
                showAppInfoBtn = false,
                onAction = {
                    startPermissionAutoReturnWatcher(3)
                    PermissionHelper.openOverlaySettings(this)
                }
            )

            4 -> renderPermissionStep(
                badge = "अनुमति 2 / 5",
                title = "Usage Access चालू करें",
                desc = "पढ़ाई वाले ऐप्स पर बिताए गए असली समय की गिनती करने के लिए FocusGate को Usage Access अनुमति दें।",
                btnText = "Usage Access खोलें",
                showAppInfoBtn = false,
                onAction = {
                    startPermissionAutoReturnWatcher(4)
                    openSettingsSafely(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                }
            )

            5 -> renderPermissionStep(
                badge = "अनुमति 3 / 5",
                title = "Accessibility लॉक कवच चालू करें",
                desc = "अगर Android 'Restricted setting' दिखाए, तो पहले नीचे 'App Info खोलें' बटन दबाएँ → ऊपर 3 डॉट्स (⋮) → Allow restricted settings चालू करें, फिर Accessibility ऑन करें।",
                btnText = "Accessibility सेटिंग खोलें",
                showAppInfoBtn = true,
                onAction = {
                    startPermissionAutoReturnWatcher(5)
                    openSettingsSafely(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                }
            )

            6 -> renderPermissionStep(
                badge = "अनुमति 4 / 5",
                title = "Battery Saver से छूट दें",
                desc = "ताकि फोन का बैटरी सेवर ऑन करने पर भी FocusGate बंद न हो। नीचे से App Info खोलकर Autostart भी चालू कर सकते हैं।",
                btnText = "Battery Unrestricted चालू करें",
                showAppInfoBtn = true,
                onAction = {
                    startPermissionAutoReturnWatcher(6)
                    PermissionHelper.openBatteryUnrestrictedSettings(this)
                }
            )

            7 -> renderPermissionStep(
                badge = "अनुमति 5 / 5",
                title = "Device Admin (अनइंस्टॉल सुरक्षा)",
                desc = "ताकि कोई FocusGate को आसानी से डिलीट न कर सके। Activate दबाते ही आप अपने-आप ऐप चुनने वाले स्टेप पर आ जाएँगे।",
                btnText = "Device Admin सक्रिय करें",
                showAppInfoBtn = false,
                onAction = {
                    startPermissionAutoReturnWatcher(7)
                    PermissionHelper.openDeviceAdminPrompt(this)
                }
            )

            8 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !PermissionHelper.hasNotificationPermission(this) &&
                    !notifPromptedOnce
                ) {
                    notifPromptedOnce = true
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        202
                    )
                }
                renderAppPickerStep(isStudyStep = true)
            }

            9 -> renderAppPickerStep(isStudyStep = false)
        }
    }

    private fun renderChoiceStep(
        title: String,
        subtitle: String,
        options: List<String>,
        onPick: (String) -> Unit
    ) {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val card = UiKit.makeCard(this, 18)
        val ttl = TextView(this).apply {
            text = title
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.INK_DARK)
        }
        val sub = TextView(this).apply {
            text = subtitle
            textSize = 13f
            setTextColor(UiKit.INK_MUTED)
            setPadding(0, UiKit.dp(this@SetupWizardActivity, 6), 0, UiKit.dp(this@SetupWizardActivity, 14))
        }
        card.addView(ttl)
        card.addView(sub)

        val btnLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@SetupWizardActivity, 9) }

        options.forEach { opt ->
            val b = UiKit.outlineButton(this, opt, UiKit.INK_DARK).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTypeface(null, Typeface.BOLD)
                setOnClickListener { onPick(opt) }
            }
            card.addView(b, btnLp)
        }

        box.addView(card)
        scroll.addView(box)
        contentHolder.addView(scroll)
    }

    private fun renderPermissionStep(
        badge: String,
        title: String,
        desc: String,
        btnText: String,
        showAppInfoBtn: Boolean,
        onAction: () -> Unit
    ) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        val card = UiKit.makeCard(this, 22).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val bdg = TextView(this).apply {
            text = badge
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE_DEEP)
            background = UiKit.roundedBox(this@SetupWizardActivity, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
            setPadding(
                UiKit.dp(this@SetupWizardActivity, 14),
                UiKit.dp(this@SetupWizardActivity, 6),
                UiKit.dp(this@SetupWizardActivity, 14),
                UiKit.dp(this@SetupWizardActivity, 6)
            )
        }

        val iconView = ImageView(this).apply {
            setImageResource(R.drawable.app_logo_img)
            layoutParams = LinearLayout.LayoutParams(
                UiKit.dp(this@SetupWizardActivity, 70),
                UiKit.dp(this@SetupWizardActivity, 70)
            ).apply {
                topMargin = UiKit.dp(this@SetupWizardActivity, 16)
                bottomMargin = UiKit.dp(this@SetupWizardActivity, 14)
            }
        }

        val ttl = TextView(this).apply {
            text = title
            textSize = 19.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.INK_DARK)
            gravity = Gravity.CENTER
        }

        val sub = TextView(this).apply {
            text = desc
            textSize = 13f
            setTextColor(UiKit.INK_MUTED)
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(this@SetupWizardActivity, 10), 0, UiKit.dp(this@SetupWizardActivity, 20))
        }

        val actionBtn = UiKit.primaryButton(this, btnText).apply {
            setOnClickListener { onAction() }
        }

        card.addView(bdg)
        card.addView(iconView)
        card.addView(ttl)
        card.addView(sub)
        card.addView(
            actionBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        if (showAppInfoBtn) {
            val appInfoBtn = UiKit.softButton(this, "App Info खोलें (Restricted Settings / Autostart)").apply {
                setOnClickListener { PermissionHelper.openAppDetailsSettings(this@SetupWizardActivity) }
            }
            card.addView(
                appInfoBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiKit.dp(this@SetupWizardActivity, 10) }
            )
        }

        val noteTv = TextView(this).apply {
            text = "सेटिंग ऑन करते ही FocusGate अपने-आप अगले स्टेप पर लौट आएगा।"
            textSize = 11.5f
            setTextColor(UiKit.INK_MUTED)
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(this@SetupWizardActivity, 14), 0, 0)
        }
        card.addView(noteTv)

        wrap.addView(card)
        contentHolder.addView(wrap)
    }

    /**
     * Loads EVERY downloaded user app AND every launchable app on the phone
     * with its real icon and real display name (ZERO raw package names or hidden system junk!).
     */
    private fun loadAllInstalledApps(): List<AppEntry> {
        cachedApps?.let { return it }
        val pm = packageManager
        val map = linkedMapOf<String, AppEntry>()

        // 1. All launcher-icon apps (MATCH_ALL ensures nothing is missed on MIUI/Android 11-14)
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            } else {
                pm.queryIntentActivities(mainIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == packageName || map.containsKey(pkg)) continue
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isBlank()) continue
            val appInfo = ri.activityInfo?.applicationInfo
            val isUser = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0
            val icon = try {
                ri.loadIcon(pm)
            } catch (_: Exception) {
                pm.defaultActivityIcon
            }
            map[pkg] = AppEntry(label, pkg, icon, isUser)
        }

        // 2. Also scan getInstalledApplications for ANY downloaded user app missed by launcher query
        val installed = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            emptyList()
        }
        for (ai in installed) {
            val pkg = ai.packageName ?: continue
            if (pkg == packageName || map.containsKey(pkg)) continue
            val isUserDownloaded = (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0
            val hasLaunch = pm.getLaunchIntentForPackage(pkg) != null
            if (!isUserDownloaded && !hasLaunch) continue

            val label = pm.getApplicationLabel(ai)?.toString()?.trim().orEmpty()
            if (label.isBlank() || label == pkg) continue
            val icon = try {
                pm.getApplicationIcon(ai)
            } catch (_: Exception) {
                pm.defaultActivityIcon
            }
            map[pkg] = AppEntry(label, pkg, icon, isUserDownloaded)
        }

        // Sort: Downloaded user apps alphabetically first, then launchable system apps alphabetically
        val sorted = map.values.sortedWith(
            compareByDescending<AppEntry> { it.isDownloadedUserApp }.thenBy { it.name.lowercase(Locale.ROOT) }
        )
        cachedApps = sorted
        return sorted
    }

    private fun renderAppPickerStep(isStudyStep: Boolean) {
        val allApps = loadAllInstalledApps().let { list ->
            if (isStudyStep) list else list.filterNot { selectedStudyApps.contains(it.pkg) }
        }
        val activeSet = if (isStudyStep) selectedStudyApps else selectedEssentialApps

        val title = TextView(this).apply {
            text = if (isStudyStep) {
                "पढ़ाई वाले ऐप्स चुनें (Study Apps)"
            } else {
                "ज़रूरी ऐप्स चुनें (Essential Apps)"
            }
            textSize = 18.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.INK_DARK)
        }

        val warn = TextView(this).apply {
            text = if (isStudyStep) {
                "सिर्फ़ इन ऐप्स का समय पढ़ाई में जुड़ेगा और 'पढ़ाई पर लौटें' बटन हमेशा इन्हीं में ले जाएगा। (YouTube पर पढ़ाई वीडियो चलेंगे, Shorts व फालतू वीडियो ब्लॉक रहेंगे)"
            } else {
                "WhatsApp, PhonePe, GPay जैसे ज़रूरी ऐप्स चुनें जो खुले रहेंगे — इनका समय पढ़ाई में नहीं जुड़ेगा। (फ़ोन कॉल व SMS पहले से ऑटो-खुले हैं)"
            }
            textSize = 12f
            setTextColor(if (isStudyStep) UiKit.ROYAL_BLUE_DEEP else UiKit.AMBER_DARK)
            background = UiKit.roundedBox(
                this@SetupWizardActivity,
                if (isStudyStep) UiKit.ROYAL_BLUE_SOFT else UiKit.AMBER_SOFT,
                Color.TRANSPARENT,
                12,
                0
            )
            setPadding(
                UiKit.dp(this@SetupWizardActivity, 12),
                UiKit.dp(this@SetupWizardActivity, 8),
                UiKit.dp(this@SetupWizardActivity, 12),
                UiKit.dp(this@SetupWizardActivity, 8)
            )
        }

        val searchEt = EditText(this).apply {
            hint = "ऐप खोजें (${allApps.size} ऐप्स उपलब्ध)..."
            textSize = 14f
            setTextColor(UiKit.INK_DARK)
            background = UiKit.roundedBox(this@SetupWizardActivity, UiKit.CARD_WHITE, UiKit.BORDER_LIGHT, 14, 1)
            setPadding(
                UiKit.dp(this@SetupWizardActivity, 14),
                UiKit.dp(this@SetupWizardActivity, 10),
                UiKit.dp(this@SetupWizardActivity, 14),
                UiKit.dp(this@SetupWizardActivity, 10)
            )
            isSingleLine = true
        }

        val listScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = UiKit.dp(this@SetupWizardActivity, 10)
                bottomMargin = UiKit.dp(this@SetupWizardActivity, 10)
            }
        }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listScroll.addView(listBox)

        val saveBtn = UiKit.primaryButton(this, "").apply {
            setOnClickListener {
                if (isStudyStep) {
                    if (selectedStudyApps.isEmpty()) {
                        Toast.makeText(
                            this@SetupWizardActivity,
                            "कम से कम 1 पढ़ाई वाला ऐप चुनें!",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@setOnClickListener
                    }
                    // Ensure no selected study app remains in essential set
                    selectedEssentialApps.removeAll(selectedStudyApps)
                    studyStepDone = true
                    renderCurrentStep()
                } else {
                    if (lockCommitInFlight) return@setOnClickListener
                    lockCommitInFlight = true
                    isEnabled = false
                    Prefs.saveAndLockAllAppsOnce(
                        this@SetupWizardActivity,
                        selectedStudyApps,
                        selectedEssentialApps
                    )
                    Prefs.ensureDailyReset(this@SetupWizardActivity)
                    GuardForegroundService.start(this@SetupWizardActivity)
                    goToDashboard()
                }
            }
        }

        fun updateBtnText() {
            saveBtn.text = if (isStudyStep) {
                if (selectedStudyApps.isEmpty()) "कम से कम 1 पढ़ाई ऐप चुनें"
                else "आगे बढ़ें (${selectedStudyApps.size} पढ़ाई ऐप्स चुने गए) →"
            } else {
                if (selectedEssentialApps.isEmpty()) "बिना अतिरिक्त ऐप सेव करें व लॉक शुरू करें"
                else "सेव करें और लॉक शुरू करें (${selectedEssentialApps.size} ज़रूरी ऐप्स)"
            }
        }

        fun populate(query: String) {
            listBox.removeAllViews()
            val q = query.trim().lowercase(Locale.ROOT)
            val filtered = if (q.isEmpty()) allApps else allApps.filter { it.name.lowercase(Locale.ROOT).contains(q) }
            val rowLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = UiKit.dp(this@SetupWizardActivity, 8) }

            for (app in filtered) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiKit.roundedBox(this@SetupWizardActivity, UiKit.CARD_WHITE, UiKit.BORDER_LIGHT, 14, 1)
                    val p = UiKit.dp(this@SetupWizardActivity, 11)
                    setPadding(p, p, p, p)
                }

                val iv = ImageView(this).apply {
                    setImageDrawable(app.icon)
                    layoutParams = LinearLayout.LayoutParams(
                        UiKit.dp(this@SetupWizardActivity, 40),
                        UiKit.dp(this@SetupWizardActivity, 40)
                    )
                }

                val textCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(UiKit.dp(this@SetupWizardActivity, 12), 0, UiKit.dp(this@SetupWizardActivity, 8), 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val nameTv = TextView(this).apply {
                    text = app.name
                    textSize = 14.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiKit.INK_DARK)
                    maxLines = 1
                }
                fun statusLabel(isOn: Boolean): String {
                    if (YouTubeGuard.isYouTubePackage(app.pkg)) {
                        return if (!isStudyStep && isOn) {
                            "स्मार्ट मोड (समय नहीं जुड़ेगा)"
                        } else {
                            "स्मार्ट मोड: पढ़ाई वीडियो चलेंगे, Shorts/गैर-पढ़ाई ब्लॉक"
                        }
                    }
                    return if (isStudyStep) {
                        if (isOn) "पढ़ाई ऐप (समय जुड़ेगा)" else "लॉक रहेगा"
                    } else {
                        if (isOn) "ज़रूरी ऐप (खुला रहेगा)" else "लॉक रहेगा"
                    }
                }
                val stateTv = TextView(this).apply {
                    val on = activeSet.contains(app.pkg)
                    text = statusLabel(on)
                    textSize = 11.5f
                    setTextColor(if (on) UiKit.ROYAL_BLUE_DEEP else UiKit.INK_MUTED)
                }
                textCol.addView(nameTv)
                textCol.addView(stateTv)

                val sw = Switch(this).apply {
                    isChecked = activeSet.contains(app.pkg)
                    setOnCheckedChangeListener { _, isChecked ->
                        if (isChecked) activeSet.add(app.pkg) else activeSet.remove(app.pkg)
                        stateTv.text = statusLabel(isChecked)
                        stateTv.setTextColor(if (isChecked) UiKit.ROYAL_BLUE_DEEP else UiKit.INK_MUTED)
                        updateBtnText()
                    }
                }

                row.setOnClickListener { sw.isChecked = !sw.isChecked }
                row.addView(iv)
                row.addView(textCol)
                row.addView(sw)
                listBox.addView(row, rowLp)
            }
        }

        searchEt.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                populate(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        populate("")
        updateBtnText()

        val gapSm = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@SetupWizardActivity, 8) }

        contentHolder.addView(title)
        contentHolder.addView(warn, gapSm)
        contentHolder.addView(searchEt, gapSm)
        contentHolder.addView(listScroll)
        contentHolder.addView(
            saveBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun goToDashboard() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }
}
