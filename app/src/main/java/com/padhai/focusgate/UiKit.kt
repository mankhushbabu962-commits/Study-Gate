package com.padhai.focusgate

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout

/**
 * FocusGate Clean White & Royal Blue Design System:
 * Crisp #F8FAFC white backdrop, pure #FFFFFF elevated cards, #1D4ED8 royal blue primary buttons
 * and featured cards, #DBEAFE / #EFF6FF soft royal-blue pills & tints, #0F172A ink.
 */
object UiKit {
    val BG_WHITE = Color.parseColor("#F8FAFC")
    val BG_SCREEN = Color.parseColor("#F8FAFC")
    val BG_SURFACE_SOFT = Color.parseColor("#EFF6FF")
    val CARD_WHITE = Color.parseColor("#FFFFFF")
    val CARD_TINT = Color.parseColor("#EFF6FF")

    val ROYAL_BLUE = Color.parseColor("#1D4ED8")
    val ROYAL_BLUE_DEEP = Color.parseColor("#1E40AF")
    val ROYAL_BLUE_DARK = Color.parseColor("#1E3A8A")
    val ROYAL_BLUE_BRIGHT = Color.parseColor("#3B82F6")
    val ROYAL_BLUE_SOFT = Color.parseColor("#DBEAFE")
    val ROYAL_BLUE_SOFT_ALT = Color.parseColor("#EFF6FF")

    val GREEN_OK = Color.parseColor("#047857")
    val GREEN_SOFT = Color.parseColor("#ECFDF5")
    val AMBER_DARK = Color.parseColor("#B45309")
    val AMBER_SOFT = Color.parseColor("#FEF3C7")
    val AMBER_BTN = Color.parseColor("#D97706")
    val RED_WARN = Color.parseColor("#DC2626")
    val RED_SOFT = Color.parseColor("#FEF2F2")

    val INK_DARK = Color.parseColor("#0F172A")
    val INK_BODY = Color.parseColor("#334155")
    val INK_MUTED = Color.parseColor("#64748B")
    val BORDER_LIGHT = Color.parseColor("#E2E8F0")
    val BORDER_BLUE = Color.parseColor("#BFDBFE")
    val BORDER_SUBTLE = Color.parseColor("#E2E8F0")

    val LOCK_BG_TOP = Color.parseColor("#FFFFFF")
    val LOCK_BG_BOT = Color.parseColor("#F8FAFC")
    val LOCK_CIRCLE = Color.parseColor("#DBEAFE")

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
    fun dpf(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    fun roundedBox(
        ctx: Context,
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        radiusDp: Int = 18,
        strokeDp: Int = 1
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(fillColor)
            if (strokeColor != Color.TRANSPARENT) {
                setStroke(dp(ctx, strokeDp), strokeColor)
            }
        }
    }

