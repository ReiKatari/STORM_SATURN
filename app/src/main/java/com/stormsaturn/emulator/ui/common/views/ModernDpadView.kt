package com.stormsaturn.emulator.ui.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import com.stormsaturn.emulator.domain.model.Input
import kotlin.math.min

class ModernDpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

    init {
        ButtonThemeManager.init(context)
    }

    // Background well / shadow
    private val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#330F1117")
    }

    private val wellStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#33FFFFFF")
    }

    // Main D-Pad Body
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E6232730")
    }

    private val bevelLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#80FFFFFF")
    }

    private val bevelDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#80000000")
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#59000000")
    }

    // Center concave dish
    private val centerDishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CC1A1C22")
    }

    private val centerDishRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#4DFFFFFF")
    }

    // Active Arm Press Glow
    private val activeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6600E5FF")
    }

    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.parseColor("#FF00E5FF")
    }

    // Directional Arrow Indicators
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F0F4F8")
    }

    private val arrowShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#80000000")
    }

    private val dpadInputs = listOf(Input.UP, Input.LEFT, Input.DOWN, Input.RIGHT)
    private val directionScales = mutableMapOf<Input, Float>()
    private val directionGlows = mutableMapOf<Input, Float>()
    private val directionAnimators = mutableMapOf<Input, ValueAnimator>()

    private val stickyLockedInputs = mutableSetOf<Input>()
    private val holdTimerRunnables = mutableMapOf<Input, Runnable>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    init {
        dpadInputs.forEach { input ->
            directionScales[input] = 1.0f
            directionGlows[input] = 0.0f
        }
    }

    override fun updatePressedInputs(pressedInputs: Set<Input>) {
        dpadInputs.forEach { input ->
            val isPressed = input in pressedInputs
            val isCurrentlyDown = (directionScales[input] ?: 1.0f) < 0.95f

            if (isPressed) {
                if (!isCurrentlyDown) {
                    directionScales[input] = 0.90f
                    directionGlows[input] = 1.0f

                    val holdRunnable = Runnable {
                        stickyLockedInputs.add(input)
                        invalidate()
                    }
                    holdTimerRunnables[input] = holdRunnable
                    mainHandler.postDelayed(holdRunnable, 3000L)
                }
            } else {
                if (isCurrentlyDown) {
                    holdTimerRunnables.remove(input)?.let { mainHandler.removeCallbacks(it) }

                    if (input in stickyLockedInputs) {
                        stickyLockedInputs.remove(input)
                        directionScales[input] = 1.0f
                        directionGlows[input] = 0.0f
                    } else {
                        directionScales[input] = 1.0f
                        directionGlows[input] = 0.0f
                    }
                } else if (input in stickyLockedInputs) {
                    directionScales[input] = 1.0f
                    directionGlows[input] = 1.0f
                } else {
                    directionScales[input] = 1.0f
                    directionGlows[input] = 0.0f
                }
            }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val size = min(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val armWidth = size * 0.29f
        val armLength = size * 0.43f
        val cornerRadius = size * 0.05f

        val style = ButtonThemeManager.currentStyle
        val p = ButtonThemeManager.paletteFor(style)
        bodyPaint.color = p.thumbDark
        bevelLightPaint.color = p.housingStroke
        centerDishPaint.color = p.housingBg
        wellPaint.color = p.housingBg
        wellStrokePaint.color = p.housingStroke

        val isStickMode = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean("pref_touch_dpad_stick_mode", false)

        if (isStickMode) {
            // Draw outer circular track
            canvas.drawCircle(cx, cy, armLength * 1.05f, wellPaint)
            canvas.drawCircle(cx, cy, armLength * 1.05f, wellStrokePaint)

            // Draw directional tick marks on ring
            val tickLen = armLength * 0.12f
            canvas.drawLine(cx, cy - armLength * 1.05f, cx, cy - armLength * 1.05f + tickLen, wellStrokePaint)
            canvas.drawLine(cx, cy + armLength * 1.05f, cx, cy + armLength * 1.05f - tickLen, wellStrokePaint)
            canvas.drawLine(cx - armLength * 1.05f, cy, cx - armLength * 1.05f + tickLen, cy, wellStrokePaint)
            canvas.drawLine(cx + armLength * 1.05f, cy, cx + armLength * 1.05f - tickLen, cy, wellStrokePaint)

            val offsetX = ((directionGlows[Input.RIGHT] ?: 0f) - (directionGlows[Input.LEFT] ?: 0f)) * (armLength * 0.38f)
            val offsetY = ((directionGlows[Input.DOWN] ?: 0f) - (directionGlows[Input.UP] ?: 0f)) * (armLength * 0.38f)
            val stickCx = cx + offsetX
            val stickCy = cy + offsetY
            val stickRadius = armLength * 0.58f

            // Shadow
            canvas.drawCircle(stickCx + 2.5f, stickCy + 4.5f, stickRadius, shadowPaint)

            // Active glow
            val hasGlow = dpadInputs.any { (directionGlows[it] ?: 0f) > 0f }
            if (hasGlow) {
                activeGlowPaint.color = Color.parseColor("#6600E5FF")
                canvas.drawCircle(stickCx, stickCy, stickRadius * 1.15f, activeGlowPaint)
            }

            // Cap body & bevel
            canvas.drawCircle(stickCx, stickCy, stickRadius, bodyPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius, bevelLightPaint)

            // Concave thumb dish
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.68f, centerDishPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.68f, centerDishRimPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.25f, bevelLightPaint)
            return
        }

        // Draw circular well depression in background
        canvas.drawCircle(cx, cy, armLength * 1.05f, wellPaint)
        canvas.drawCircle(cx, cy, armLength * 1.05f, wellStrokePaint)

        // Build authentic cross path
        val hw = armWidth / 2f
        val hl = armLength

        val crossPath = Path().apply {
            moveTo(cx - hw + cornerRadius, cy - hl)
            lineTo(cx + hw - cornerRadius, cy - hl)
            quadTo(cx + hw, cy - hl, cx + hw, cy - hl + cornerRadius)
            lineTo(cx + hw, cy - hw)
            lineTo(cx + hl - cornerRadius, cy - hw)
            quadTo(cx + hl, cy - hw, cx + hl, cy - hw + cornerRadius)
            lineTo(cx + hl, cy + hw - cornerRadius)
            quadTo(cx + hl, cy + hw, cx + hl - cornerRadius, cy + hw)
            lineTo(cx + hw, cy + hw)
            lineTo(cx + hw, cy + hl - cornerRadius)
            quadTo(cx + hw, cy + hl, cx + hw - cornerRadius, cy + hl)
            lineTo(cx - hw + cornerRadius, cy + hl)
            quadTo(cx - hw, cy + hl, cx - hw, cy + hl - cornerRadius)
            lineTo(cx - hw, cy + hw)
            lineTo(cx - hl + cornerRadius, cy + hw)
            quadTo(cx - hl, cy + hw, cx - hl, cy + hw - cornerRadius)
            lineTo(cx - hl, cy - hw + cornerRadius)
            quadTo(cx - hl, cy - hw, cx - hl + cornerRadius, cy - hw)
            lineTo(cx - hw, cy - hw)
            lineTo(cx - hw, cy - hl + cornerRadius)
            quadTo(cx - hw, cy - hl, cx - hw + cornerRadius, cy - hl)
            close()
        }

        // Drop shadow for tactile cross
        canvas.save()
        canvas.translate(2.5f, 4.5f)
        canvas.drawPath(crossPath, shadowPaint)
        canvas.restore()

        // Draw main body and bevels
        canvas.drawPath(crossPath, bodyPaint)
        canvas.drawPath(crossPath, bevelLightPaint)

        // Draw individual arm active states / glows
        dpadInputs.forEach { input ->
            val glow = directionGlows[input] ?: 0.0f
            if (glow > 0f) {
                val glowCol = (ButtonThemeManager.paletteFor(style).accentGlow and 0x00FFFFFF) or 0x66000000
                activeGlowPaint.color = glowCol
                activeGlowPaint.alpha = (glow * 180).toInt()

                val armRect = when (input) {
                    Input.UP -> RectF(cx - hw, cy - hl, cx + hw, cy - hw)
                    Input.DOWN -> RectF(cx - hw, cy + hw, cx + hw, cy + hl)
                    Input.LEFT -> RectF(cx - hl, cy - hw, cx - hw, cy + hw)
                    Input.RIGHT -> RectF(cx + hw, cy - hw, cx + hl, cy + hw)
                    else -> null
                }
                if (armRect != null) {
                    canvas.drawRoundRect(armRect, cornerRadius, cornerRadius, activeGlowPaint)
                }
            }
        }

        // Center concave circular dish (Sega Saturn authentic)
        val dishRadius = size * 0.13f
        canvas.drawCircle(cx, cy, dishRadius, centerDishPaint)
        canvas.drawCircle(cx, cy, dishRadius, centerDishRimPaint)

        // Draw arrows on each arm
        val arrowDist = (hl + hw) / 2f * 0.95f
        val arrowSize = size * 0.055f

        arrowPaint.color = ButtonThemeManager.paletteFor(style).labelText

        drawArrow(canvas, cx, cy - arrowDist, arrowSize, 0f)
        drawArrow(canvas, cx + arrowDist, cy, arrowSize, 90f)
        drawArrow(canvas, cx, cy + arrowDist, arrowSize, 180f)
        drawArrow(canvas, cx - arrowDist, cy, arrowSize, 270f)
    }

    private fun drawArrow(canvas: Canvas, x: Float, y: Float, size: Float, angle: Float) {
        canvas.save()
        canvas.rotate(angle, x, y)

        val path = Path().apply {
            moveTo(x, y - size)
            lineTo(x + size * 0.85f, y + size * 0.6f)
            lineTo(x, y + size * 0.2f)
            lineTo(x - size * 0.85f, y + size * 0.6f)
            close()
        }

        canvas.drawPath(path, arrowShadowPaint)
        canvas.drawPath(path, arrowPaint)

        canvas.restore()
    }

    private val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "pref_touch_dpad_stick_mode" || key == "button_color_theme") {
            postInvalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .unregisterOnSharedPreferenceChangeListener(prefListener)
    }
}
