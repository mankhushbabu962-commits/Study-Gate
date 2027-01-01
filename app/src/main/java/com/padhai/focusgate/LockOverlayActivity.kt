package com.padhai.focusgate

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

class LockOverlayActivity : AppCompatActivity() {

    companion object {
        @Volatile
        var isCurrentlyVisible: Boolean = false

        @Volatile
        var lastExitToHomeMs: Long = 0L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goHome()
            }
        })

        renderLockUi(intent?.getStringExtra("blocked_pkg").orEmpty())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderLockUi(intent.getStringExtra("blocked_pkg").orEmpty())
    }

    override fun onResume() {
        super.onResume()
        if (UsageHelper.isGoalCompleted(this) || FocusPetManager.isBonusTimeActive(this)) {
            isCurrentlyVisible = false
            finish()
            return
        }
        isCurrentlyVisible = true
    }

    override fun onPause() {
        super.onPause()
        isCurrentlyVisible = false
    }

    override fun onDestroy() {
        isCurrentlyVisible = false
        super.onDestroy()
    }

    private fun resolveBlockedLabel(blockedPkg: String): String {
        if (blockedPkg.isBlank()) return "लॉक सक्रिय"
        if (!blockedPkg.contains(".")) return blockedPkg
        return try {
            val ai = packageManager.getApplicationInfo(blockedPkg, 0)
            val label = packageManager.getApplicationLabel(ai).toString().trim()
            if (label.isNotBlank()) "$label लॉक" else "ऐप लॉक"
        } catch (_: Exception) {
            "ऐप लॉक"
        }
    }

    private fun renderLockUi(blockedPkg: String) {
        Prefs.ensureDailyReset(this)
        val studied = UsageHelper.getTodayStudiedMinutes(this, forceRefresh = true)
        val goal = Prefs.getGoalMinutes(this)
        val remaining = (goal - studied).coerceAtLeast(0)

        val container = FrameLayout(this)
        container.addView(
            UiKit.makeLightBackdropView(this),
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val headerBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(UiKit.dp(this@LockOverlayActivity, 20), UiKit.dp(this@LockOverlayActivity, 16), UiKit.dp(this@LockOverlayActivity, 20), UiKit.dp(this@LockOverlayActivity, 14))
        }
        val logoSmall = ImageView(this).apply {
            setImageResource(R.drawable.app_logo_img)
            layoutParams = LinearLayout.LayoutParams(UiKit.dp(this@LockOverlayActivity, 28), UiKit.dp(this@LockOverlayActivity, 28)).apply {
                rightMargin = UiKit.dp(this@LockOverlayActivity, 10)
            }
        }
        val brandTv = TextView(this).apply {
            text = "FocusGate"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE_DARK)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val blockedTag = TextView(this).apply {
            text = resolveBlockedLabel(blockedPkg)
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.RED_WARN)
            background = UiKit.roundedBox(this@LockOverlayActivity, UiKit.RED_SOFT, Color.TRANSPARENT, 999, 0)
            setPadding(UiKit.dp(this@LockOverlayActivity, 10), UiKit.dp(this@LockOverlayActivity, 4), UiKit.dp(this@LockOverlayActivity, 10), UiKit.dp(this@LockOverlayActivity, 4))
        }
        headerBar.addView(logoSmall)
        headerBar.addView(brandTv)
        headerBar.addView(blockedTag)

        val divider = View(this).apply { setBackgroundColor(UiKit.BORDER_SUBTLE) }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(UiKit.dp(this@LockOverlayActivity, 26), UiKit.dp(this@LockOverlayActivity, 24), UiKit.dp(this@LockOverlayActivity, 26), UiKit.dp(this@LockOverlayActivity, 24))
        }

        val shield = ShieldLockIconView(this)
        val titleTv = TextView(this).apply {
            text = "पढ़ाई का समय सक्रिय है"
            textSize = 25f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.INK_DARK)
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(this@LockOverlayActivity, 18), 0, UiKit.dp(this@LockOverlayActivity, 12))
        }
        val remPill = TextView(this).apply {
            text = "${remaining / 60}h ${remaining % 60}m बाकी"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE_DEEP)
            background = UiKit.roundedBox(this@LockOverlayActivity, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
            setPadding(UiKit.dp(this@LockOverlayActivity, 18), UiKit.dp(this@LockOverlayActivity, 7), UiKit.dp(this@LockOverlayActivity, 18), UiKit.dp(this@LockOverlayActivity, 7))
        }
        val subTv = TextView(this).apply {
            text = "आज का लक्ष्य पूरा होने तक सभी गैर-पढ़ाई ऐप्स बंद हैं। समय पूरा होते ही फोन अपने-आप खुल जाएगा।"
            textSize = 13.5f
            setTextColor(UiKit.INK_BODY)
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(this@LockOverlayActivity, 16), 0, UiKit.dp(this@LockOverlayActivity, 26))
        }
        val openStudyBtn = UiKit.primaryButton(this, "पढ़ाई वाले ऐप पर लौटें").apply {
            setOnClickListener { openOnlyStudyApp() }
        }
        val homeBtn = UiKit.outlineButton(this, "होम स्क्रीन पर जाएँ", UiKit.INK_DARK).apply {
            setOnClickListener { goHome() }
        }
        val btnLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiKit.dp(this@LockOverlayActivity, 11)
        }

        body.addView(shield)
        body.addView(titleTv)
        body.addView(remPill)
        body.addView(subTv)
        body.addView(openStudyBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        body.addView(homeBtn, btnLp)

        val footerTv = TextView(this).apply {
            text = "लक्ष्य: ${goal / 60}h ${goal % 60}m  •  पूरा: ${studied / 60}h ${studied % 60}m"
            textSize = 12.5f
            setTextColor(UiKit.INK_MUTED)
            gravity = Gravity.CENTER
            setPadding(0, UiKit.dp(this@LockOverlayActivity, 10), 0, UiKit.dp(this@LockOverlayActivity, 22))
        }

        shell.addView(headerBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        shell.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 1)))
        shell.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        shell.addView(footerTv)

        UiKit.applySafeSystemInsets(shell)
        container.addView(shell, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(container)
    }

    private fun openOnlyStudyApp() {
        val pm = packageManager
        val essential = Prefs.getEssentialApps(this)
        val studyPairs = Prefs.getStudyApps(this)
            .filterNot { essential.contains(it) }
            .mapNotNull { pkg ->
                val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                } ?: return@mapNotNull null
                val name = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
                Triple(name, pkg, launch)
            }
            .sortedBy { it.first.lowercase() }

        when {
            studyPairs.isEmpty() -> {
                lastExitToHomeMs = System.currentTimeMillis()
                try {
                    startActivity(Intent(this, MainActivity::class.java))
                } catch (_: Exception) {
                }
                finish()
            }
            studyPairs.size == 1 -> {
                lastExitToHomeMs = System.currentTimeMillis()
                try {
                    startActivity(studyPairs[0].third)
                } catch (_: Exception) {
                    goHome()
                    return
                }
                finish()
            }
            else -> {
                val names = studyPairs.map { it.first }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("पढ़ाई वाला ऐप चुनें")
                    .setItems(names) { _, which ->
                        lastExitToHomeMs = System.currentTimeMillis()
                        try {
                            startActivity(studyPairs[which].third)
                        } catch (_: Exception) {
                            goHome()
                            return@setItems
                        }
                        finish()
                    }
                    .setNegativeButton("रद्द करें", null)
                    .show()
            }
        }
    }

    private fun goHome() {
        lastExitToHomeMs = System.currentTimeMillis()
        isCurrentlyVisible = false
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            startActivity(homeIntent)
        } catch (_: Exception) {
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