    fun gradientBox(
        ctx: Context,
        startColor: Int,
        endColor: Int,
        radiusDp: Int = 20,
        strokeColor: Int = Color.TRANSPARENT,
        strokeDp: Int = 0
    ): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(startColor, endColor)
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            if (strokeColor != Color.TRANSPARENT && strokeDp > 0) {
                setStroke(dp(ctx, strokeDp), strokeColor)
            }
        }
    }

    fun makeCard(ctx: Context, padDp: Int = 16, tinted: Boolean = false): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox(
                ctx,
                if (tinted) CARD_TINT else CARD_WHITE,
                if (tinted) BORDER_BLUE else BORDER_LIGHT,
                20,
                1
            )
            elevation = if (tinted) dpf(ctx, 1f) else dpf(ctx, 2.5f)
            val p = dp(ctx, padDp)
            setPadding(p, p, p, p)
        }
    }

    fun makeRoyalCard(ctx: Context, padDp: Int = 16): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = gradientBox(ctx, ROYAL_BLUE, ROYAL_BLUE_DEEP, 22)
            elevation = dpf(ctx, 4f)
            val p = dp(ctx, padDp)
            setPadding(p, p, p, p)
        }
    }

    fun makeChip(ctx: Context, label: String, hasDot: Boolean = true, bgColor: Int = CARD_WHITE): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox(ctx, bgColor, BORDER_BLUE, 999, 1)
            setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6))
            if (hasDot) {
                val dot = View(ctx).apply {
                    background = roundedBox(ctx, ROYAL_BLUE, Color.TRANSPARENT, 999, 0)
                    layoutParams = LinearLayout.LayoutParams(dp(ctx, 7), dp(ctx, 7)).apply {
                        rightMargin = dp(ctx, 6)
                    }
                }
                addView(dot)
            }
            val tv = android.widget.TextView(ctx).apply {
                text = label
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(INK_DARK)
                maxLines = 1
            }
            addView(tv)
        }
    }

    fun primaryButton(ctx: Context, label: String): Button {
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBox(ctx, ROYAL_BLUE, Color.TRANSPARENT, 16, 0)
            stateListAnimator = null
            elevation = dpf(ctx, 2f)
            val ph = dp(ctx, 18)
            val pv = dp(ctx, 13)
            setPadding(ph, pv, ph, pv)
        }
    }

    fun whiteOnBlueButton(ctx: Context, label: String): Button {
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ROYAL_BLUE)
            background = roundedBox(ctx, Color.WHITE, Color.TRANSPARENT, 14, 0)
            stateListAnimator = null
            elevation = 0f
            val ph = dp(ctx, 16)
            val pv = dp(ctx, 11)
            setPadding(ph, pv, ph, pv)
        }
    }

    fun softButton(ctx: Context, label: String): Button {
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ROYAL_BLUE_DEEP)
            background = roundedBox(ctx, ROYAL_BLUE_SOFT, Color.TRANSPARENT, 14, 0)
            stateListAnimator = null
            elevation = 0f
            val ph = dp(ctx, 14)
            val pv = dp(ctx, 11)
            setPadding(ph, pv, ph, pv)
        }
    }

    fun outlineButton(ctx: Context, label: String, textColor: Int = INK_DARK): Button {
        return Button(ctx).apply {
            text = label
            isAllCaps = false
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(textColor)
            background = roundedBox(ctx, CARD_WHITE, BORDER_LIGHT, 14, 1)
            stateListAnimator = null
            elevation = 0f
            val ph = dp(ctx, 14)
            val pv = dp(ctx, 11)
            setPadding(ph, pv, ph, pv)
        }
    }

    fun speechBubbleDrawable(
        ctx: Context,
        fillColor: Int = CARD_WHITE,
        strokeColor: Int = ROYAL_BLUE,
        tailSide: SpeechBubbleDrawable.TailSide = SpeechBubbleDrawable.TailSide.LEFT,
        radiusDp: Int = 16,
        strokeDp: Float = 1.6f
    ): SpeechBubbleDrawable {
        return SpeechBubbleDrawable(
            fillColor = fillColor,
            strokeColor = strokeColor,
            tailSide = tailSide,
            cornerRadiusPx = dpf(ctx, radiusDp.toFloat()),
            strokeWidthPx = dpf(ctx, strokeDp),
            tailSizePx = dpf(ctx, 9f)
        )
    }

    fun makeLightBackdropView(ctx: Context): View {
        return SoftBlueBackdropView(ctx)
    }

    fun applySafeSystemInsets(
        view: View,
        extraLeftDp: Int = 0,
        extraTopDp: Int = 0,
        extraRightDp: Int = 0,
        extraBottomDp: Int = 0
    ) {
        val el = dp(view.context, extraLeftDp)
        val et = dp(view.context, extraTopDp)
        val er = dp(view.context, extraRightDp)
        val eb = dp(view.context, extraBottomDp)
        view.setOnApplyWindowInsetsListener { v, insets ->
            val left: Int
            val top: Int
            val right: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val safe = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                left = safe.left
                top = safe.top
                right = safe.right
                bottom = safe.bottom
            } else {
                @Suppress("DEPRECATION")
                val sysLeft = insets.systemWindowInsetLeft
                @Suppress("DEPRECATION")
                val sysTop = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                val sysRight = insets.systemWindowInsetRight
                @Suppress("DEPRECATION")
                val sysBottom = insets.systemWindowInsetBottom
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val cut = insets.displayCutout
                    left = maxOf(sysLeft, cut?.safeInsetLeft ?: 0)
                    top = maxOf(sysTop, cut?.safeInsetTop ?: 0)
                    right = maxOf(sysRight, cut?.safeInsetRight ?: 0)
                    bottom = maxOf(sysBottom, cut?.safeInsetBottom ?: 0)
                } else {
                    left = sysLeft
                    top = sysTop
                    right = sysRight
                    bottom = sysBottom
                }
            }
            v.setPadding(el + left, et + top, er + right, eb + bottom)
            insets
        }
        view.requestApplyInsets()
    }
}

/**
 * Crisp comic-style Speech Bubble drawable with a directional pointer tail aimed at the buddy avatar.
 */
