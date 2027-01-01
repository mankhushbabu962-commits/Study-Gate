package com.padhai.focusgate

import android.animation.AnimatorSet
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * FocusGate — Clean White & Royal Blue YouTube Shorts & Entertainment Video Blocker Overlay
 * - Embeds the animated buddy avatar right above a directional Speech Bubble (Silent, NO Voice/TTS)
 * - Uses showGeneration + pendingShow + isAttached checks so stale runnables never wedge/flash
 * - Uses 900ms transition dismiss delay so Shorts don't flash on Back without freezing on Home
 */
class ReelBlockOverlayManager(private val ctx: Context) {

    companion object {
        private const val HIDE_OWNER = "reel_lock"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: View? = null
    private var currentMode: YouTubeGuard.Result? = null
    private var inlineAvatar: AvatarVisualView? = null
    private var inlineAnim: AnimatorSet? = null

    private var scoldBubbleTv: TextView? = null
    private var titleTvRef: TextView? = null
    private var descTvRef: TextView? = null
    private var footerTvRef: TextView? = null
    private var activeBackAction: (() -> Unit)? = null
    private var activeHomeAction: (() -> Unit)? = null
    private var pendingDismissRunnable: Runnable? = null
    private var actionInFlight = false

    @Volatile
    var isShowing: Boolean = false
        private set

    @Volatile
    private var pendingShow: Boolean = false

    val isAttachedOrPending: Boolean
        get() = pendingShow || overlayView?.isAttachedToWindow == true

    @Volatile
    private var showGeneration = 0

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    fun show(outcome: YouTubeGuard.EvalOutcome, onBackClicked: () -> Unit, onHomeClicked: () -> Unit) {
        val mode = outcome.result
        val generation = ++showGeneration
        pendingShow = true
        isShowing = true
        runOnMain block@{
            if (generation != showGeneration) return@block
            pendingShow = false
            if (!PermissionHelper.hasOverlayPermission(ctx)) {
                if (overlayView != null) dismissInternal() else isShowing = false
                return@block
            }
            cancelPendingDismiss()
            if (overlayView != null && overlayView?.isAttachedToWindow != true) {
                dismissInternal()
                isShowing = true
            }
            actionInFlight = false
            activeBackAction = onBackClicked
            activeHomeAction = onHomeClicked

            val studied = UsageHelper.getTodayStudiedMinutes(ctx)
            val goal = Prefs.getGoalMinutes(ctx)
            val remaining = (goal - studied).coerceAtLeast(0)
            val isShorts = mode == YouTubeGuard.Result.BLOCK_SHORTS

            // In-place update when already visible -> ZERO flash and no avatar re-decode!
            if (overlayView != null) {
                if (currentMode != mode) {
                    val scoldLabel = if (isShorts) "YouTube Shorts" else "मनोरंजन वीडियो"
                    val scoldText = FocusPetManager.getRandomAngryScold(scoldLabel)
                    scoldBubbleTv?.text = "${FocusPetManager.getCustomName(ctx)}: $scoldText"
                    titleTvRef?.text = if (isShorts) "Shorts और Reels बंद हैं" else "यह पढ़ाई का वीडियो नहीं है"
                    descTvRef?.text = buildDescriptionText(isShorts, outcome.detectedTitle)
                    footerTvRef?.text = "आज के लक्ष्य में ${remaining / 60}h ${remaining % 60}m बाकी हैं"
                    currentMode = mode
                    inlineAvatar?.playMessageMotion(3000L)
                } else {
                    footerTvRef?.text = "आज के लक्ष्य में ${remaining / 60}h ${remaining % 60}m बाकी हैं"
                }
                return@block
            }

            val frame = FrameLayout(ctx).apply {
                isClickable = true
                isFocusable = false
            }

            val bgView = UiKit.makeLightBackdropView(ctx)
            frame.addView(
                bgView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            val rootCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }

            val topBar = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.WHITE)
                setPadding(UiKit.dp(ctx, 20), UiKit.dp(ctx, 16), UiKit.dp(ctx, 20), UiKit.dp(ctx, 14))
            }
            val brandTv = TextView(ctx).apply {
                text = "FocusGate • YouTube गार्ड"
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.ROYAL_BLUE_DARK)
            }
            topBar.addView(brandTv)
            val divider = View(ctx).apply { setBackgroundColor(UiKit.BORDER_SUBTLE) }

