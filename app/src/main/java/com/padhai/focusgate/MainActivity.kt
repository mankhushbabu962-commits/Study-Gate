package com.padhai.focusgate

import android.animation.AnimatorSet
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var ringView: StudyProgressRingView
    private lateinit var statusPillTv: TextView
    private lateinit var carryoverNoteTv: TextView
    private lateinit var permWarningCard: LinearLayout
    private lateinit var permWarningBody: LinearLayout
    private lateinit var morningBadgeTv: TextView
    private lateinit var morningStatusTv: TextView
    private lateinit var btnMorningUpdate: Button
    private lateinit var studyAppsHolder: LinearLayout
    private lateinit var essentialAppsHolder: LinearLayout
    private lateinit var guardBadgeTv: TextView

    // Study Buddy & Speech Bubble UI (Silent / No Voice or TTS)
    private lateinit var petAvatarView: AvatarVisualView
    private lateinit var petNameLevelTv: TextView
    private lateinit var petMoodTv: TextView
    private lateinit var petSpeechWrap: LinearLayout
    private lateinit var petSpeechSenderTv: TextView
    private lateinit var petSpeechTv: TextView
    private lateinit var coinsBadgeTv: TextView
    private lateinit var btnSpendCoins: Button
    private lateinit var btnFloatingToggle: Button
    private var currentPetAnim: AnimatorSet? = null

    // Modern 3-Column Pets/GIF Grid references
    private data class GridCardRef(
        val pet: FocusPetManager.PetBuddy,
        val card: LinearLayout,
        val imageBg: FrameLayout,
        val thumb: ImageView,
        val badge: TextView,
        val label: TextView
    )
    private val petGridRefs = mutableListOf<GridCardRef>()
    private var gridLiveDrawable: AnimatedImageDrawable? = null
    private var gridLivePetId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.ensureDailyReset(this)
        Prefs.ensureBaselineSnapshot(this)

        if (needsWizard()) {
            openWizard()
            return
        }

        GuardForegroundService.start(this)
        buildDashboardUi()
        if (FocusPetManager.isFloatingBuddyEnabled(this)) {
            FloatingPetOverlayManager.showPersistentPet(this, showGreetingBubble = false)
        }

        if (savedInstanceState == null && intent?.getBooleanExtra("open_buddy_chat", false) == true) {
            intent.removeExtra("open_buddy_chat")
            showBuddyChatDialog()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_buddy_chat", false)) {
            intent.removeExtra("open_buddy_chat")
            if (!needsWizard() && !isFinishing && !isDestroyed) {
                showBuddyChatDialog()
            }
        }
    }

    override fun onPause() {
        stopGridAnimation()
        super.onPause()
    }

    override fun onDestroy() {
        stopGridAnimation()
        currentPetAnim?.cancel()
        currentPetAnim = null
        if (::petAvatarView.isInitialized) petAvatarView.release()
        super.onDestroy()
    }

    private fun stopGridAnimation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                gridLiveDrawable?.stop()
            } catch (_: Exception) {
            }
        }
        val oldId = gridLivePetId
        if (oldId != null) {
            petGridRefs.firstOrNull { it.pet.id == oldId }?.let { ref ->
                ref.thumb.setImageResource(ref.pet.drawableRes)
            }
        }
        gridLiveDrawable = null
        gridLivePetId = null
    }

    private fun needsWizard(): Boolean {
        if (!Prefs.isSetupCompleted(this)) return true
        // Only the two permissions required for blocking force the wizard.
        // Usage/Battery/Admin issues show actionable fix buttons on the dashboard.
        if (!PermissionHelper.isAccessibilityEnabled(this)) return true
        if (!PermissionHelper.hasOverlayPermission(this)) return true
        return false
    }

    private fun openWizard() {
        val intent = Intent(this, SetupWizardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun buildDashboardUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(UiKit.BG_SCREEN)
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                UiKit.dp(this@MainActivity, 16),
                UiKit.dp(this@MainActivity, 14),
                UiKit.dp(this@MainActivity, 16),
                UiKit.dp(this@MainActivity, 28)
            )
        }

        val cardGap = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@MainActivity, 14) }

        // --- TOP CLEAN WHITE HEADER ---
        val topCard = UiKit.makeCard(this, 14, tinted = false)
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logoWrap = FrameLayout(this).apply {
            background = UiKit.roundedBox(this@MainActivity, Color.WHITE, UiKit.BORDER_BLUE, 12, 1)
            val p = UiKit.dp(this@MainActivity, 4)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                UiKit.dp(this@MainActivity, 42),
                UiKit.dp(this@MainActivity, 42)
            )
        }
        val logoIv = ImageView(this).apply {
            setImageResource(R.drawable.app_logo_img)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        logoWrap.addView(logoIv)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@MainActivity, 12), 0, UiKit.dp(this@MainActivity, 8), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val brandTv = TextView(this).apply {
            text = "FocusGate"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE_DARK)
        }
        val profileTv = TextView(this).apply {
            text = "${Prefs.getUserClass(this@MainActivity)} • ${Prefs.getUserBoard(this@MainActivity)}"
            textSize = 11.5f
            setTextColor(UiKit.INK_MUTED)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleCol.addView(brandTv)
        titleCol.addView(profileTv)

        statusPillTv = TextView(this).apply {
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(UiKit.ROYAL_BLUE_DEEP)
            background = UiKit.roundedBox(this@MainActivity, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
            setPadding(
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 6),
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 6)
            )
        }
        topRow.addView(logoWrap)
        topRow.addView(titleCol)
        topRow.addView(statusPillTv)
        topCard.addView(topRow)

        // --- HERO PROGRESS RING CARD ---
        val ringCard = UiKit.makeCard(this, 18, tinted = false)
        val ringWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        ringView = StudyProgressRingView(this)
        carryoverNoteTv = TextView(this).apply {
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.AMBER_DARK)
            background = UiKit.roundedBox(this@MainActivity, UiKit.AMBER_SOFT, Color.TRANSPARENT, 999, 0)
            setPadding(
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 5),
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 5)
            )
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        ringWrap.addView(ringView)
        ringWrap.addView(
            carryoverNoteTv,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiKit.dp(this@MainActivity, 8) }
        )
        ringCard.addView(ringWrap)

        // --- STUDY BUDDY & SPEECH BUBBLE CARD (Royal Blue Banner + White Body) ---
        val petCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.roundedBox(this@MainActivity, UiKit.CARD_WHITE, UiKit.BORDER_BLUE, 22, 1)
            elevation = UiKit.dpf(this@MainActivity, 3f)
            clipChildren = false
            clipToPadding = false
        }

        // Royal Blue Top Header inside Buddy Card
        val petBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(UiKit.ROYAL_BLUE, UiKit.ROYAL_BLUE_DEEP)
            ).apply {
                val r = UiKit.dpf(this@MainActivity, 22f)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(
                UiKit.dp(this@MainActivity, 16),
                UiKit.dp(this@MainActivity, 13),
                UiKit.dp(this@MainActivity, 16),
                UiKit.dp(this@MainActivity, 13)
            )
        }
        val petNameCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        petNameLevelTv = TextView(this).apply {
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        petMoodTv = TextView(this).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#DBEAFE"))
            setPadding(0, UiKit.dp(this@MainActivity, 2), 0, 0)
        }
        petNameCol.addView(petNameLevelTv)
        petNameCol.addView(petMoodTv)

        coinsBadgeTv = TextView(this).apply {
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.AMBER_DARK)
            background = UiKit.roundedBox(this@MainActivity, UiKit.AMBER_SOFT, Color.TRANSPARENT, 999, 0)
            setPadding(
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 5),
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 5)
            )
        }
        petBanner.addView(petNameCol)
        petBanner.addView(coinsBadgeTv)

        val petBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                UiKit.dp(this@MainActivity, 16),
                UiKit.dp(this@MainActivity, 14),
                UiKit.dp(this@MainActivity, 16),
                UiKit.dp(this@MainActivity, 16)
            )
        }

        // Character + Directional Speech Bubble Row
        val petMainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(0, 0, 0, UiKit.dp(this@MainActivity, 14))
        }
        val avatarStage = FrameLayout(this).apply {
            background = UiKit.roundedBox(this@MainActivity, UiKit.BG_SURFACE_SOFT, UiKit.BORDER_BLUE, 18, 1)
            val p = UiKit.dp(this@MainActivity, 4)
            setPadding(p, p, p, p)
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                UiKit.dp(this@MainActivity, 102),
                UiKit.dp(this@MainActivity, 102)
            )
        }
        petAvatarView = AvatarVisualView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
            setOnClickListener {
                val joke = FocusPetManager.getRandomJoke()
                FocusPetManager.setMood(this@MainActivity, FocusPetManager.MOOD_LAUGH)
                refreshPetAndCoinsUi(overrideSpeech = joke, animateMessage = true)
                FloatingPetOverlayManager.refreshAppearance(this@MainActivity)
            }
        }
        avatarStage.addView(petAvatarView)

        petSpeechWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.speechBubbleDrawable(
                ctx = this@MainActivity,
                fillColor = UiKit.CARD_WHITE,
                strokeColor = UiKit.ROYAL_BLUE,
                tailSide = SpeechBubbleDrawable.TailSide.LEFT,
                radiusDp = 16,
                strokeDp = 1.6f
            )
            elevation = UiKit.dpf(this@MainActivity, 2f)
            setPadding(
                UiKit.dp(this@MainActivity, 19),
                UiKit.dp(this@MainActivity, 10),
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 10)
            )
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(this@MainActivity, 8)
            }
        }
        petSpeechSenderTv = TextView(this).apply {
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE)
        }
        petSpeechTv = TextView(this).apply {
            textSize = 13f
            setTextColor(UiKit.INK_DARK)
            setLineSpacing(UiKit.dpf(this@MainActivity, 2f), 1.12f)
            setPadding(0, UiKit.dp(this@MainActivity, 3), 0, 0)
        }
        petSpeechWrap.addView(petSpeechSenderTv)
        petSpeechWrap.addView(petSpeechTv)

        petMainRow.addView(avatarStage)
        petMainRow.addView(petSpeechWrap)

        // Row 1: Chat / Joke buttons (Zero Voice/TTS)
        val buddyTalkRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = UiKit.dp(this@MainActivity, 8) }
        }
        val btnTalkBuddy = UiKit.softButton(this, "मैसेज / चैट करो").apply {
            textSize = 12.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = UiKit.dp(this@MainActivity, 5)
            }
            setOnClickListener { showBuddyChatDialog() }
        }
        val btnJoke = UiKit.outlineButton(this, "जोक दिखाओ", UiKit.ROYAL_BLUE_DEEP).apply {
            textSize = 12.5f
            background = UiKit.roundedBox(this@MainActivity, Color.WHITE, UiKit.BORDER_BLUE, 14, 1)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(this@MainActivity, 5)
            }
            setOnClickListener {
                val joke = FocusPetManager.getRandomJoke()
                FocusPetManager.setMood(this@MainActivity, FocusPetManager.MOOD_LAUGH)
                refreshPetAndCoinsUi(overrideSpeech = joke, animateMessage = true)
                FloatingPetOverlayManager.refreshAppearance(this@MainActivity)
            }
        }
        buddyTalkRow.addView(btnTalkBuddy)
        buddyTalkRow.addView(btnJoke)

        // Row 2: Rename + Floating Toggle
        val buddyConfigRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = UiKit.dp(this@MainActivity, 10) }
        }
        val btnRename = UiKit.outlineButton(this, "नाम बदलें", UiKit.INK_BODY).apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = UiKit.dp(this@MainActivity, 5)
            }
            setOnClickListener { showRenameBuddyDialog() }
        }
        btnFloatingToggle = UiKit.outlineButton(this, "फ्लोटिंग: चालू", UiKit.ROYAL_BLUE_DEEP).apply {
            textSize = 12f
            background = UiKit.roundedBox(this@MainActivity, Color.WHITE, UiKit.BORDER_BLUE, 14, 1)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(this@MainActivity, 5)
            }
            setOnClickListener {
                val nowEnabled = !FocusPetManager.isFloatingBuddyEnabled(this@MainActivity)
                FocusPetManager.setFloatingBuddyEnabled(this@MainActivity, nowEnabled)
                if (nowEnabled) {
                    FloatingPetOverlayManager.showPersistentPet(this@MainActivity, showGreetingBubble = true)
                    Toast.makeText(this@MainActivity, "दोस्त स्क्रीन पर आ गया! उंगली से खींचकर कहीं भी रख सकते हैं।", Toast.LENGTH_LONG).show()
                } else {
                    FloatingPetOverlayManager.dismiss()
                    Toast.makeText(this@MainActivity, "फ्लोटिंग दोस्त बंद कर दिया गया।", Toast.LENGTH_SHORT).show()
                }
                refreshPetAndCoinsUi()
            }
        }
        buddyConfigRow.addView(btnRename)
        buddyConfigRow.addView(btnFloatingToggle)

        // Row 3: Earn & Spend Coins
        val coinBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val btnEarnCoins = UiKit.primaryButton(this, "सवाल हल करो (+2)").apply {
            textSize = 12.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = UiKit.dp(this@MainActivity, 5)
            }
            setOnClickListener { showQuickEarnQuizDialog() }
        }
        btnSpendCoins = Button(this).apply {
            text = "10 Coins → 10m फ्री"
            isAllCaps = false
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = UiKit.roundedBox(this@MainActivity, UiKit.AMBER_BTN, Color.TRANSPARENT, 16, 0)
            stateListAnimator = null
            elevation = UiKit.dpf(this@MainActivity, 2f)
            setPadding(UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 13), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 13))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(this@MainActivity, 5)
            }
            setOnClickListener {
                if (FocusPetManager.spendCoinsForBonusMinutes(this@MainActivity, 10, 10)) {
                    BlockerAccessibilityService.dismissActiveBlockOverlays()
                    FloatingPetOverlayManager.refreshAppearance(this@MainActivity)
                    refreshDashboard()
                    val msg = "शाबाश! 10 मिनट का फ्री समय चालू हो गया!"
                    refreshPetAndCoinsUi(overrideSpeech = msg, animateMessage = true)
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this@MainActivity, "कम से कम 10 Coins चाहिए! पहले सवाल हल करो।", Toast.LENGTH_SHORT).show()
                }
            }
        }
        coinBtnRow.addView(btnEarnCoins)
        coinBtnRow.addView(btnSpendCoins)

        petBody.addView(petMainRow)
        petBody.addView(buddyTalkRow)
        petBody.addView(buddyConfigRow)
        petBody.addView(coinBtnRow)
        petCard.addView(petBanner)
        petCard.addView(petBody)

        // --- MODERN 3-COLUMN PETS / GIF CARD GRID ---
        val gridCard = UiKit.makeCard(this, 16, tinted = false)
        val gridHdr = makeSectionHeader("सभी स्टडी दोस्त (अवतार)", "${FocusPetManager.allBuddies.size} • ग्रिड")
        val gridSub = TextView(this).apply {
            text = "किसी भी कार्ड पर टैप करें — चुना गया कैरेक्टर लाइव एनिमेट होगा।"
            textSize = 11.5f
            setTextColor(UiKit.INK_MUTED)
            setPadding(0, UiKit.dp(this@MainActivity, 4), 0, UiKit.dp(this@MainActivity, 12))
        }
        gridCard.addView(gridHdr)
        gridCard.addView(gridSub)

        petGridRefs.clear()
        val gapPx = UiKit.dp(this, 8)
        for (rowBuddies in FocusPetManager.allBuddies.chunked(3)) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = gapPx }
            }
            for (colIdx in 0 until 3) {
                val cellLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (colIdx < 2) marginEnd = gapPx
                }
                if (colIdx < rowBuddies.size) {
                    val buddy = rowBuddies[colIdx]
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(
                            UiKit.dp(this@MainActivity, 6),
                            UiKit.dp(this@MainActivity, 8),
                            UiKit.dp(this@MainActivity, 6),
                            UiKit.dp(this@MainActivity, 8)
                        )
                        setOnClickListener {
                            FocusPetManager.selectPet(this@MainActivity, buddy.id)
                            FocusPetManager.setMood(this@MainActivity, FocusPetManager.MOOD_CLAP)
                            val greet = FocusPetManager.getGreetingForPet(buddy, FocusPetManager.getCustomName(this@MainActivity))
                            refreshPetAndCoinsUi(overrideSpeech = greet, animateMessage = true)
                            FloatingPetOverlayManager.refreshAppearance(this@MainActivity)
                        }
                    }
                    val imageBg = FrameLayout(this).apply {
                        val p = UiKit.dp(this@MainActivity, 4)
                        setPadding(p, p, p, p)
                        layoutParams = LinearLayout.LayoutParams(
                            UiKit.dp(this@MainActivity, 66),
                            UiKit.dp(this@MainActivity, 66)
                        )
                    }
                    val thumb = ImageView(this).apply {
                        setImageResource(buddy.drawableRes)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER
                        )
                    }
                    val badge = TextView(this).apply {
                        text = "✓"
                        textSize = 9.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        background = UiKit.roundedBox(this@MainActivity, UiKit.ROYAL_BLUE, Color.WHITE, 999, 1)
                        visibility = View.GONE
                        layoutParams = FrameLayout.LayoutParams(
                            UiKit.dp(this@MainActivity, 18),
                            UiKit.dp(this@MainActivity, 18),
                            Gravity.TOP or Gravity.END
                        )
                    }
                    imageBg.addView(thumb)
                    imageBg.addView(badge)

                    val lbl = TextView(this).apply {
                        text = buddy.defaultName
                        textSize = 11f
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, UiKit.dp(this@MainActivity, 6), 0, 0)
                    }
                    card.addView(imageBg)
                    card.addView(lbl, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ))
                    rowLayout.addView(card, cellLp)
                    petGridRefs.add(GridCardRef(buddy, card, imageBg, thumb, badge, lbl))
                } else {
                    // Invisible spacer to keep final row aligned cleanly in 3 equal columns
                    rowLayout.addView(View(this), cellLp)
                }
            }
            gridCard.addView(rowLayout)
        }

        // --- FEATURED ROYAL BLUE MORNING GOAL CARD ---
        val goalCard = UiKit.makeRoyalCard(this, 18)
        val goalTitle = TextView(this).apply {
            text = "सुबह का समय सेटिंग विंडो"
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val goalTimeRange = TextView(this).apply {
            text = "04:00 AM – 10:00 AM"
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#DBEAFE"))
            setPadding(0, UiKit.dp(this@MainActivity, 2), 0, UiKit.dp(this@MainActivity, 8))
        }
        morningBadgeTv = TextView(this).apply {
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 5),
                UiKit.dp(this@MainActivity, 12),
                UiKit.dp(this@MainActivity, 5)
            )
        }
        morningStatusTv = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.parseColor("#EFF6FF"))
            setPadding(0, UiKit.dp(this@MainActivity, 9), 0, UiKit.dp(this@MainActivity, 12))
        }
        btnMorningUpdate = UiKit.whiteOnBlueButton(this, "आज का समय सेट करें (5 प्रश्न)").apply {
            setOnClickListener {
                if (Prefs.canUpdateGoalToday(this@MainActivity)) {
                    startActivity(Intent(this@MainActivity, MorningQuizGoalActivity::class.java))
                } else {
                    val msg = if (Prefs.wasGoalUpdatedToday(this@MainActivity)) {
                        "आज का समय सेट होकर लॉक हो चुका है — अब कल सुबह 4:00 बजे ही बदल सकेंगे।"
                    } else {
                        "समय सिर्फ़ सुबह 4:00 से 10:00 बजे के बीच 1 बार बदल सकते हैं।"
                    }
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
        goalCard.addView(goalTitle)
        goalCard.addView(goalTimeRange)
        goalCard.addView(
            morningBadgeTv,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        goalCard.addView(morningStatusTv)
        goalCard.addView(
            btnMorningUpdate,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        // --- YOUTUBE SMART GUARD CARD ---
        val ytCard = UiKit.makeCard(this, 16, tinted = true)
        val ytHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val ytTitle = TextView(this).apply {
            text = "YouTube स्मार्ट गार्ड"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE_DARK)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val ytPill = TextView(this).apply {
            text = "सक्रिय"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = UiKit.roundedBox(this@MainActivity, UiKit.ROYAL_BLUE, Color.TRANSPARENT, 999, 0)
            setPadding(UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 4), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 4))
        }
        ytHdr.addView(ytTitle)
        ytHdr.addView(ytPill)
        val ytDesc = TextView(this).apply {
            text = "केवल पढ़ाई वाले वीडियो • Shorts और मनोरंजन वीडियो ब्लॉक"
            textSize = 12f
            setTextColor(UiKit.INK_BODY)
            setPadding(0, UiKit.dp(this@MainActivity, 5), 0, 0)
        }
        ytCard.addView(ytHdr)
        ytCard.addView(ytDesc)

        // --- STUDY APPS CARD ---
        val studyCard = UiKit.makeCard(this, 16, tinted = false)
        val studyHdr = makeSectionHeader("पढ़ाई वाले ऐप्स (लक्ष्य से जुड़े)", "समय जुड़ेगा")
        studyAppsHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiKit.dp(this@MainActivity, 10), 0, 0)
        }
        val btnAddStudy = UiKit.softButton(this, "+ नया डाउनलोड पढ़ाई ऐप जोड़ें").apply {
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AddAppsActivity::class.java).apply {
                    putExtra("is_study_mode", true)
                })
            }
        }
        studyCard.addView(studyHdr)
        studyCard.addView(studyAppsHolder)
        studyCard.addView(
            btnAddStudy,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiKit.dp(this@MainActivity, 10)
            }
        )

        // --- ESSENTIAL APPS CARD ---
        val essCard = UiKit.makeCard(this, 16, tinted = false)
        val essHdr = makeSectionHeader("ज़रूरी ऐप्स (खुले रहेंगे)", "समय नहीं जुड़ेगा")
        essentialAppsHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiKit.dp(this@MainActivity, 10), 0, 0)
        }
        val btnAddEss = UiKit.outlineButton(this, "+ नया डाउनलोड ज़रूरी ऐप जोड़ें", UiKit.ROYAL_BLUE_DEEP).apply {
            background = UiKit.roundedBox(this@MainActivity, Color.WHITE, UiKit.BORDER_BLUE, 14, 1)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AddAppsActivity::class.java).apply {
                    putExtra("is_study_mode", false)
                })
            }
        }
        essCard.addView(essHdr)
        essCard.addView(essentialAppsHolder)
        essCard.addView(
            btnAddEss,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiKit.dp(this@MainActivity, 10)
            }
        )

        // --- PROTECTION FOOTER CARD ---
        val guardCard = UiKit.makeCard(this, 14, tinted = true)
        guardBadgeTv = TextView(this).apply {
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.ROYAL_BLUE_DEEP)
            gravity = Gravity.CENTER
        }
        guardCard.addView(guardBadgeTv)

        // --- ACTIONABLE PERMISSION WARNING CARD (shown only if Usage/Battery/Admin missing) ---
        permWarningCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.roundedBox(this@MainActivity, UiKit.AMBER_SOFT, UiKit.AMBER_DARK, 18, 1)
            val p = UiKit.dp(this@MainActivity, 14)
            setPadding(p, p, p, p)
            visibility = View.GONE
        }
        permWarningBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        permWarningCard.addView(permWarningBody)

        root.addView(topCard)
        root.addView(permWarningCard, cardGap)
        root.addView(ringCard, cardGap)
        root.addView(petCard, cardGap)
        root.addView(gridCard, cardGap)
        root.addView(goalCard, cardGap)
        root.addView(ytCard, cardGap)
        root.addView(studyCard, cardGap)
        root.addView(essCard, cardGap)
        root.addView(guardCard, cardGap)

        scroll.addView(root)
        UiKit.applySafeSystemInsets(scroll)
        setContentView(scroll)
    }

    private fun makeSectionHeader(title: String, tag: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val tTv = TextView(this@MainActivity).apply {
                text = title
                textSize = 14.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.INK_DARK)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val bTv = TextView(this@MainActivity).apply {
                text = tag
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.ROYAL_BLUE_DEEP)
                background = UiKit.roundedBox(this@MainActivity, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
                setPadding(
                    UiKit.dp(this@MainActivity, 10),
                    UiKit.dp(this@MainActivity, 4),
                    UiKit.dp(this@MainActivity, 10),
                    UiKit.dp(this@MainActivity, 4)
                )
            }
            addView(tTv)
            addView(bTv)
        }
    }

    override fun onResume() {
        super.onResume()
        Prefs.ensureDailyReset(this)
        Prefs.ensureBaselineSnapshot(this)
        if (needsWizard()) {
            openWizard()
            return
        }
        GuardForegroundService.start(this)
        if (::ringView.isInitialized) {
            refreshDashboard()
        }
    }

    private fun refreshPetGridSelection(selectedId: String) {
        if (gridLivePetId != selectedId) {
            stopGridAnimation()
        }
        for (ref in petGridRefs) {
            val isSelected = ref.pet.id == selectedId
            if (isSelected) {
                ref.card.background = UiKit.roundedBox(this, UiKit.BG_SURFACE_SOFT, UiKit.ROYAL_BLUE, 16, 2)
                ref.card.elevation = UiKit.dpf(this, 3f)
                ref.imageBg.background = UiKit.roundedBox(this, Color.WHITE, UiKit.BORDER_BLUE, 13, 1)
                ref.badge.visibility = View.VISIBLE
                ref.label.setTextColor(UiKit.ROYAL_BLUE_DEEP)
                ref.label.setTypeface(null, Typeface.BOLD)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && gridLivePetId != selectedId) {
                    try {
                        val src = ImageDecoder.createSource(resources, ref.pet.talkRawRes)
                        val drawable = ImageDecoder.decodeDrawable(src)
                        if (drawable is AnimatedImageDrawable) {
                            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                            ref.thumb.setImageDrawable(drawable)
                            drawable.start()
                            gridLiveDrawable = drawable
                            gridLivePetId = selectedId
                        } else {
                            ref.thumb.setImageResource(ref.pet.drawableRes)
                        }
                    } catch (_: Exception) {
                        ref.thumb.setImageResource(ref.pet.drawableRes)
                    }
                }
            } else {
                ref.card.background = UiKit.roundedBox(this, UiKit.CARD_WHITE, UiKit.BORDER_LIGHT, 16, 1)
                ref.card.elevation = 0f
                ref.imageBg.background = UiKit.roundedBox(this, UiKit.BG_SCREEN, Color.TRANSPARENT, 13, 0)
                ref.badge.visibility = View.GONE
                ref.label.setTextColor(UiKit.INK_DARK)
                ref.label.setTypeface(null, Typeface.NORMAL)
                if (gridLivePetId != ref.pet.id) {
                    ref.thumb.setImageResource(ref.pet.drawableRes)
                }
            }
        }
    }

    private fun refreshPetAndCoinsUi(overrideSpeech: String? = null, animateMessage: Boolean = false) {
        if (isFinishing || isDestroyed || !::petAvatarView.isInitialized) return
        val pet = FocusPetManager.getSelectedPet(this)
        val customName = FocusPetManager.getCustomName(this)
        val level = FocusPetManager.getLevel(this)
        val coins = FocusPetManager.getTimeCoins(this)
        val bonusMin = FocusPetManager.getBonusRemainingMinutes(this)
        val mood = FocusPetManager.getMood(this)
        val isAngry = mood == FocusPetManager.MOOD_ANGRY

        petAvatarView.setAvatar(pet)
        currentPetAnim?.cancel()
        currentPetAnim = FocusPetManager.applyStateAnimation(petAvatarView, mood)
        if (animateMessage) {
            petAvatarView.playMessageMotion(2800L)
        }

        petNameLevelTv.text = "$customName • Lv.$level"
        coinsBadgeTv.text = "$coins Coins"
        petMoodTv.text = FocusPetManager.getMoodLabel(this)

        petSpeechSenderTv.text = if (isAngry) "$customName (गुस्सा)" else "$customName का मैसेज"
        petSpeechSenderTv.setTextColor(if (isAngry) UiKit.RED_WARN else UiKit.ROYAL_BLUE)
        petSpeechWrap.background = UiKit.speechBubbleDrawable(
            ctx = this,
            fillColor = if (isAngry) UiKit.RED_SOFT else UiKit.CARD_WHITE,
            strokeColor = if (isAngry) UiKit.RED_WARN else UiKit.ROYAL_BLUE,
            tailSide = SpeechBubbleDrawable.TailSide.LEFT,
            radiusDp = 16,
            strokeDp = 1.6f
        )
        petSpeechWrap.setPadding(
            UiKit.dp(this, 19),
            UiKit.dp(this, 10),
            UiKit.dp(this, 12),
            UiKit.dp(this, 10)
        )
        petSpeechTv.text = overrideSpeech ?: FocusPetManager.getSpeechBubble(this)
        if (animateMessage) {
            petSpeechWrap.alpha = 0.55f
            petSpeechWrap.scaleX = 0.96f
            petSpeechWrap.scaleY = 0.96f
            petSpeechWrap.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(190L).start()
        }

        refreshPetGridSelection(pet.id)

        btnSpendCoins.text = if (bonusMin > 0) "$bonusMin Min चालू" else "10 Coins → 10m फ्री"
        val floatOn = FocusPetManager.isFloatingBuddyEnabled(this)
        btnFloatingToggle.text = if (floatOn) "फ्लोटिंग: चालू" else "फ्लोटिंग: बंद"
    }

    private fun showRenameBuddyDialog() {
        if (isFinishing || isDestroyed) return
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiKit.dp(this@MainActivity, 18)
            setPadding(p, UiKit.dp(this@MainActivity, 8), p, UiKit.dp(this@MainActivity, 4))
        }
        val input = EditText(this).apply {
            setText(FocusPetManager.getCustomName(this@MainActivity))
            hint = "अपने दोस्त का नाम लिखें (जैसे: बजरंगी, छोटू)"
            setSingleLine(true)
        }
        wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle("अपने स्टडी दोस्त का नाम रखें")
            .setMessage("यह नाम आपके दोस्त के स्पीच बबल और मैसेज चैट में दिखाई देगा।")
            .setView(wrap)
            .setPositiveButton("सेव करें") { _, _ ->
                val n = input.text?.toString()?.trim().orEmpty()
                if (n.isNotEmpty()) {
                    FocusPetManager.setCustomName(this, n)
                    FocusPetManager.setMood(this, FocusPetManager.MOOD_CLAP)
                    FloatingPetOverlayManager.refreshAppearance(this)
                    refreshPetAndCoinsUi(overrideSpeech = "वाह! मेरा नया नाम '$n' बहुत प्यारा है!", animateMessage = true)
                }
            }
            .setNegativeButton("रद्द करें", null)
            .show()
    }

    private fun showBuddyChatDialog() {
        if (isFinishing || isDestroyed) return
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiKit.dp(this@MainActivity, 16)
            setPadding(p, p, p, p)
        }
        val input = EditText(this).apply {
            hint = "कुछ भी लिखें (जैसे: जोक दिखाओ, थक गया, मोटिवेशन दो)"
            setSingleLine(true)
        }
        box.addView(input)

        AlertDialog.Builder(this)
            .setTitle("${FocusPetManager.getCustomName(this)} से चैट करें")
            .setView(box)
            .setPositiveButton("भेजें") { _, _ ->
                val text = input.text?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    val (mood, reply) = FocusPetManager.replyToUserMessage(this, text)
                    FocusPetManager.setMood(this, mood)
                    FloatingPetOverlayManager.refreshAppearance(this)
                    refreshPetAndCoinsUi(overrideSpeech = reply, animateMessage = true)
                }
            }
            .setNeutralButton("जोक दिखाओ") { _, _ ->
                val joke = FocusPetManager.getRandomJoke()
                FocusPetManager.setMood(this, FocusPetManager.MOOD_LAUGH)
                FloatingPetOverlayManager.refreshAppearance(this)
                refreshPetAndCoinsUi(overrideSpeech = joke, animateMessage = true)
            }
            .setNegativeButton("बंद करें", null)
            .show()
    }

    private fun showQuickEarnQuizDialog() {
        if (isFinishing || isDestroyed) return
        val q = QuestionBank.pickFiveQuestions(
            Prefs.getUserClass(this),
            Prefs.getUserBoard(this),
            ""
        ).firstOrNull() ?: return
        val options = q.options.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(q.q)
            .setItems(options) { _, which ->
                if (which == q.correctIndex) {
                    FocusPetManager.earnQuizReward(this, 1)
                    FloatingPetOverlayManager.refreshAppearance(this)
                    refreshPetAndCoinsUi(overrideSpeech = "तालियाँ! बिल्कुल सही जवाब! +2 Coins और +15 XP मिले!", animateMessage = true)
                    Toast.makeText(this, "सही जवाब! +2 Coins और +15 XP मिले!", Toast.LENGTH_SHORT).show()
                } else {
                    FocusPetManager.setMood(this, FocusPetManager.MOOD_FOCUSED)
                    FloatingPetOverlayManager.refreshAppearance(this)
                    refreshPetAndCoinsUi(overrideSpeech = "कोई बात नहीं दोस्त, एक बार फिर से कोशिश करो!", animateMessage = true)
                    Toast.makeText(this, "गलत जवाब! फिर से कोशिश करो।", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("बंद करें", null)
            .show()
    }

    private fun renderAppRows(container: LinearLayout, pkgs: Set<String>, isStudy: Boolean, emptyMsg: String) {
        container.removeAllViews()
        if (pkgs.isEmpty()) {
            val tv = TextView(this).apply {
                text = emptyMsg
                textSize = 12.5f
                setTextColor(UiKit.INK_MUTED)
            }
            container.addView(tv)
            return
        }
        val pm = packageManager
        val isLastStudyApp = isStudy && pkgs.size <= 1
        for (pkg in pkgs.sorted()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiKit.roundedBox(this@MainActivity, UiKit.BG_SCREEN, UiKit.BORDER_LIGHT, 13, 1)
                setPadding(UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 9), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 9))
            }
            val dot = View(this).apply {
                background = UiKit.roundedBox(
                    this@MainActivity,
                    if (isStudy) UiKit.ROYAL_BLUE else UiKit.INK_MUTED,
                    Color.TRANSPARENT,
                    999,
                    0
                )
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(this@MainActivity, 7), UiKit.dp(this@MainActivity, 7)).apply {
                    rightMargin = UiKit.dp(this@MainActivity, 8)
                }
            }
            val icon = try {
                pm.getApplicationIcon(pkg)
            } catch (_: Exception) {
                pm.defaultActivityIcon
            }
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }
            val iv = ImageView(this).apply {
                setImageDrawable(icon)
                layoutParams = LinearLayout.LayoutParams(
                    UiKit.dp(this@MainActivity, 26),
                    UiKit.dp(this@MainActivity, 26)
                )
            }
            val tv = TextView(this).apply {
                text = if (YouTubeGuard.isYouTubePackage(pkg)) "$label (स्मार्ट मोड)" else label
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.INK_DARK)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(UiKit.dp(this@MainActivity, 9), 0, UiKit.dp(this@MainActivity, 8), 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val blockBtn = TextView(this).apply {
                text = if (isLastStudyApp) "अंतिम" else "ब्लॉक करें"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (isLastStudyApp) UiKit.INK_MUTED else UiKit.RED_WARN)
                background = UiKit.roundedBox(
                    this@MainActivity,
                    if (isLastStudyApp) UiKit.BG_SCREEN else UiKit.RED_SOFT,
                    if (isLastStudyApp) UiKit.BORDER_LIGHT else Color.TRANSPARENT,
                    999,
                    if (isLastStudyApp) 1 else 0
                )
                setPadding(UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 5), UiKit.dp(this@MainActivity, 10), UiKit.dp(this@MainActivity, 5))
                setOnClickListener {
                    if (isLastStudyApp) {
                        Toast.makeText(this@MainActivity, "कम से कम 1 पढ़ाई वाला ऐप रहना ज़रूरी है।", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    val note = if (YouTubeGuard.isYouTubePackage(pkg)) {
                        "क्या आप '$label' को पूरी तरह ब्लॉक करना चाहते हैं? इसके बाद YouTube के पढ़ाई वीडियो भी लक्ष्य पूरा होने तक नहीं खुलेंगे।"
                    } else {
                        "क्या आप '$label' को ब्लॉक करना चाहते हैं? सुरक्षा के लिए इसे बाद में दोबारा जोड़ा नहीं जा सकेगा।"
                    }
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("ऐप ब्लॉक करें?")
                        .setMessage(note)
                        .setPositiveButton("हाँ, ब्लॉक करें") { _, _ ->
                            if (Prefs.removeAllowedApp(this@MainActivity, pkg)) {
                                Toast.makeText(this@MainActivity, "$label अब ब्लॉक कर दिया गया है।", Toast.LENGTH_SHORT).show()
                                refreshDashboard()
                            } else {
                                Toast.makeText(this@MainActivity, "कम से कम 1 पढ़ाई वाला ऐप रहना ज़रूरी है।", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("रद्द करें", null)
                        .show()
                }
            }
            row.addView(dot)
            row.addView(iv)
            row.addView(tv)
            row.addView(blockBtn)
            container.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = UiKit.dp(this@MainActivity, 7) }
            )
        }
    }

    private fun refreshPermissionWarning() {
        val usageOk = PermissionHelper.hasUsageAccess(this)
        val batOk = PermissionHelper.isBatteryUnrestricted(this)
        val admOk = PermissionHelper.isDeviceAdminActive(this)

        permWarningBody.removeAllViews()
        if (usageOk && batOk && admOk) {
            permWarningCard.visibility = View.GONE
            return
        }
        permWarningCard.visibility = View.VISIBLE

        val hdr = TextView(this).apply {
            text = "ध्यान दें: कुछ सुरक्षा अनुमतियाँ बंद हैं"
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.AMBER_DARK)
            setPadding(0, 0, 0, UiKit.dp(this@MainActivity, 6))
        }
        permWarningBody.addView(hdr)

        val btnLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@MainActivity, 6) }

        if (!usageOk) {
            val tv = TextView(this).apply {
                text = "• Usage Access बंद है — पढ़ाई का समय 0h 0m पर अटक जाएगा।"
                textSize = 12f
                setTextColor(UiKit.INK_DARK)
            }
            val btn = UiKit.primaryButton(this, "Usage Access चालू करें").apply {
                textSize = 12.5f
                setOnClickListener {
                    try {
                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    } catch (_: Exception) {
                        PermissionHelper.openAppDetailsSettings(this@MainActivity)
                    }
                }
            }
            permWarningBody.addView(tv)
            permWarningBody.addView(btn, btnLp)
        }
        if (!batOk) {
            val btn = UiKit.softButton(this, "Battery Saver छूट चालू करें").apply {
                textSize = 12f
                setOnClickListener { PermissionHelper.openBatteryUnrestrictedSettings(this@MainActivity) }
            }
            permWarningBody.addView(btn, btnLp)
        }
        if (!admOk) {
            val btn = UiKit.outlineButton(this, "Device Admin सुरक्षा चालू करें", UiKit.ROYAL_BLUE_DEEP).apply {
                textSize = 12f
                background = UiKit.roundedBox(this@MainActivity, Color.WHITE, UiKit.BORDER_BLUE, 14, 1)
                setOnClickListener { PermissionHelper.openDeviceAdminPrompt(this@MainActivity) }
            }
            permWarningBody.addView(btn, btnLp)
        }
    }

    private fun refreshDashboard() {
        refreshPermissionWarning()
        refreshPetAndCoinsUi()
        val studied = UsageHelper.getTodayStudiedMinutes(this, forceRefresh = true)
        val goal = Prefs.getGoalMinutes(this)
        val pct = ((studied.toFloat() / goal.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)

        ringView.setProgressData(studied, goal)

        val debt = Prefs.getHiddenCarryoverMinutes(this)
        val revealed = Prefs.isCarryoverRevealedToday(this)
        if (revealed && debt > 0) {
            val base = Prefs.getBaseGoalMinutes(this)
            carryoverNoteTv.visibility = View.VISIBLE
            carryoverNoteTv.text = "आज: ${base / 60}h ${base % 60}m + कल का बाकी: ${debt / 60}h ${debt % 60}m"
        } else {
            carryoverNoteTv.visibility = View.GONE
        }

        val bonusMin = FocusPetManager.getBonusRemainingMinutes(this)
        when {
            studied >= goal -> {
                statusPillTv.text = "लक्ष्य पूरा • 100%"
                statusPillTv.setTextColor(UiKit.GREEN_OK)
                statusPillTv.background = UiKit.roundedBox(this, UiKit.GREEN_SOFT, Color.TRANSPARENT, 999, 0)
            }
            bonusMin > 0 -> {
                statusPillTv.text = "बोनस फ्री • ${bonusMin}m"
                statusPillTv.setTextColor(UiKit.AMBER_DARK)
                statusPillTv.background = UiKit.roundedBox(this, UiKit.AMBER_SOFT, Color.TRANSPARENT, 999, 0)
            }
            else -> {
                statusPillTv.text = "सक्रिय • $pct% पूरा"
                statusPillTv.setTextColor(UiKit.ROYAL_BLUE_DEEP)
                statusPillTv.background = UiKit.roundedBox(this, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
            }
        }

        val canUpdate = Prefs.canUpdateGoalToday(this)
        val updatedToday = Prefs.wasGoalUpdatedToday(this)
        when {
            canUpdate -> {
                morningBadgeTv.text = "विंडो खुला है (1 बार बदल सकते हैं)"
                morningBadgeTv.setTextColor(UiKit.ROYAL_BLUE_DEEP)
                morningBadgeTv.background = UiKit.roundedBox(this, Color.WHITE, Color.TRANSPARENT, 999, 0)
                morningStatusTv.text = "5 ऑब्जेक्टिव प्रश्न हल करके आज का लक्ष्य सेट करें।"
                btnMorningUpdate.visibility = View.VISIBLE
                btnMorningUpdate.isEnabled = true
            }
            updatedToday -> {
                morningBadgeTv.text = "आज का लक्ष्य लॉक है"
                morningBadgeTv.setTextColor(Color.WHITE)
                morningBadgeTv.background = UiKit.roundedBox(this, Color.parseColor("#3B82F6"), Color.TRANSPARENT, 999, 0)
                morningStatusTv.text = "आज का समय सेट हो चुका है। अब कल सुबह 4:00 बजे नया समय सेट कर सकेंगे।"
                btnMorningUpdate.visibility = View.GONE
            }
            else -> {
                morningBadgeTv.text = "ऑटो 5-घंटा लॉक सक्रिय"
                morningBadgeTv.setTextColor(Color.WHITE)
                morningBadgeTv.background = UiKit.roundedBox(this, Color.parseColor("#3B82F6"), Color.TRANSPARENT, 999, 0)
                morningStatusTv.text = "सुबह 4:00–10:00 के बीच बदलाव न होने से आज का लक्ष्य ऑटोमैटिक लॉक है।"
                btnMorningUpdate.visibility = View.GONE
            }
        }

        renderAppRows(studyAppsHolder, Prefs.getStudyApps(this), true, "कोई पढ़ाई ऐप नहीं")
        renderAppRows(essentialAppsHolder, Prefs.getEssentialApps(this), false, "फ़ोन कॉल और SMS अपने-आप खुले हैं")

        val accOk = if (PermissionHelper.isAccessibilityEnabled(this)) "चालू" else "बंद"
        val usageOk = if (PermissionHelper.hasUsageAccess(this)) "चालू" else "बंद"
        val batOk = if (PermissionHelper.isBatteryUnrestricted(this)) "छूट" else "जाँचें"
        val admOk = if (PermissionHelper.isDeviceAdminActive(this)) "चालू" else "बंद"
        guardBadgeTv.text = "लॉक: $accOk  •  Usage: $usageOk  •  बैटरी: $batOk  •  Admin: $admOk"
    }
}