class SpeechBubbleDrawable(
    private val fillColor: Int,
    private val strokeColor: Int,
    private val tailSide: TailSide,
    private val cornerRadiusPx: Float,
    private val strokeWidthPx: Float,
    private val tailSizePx: Float
) : Drawable() {

    enum class TailSide { LEFT, RIGHT, TOP }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = strokeColor
        strokeWidth = strokeWidthPx
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    override fun getPadding(padding: Rect): Boolean {
        val t = tailSizePx.toInt()
        when (tailSide) {
            TailSide.LEFT -> padding.set(t, 0, 0, 0)
            TailSide.RIGHT -> padding.set(0, 0, t, 0)
            TailSide.TOP -> padding.set(0, t, 0, 0)
        }
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val inset = strokeWidthPx / 2f + 1f
        val left = b.left + inset + if (tailSide == TailSide.LEFT) tailSizePx else 0f
        val top = b.top + inset + if (tailSide == TailSide.TOP) tailSizePx else 0f
        val right = b.right - inset - if (tailSide == TailSide.RIGHT) tailSizePx else 0f
        val bottom = b.bottom - inset
        val r = cornerRadiusPx.coerceAtMost((right - left) / 2f).coerceAtMost((bottom - top) / 2f).coerceAtLeast(2f)

        path.reset()
        when (tailSide) {
            TailSide.LEFT -> {
                val midY = ((top + bottom) * 0.42f).coerceIn(top + r + tailSizePx * 0.6f, bottom - r - tailSizePx * 0.6f)
                path.moveTo(left + r, top)
                path.lineTo(right - r, top)
                path.quadTo(right, top, right, top + r)
                path.lineTo(right, bottom - r)
                path.quadTo(right, bottom, right - r, bottom)
                path.lineTo(left + r, bottom)
                path.quadTo(left, bottom, left, bottom - r)
                path.lineTo(left, midY + tailSizePx * 0.65f)
                path.lineTo(left - tailSizePx, midY)
                path.lineTo(left, midY - tailSizePx * 0.65f)
                path.lineTo(left, top + r)
                path.quadTo(left, top, left + r, top)
                path.close()
            }
            TailSide.RIGHT -> {
                val midY = ((top + bottom) * 0.42f).coerceIn(top + r + tailSizePx * 0.6f, bottom - r - tailSizePx * 0.6f)
                path.moveTo(left + r, top)
                path.lineTo(right - r, top)
                path.quadTo(right, top, right, top + r)
                path.lineTo(right, midY - tailSizePx * 0.65f)
                path.lineTo(right + tailSizePx, midY)
                path.lineTo(right, midY + tailSizePx * 0.65f)
                path.lineTo(right, bottom - r)
                path.quadTo(right, bottom, right - r, bottom)
                path.lineTo(left + r, bottom)
                path.quadTo(left, bottom, left, bottom - r)
                path.lineTo(left, top + r)
                path.quadTo(left, top, left + r, top)
                path.close()
            }
            TailSide.TOP -> {
                val midX = (left + right) / 2f
                path.moveTo(left + r, top)
                path.lineTo(midX - tailSizePx * 0.78f, top)
                path.lineTo(midX, top - tailSizePx)
                path.lineTo(midX + tailSizePx * 0.78f, top)
                path.lineTo(right - r, top)
                path.quadTo(right, top, right, top + r)
                path.lineTo(right, bottom - r)
                path.quadTo(right, bottom, right - r, bottom)
                path.lineTo(left + r, bottom)
                path.quadTo(left, bottom, left, bottom - r)
                path.lineTo(left, top + r)
                path.quadTo(left, top, left + r, top)
                path.close()
            }
        }

        canvas.drawPath(path, fillPaint)
        if (strokeWidthPx > 0f && strokeColor != Color.TRANSPARENT) {
            canvas.drawPath(path, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Clean white #F8FAFC backdrop with subtle translucent royal-blue circles for lock & block overlays.
 */
class SoftBlueBackdropView(ctx: Context) : View(ctx) {
    private val bgPaint = Paint()
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiKit.LOCK_CIRCLE
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                UiKit.LOCK_BG_TOP,
                UiKit.LOCK_BG_BOT,
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (bgPaint.shader != null) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        } else {
            canvas.drawColor(UiKit.LOCK_BG_BOT)
        }

        circlePaint.alpha = 115
        canvas.drawCircle(width * 0.14f, height * 0.12f, width * 0.34f, circlePaint)
        circlePaint.alpha = 95
        canvas.drawCircle(width * 0.88f, height * 0.78f, width * 0.38f, circlePaint)
        circlePaint.alpha = 70
        canvas.drawCircle(width * 0.18f, height * 0.86f, width * 0.22f, circlePaint)
    }
}

/**
 * Crisp Royal Blue circular goal progress ring for the Clean White & Royal Blue dashboard.
 */
class StudyProgressRingView(ctx: Context) : View(ctx) {
    private var studiedMin = 0
    private var goalMin = 300
    private var sweepShader: SweepGradient? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#E2E8F0")
        strokeCap = Paint.Cap.ROUND
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = UiKit.ROYAL_BLUE
        strokeCap = Paint.Cap.ROUND
    }
    private val mainTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiKit.INK_DARK
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiKit.ROYAL_BLUE_DEEP
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = UiKit.INK_MUTED
        textAlign = Paint.Align.CENTER
    }
    private val arcRect = RectF()

    fun setProgressData(studied: Int, goal: Int) {
        studiedMin = studied.coerceAtLeast(0)
        goalMin = goal.coerceAtLeast(1)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = UiKit.dp(context, 206)
        setMeasuredDimension(size, size)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            sweepShader = SweepGradient(
                w / 2f, h / 2f,
                intArrayOf(
                    Color.parseColor("#1E3A8A"),
                    Color.parseColor("#1D4ED8"),
                    Color.parseColor("#3B82F6"),
                    Color.parseColor("#1E3A8A")
                ),
                floatArrayOf(0f, 0.45f, 0.85f, 1f)
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = UiKit.dp(context, 15).toFloat()
        trackPaint.strokeWidth = stroke
        progressPaint.strokeWidth = stroke

        val pad = stroke / 2f + UiKit.dp(context, 6)
        arcRect.set(pad, pad, width - pad, height - pad)

        canvas.drawOval(arcRect, trackPaint)

        val ratio = (studiedMin.toFloat() / goalMin.toFloat()).coerceIn(0f, 1f)
        val cx = width / 2f
        val cy = height / 2f

        if (studiedMin >= goalMin) {
            progressPaint.shader = null
            progressPaint.color = UiKit.GREEN_OK
        } else {
            progressPaint.shader = sweepShader
            progressPaint.color = UiKit.ROYAL_BLUE
        }

        val drawAngle = if (ratio <= 0f) 0f else (360f * ratio).coerceAtLeast(6f)
        if (drawAngle > 0f) {
            canvas.save()
            canvas.rotate(-90f, cx, cy)
            canvas.drawArc(arcRect, 0f, drawAngle, false, progressPaint)
            canvas.restore()
        }

        mainTextPaint.textSize = UiKit.dp(context, 28).toFloat()
        subTextPaint.textSize = UiKit.dp(context, 14).toFloat()
        labelTextPaint.textSize = UiKit.dp(context, 12).toFloat()

        val mainStr = "${studiedMin / 60}h ${studiedMin % 60}m"
        val subStr = "/ ${goalMin / 60}h ${goalMin % 60}m"
        val labelStr = if (studiedMin >= goalMin) "लक्ष्य पूरा हुआ" else "दैनिक लक्ष्य प्रगति"

        canvas.drawText(mainStr, cx, cy - UiKit.dp(context, 2), mainTextPaint)
        canvas.drawText(subStr, cx, cy + UiKit.dp(context, 20), subTextPaint)
        canvas.drawText(labelStr, cx, cy + UiKit.dp(context, 40), labelTextPaint)
    }
}

/**
 * Crisp Royal Blue Shield-Padlock vector emblem for the Strict Lock Screen.
 */
class ShieldLockIconView(ctx: Context) : View(ctx) {
    private val outerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiKit.ROYAL_BLUE_SOFT_ALT
    }
    private val shieldStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = UiKit.ROYAL_BLUE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val lockFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiKit.ROYAL_BLUE_SOFT
    }
    private val keyholePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiKit.ROYAL_BLUE_DARK
    }
    private val shieldPath = Path()
    private val lockRect = RectF()
    private val shackleRect = RectF()
    private val keyholeStemRect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val sz = UiKit.dp(context, 118)
        setMeasuredDimension(sz, sz)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f

        shieldStrokePaint.strokeWidth = UiKit.dpf(context, 3.2f)

        shieldPath.reset()
        shieldPath.moveTo(cx, h * 0.08f)
        shieldPath.lineTo(w * 0.86f, h * 0.22f)
        shieldPath.cubicTo(w * 0.86f, h * 0.56f, w * 0.72f, h * 0.80f, cx, h * 0.93f)
        shieldPath.cubicTo(w * 0.28f, h * 0.80f, w * 0.14f, h * 0.56f, w * 0.14f, h * 0.22f)
        shieldPath.close()

        canvas.drawPath(shieldPath, outerFillPaint)
        canvas.drawPath(shieldPath, shieldStrokePaint)

        shackleRect.set(cx - w * 0.115f, h * 0.29f, cx + w * 0.115f, h * 0.51f)
        shieldStrokePaint.strokeWidth = UiKit.dpf(context, 3.0f)
        canvas.drawArc(shackleRect, 180f, 180f, false, shieldStrokePaint)

        lockRect.set(cx - w * 0.17f, h * 0.42f, cx + w * 0.17f, h * 0.69f)
        canvas.drawRoundRect(lockRect, UiKit.dpf(context, 6f), UiKit.dpf(context, 6f), lockFillPaint)
        canvas.drawRoundRect(lockRect, UiKit.dpf(context, 6f), UiKit.dpf(context, 6f), shieldStrokePaint)

        canvas.drawCircle(cx, h * 0.53f, w * 0.036f, keyholePaint)
        keyholeStemRect.set(cx - w * 0.017f, h * 0.54f, cx + w * 0.017f, h * 0.61f)
        canvas.drawRoundRect(keyholeStemRect, 3f, 3f, keyholePaint)
    }
}