            val centerWrap = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(UiKit.dp(ctx, 24), UiKit.dp(ctx, 16), UiKit.dp(ctx, 24), UiKit.dp(ctx, 16))
            }

            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                clipChildren = false
                clipToPadding = false
                background = UiKit.roundedBox(ctx, Color.WHITE, UiKit.BORDER_BLUE, 26, 1)
                elevation = UiKit.dpf(ctx, 8f)
                setPadding(UiKit.dp(ctx, 22), UiKit.dp(ctx, 24), UiKit.dp(ctx, 22), UiKit.dp(ctx, 24))
            }

            val pet = FocusPetManager.getSelectedPet(ctx)
            val scoldLabel = if (isShorts) "YouTube Shorts" else "मनोरंजन वीडियो"
            val scoldText = FocusPetManager.getRandomAngryScold(scoldLabel)

            val avView = AvatarVisualView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 108), UiKit.dp(ctx, 108))
                setAvatar(pet)
            }

            val scoldBubble = TextView(ctx).apply {
                text = "${FocusPetManager.getCustomName(ctx)}: $scoldText"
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
                text = if (isShorts) "Shorts और Reels बंद हैं" else "यह पढ़ाई का वीडियो नहीं है"
                textSize = 19.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.INK_DARK)
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(ctx, 12), 0, UiKit.dp(ctx, 8))
            }

            val tagPill = TextView(ctx).apply {
                text = "केवल पढ़ाई वाले वीडियो"
                textSize = 11.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.ROYAL_BLUE_DEEP)
                background = UiKit.roundedBox(ctx, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 999, 0)
                setPadding(UiKit.dp(ctx, 14), UiKit.dp(ctx, 5), UiKit.dp(ctx, 14), UiKit.dp(ctx, 5))
            }

            val descTv = TextView(ctx).apply {
                text = buildDescriptionText(isShorts, outcome.detectedTitle)
                textSize = 12.5f
                setTextColor(UiKit.INK_MUTED)
                gravity = Gravity.CENTER
                setLineSpacing(UiKit.dpf(ctx, 2f), 1.1f)
                setPadding(0, UiKit.dp(ctx, 10), 0, UiKit.dp(ctx, 18))
            }

            val backBtn = UiKit.primaryButton(ctx, "पढ़ाई पर वापस जाएँ").apply {
                setOnClickListener {
                    if (actionInFlight) return@setOnClickListener
                    actionInFlight = true
                    activeBackAction?.invoke()
                    scheduleDismissAfterTransition(900L)
                }
            }

            val homeBtn = UiKit.outlineButton(ctx, "होम स्क्रीन पर जाएँ", UiKit.INK_DARK).apply {
                setOnClickListener {
                    if (actionInFlight) return@setOnClickListener
                    actionInFlight = true
                    activeHomeAction?.invoke()
                    scheduleDismissAfterTransition(900L)
                }
            }

            val btnLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiKit.dp(ctx, 10) }

            card.addView(avView)
            card.addView(scoldBubble)
            card.addView(titleTv)
            card.addView(tagPill)
            card.addView(descTv)
            card.addView(
                backBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            card.addView(homeBtn, btnLp)

            centerWrap.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            val footerTv = TextView(ctx).apply {
                text = "आज के लक्ष्य में ${remaining / 60}h ${remaining % 60}m बाकी हैं"
                textSize = 12f
                setTextColor(UiKit.INK_MUTED)
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(ctx, 8), 0, UiKit.dp(ctx, 20))
            }

            rootCol.addView(
                topBar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            rootCol.addView(
                divider,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    UiKit.dp(ctx, 1)
                )
            )
            rootCol.addView(
                centerWrap,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )
            rootCol.addView(footerTv)

            UiKit.applySafeSystemInsets(rootCol)
            frame.addView(
                rootCol,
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
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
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
                wm.addView(frame, params)
                overlayView = frame
                inlineAvatar = avView
                inlineAnim = FocusPetManager.applyStateAnimation(avView, FocusPetManager.MOOD_ANGRY)
                avView.playMessageMotion(3000L)
                scoldBubbleTv = scoldBubble
                titleTvRef = titleTv
                descTvRef = descTv
                footerTvRef = footerTv
                currentMode = mode
                isShowing = true
            } catch (_: Exception) {
                avView.release()
                FloatingPetOverlayManager.setTemporarilyHidden(HIDE_OWNER, false)
                overlayView = null
                inlineAvatar = null
                inlineAnim = null
                scoldBubbleTv = null
                titleTvRef = null
                descTvRef = null
                footerTvRef = null
                currentMode = null
                isShowing = false
            }
        }
    }

    private fun buildDescriptionText(isShorts: Boolean, detectedTitle: String): String {
        val coreMsg = if (isShorts) {
            "पढ़ाई के समय Shorts और मनोरंजन वीडियो लॉक हैं। अपना पढ़ाई वाला वीडियो खोलकर लक्ष्य पूरा करें।"
        } else {
            "YouTube पर केवल पढ़ाई से जुड़े वीडियो ही चलेंगे। वापस जाकर अपना सिलेबस या विषय सर्च करें।"
        }
        return if (!isShorts && detectedTitle.isNotBlank()) {
            "“$detectedTitle”\n\n$coreMsg"
        } else {
            coreMsg
        }
    }

    private fun scheduleDismissAfterTransition(delayMs: Long) {
        cancelPendingDismiss()
        val generation = showGeneration
        val r = Runnable {
            pendingDismissRunnable = null
            if (generation == showGeneration) dismissInternal()
        }
        pendingDismissRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun cancelPendingDismiss() {
        pendingDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingDismissRunnable = null
    }

    fun dismiss() {
        showGeneration++
        pendingShow = false
        isShowing = false
        runOnMain { dismissInternal() }
    }

    private fun dismissInternal() {
        cancelPendingDismiss()
        actionInFlight = false
        inlineAnim?.cancel()
        inlineAnim = null
        inlineAvatar?.release()
        inlineAvatar = null
        val v = overlayView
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
        overlayView = null
        scoldBubbleTv = null
        titleTvRef = null
        descTvRef = null
        footerTvRef = null
        activeBackAction = null
        activeHomeAction = null
        currentMode = null
        isShowing = false
        pendingShow = false
        FloatingPetOverlayManager.setTemporarilyHidden(HIDE_OWNER, false)
    }
}
