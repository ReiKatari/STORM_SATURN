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
    private var toggleGlow = 0.0f
    private var isToggledOn: Boolean = false
    private var animator: ValueAnimator? = null
    private var toggleAnimator: ValueAnimator? = null
    private val pressInterpolator = android.view.animation.DecelerateInterpolator(1.5f)
    private val releaseInterpolator = android.view.animation.OvershootInterpolator(1.3f)
    var isStvArcadeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private var wasPressedState = false

    fun setToggleState(enabled: Boolean) {
        if (isToggledOn != enabled) {
            isToggledOn = enabled
            val isDynamicToggle = component == LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE ||
                component == LayoutComponent.BUTTON_REWIND ||
                component == LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK ||
                component == LayoutComponent.BUTTON_TRANSLATE ||
                component == LayoutComponent.BUTTON_LOCK_ROTATION ||
                component == LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS
            if (isDynamicToggle) {
                toggleAnimator?.cancel()
                val startVal = toggleGlow
                val targetVal = if (enabled) 1.0f else 0.0f
                toggleAnimator = ValueAnimator.ofFloat(startVal, targetVal).apply {
                    duration = 220L
                    interpolator = android.view.animation.DecelerateInterpolator(1.4f)
                    addUpdateListener { va ->
                        toggleGlow = (va.animatedValue as Float).coerceIn(0f, 1f)
                        invalidate()
                    }
                    start()
                }
            } else {
                toggleGlow = 0.0f
                invalidate()
            }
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
        toggleAnimator?.cancel()
        toggleAnimator = null
        isStickyLocked = false
        super.onDetachedFromWindow()
    }

    private fun getLabel(): String {
        return when (component) {
            LayoutComponent.BUTTON_L -> if (isStvArcadeMode) "COIN" else "L"
            LayoutComponent.BUTTON_R -> if (isStvArcadeMode) "SVC" else "R"
            LayoutComponent.BUTTON_START -> if (isStvArcadeMode) "1P" else "START"
            LayoutComponent.BUTTON_DISC_SWAP -> "DISC"
            LayoutComponent.BUTTON_COMBO_1 -> if (isStvArcadeMode) "TEST" else "ABC"
            LayoutComponent.BUTTON_COMBO_2 -> "XYZ"
            else -> ""
        }
    }

    private fun lerpColor(startColor: Int, endColor: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(startColor) + (Color.alpha(endColor) - Color.alpha(startColor)) * f).toInt()
        val r = (Color.red(startColor) + (Color.red(endColor) - Color.red(startColor)) * f).toInt()
        val g = (Color.green(startColor) + (Color.green(endColor) - Color.green(startColor)) * f).toInt()
        val b = (Color.blue(startColor) + (Color.blue(endColor) - Color.blue(startColor)) * f).toInt()
        return Color.argb(a, r, g, b)
    }

    private fun apply3dGradient(rect: RectF, topCol: Int, botCol: Int) {
        bgPaint.shader = LinearGradient(
            rect.centerX(),
            rect.top,
            rect.centerX(),
            rect.bottom,
            topCol,
            botCol,
            Shader.TileMode.CLAMP,
        )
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

        val buttonStyle = ButtonThemeManager.currentStyle
        val palette = ButtonThemeManager.paletteFor(buttonStyle)
        val customTint = palette.capColorFor(getLabel())
        val baseTop = customTint ?: Color.rgb(
            (Color.red(palette.housingBg) + 20).coerceAtMost(255),
            (Color.green(palette.housingBg) + 20).coerceAtMost(255),
            (Color.blue(palette.housingBg) + 20).coerceAtMost(255),
        )
        val baseBot = palette.housingBg
        val activeTop = palette.thumbLight
        val activeBot = palette.thumbDark
        val normalStroke = palette.housingStroke
        val activeStroke = palette.accentGlow

        val effGlow = kotlin.math.max(buttonGlow, toggleGlow)
        strokePaint.color = lerpColor(normalStroke, activeStroke, effGlow)
        activeGlowPaint.color = Color.argb(
            (effGlow * 175f).toInt().coerceIn(0, 255),
            Color.red(palette.accentGlow),
            Color.green(palette.accentGlow),
            Color.blue(palette.accentGlow),
        )
        activeStrokePaint.color = activeStroke
        val rimHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(95, 255, 255, 255)
        }

        val isShoulder = (component == LayoutComponent.BUTTON_L && !isStvArcadeMode) || component == LayoutComponent.BUTTON_R
        val isLeftShoulder = component == LayoutComponent.BUTTON_L && !isStvArcadeMode
        val isStartSelect = component == LayoutComponent.BUTTON_START ||
            (component == LayoutComponent.BUTTON_L && isStvArcadeMode) ||
            component == LayoutComponent.BUTTON_COMBO_1 ||
            component == LayoutComponent.BUTTON_COMBO_2

        if (isShoulder) {
            // Undo outer scale/pivot so we can render stationary socket & 3D skirt, then physically depress cap
            canvas.restore()
            canvas.save()

            val density = resources.displayMetrics.density
            val pressAnim = ((1f - buttonScale) / (1f - 0.87f)).coerceIn(0f, 1f)
            val effPressGlow = maxOf(pressAnim, buttonGlow)
            val padX = (3.5f * density).coerceAtMost(w * 0.10f)
            val skirtDepth = (3.5f * density).coerceAtMost(h * 0.22f)
            val capRect = RectF(padX, 2f * density, w - padX, (h - skirtDepth - 2.5f * density).coerceAtLeast(8f))
            val cornerRadius = min(capRect.width(), capRect.height()) * 0.45f

            fun buildShoulderPath(r: RectF, cr: Float): Path {
                val rArr = if (isLeftShoulder) {
                    floatArrayOf(cr, cr, cr * 0.25f, cr * 0.25f, cr * 0.25f, cr * 0.25f, cr * 0.75f, cr * 0.75f)
                } else {
                    floatArrayOf(cr * 0.25f, cr * 0.25f, cr, cr, cr * 0.75f, cr * 0.75f, cr * 0.25f, cr * 0.25f)
                }
                return Path().apply { addRoundRect(r, rArr, Path.Direction.CW) }
            }

            val capShiftY = skirtDepth * 0.85f * pressAnim
            val baseSkirtY = skirtDepth * (1f - 0.14f * pressAnim)

            // Recessed shadow socket
            val socketRect = RectF(capRect.left - 1.5f, capRect.top + skirtDepth * 0.25f - 1f, capRect.right + 1.5f, capRect.bottom + skirtDepth + 1.5f)
            val socketPath = buildShoulderPath(socketRect, cornerRadius + 1.5f)
            shadowPaint.color = 0xCC05070C.toInt()
            canvas.drawPath(socketPath, shadowPaint)
            shadowPaint.color = Color.parseColor("#59000000")

            // 3-step extruded 3D dark skirt
            val skirtDark = lerpColor(baseBot, Color.BLACK, 0.62f)
            val skirtMid = lerpColor(baseBot, Color.BLACK, 0.36f)
            for (step in 3 downTo 1) {
                val t = step / 3f
                val sy = capShiftY + (baseSkirtY - capShiftY) * t
                val sRect = RectF(capRect.left, capRect.top + sy, capRect.right, capRect.bottom + sy)
                bgPaint.color = lerpColor(skirtMid, skirtDark, t)
                canvas.drawPath(buildShoulderPath(sRect, cornerRadius), bgPaint)
            }

            // Physically depressed top bumper cap
            val capScale = 1f - 0.045f * pressAnim
            canvas.save()
            canvas.translate(0f, capShiftY)
            canvas.scale(capScale, capScale, capRect.centerX(), capRect.centerY())

            val shoulderPath = buildShoulderPath(capRect, cornerRadius)
            if (effPressGlow > 0.01f) {
                val glowR = capRect.width() * 0.58f
                activeGlowPaint.shader = RadialGradient(
                    capRect.centerX(), capRect.centerY(), glowR,
                    Color.argb((effPressGlow * 100f).toInt().coerceIn(0, 255), Color.red(palette.accentGlow), Color.green(palette.accentGlow), Color.blue(palette.accentGlow)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(capRect.centerX(), capRect.centerY(), glowR, activeGlowPaint)
                activeGlowPaint.shader = null
            }

            apply3dGradient(
                capRect,
                lerpColor(lerpColor(baseTop, Color.WHITE, 0.14f), activeTop, effPressGlow * 0.65f),
                lerpColor(baseBot, activeBot, effPressGlow * 0.65f),
            )
            canvas.drawPath(shoulderPath, bgPaint)
            bgPaint.shader = null

            // Inner bevel dish
            val inset = (2.4f * density).coerceAtMost(capRect.height() * 0.18f)
            val innerRect = RectF(capRect.left + inset, capRect.top + inset, capRect.right - inset, capRect.bottom - inset)
            val innerPath = buildShoulderPath(innerRect, (cornerRadius - inset * 0.5f).coerceAtLeast(2f))
            apply3dGradient(innerRect, lerpColor(baseBot, Color.BLACK, 0.18f), lerpColor(baseBot, baseTop, 0.55f))
            canvas.drawPath(innerPath, bgPaint)
            bgPaint.shader = null

            // Upper specular highlight arc
            rimHighlightPaint.strokeWidth = (1.6f * density).coerceAtLeast(1.5f)
            rimHighlightPaint.color = lerpColor(Color.argb(85, 255, 255, 255), activeStroke, effPressGlow * 0.65f)
            canvas.drawLine(capRect.left + cornerRadius * 0.45f, capRect.top + 1.8f, capRect.right - cornerRadius * 0.45f, capRect.top + 1.8f, rimHighlightPaint)

            // Crisp border
            val bStroke = Paint(strokePaint).apply {
                strokeWidth = (1.4f + 1.0f * effPressGlow) * density.coerceAtLeast(1f)
                color = lerpColor(normalStroke, activeStroke, effPressGlow)
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(shoulderPath, bStroke)

            drawTextLabel(canvas, capRect.centerX(), capRect.centerY(), getLabel(), min(capRect.width(), capRect.height()) * 0.54f, capRect.width() - padX, buttonStyle)
            canvas.restore()
        } else if (isStartSelect) {
            // Undo outer scale/pivot so we can render stationary socket & 3D skirt, then physically depress pill cap
            canvas.restore()
            canvas.save()

            val density = resources.displayMetrics.density
            val pressAnim = ((1f - buttonScale) / (1f - 0.87f)).coerceIn(0f, 1f)
            val effPressGlow = maxOf(pressAnim, effGlow)
            val padX = (3.0f * density).coerceAtMost(w * 0.08f)
            val skirtDepth = (2.8f * density).coerceAtMost(h * 0.22f)
            val capRect = RectF(padX, 2f * density, w - padX, (h - skirtDepth - 2.0f * density).coerceAtLeast(8f))
            val rx = min(capRect.width(), capRect.height()) * 0.5f
            val capShiftY = skirtDepth * 0.78f * pressAnim
            val baseSkirtY = skirtDepth * (1f - 0.15f * pressAnim)

            // Recessed shadow socket + rim
            val socketRect = RectF(capRect.left - 1.5f, capRect.top + skirtDepth * 0.25f - 1f, capRect.right + 1.5f, capRect.bottom + skirtDepth + 1.5f)
            shadowPaint.color = 0xCC05070C.toInt()
            canvas.drawRoundRect(socketRect, rx + 1.5f, rx + 1.5f, shadowPaint)
            shadowPaint.color = Color.parseColor("#59000000")

            // 3-step extruded 3D dark skirt
            val skirtDark = lerpColor(baseBot, Color.BLACK, 0.60f)
            val skirtMid = lerpColor(baseBot, Color.BLACK, 0.36f)
            for (step in 3 downTo 1) {
                val t = step / 3f
                val sy = capShiftY + (baseSkirtY - capShiftY) * t
                val sRect = RectF(capRect.left, capRect.top + sy, capRect.right, capRect.bottom + sy)
                bgPaint.color = lerpColor(skirtMid, skirtDark, t)
                canvas.drawRoundRect(sRect, rx, rx, bgPaint)
            }

            // Physically depressed pill cap
            val capScale = 1f - 0.045f * pressAnim
            canvas.save()
            canvas.translate(0f, capShiftY)
            canvas.scale(capScale, capScale, capRect.centerX(), capRect.centerY())

            if (effPressGlow > 0.01f) {
                val glowR = capRect.width() * 0.60f
                activeGlowPaint.shader = RadialGradient(
                    capRect.centerX(), capRect.centerY(), glowR,
                    Color.argb((effPressGlow * 96f).toInt().coerceIn(0, 255), Color.red(palette.accentGlow), Color.green(palette.accentGlow), Color.blue(palette.accentGlow)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(capRect.centerX(), capRect.centerY(), glowR, activeGlowPaint)
                activeGlowPaint.shader = null
            }

            apply3dGradient(
                capRect,
                lerpColor(lerpColor(baseTop, Color.WHITE, 0.14f * (1f - pressAnim)), activeTop, effPressGlow * 0.65f),
                lerpColor(baseBot, activeBot, effPressGlow * 0.65f),
            )
            canvas.drawRoundRect(capRect, rx, rx, bgPaint)
            bgPaint.shader = null

            // Inner bevel dish
            val inset = (2.0f * density).coerceAtMost(capRect.height() * 0.16f)
            val innerRect = RectF(capRect.left + inset, capRect.top + inset, capRect.right - inset, capRect.bottom - inset)
            val innerRx = (rx - inset).coerceAtLeast(2f)
            apply3dGradient(innerRect, lerpColor(baseBot, Color.BLACK, 0.16f), lerpColor(baseBot, baseTop, 0.55f))
            canvas.drawRoundRect(innerRect, innerRx, innerRx, bgPaint)
            bgPaint.shader = null

            // Upper specular highlight arc
            rimHighlightPaint.strokeWidth = (1.5f * density).coerceAtLeast(1.4f)
            rimHighlightPaint.color = lerpColor(Color.argb(80, 255, 255, 255), activeStroke, effPressGlow * 0.65f)
            canvas.drawLine(capRect.left + rx * 0.85f, capRect.top + 1.6f, capRect.right - rx * 0.85f, capRect.top + 1.6f, rimHighlightPaint)

            // Crisp border
            val bStroke = Paint(strokePaint).apply {
                strokeWidth = (1.2f + 0.9f * effPressGlow) * density.coerceAtLeast(1f)
                color = lerpColor(normalStroke, activeStroke, effPressGlow)
            }
            canvas.drawRoundRect(capRect, rx, rx, bStroke)

            drawTextLabel(canvas, capRect.centerX(), capRect.centerY(), getLabel(), min(capRect.width(), capRect.height()) * 0.34f, capRect.width() - padX * 2, buttonStyle)
            canvas.restore()
        } else {
            val rx = min(w, h) * 0.38f
            // Drop shadow
            canvas.drawRoundRect(RectF(rect.left + 2f, rect.top + 3.5f, rect.right + 2f, rect.bottom + 3.5f), rx, rx, shadowPaint)

            val offTop = Color.parseColor("#D9232936")
            val offBot = Color.parseColor("#D9141822")
            apply3dGradient(
                rect,
                lerpColor(offTop, activeTop, effGlow),
                lerpColor(offBot, activeBot, effGlow),
            )
            if (effGlow > 0.02f) {
                val glowRect = RectF(rect.left - 3f, rect.top - 3f, rect.right + 3f, rect.bottom + 3f)
                canvas.drawRoundRect(glowRect, rx + 3f, rx + 3f, activeGlowPaint)
            }
            if (buttonGlow > 0f) {
                val glowRect = RectF(rect.left - 3f, rect.top - 3f, rect.right + 3f, rect.bottom + 3f)
                canvas.drawRoundRect(glowRect, rx + 3f, rx + 3f, activeGlowPaint)
            }
            canvas.drawRoundRect(rect, rx, rx, bgPaint)
            bgPaint.shader = null
            canvas.drawLine(rect.left + rx, rect.top + 2f, rect.right - rx, rect.top + 2f, rimHighlightPaint)
            canvas.drawRoundRect(rect, rx, rx, if (effGlow > 0.2f) activeStrokePaint else strokePaint)

            val baseFg = if (!isToggledOn) Color.parseColor("#808A98") else palette.labelText
            val fgColor = lerpColor(baseFg, palette.accentGlow, buttonGlow)
            iconPaint.color = fgColor
            textPaint.color = fgColor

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
                LayoutComponent.BUTTON_SCREENSHOT -> drawScreenshotIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS -> drawToggleExtraIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_LOCK_ROTATION -> drawLockRotationIcon(canvas, cx, cy, iconSize)
                LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK -> drawStickIcon(canvas, cx, cy, iconSize)
                else -> {
                    val label = getLabel().ifBlank { "BTN" }
                    drawTextLabel(canvas, cx, cy, label, min(w, h) * 0.35f, w - padding * 2, buttonStyle)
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
        val s = size * 1.08f
        val left = cx - s * 0.5f
        val top = cy - s * 0.5f
        fun px(nx: Float) = left + nx * s
        fun py(ny: Float) = top + ny * s

        val strokeW = (size * 0.085f).coerceIn(2.0f, 3.8f)
        val mainStroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val arrowStroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = (strokeW * 0.82f).coerceAtLeast(1.7f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val shadowStroke = Paint(iconShadowPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val glyphPath = Path().apply {
            // Top-left Wen glyph
            moveTo(px(0.28f), py(0.11f))
            lineTo(px(0.28f), py(0.20f))
            moveTo(px(0.10f), py(0.21f))
            lineTo(px(0.46f), py(0.21f))
            moveTo(px(0.39f), py(0.21f))
            quadTo(px(0.35f), py(0.36f), px(0.14f), py(0.47f))
            moveTo(px(0.19f), py(0.26f))
            quadTo(px(0.25f), py(0.38f), px(0.44f), py(0.47f))

            // Bottom-right A glyph
            moveTo(px(0.55f), py(0.88f))
            lineTo(px(0.71f), py(0.48f))
            lineTo(px(0.87f), py(0.88f))
            moveTo(px(0.60f), py(0.75f))
            lineTo(px(0.82f), py(0.75f))
        }

        val swapPath = Path().apply {
            // Top-right bidirectional swap curve + head
            moveTo(px(0.56f), py(0.17f))
            quadTo(px(0.78f), py(0.17f), px(0.81f), py(0.39f))
            moveTo(px(0.73f), py(0.34f))
            lineTo(px(0.81f), py(0.40f))
            lineTo(px(0.86f), py(0.31f))

            // Bottom-left bidirectional swap curve + head
            moveTo(px(0.44f), py(0.83f))
            quadTo(px(0.22f), py(0.83f), px(0.19f), py(0.61f))
            moveTo(px(0.27f), py(0.66f))
            lineTo(px(0.19f), py(0.60f))
            lineTo(px(0.14f), py(0.69f))
        }

        canvas.save()
        canvas.translate(0f, 1.5f)
        canvas.drawPath(glyphPath, shadowStroke)
        canvas.restore()

        canvas.drawPath(glyphPath, mainStroke)
        canvas.drawPath(swapPath, arrowStroke)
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

    private fun drawScreenshotIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val w = size * 0.84f
        val h = size * 0.58f
        val stroke = Paint(iconPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        val body = RectF(cx - w / 2f, cy - h / 2f + size * 0.06f, cx + w / 2f, cy + h / 2f + size * 0.06f)
        canvas.drawRoundRect(body, 4f, 4f, stroke)
        val topBump = RectF(cx - w * 0.20f, body.top - size * 0.14f, cx + w * 0.20f, body.top)
        canvas.drawRoundRect(topBump, 2.5f, 2.5f, stroke)
        canvas.drawCircle(cx, body.centerY(), size * 0.17f, stroke)
    }
}