/**
 * Crisp Royal Blue Video/Shorts-Slash-Lock vector icon.
 */
class ShortsBlockedLightIconView(ctx: Context, private val isShorts: Boolean) : View(ctx) {
    private val frameStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = UiKit.ROYAL_BLUE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val playFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiKit.ROYAL_BLUE_SOFT_ALT
    }
    private val lockFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiKit.ROYAL_BLUE
    }
    private val slashWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeCap = Paint.Cap.ROUND
    }
    private val slashRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = UiKit.RED_WARN
        strokeCap = Paint.Cap.ROUND
    }
    private val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val rect = RectF()
    private val shackleRect = RectF()
    private val badgeRect = RectF()
    private val tri = Path()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val sz = UiKit.dp(context, 92)
        setMeasuredDimension(sz, sz)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w * 0.46f
        val cy = h * 0.47f

        val fw = if (isShorts) w * 0.52f else w * 0.58f
        val fh = if (isShorts) h * 0.44f else h * 0.40f
        rect.set(cx - fw / 2f, cy - fh / 2f, cx + fw / 2f, cy + fh / 2f)

        frameStroke.strokeWidth = UiKit.dpf(context, 2.8f)
        canvas.drawRoundRect(rect, UiKit.dpf(context, 10f), UiKit.dpf(context, 10f), playFill)
        canvas.drawRoundRect(rect, UiKit.dpf(context, 10f), UiKit.dpf(context, 10f), frameStroke)

        val tr = w * 0.095f
        tri.reset()
        tri.moveTo(cx - tr * 0.55f, cy - tr * 0.9f)
        tri.lineTo(cx + tr * 1.15f, cy)
        tri.lineTo(cx - tr * 0.55f, cy + tr * 0.9f)
        tri.close()
        canvas.drawPath(tri, frameStroke)

        slashWhite.strokeWidth = UiKit.dpf(context, 7.5f)
        slashRed.strokeWidth = UiKit.dpf(context, 3.2f)
        canvas.drawLine(w * 0.17f, h * 0.78f, w * 0.76f, h * 0.16f, slashWhite)
        canvas.drawLine(w * 0.17f, h * 0.78f, w * 0.76f, h * 0.16f, slashRed)

        val lx = w * 0.74f
        val ly = h * 0.72f
        shackleRect.set(lx - w * 0.055f, ly - h * 0.16f, lx + w * 0.055f, ly - h * 0.02f)
        frameStroke.strokeWidth = UiKit.dpf(context, 2.4f)
        canvas.drawArc(shackleRect, 180f, 180f, false, frameStroke)
        badgeRect.set(lx - w * 0.09f, ly - h * 0.07f, lx + w * 0.09f, ly + h * 0.10f)
        canvas.drawRoundRect(badgeRect, UiKit.dpf(context, 4f), UiKit.dpf(context, 4f), lockFill)
        canvas.drawCircle(lx, ly + h * 0.01f, w * 0.02f, holePaint)
    }
}
