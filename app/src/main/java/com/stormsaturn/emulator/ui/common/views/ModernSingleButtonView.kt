package com.stormsaturn.emulator.ui.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import com.stormsaturn.emulator.domain.model.Input
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import kotlin.math.min

class ModernSingleButtonView @JvmOverloads constructor(
    context: Context,
    private val component: LayoutComponent? = null,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

    init {
        ButtonThemeManager.init(context)
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E6232730")
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#66FFFFFF")
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#59000000")
    }

    private val activeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6600E5FF")
    }

    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f
        color = Color.parseColor("#FF00E5FF")
    }

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#F0F4F8")
    }

    private val iconShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.parseColor("#99000000")
    }

    private val textBounds = Rect()

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F0F4F8")
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private val textShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#99000000")
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private var buttonScale = 1.0f
    private var buttonGlow = 0.0f
    private var isToggledOn: Boolean = true
    private var animator: ValueAnimator? = null
    private val pressInterpolator = android.view.animation.DecelerateInterpolator(1.5f)
    private val releaseInterpolator = android.view.animation.OvershootInterpolator(1.3f)
    private var wasPressedState = false

    fun setToggleState(enabled: Boolean) {
        if (isToggledOn != enabled) {
            isToggledOn = enabled
            invalidate()
        }
    }

    private var isStickyLocked: Boolean = false
    private var holdTimerRunnable: Runnable? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun animatePressState(pressed: Boolean) {
        animator?.cancel()
        val startScale = buttonScale
        val targetScale = if (pressed) 0.87f else 1.0f
        val startGlow = buttonGlow
        val targetGlow = if (pressed || isStickyLocked) 1.0f else 0.0f

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (pressed) 75L else 120L
            interpolator = if (pressed) pressInterpolator else releaseInterpolator
            addUpdateListener { va ->
                val t = va.animatedFraction
                buttonScale = startScale + (targetScale - startScale) * t
                buttonGlow = (startGlow + (targetGlow - startGlow) * t).coerceIn(0f, 1f)
                invalidate()
            }
            start()
        }
    }

    override fun updatePressedInputs(pressedInputs: Set<Input>) {
        val isPressed = pressedInputs.isNotEmpty()
        if (isPressed == wasPressedState) return
        wasPressedState = isPressed

        if (isPressed) {
            isStickyLocked = false
            holdTimerRunnable?.let { mainHandler.removeCallbacks(it) }
            val holdRunnable = Runnable {
                isStickyLocked = true
                buttonGlow = 1.0f
                invalidate()
            }
            holdTimerRunnable = holdRunnable
            mainHandler.postDelayed(holdRunnable, 3000L)
            animatePressState(pressed = true)
        } else {
            holdTimerRunnable?.let { mainHandler.removeCallbacks(it) }
            holdTimerRunnable = null
            isStickyLocked = false
            animatePressState(pressed = false)
        }
    }

    override fun onDetachedFromWindow() {
        holdTimerRunnable?.let { mainHandler.removeCallbacks(it) }
        holdTimerRunnable = null
        animator?.cancel()
        animator = null
        isStickyLocked = false
        super.onDetachedFromWindow()
    }

    private fun getLabel(): String {
        return when (component) {
            LayoutComponent.BUTTON_L -> "L"
            LayoutComponent.BUTTON_R -> "R"
            LayoutComponent.BUTTON_START -> "START"
            LayoutComponent.BUTTON_DISC_SWAP -> "DISC"
            LayoutComponent.BUTTON_COMBO_1 -> "C1"
            LayoutComponent.BUTTON_COMBO_2 -> "C2"
            else -> ""
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val cx = w / 2f
        val cy = h / 2f

        canvas.save()
        canvas.scale(buttonScale, buttonScale, cx, cy)

        val padding = 4f
        val rect = RectF(padding, padding, w - padding, h - padding)

        val style = ButtonThemeManager.currentStyle
        val palette = ButtonThemeManager.paletteFor(style)
        val defaultBg = palette.housingBg
        val pressedBg = palette.thumbDark
        val normalStroke = palette.housingStroke
        val glowColor = (palette.accentGlow and 0x00FFFFFF) or 0x66000000
        val activeStroke = palette.accentGlow

        strokePaint.color = normalStroke
        activeGlowPaint.color = glowColor
        activeStrokePaint.color = activeStroke

        val isShoulder = component == LayoutComponent.BUTTON_L || component == LayoutComponent.BUTTON_R
        val isLeftShoulder = component == LayoutComponent.BUTTON_L
        val isStartSelect = component == LayoutComponent.BUTTON_START

        if (isShoulder) {
            val cornerRadius = min(w, h) * 0.45f
            val shoulderPath = Path()
            if (isLeftShoulder) {
                val radii = floatArrayOf(
                    cornerRadius, cornerRadius,
                    cornerRadius * 0.25f, cornerRadius * 0.25f,
                    cornerRadius * 0.25f, cornerRadius * 0.25f,
                    cornerRadius * 0.75f, cornerRadius * 0.75f
                )
                shoulderPath.addRoundRect(rect, radii, Path.Direction.CW)
            } else {
                val radii = floatArrayOf(
                    cornerRadius * 0.25f, cornerRadius * 0.25f,
                    cornerRadius, cornerRadius,
                    cornerRadius * 0.75f, cornerRadius * 0.75f,
                    cornerRadius * 0.25f, cornerRadius * 0.25f
                )
                shoulderPath.addRoundRect(rect, radii, Path.Direction.CW)
            }

            // Drop shadow
            canvas.drawRoundRect(RectF(rect.left + 2f, rect.top + 4f, rect.right + 2f, rect.bottom + 4f), cornerRadius * 0.5f, cornerRadius * 0.5f, shadowPaint)

            if (buttonGlow > 0f) {
                bgPaint.color = pressedBg
                activeGlowPaint.alpha = (buttonGlow * 170).toInt()
                canvas.drawPath(shoulderPath, activeGlowPaint)
                canvas.drawPath(shoulderPath, bgPaint)
                canvas.drawPath(shoulderPath, activeStrokePaint)
            } else {
                bgPaint.color = defaultBg
                canvas.drawPath(shoulderPath, bgPaint)
                canvas.drawPath(shoulderPath, strokePaint)
            }

            drawTextLabel(canvas, cx, cy, getLabel(), min(w, h) * 0.52f, w - padding * 2, style)
        } else if (isStartSelect) {
            val rx = min(w, h) * 0.44f
            // Drop shadow
            canvas.drawRoundRect(RectF(rect.left + 2f, rect.top + 3.5f, rect.right + 2f, rect.bottom + 3.5f), rx, rx, shadowPaint)

            if (buttonGlow > 0f) {
                bgPaint.color = pressedBg
                activeGlowPaint.alpha = (buttonGlow * 170).toInt()
                val glowRect = RectF(rect.left - 3f, rect.top - 3f, rect.right + 3f, rect.bottom + 3f)
                canvas.drawRoundRect(glowRect, rx + 3f, rx + 3f, activeGlowPaint)
                canvas.drawRoundRect(rect, rx, rx, bgPaint)
                canvas.drawRoundRect(rect, rx, rx, activeStrokePaint)
            } else {
                bgPaint.color = defaultBg
                canvas.drawRoundRect(rect, rx, rx, bgPaint)
                canvas.drawRoundRect(rect, rx, rx, strokePaint)
            }

            drawTextLabel(canvas, cx, cy, getLabel(), min(w, h) * 0.31f, w - padding * 4, style)
        } else {
            val rx = min(w, h) * 0.38f
            // Drop shadow
            canvas.drawRoundRect(RectF(rect.left + 2f, rect.top + 3.5f, rect.right + 2f, rect.bottom + 3.5f), rx, rx, shadowPaint)

            if (buttonGlow > 0f) {
                bgPaint.color = pressedBg
                activeGlowPaint.alpha = (buttonGlow * 170).toInt()
                val glowRect = RectF(rect.left - 3f, rect.top - 3f, rect.right + 3f, rect.bottom + 3f)
                canvas.drawRoundRect(glowRect, rx + 3f, rx + 3f, activeGlowPaint)
                canvas.drawRoundRect(rect, rx, rx, bgPaint)
                canvas.drawRoundRect(rect, rx, rx, activeStrokePaint)
            } else {
                bgPaint.color = if (isToggledOn) defaultBg else Color.parseColor("#B3181B22")
                canvas.drawRoundRect(rect, rx, rx, bgPaint)
                canvas.drawRoundRect(rect, rx, rx, strokePaint)
            }

            if (buttonGlow > 0f) {
                val activeTint = palette.accentGlow
                iconPaint.color = activeTint
                textPaint.color = activeTint
            } else if (!isToggledOn) {
                iconPaint.color = Color.parseColor("#808A98")
                textPaint.color = Color.parseColor("#808A98")
            } else {
                val normalTint = palette.labelText
                iconPaint.color = normalTint
                textPaint.color = normalTint
            }

            val iconSize = min(w, h) * 0.48f
            when (component) {
                LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> drawFastForwardIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_REWIND -> drawRewindIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_PAUSE -> drawPauseIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_DISC_SWAP -> drawDiscSwapIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_RESET -> drawResetIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> drawTouchIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_QUICK_SAVE -> drawQuickSaveIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_QUICK_LOAD -> drawQuickLoadIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_TRANSLATE -> drawTranslateIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS -> drawToggleExtraIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_LOCK_ROTATION -> drawLockRotationIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK -> drawStickIcon(canvas, cx, cy, iconSize)
                else -> {
                    val label = getLabel().ifBlank { "BTN" }
                    drawTextLabel(canvas, cx, cy, label, min(w, h) * 0.35f, w - padding * 2, style)
                }
            }
        }

        canvas.restore()
    }

    private fun resolveForegroundColor(style: ButtonColorStyle, isActive: Boolean): Int {
        val p = ButtonThemeManager.paletteFor(style)
        return if (isActive) p.accentGlow else p.labelText
    }

    private fun drawTextLabel(canvas: Canvas, cx: Float, cy: Float, text: String, baseSize: Float, maxWidth: Float, style: ButtonColorStyle) {
        textPaint.textSize = baseSize
        val measured = textPaint.measureText(text)
        if (measured > maxWidth && maxWidth > 0f) {
            textPaint.textSize = baseSize * (maxWidth / measured)
        }
        textShadowPaint.textSize = textPaint.textSize

        textPaint.getTextBounds(text, 0, text.length, textBounds)
        val textX = cx - textBounds.exactCenterX()
        val textY = cy - textBounds.exactCenterY()
        canvas.drawText(text, textX, textY + 1.5f, textShadowPaint)
        textPaint.color = resolveForegroundColor(style, buttonGlow > 0f)
        canvas.drawText(text, textX, textY, textPaint)
    }

    private fun drawDiscSwapIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val outerR = size * 0.46f
        val innerR = size * 0.14f
        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        val shadowStroke = Paint(iconShadowPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawCircle(cx, cy + 1.5f, outerR, shadowStroke)
        canvas.drawCircle(cx, cy, outerR, stroke)
        canvas.drawCircle(cx, cy, innerR, stroke)
        // Small disc shine arc
        val arcRect = RectF(cx - outerR * 0.62f, cy - outerR * 0.62f, cx + outerR * 0.62f, cy + outerR * 0.62f)
        canvas.drawArc(arcRect, -45f, 70f, false, stroke)
    }

    private fun drawFastForwardIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val half = size / 2f
        val path = Path().apply {
            moveTo(cx - half * 0.85f, cy - half * 0.70f)
            lineTo(cx - half * 0.05f, cy)
            lineTo(cx - half * 0.85f, cy + half * 0.70f)
            close()
            moveTo(cx - half * 0.05f, cy - half * 0.70f)
            lineTo(cx + half * 0.75f, cy)
            lineTo(cx - half * 0.05f, cy + half * 0.70f)
            close()
        }
        canvas.drawPath(path, iconShadowPaint)
        canvas.drawPath(path, iconPaint)
    }

    private fun drawRewindIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val half = size / 2f
        val path = Path().apply {
            moveTo(cx + half * 0.85f, cy - half * 0.70f)
            lineTo(cx + half * 0.05f, cy)
            lineTo(cx + half * 0.85f, cy + half * 0.70f)
            close()
            moveTo(cx + half * 0.05f, cy - half * 0.70f)
            lineTo(cx - half * 0.75f, cy)
            lineTo(cx + half * 0.05f, cy + half * 0.70f)
            close()
        }
        canvas.drawPath(path, iconShadowPaint)
        canvas.drawPath(path, iconPaint)
    }

    private fun drawMicrophoneIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.22f
        val bodyH = size * 0.48f

        val capsuleRect = RectF(cx - r, cy - bodyH * 0.65f, cx + r, cy + bodyH * 0.15f)
        canvas.drawRoundRect(capsuleRect, r, r, iconPaint)

        val cradlePaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val cradleRect = RectF(cx - r * 1.55f, cy - bodyH * 0.35f, cx + r * 1.55f, cy + bodyH * 0.35f)
        canvas.drawArc(cradleRect, 0f, 180f, false, cradlePaint)

        canvas.drawLine(cx, cy + bodyH * 0.35f, cx, cy + bodyH * 0.65f, cradlePaint)
        canvas.drawLine(cx - r * 1.2f, cy + bodyH * 0.65f, cx + r * 1.2f, cy + bodyH * 0.65f, cradlePaint)

        if (!isToggledOn) {
            val slashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = Color.parseColor("#FF5252")
            }
            canvas.drawLine(cx - size * 0.35f, cy + size * 0.35f, cx + size * 0.35f, cy - size * 0.35f, slashPaint)
        }
    }

    private fun drawPauseIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val barW = size * 0.22f
        val barH = size * 0.70f
        val gap = size * 0.18f

        val leftRect = RectF(cx - gap / 2f - barW, cy - barH / 2f, cx - gap / 2f, cy + barH / 2f)
        val rightRect = RectF(cx + gap / 2f, cy - barH / 2f, cx + gap / 2f + barW, cy + barH / 2f)

        canvas.drawRoundRect(leftRect, 3.5f, 3.5f, iconPaint)
        canvas.drawRoundRect(rightRect, 3.5f, 3.5f, iconPaint)
    }

    private fun drawResetIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.36f
        val arcPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        val arcRect = RectF(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(arcRect, 45f, 275f, false, arcPaint)

        // Bold Arrowhead at end of arc (around top right)
        val arrowPath = Path().apply {
            moveTo(cx + r * 0.6f, cy - r * 1.1f)
            lineTo(cx + r * 1.05f, cy - r * 0.6f)
            lineTo(cx + r * 0.45f, cy - r * 0.45f)
            close()
        }
        canvas.drawPath(arrowPath, iconPaint)
    }

    private fun drawSwapIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val h = size * 0.65f
        val off = size * 0.22f

        val arrowPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        // Left arrow points UP
        canvas.drawLine(cx - off, cy + h / 2f, cx - off, cy - h / 2f, arrowPaint)
        canvas.drawLine(cx - off, cy - h / 2f, cx - off - size * 0.15f, cy - h / 2f + size * 0.15f, arrowPaint)
        canvas.drawLine(cx - off, cy - h / 2f, cx - off + size * 0.15f, cy - h / 2f + size * 0.15f, arrowPaint)

        // Right arrow points DOWN
        canvas.drawLine(cx + off, cy - h / 2f, cx + off, cy + h / 2f, arrowPaint)
        canvas.drawLine(cx + off, cy + h / 2f, cx + off - size * 0.15f, cy + h / 2f - size * 0.15f, arrowPaint)
        canvas.drawLine(cx + off, cy + h / 2f, cx + off + size * 0.15f, cy + h / 2f - size * 0.15f, arrowPaint)
    }

    private fun drawQuickSaveIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.65f
        val h = size * 0.65f
        val diskRect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)

        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawRoundRect(diskRect, 4f, 4f, stroke)

        // Arrow pointing UP inside disk
        val arrowPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawLine(cx, cy + h * 0.25f, cx, cy - h * 0.22f, arrowPaint)
        canvas.drawLine(cx, cy - h * 0.22f, cx - w * 0.22f, cy - h * 0.02f, arrowPaint)
        canvas.drawLine(cx, cy - h * 0.22f, cx + w * 0.22f, cy - h * 0.02f, arrowPaint)
    }

    private fun drawQuickLoadIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.65f
        val h = size * 0.65f
        val diskRect = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)

        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawRoundRect(diskRect, 4f, 4f, stroke)

        // Arrow pointing DOWN inside disk
        val arrowPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawLine(cx, cy - h * 0.25f, cx, cy + h * 0.22f, arrowPaint)
        canvas.drawLine(cx, cy + h * 0.22f, cx - w * 0.22f, cy + h * 0.02f, arrowPaint)
        canvas.drawLine(cx, cy + h * 0.22f, cx + w * 0.22f, cy + h * 0.02f, arrowPaint)
    }

    private fun drawTouchIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.18f
        canvas.drawCircle(cx, cy, r, iconPaint)

        val ringPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawCircle(cx, cy, size * 0.40f, ringPaint)

        if (!isToggledOn) {
            val slashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = Color.parseColor("#FF5252")
            }
            canvas.drawLine(cx - size * 0.35f, cy + size * 0.35f, cx + size * 0.35f, cy - size * 0.35f, slashPaint)
        }
    }

    private fun drawTranslateIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val trPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = iconPaint.color
            textAlign = Paint.Align.LEFT
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            textSize = size * 0.48f
        }
        trPaint.getTextBounds("TR", 0, 2, textBounds)
        canvas.drawText("TR", cx - textBounds.exactCenterX(), cy - textBounds.exactCenterY(), trPaint)
    }

    private fun drawToggleExtraIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val dotRadius = size * 0.09f
        val gap = size * 0.28f

        // Draw 2x2 or 3 horizontal dots representing extra buttons toggle
        val paint = Paint(iconPaint).apply {
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx - gap, cy, dotRadius, paint)
        canvas.drawCircle(cx, cy, dotRadius, paint)
        canvas.drawCircle(cx + gap, cy, dotRadius, paint)

        val framePaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val rect = RectF(cx - gap * 1.5f, cy - gap * 0.65f, cx + gap * 1.5f, cy + gap * 0.65f)
        canvas.drawRoundRect(rect, 4f, 4f, framePaint)
    }

    private fun drawLockRotationIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.55f
        val h = size * 0.45f
        val bodyRect = RectF(cx - w / 2f, cy - h / 2f + size * 0.1f, cx + w / 2f, cy + h / 2f + size * 0.1f)

        val bodyPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawRoundRect(bodyRect, 3f, 3f, bodyPaint)

        // Shackle of padlock
        val shackleRadius = w * 0.28f
        val shackleRect = RectF(cx - shackleRadius, cy - h / 2f - size * 0.18f, cx + shackleRadius, cy - h / 2f + shackleRadius * 0.8f)
        val shacklePaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
        }
        canvas.drawArc(shackleRect, 180f, 180f, false, shacklePaint)

        // Keyhole dot
        val dotPaint = Paint(iconPaint).apply {
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy + size * 0.1f, size * 0.05f, dotPaint)
    }

    private fun drawStickIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val r = size * 0.44f
        val ringPaint = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val capPaint = Paint(iconPaint).apply {
            style = Paint.Style.FILL
        }
        val capStroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f
        }

        canvas.drawCircle(cx, cy, r, ringPaint)
        canvas.drawCircle(cx, cy, r * 0.52f, capPaint)
        canvas.drawCircle(cx, cy, r * 0.52f, capStroke)
        canvas.drawCircle(cx, cy, r * 0.22f, ringPaint)
    }
}
