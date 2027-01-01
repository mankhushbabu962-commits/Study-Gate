package com.padhai.focusgate

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * FocusGate — Double-Buffered Zero-Flash Ultra-HD Animated Avatar View (Silent / No Audio)
 *
 * Uses two stacked ImageViews (idleIv + talkIv) preloaded once per avatar:
 * - Zero removeView / addView flicker when switching between idle and animated states
 * - Hardware-accelerated AnimatedImageDrawable (384px RGBA animated WebP) on Android 9+ (API 28+)
 * - Preserves animated drawable across window detach/reattach during overlay drag
 * - Plays silent visual motion synced to on-screen speech bubble messages (no TTS/voice)
 * - Clean bounce fallback on Android 7-8 (API 24-27)
 */
class AvatarVisualView(context: Context) : FrameLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val idleIv: ImageView
    private val talkIv: ImageView

    private var loadedPetId: String? = null
    private var animDecodeFailedPetId: String? = null
    private var talkAnimDrawable: AnimatedImageDrawable? = null
    private var legacyTalkAnim: AnimatorSet? = null

    @Volatile
    private var isCurrentlyTalking: Boolean = false

    @Volatile
    private var isReleased: Boolean = false

    private var resetPulseRunnable: Runnable? = null

    init {
        clipChildren = false
        clipToPadding = false

        val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER)

        idleIv = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = false
            alpha = 1f
            visibility = View.VISIBLE
        }
        talkIv = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = false
            alpha = 0f
            visibility = View.INVISIBLE
        }

        addView(idleIv, lp)
        addView(talkIv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
    }

    fun setAvatar(pet: FocusPetManager.PetBuddy) {
        isReleased = false
        val needsAnimReload = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            talkAnimDrawable == null &&
            animDecodeFailedPetId != pet.id
        if (loadedPetId == pet.id && !needsAnimReload) {
            if (isCurrentlyTalking) {
                mainHandler.post {
                    if (!isReleased) applyTalkingVisual(isCurrentlyTalking)
                }
            }
            return
        }
        loadedPetId = pet.id
        animDecodeFailedPetId = null

        stopAndClearTalkDrawable()
        idleIv.setImageResource(pet.drawableRes)
        idleIv.alpha = 1f
        idleIv.visibility = View.VISIBLE

        talkIv.alpha = 0f
        talkIv.visibility = View.INVISIBLE
        talkIv.setImageDrawable(null)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val src = ImageDecoder.createSource(resources, pet.talkRawRes)
                val drawable = ImageDecoder.decodeDrawable(src)
                if (drawable is AnimatedImageDrawable) {
                    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    drawable.stop()
                    talkAnimDrawable = drawable
                    talkIv.setImageDrawable(drawable)
                } else {
                    animDecodeFailedPetId = pet.id
                }
            } catch (_: Exception) {
                talkAnimDrawable = null
                animDecodeFailedPetId = pet.id
            }
        }

        if (isCurrentlyTalking) {
            applyTalkingVisual(true)
        }
    }

    fun setTalking(speaking: Boolean) {
        if (isReleased) return
        if (isCurrentlyTalking == speaking) return
        isCurrentlyTalking = speaking
        mainHandler.post {
            if (isReleased || isCurrentlyTalking != speaking) return@post
            applyTalkingVisual(speaking)
        }
    }

    private fun applyTalkingVisual(speaking: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val anim = talkAnimDrawable
            if (anim != null) {
                if (speaking) {
                    talkIv.visibility = View.VISIBLE
                    talkIv.alpha = 1f
                    idleIv.alpha = 0f
                    if (!anim.isRunning) anim.start()
                } else {
                    if (anim.isRunning) anim.stop()
                    talkIv.alpha = 0f
                    talkIv.visibility = View.INVISIBLE
                    idleIv.alpha = 1f
                    idleIv.visibility = View.VISIBLE
                }
                return
            }
        }

        // Fallback for API 24-27 (Android 7-8) or if WebP animated decode failed
        legacyTalkAnim?.cancel()
        legacyTalkAnim = null
        talkIv.alpha = 0f
        talkIv.visibility = View.INVISIBLE
        idleIv.alpha = 1f
        idleIv.visibility = View.VISIBLE
        if (speaking) {
            val bobY = ObjectAnimator.ofFloat(idleIv, "scaleY", 1f, 1.07f, 0.96f, 1f).apply {
                duration = 280L
                repeatCount = ValueAnimator.INFINITE
            }
            val bobX = ObjectAnimator.ofFloat(idleIv, "scaleX", 1f, 0.97f, 1.04f, 1f).apply {
                duration = 280L
                repeatCount = ValueAnimator.INFINITE
            }
            legacyTalkAnim = AnimatorSet().apply {
                playTogether(bobY, bobX)
                start()
            }
        } else {
            idleIv.scaleX = 1f
            idleIv.scaleY = 1f
        }
    }

    /** Plays silent animated WebP motion briefly when a new speech bubble message appears */
    fun playMessageMotion(durationMs: Long = 2600L) {
        mainHandler.post {
            if (isReleased) return@post
            resetPulseRunnable?.let { mainHandler.removeCallbacks(it) }
            isCurrentlyTalking = true
            applyTalkingVisual(true)
            val r = Runnable {
                resetPulseRunnable = null
                if (!isReleased) {
                    isCurrentlyTalking = false
                    applyTalkingVisual(false)
                }
            }
            resetPulseRunnable = r
            mainHandler.postDelayed(r, durationMs.coerceIn(600L, 6000L))
        }
    }

    private fun pauseTalkAnimationOnly() {
        legacyTalkAnim?.cancel()
        legacyTalkAnim = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                talkAnimDrawable?.stop()
            } catch (_: Exception) {
            }
        }
        resetPulseRunnable?.let { mainHandler.removeCallbacks(it) }
        resetPulseRunnable = null
        animate().cancel()
        scaleX = 1f
        scaleY = 1f
        idleIv.scaleX = 1f
        idleIv.scaleY = 1f
    }

    private fun stopAndClearTalkDrawable() {
        pauseTalkAnimationOnly()
        talkAnimDrawable = null
    }

    fun release() {
        isReleased = true
        isCurrentlyTalking = false
        loadedPetId = null
        animDecodeFailedPetId = null
        mainHandler.removeCallbacksAndMessages(null)
        resetPulseRunnable = null
        stopAndClearTalkDrawable()
        talkIv.setImageDrawable(null)
        idleIv.setImageDrawable(null)
        talkIv.alpha = 0f
        talkIv.visibility = View.INVISIBLE
        idleIv.alpha = 1f
        idleIv.visibility = View.VISIBLE
        scaleX = 1f
        scaleY = 1f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isReleased && isCurrentlyTalking) {
            applyTalkingVisual(true)
        }
    }

    override fun onDetachedFromWindow() {
        // Pause without destroying talkAnimDrawable / loadedPetId so reparenting preserves lip-sync
        pauseTalkAnimationOnly()
        super.onDetachedFromWindow()
    }
}
