package com.padhai.focusgate

import android.animation.AnimatorSet
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Draggable Floating Study Buddy Overlay (Silent — Speech Bubble Mode, Zero Voice/TTS):
 * - NEVER destroys and re-adds the overlay window when updating mood/message -> 100% ZERO FLASH!
 * - Shows a crisp directional speech bubble (TailSide.LEFT / RIGHT) right beside the character
 * - Clean White & Royal Blue (#1D4ED8) styling (or red warning styling when angry)
 * - Uses owner-tagged setTemporarilyHidden() so overlapping AppLock & ReelLock overlays never unhide early
 */
object FloatingPetOverlayManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var rootRow: LinearLayout? = null
    private var bubbleBox: LinearLayout? = null
    private var nameTagTv: TextView? = null
    private var msgTv: TextView? = null
    private var avatarView: AvatarVisualView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var activeAnim: AnimatorSet? = null
    private var hideBubbleRunnable: Runnable? = null
    private var isDragging = false
    private val hiddenOwners = mutableSetOf<String>()

    private var petAnchorX: Int = 0
    private var petAnchorY: Int = 0
    private var isBubbleOnLeftOfPet: Boolean = true
    private var lastBubbleAngry: Boolean = false

    @Volatile
    var isShowing: Boolean = false
        private set

    private fun getScreenBounds(windowManager: WindowManager, appCtx: Context): Pair<Int, Int> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val b = windowManager.currentWindowMetrics.bounds
                b.width().coerceAtLeast(720) to b.height().coerceAtLeast(1200)
            } else {
                val dm = appCtx.resources.displayMetrics
                dm.widthPixels.coerceAtLeast(720) to dm.heightPixels.coerceAtLeast(1200)
            }
        } catch (_: Exception) {
            val dm = appCtx.resources.displayMetrics
            dm.widthPixels.coerceAtLeast(720) to dm.heightPixels.coerceAtLeast(1200)
        }
    }

    fun showPersistentPet(ctx: Context, showGreetingBubble: Boolean = false) {
        val appCtx = ctx.applicationContext
        if (!FocusPetManager.isFloatingBuddyEnabled(appCtx)) {
            dismiss()
            return
        }
        val msg = if (showGreetingBubble) FocusPetManager.getSpeechBubble(appCtx) else null
        showOrUpdateInternal(appCtx, FocusPetManager.getMood(appCtx), msg, 4500L)
    }

    fun showCornerBubble(
        ctx: Context,
        mood: Int,
        message: String,
        durationMs: Long = 5200L,
        @Suppress("UNUSED_PARAMETER") bringToFront: Boolean = false
    ) {
        val appCtx = ctx.applicationContext
        if (!FocusPetManager.isFloatingBuddyEnabled(appCtx)) return
        showOrUpdateInternal(appCtx, mood, message, durationMs)
    }

    /** Hides/restores floating pet cleanly via owner tags and visibility -> ZERO FLASH, no premature unhide */
    fun setTemporarilyHidden(owner: String, hidden: Boolean) {
        val update = Runnable {
            if (hidden) {
                hiddenOwners.add(owner)
            } else {
                hiddenOwners.remove(owner)
            }
            rootRow?.visibility = if (hiddenOwners.isNotEmpty()) View.INVISIBLE else View.VISIBLE
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            update.run()
        } else {
            mainHandler.post(update)
        }
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        setTemporarilyHidden("default", hidden)
    }

    fun refreshAppearance(ctx: Context) {
        val appCtx = ctx.applicationContext
        mainHandler.post {
            if (!FocusPetManager.isFloatingBuddyEnabled(appCtx)) {
                dismissInternal()
                return@post
            }
            if (rootRow != null) {
                val pet = FocusPetManager.getSelectedPet(appCtx)
                val mood = FocusPetManager.getMood(appCtx)
                avatarView?.setAvatar(pet)
                val buddyName = FocusPetManager.getCustomName(appCtx)
                val isAngry = mood == FocusPetManager.MOOD_ANGRY
                lastBubbleAngry = isAngry
                nameTagTv?.text = if (isAngry) "$buddyName (गुस्सा)" else buddyName
                nameTagTv?.setTextColor(if (isAngry) UiKit.RED_WARN else UiKit.ROYAL_BLUE)
                applyBubbleBackground(appCtx, isAngry)
                activeAnim?.cancel()
                avatarView?.let { activeAnim = FocusPetManager.applyStateAnimation(it, mood) }
            }
        }
    }

    private fun applyBubbleBackground(appCtx: Context, isAngry: Boolean) {
        val bBox = bubbleBox ?: return
        val tail = if (isBubbleOnLeftOfPet) {
            SpeechBubbleDrawable.TailSide.RIGHT
        } else {
            SpeechBubbleDrawable.TailSide.LEFT
        }
        bBox.background = UiKit.speechBubbleDrawable(
            ctx = appCtx,
            fillColor = if (isAngry) UiKit.RED_SOFT else Color.WHITE,
            strokeColor = if (isAngry) UiKit.RED_WARN else UiKit.ROYAL_BLUE,
            tailSide = tail,
            radiusDp = 16,
            strokeDp = 1.6f
        )
        val padH = UiKit.dp(appCtx, 12)
        val padV = UiKit.dp(appCtx, 9)
        val tailPad = UiKit.dp(appCtx, 9)
        if (tail == SpeechBubbleDrawable.TailSide.RIGHT) {
            bBox.setPadding(padH, padV, padH + tailPad, padV)
        } else {
            bBox.setPadding(padH + tailPad, padV, padH, padV)
        }
    }

    private fun computeBubbleShiftPx(appCtx: Context): Int {
        return UiKit.dp(appCtx, 224)
    }

    private fun computePetOuterPx(appCtx: Context): Int {
        // petSize (78dp) + padding start/end (8dp + 8dp) = 94dp
        return UiKit.dp(appCtx, 94)
    }

    private fun computeWindowLayoutForCurrentState(
        windowManager: WindowManager,
        appCtx: Context,
        bubbleVisible: Boolean
    ): Pair<Int, Int> {
        val (screenW, screenH) = getScreenBounds(windowManager, appCtx)
        val petOuterW = computePetOuterPx(appCtx)
        val petOuterH = computePetOuterPx(appCtx)
        val minY = UiKit.dp(appCtx, 36)
        val maxY = (screenH - petOuterH - UiKit.dp(appCtx, 40)).coerceAtLeast(minY)

        petAnchorX = petAnchorX.coerceIn(0, (screenW - petOuterW).coerceAtLeast(0))
        petAnchorY = petAnchorY.coerceIn(minY, maxY)

        val winX = if (!bubbleVisible) {
            petAnchorX
        } else {
            val totalW = petOuterW + computeBubbleShiftPx(appCtx)
            if (isBubbleOnLeftOfPet) {
                (petAnchorX - computeBubbleShiftPx(appCtx)).coerceIn(0, (screenW - totalW).coerceAtLeast(0))
            } else {
                petAnchorX.coerceIn(0, (screenW - totalW).coerceAtLeast(0))
            }
        }
        return winX to petAnchorY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOrUpdateInternal(
        appCtx: Context,
        mood: Int,
        message: String?,
        durationMs: Long
    ) {
        mainHandler.post {
            if (!PermissionHelper.hasOverlayPermission(appCtx)) {
                if (rootRow != null) dismissInternal()
                return@post
            }
            val windowManager = wm ?: (appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).also { wm = it }

            val (screenW, screenH) = getScreenBounds(windowManager, appCtx)
            val petSize = UiKit.dp(appCtx, 78)
            val pad = UiKit.dp(appCtx, 8)
            val petOuterPx = computePetOuterPx(appCtx)

            if (rootRow == null) {
                val row = LinearLayout(appCtx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    clipChildren = false
                    clipToPadding = false
                    setPadding(pad, pad, pad, pad)
                    visibility = if (hiddenOwners.isNotEmpty()) View.INVISIBLE else View.VISIBLE
                }

                val bBox = LinearLayout(appCtx).apply {
                    orientation = LinearLayout.VERTICAL
                    elevation = UiKit.dpf(appCtx, 6f)
                    layoutParams = LinearLayout.LayoutParams(
                        UiKit.dp(appCtx, 212),
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = UiKit.dp(appCtx, 4)
                        marginStart = UiKit.dp(appCtx, 4)
                    }
                    visibility = View.GONE
                }

                val nTag = TextView(appCtx).apply {
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                }
                val mTv = TextView(appCtx).apply {
                    textSize = 12f
                    setTextColor(UiKit.INK_DARK)
                    setLineSpacing(UiKit.dpf(appCtx, 1.5f), 1.08f)
                    setPadding(0, UiKit.dp(appCtx, 2), 0, 0)
                }
                bBox.addView(nTag)
                bBox.addView(mTv)

                val pView = AvatarVisualView(appCtx).apply {
                    layoutParams = LinearLayout.LayoutParams(petSize, petSize)
                }

                val savedPos = FocusPetManager.getSavedPetPosition(appCtx)
                petAnchorX = (savedPos?.first ?: (screenW - petOuterPx - UiKit.dp(appCtx, 10)))
                    .coerceIn(0, (screenW - petOuterPx).coerceAtLeast(0))
                petAnchorY = (savedPos?.second ?: (screenH - petOuterPx - UiKit.dp(appCtx, 140)))
                    .coerceIn(UiKit.dp(appCtx, 42), (screenH - petOuterPx - UiKit.dp(appCtx, 48)).coerceAtLeast(100))
                isBubbleOnLeftOfPet = petAnchorX >= (screenW / 2)

                val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    windowType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = petAnchorX
                    y = petAnchorY
                }

                val dragSlop = UiKit.dp(appCtx, 10)
                var initialWinX = 0
                var initialWinY = 0
                var initialTouchX = 0f
                var initialTouchY = 0f
                var moved = false

                row.setOnTouchListener { v, event ->
                    if (hiddenOwners.isNotEmpty()) return@setOnTouchListener false
                    val lp = layoutParams ?: return@setOnTouchListener false
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            initialWinX = lp.x
                            initialWinY = lp.y
                            initialTouchX = event.rawX
                            initialTouchY = event.rawY
                            moved = false
                            isDragging = false
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = (event.rawX - initialTouchX).toInt()
                            val dy = (event.rawY - initialTouchY).toInt()
                            if (!moved && (abs(dx) > dragSlop || abs(dy) > dragSlop)) {
                                moved = true
                                isDragging = true
                            }
                            if (moved) {
                                val vw = v.width.coerceAtLeast(petOuterPx)
                                val vh = v.height.coerceAtLeast(petOuterPx)
                                val (curW, curH) = getScreenBounds(windowManager, appCtx)
                                val maxX = (curW - vw).coerceAtLeast(0)
                                val minY = UiKit.dp(appCtx, 28)
                                val maxY = (curH - vh - UiKit.dp(appCtx, 24)).coerceAtLeast(minY)
                                lp.x = (initialWinX + dx).coerceIn(0, maxX)
                                lp.y = (initialWinY + dy).coerceIn(minY, maxY)
                                try {
                                    windowManager.updateViewLayout(v, lp)
                                } catch (_: Exception) {
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            if (moved) {
                                isDragging = false
                                val (curW, _) = getScreenBounds(windowManager, appCtx)
                                val bVisible = bubbleBox?.visibility == View.VISIBLE
                                val computedPetX = if (bVisible && isBubbleOnLeftOfPet) {
                                    lp.x + computeBubbleShiftPx(appCtx)
                                } else {
                                    lp.x
                                }
                                petAnchorX = computedPetX.coerceIn(0, (curW - petOuterPx).coerceAtLeast(0))
                                petAnchorY = lp.y
                                isBubbleOnLeftOfPet = petAnchorX >= (curW / 2)
                                FocusPetManager.savePetPosition(appCtx, petAnchorX, petAnchorY)
                                reorderChildrenForSide()
                                applyBubbleBackground(appCtx, lastBubbleAngry)
                                val (fixedX, fixedY) = computeWindowLayoutForCurrentState(windowManager, appCtx, bVisible)
                                lp.x = fixedX
                                lp.y = fixedY
                                try {
                                    windowManager.updateViewLayout(v, lp)
                                } catch (_: Exception) {
                                }
                            } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                                BlockerAccessibilityService.dismissActiveBlockOverlays()
                                try {
                                    val intent = Intent(appCtx, MainActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                        putExtra("open_buddy_chat", true)
                                    }
                                    appCtx.startActivity(intent)
                                } catch (_: Exception) {
                                }
                            }
                            true
                        }
                        else -> false
                    }
                }

                if (isBubbleOnLeftOfPet) {
                    row.addView(bBox)
                    row.addView(pView)
                } else {
                    row.addView(pView)
                    row.addView(bBox)
                }

                try {
                    windowManager.addView(row, params)
                    rootRow = row
                    bubbleBox = bBox
                    nameTagTv = nTag
                    msgTv = mTv
                    avatarView = pView
                    layoutParams = params
                    isShowing = true
                } catch (_: Exception) {
                    pView.release()
                    rootRow = null
                    bubbleBox = null
                    nameTagTv = null
                    msgTv = null
                    avatarView = null
                    layoutParams = null
                    isShowing = false
                    return@post
                }
            }

            // Update content & animation IN PLACE (ZERO flicker!)
            val pet = FocusPetManager.getSelectedPet(appCtx)
            val isAngry = mood == FocusPetManager.MOOD_ANGRY
            lastBubbleAngry = isAngry
            avatarView?.setAvatar(pet)
            activeAnim?.cancel()
            avatarView?.let { activeAnim = FocusPetManager.applyStateAnimation(it, mood) }

            hideBubbleRunnable?.let { mainHandler.removeCallbacks(it) }
            hideBubbleRunnable = null

            val bBox = bubbleBox
            val row = rootRow
            val lp = layoutParams
            if (!message.isNullOrBlank() && bBox != null && row != null && lp != null) {
                isBubbleOnLeftOfPet = petAnchorX >= (screenW / 2)
                reorderChildrenForSide()
                applyBubbleBackground(appCtx, isAngry)

                val buddyName = FocusPetManager.getCustomName(appCtx)
                nameTagTv?.text = if (isAngry) "$buddyName (गुस्सा)" else buddyName
                nameTagTv?.setTextColor(if (isAngry) UiKit.RED_WARN else UiKit.ROYAL_BLUE)
                msgTv?.text = message
                bBox.visibility = View.VISIBLE
                bBox.alpha = 0f
                bBox.scaleX = 0.92f
                bBox.scaleY = 0.92f
                bBox.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180L).start()

                avatarView?.playMessageMotion(durationMs.coerceAtMost(3000L))

                val (winX, winY) = computeWindowLayoutForCurrentState(windowManager, appCtx, bubbleVisible = true)
                if (lp.x != winX || lp.y != winY) {
                    lp.x = winX
                    lp.y = winY
                    try {
                        windowManager.updateViewLayout(row, lp)
                    } catch (_: Exception) {
                    }
                }

                val r = object : Runnable {
                    override fun run() {
                        if (isDragging) {
                            mainHandler.postDelayed(this, 1500L)
                            return
                        }
                        hideBubbleRunnable = null
                        bubbleBox?.visibility = View.GONE
                        val curRow = rootRow
                        val curLp = layoutParams
                        val curWm = wm
                        if (curRow != null && curLp != null && curWm != null) {
                            val (restoredX, restoredY) = computeWindowLayoutForCurrentState(curWm, appCtx, bubbleVisible = false)
                            if (curLp.x != restoredX || curLp.y != restoredY) {
                                curLp.x = restoredX
                                curLp.y = restoredY
                                try {
                                    curWm.updateViewLayout(curRow, curLp)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
                hideBubbleRunnable = r
                mainHandler.postDelayed(r, durationMs)
            } else if (bBox != null && row != null && lp != null) {
                bBox.visibility = View.GONE
                val (restoredX, restoredY) = computeWindowLayoutForCurrentState(windowManager, appCtx, bubbleVisible = false)
                if (lp.x != restoredX || lp.y != restoredY) {
                    lp.x = restoredX
                    lp.y = restoredY
                    try {
                        windowManager.updateViewLayout(row, lp)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    /** Moves ONLY bubbleBox around avatarView so AvatarVisualView is NEVER detached from the window! */
    private fun reorderChildrenForSide() {
        val row = rootRow ?: return
        val bBox = bubbleBox ?: return
        val pView = avatarView ?: return
        val wantPetFirst = !isBubbleOnLeftOfPet
        val currentlyPetFirst = row.childCount > 0 && row.getChildAt(0) === pView
        if (wantPetFirst != currentlyPetFirst) {
            row.removeView(bBox)
            if (wantPetFirst) {
                row.addView(bBox)
            } else {
                row.addView(bBox, 0)
            }
        }
    }

    fun dismiss() {
        mainHandler.post { dismissInternal() }
    }

    private fun dismissInternal() {
        hideBubbleRunnable?.let { mainHandler.removeCallbacks(it) }
        hideBubbleRunnable = null
        activeAnim?.cancel()
        activeAnim = null
        avatarView?.release()
        val v = rootRow
        val windowManager = wm
        if (v != null && windowManager != null) {
            try {
                windowManager.removeViewImmediate(v)
            } catch (_: Exception) {
                try {
                    windowManager.removeView(v)
                } catch (_: Exception) {
                }
            }
        }
        rootRow = null
        bubbleBox = null
        nameTagTv = null
        msgTv = null
        avatarView = null
        layoutParams = null
        isShowing = false
        isDragging = false
        hiddenOwners.clear()
    }
}
