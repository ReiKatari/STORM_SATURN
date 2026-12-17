package com.stormsaturn.emulator.ui.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.stormsaturn.emulator.domain.model.Input
import kotlin.math.hypot
import kotlin.math.min

/**
 * 6-button Sega Saturn arc cluster view ("X Y Z" upper row, "A B C" lower row)
 * styled identically to STORM SATURN 3D beveled controls with live press glow and scale.
 */
class ModernButtonsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

    init {
        ButtonThemeManager.init(context)
    }

    var buttonSpread: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.6f, 1.6f)
            invalidate()
        }

    var buttonInnerScale: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.6f, 1.4f)
            invalidate()
        }

    private val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val plateStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#59000000")
    }
    private val buttonBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val buttonBevelLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#88FFFFFF")
    }
    private val buttonBevelDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#88000000")
    }
    private val activeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val textShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B3000000")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private data class SaturnFaceButton(
        val input: Input,
        val label: String,
        val nx: Float,
        val ny: Float,
    )

    var isStvArcadeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val saturnButtons = listOf(
        SaturnFaceButton(Input.X, "X", 0.19f, 0.27f),
        SaturnFaceButton(Input.Y, "Y", 0.50f, 0.21f),
        SaturnFaceButton(Input.Z, "Z", 0.81f, 0.27f),
        SaturnFaceButton(Input.A, "A", 0.19f, 0.74f),
        SaturnFaceButton(Input.B, "B", 0.50f, 0.67f),
        SaturnFaceButton(Input.C, "C", 0.81f, 0.74f),
    )

    private val stvArcadeButtons = listOf(
        SaturnFaceButton(Input.X, "4", 0.19f, 0.27f),
        SaturnFaceButton(Input.Y, "5", 0.50f, 0.21f),
        SaturnFaceButton(Input.Z, "6", 0.81f, 0.27f),
        SaturnFaceButton(Input.A, "1", 0.19f, 0.74f),
        SaturnFaceButton(Input.B, "2", 0.50f, 0.67f),
        SaturnFaceButton(Input.C, "3", 0.81f, 0.74f),
    )

    private val buttons: List<SaturnFaceButton>
        get() = if (isStvArcadeMode) stvArcadeButtons else saturnButtons

    private var pressedInputs: Set<Input> = emptySet()
    private val buttonScales = mutableMapOf<Input, Float>()
    private val buttonGlows = mutableMapOf<Input, Float>()
    private val buttonAnimators = mutableMapOf<Input, ValueAnimator>()
    private val stickyLockedInputs = mutableSetOf<Input>()
    private val holdTimerRunnables = mutableMapOf<Input, Runnable>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pressInterpolator = DecelerateInterpolator(1.5f)
    private val releaseInterpolator = OvershootInterpolator(1.4f)

    private fun animateButton(input: Input, pressed: Boolean) {
        buttonAnimators.remove(input)?.cancel()
        val startScale = buttonScales[input] ?: 1.0f
        val targetScale = if (pressed) 0.90f else 1.0f
        val startGlow = buttonGlows[input] ?: if (pressed) 0f else 1f
        val targetGlow = if (pressed || input in stickyLockedInputs) 1.0f else 0.0f

        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (pressed) 75L else 125L
            interpolator = if (pressed) pressInterpolator else releaseInterpolator
            addUpdateListener { va ->
                val t = va.animatedFraction
                buttonScales[input] = startScale + (targetScale - startScale) * t
                buttonGlows[input] = (startGlow + (targetGlow - startGlow) * t).coerceIn(0f, 1f)
                invalidate()
            }
            start()
        }
        buttonAnimators[input] = anim
    }

    private fun computeLayout(w: Float, h: Float): Pair<Float, List<Triple<SaturnFaceButton, Float, Float>>> {
        val baseRadius = (min(w / 3.3f, h / 2.25f) * 0.46f * buttonInnerScale).coerceAtLeast(14f)
        val cx = w / 2f
        val cy = h / 2f
        val list = buttons.map { b ->
            val bx = cx + (b.nx * w - cx) * buttonSpread
            val by = cy + (b.ny * h - cy) * buttonSpread
            Triple(b, bx, by)
        }
        return baseRadius to list
    }

    /** Multi-touch hit test matching exact STORM DS/3DS ergonomics across all 6 buttons. */
    fun hitTestInput(x: Float, y: Float): Input? {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return null
        val (baseRadius, list) = computeLayout(w, h)
        val maxHitDist = baseRadius * 1.38f
        var best: Input? = null
        var bestDist = maxHitDist
        for ((btn, bx, by) in list) {
            val d = hypot(x - bx, y - by)
            if (d <= bestDist) {
                bestDist = d
                best = btn.input
            }
        }
        return best
    }

    override fun updatePressedInputs(pressedInputs: Set<Input>) {
        if (this.pressedInputs == pressedInputs) return
        val prevPressed = this.pressedInputs
        this.pressedInputs = pressedInputs
        for (btn in buttons) {
            val inp = btn.input
            val isPressed = inp in pressedInputs
            val wasPressed = inp in prevPressed
            if (isPressed && !wasPressed) {
                stickyLockedInputs.remove(inp)
                val r = Runnable {
                    stickyLockedInputs.add(inp)
                    buttonGlows[inp] = 1.0f
                    invalidate()
                }
                holdTimerRunnables.remove(inp)?.let { mainHandler.removeCallbacks(it) }
                holdTimerRunnables[inp] = r
                mainHandler.postDelayed(r, 3000L)
                animateButton(inp, pressed = true)
            } else if (!isPressed && wasPressed) {
                holdTimerRunnables.remove(inp)?.let { mainHandler.removeCallbacks(it) }
                stickyLockedInputs.remove(inp)
                animateButton(inp, pressed = false)
            }
        }
    }

    override fun onDetachedFromWindow() {
        holdTimerRunnables.values.forEach { mainHandler.removeCallbacks(it) }
        holdTimerRunnables.clear()
        buttonAnimators.values.forEach { it.cancel() }
        buttonAnimators.clear()
        stickyLockedInputs.clear()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val style = ButtonThemeManager.currentStyle
        val palette = ButtonThemeManager.paletteFor(style)
        val (baseRadius, coords) = computeLayout(w, h)

        // Subtle Saturn arc backing plate matching STORM DS backing plate feel
        val platePad = baseRadius * 0.35f
        val plateRect = RectF(platePad, platePad, w - platePad, h - platePad)
        val accentR = Color.red(palette.accentGlow)
        val accentG = Color.green(palette.accentGlow)
        val accentB = Color.blue(palette.accentGlow)
        platePaint.color = Color.argb(38, Color.red(palette.housingBg), Color.green(palette.housingBg), Color.blue(palette.housingBg))
        plateStrokePaint.color = Color.argb(72, accentR, accentG, accentB)
        val corner = baseRadius * 0.9f
        canvas.drawRoundRect(plateRect, corner, corner, platePaint)
        canvas.drawRoundRect(plateRect, corner, corner, plateStrokePaint)

        textPaint.textSize = baseRadius * 0.88f
        textShadowPaint.textSize = textPaint.textSize
        val textBaselineOffset = (textPaint.descent() + textPaint.ascent()) / 2f

        coords.forEach { (button, bx, by) ->
            val scale = buttonScales[button.input] ?: 1.0f
            val glow = buttonGlows[button.input] ?: 0.0f
            val active = (button.input in pressedInputs) || (button.input in stickyLockedInputs)
            val r = baseRadius * scale

            canvas.save()

            // 1. Soft drop shadow shifted slightly down on release, tighter on press
            val shadowShiftY = 3.5f * (1f - glow * 0.55f)
            canvas.drawCircle(bx + 1f, by + shadowShiftY, r * 1.03f, shadowPaint)

            // 2. Active halo ring
            if (glow > 0.01f) {
                activeGlowPaint.color = Color.argb((glow * 120f).toInt().coerceIn(0, 255), accentR, accentG, accentB)
                canvas.drawCircle(bx, by, r * (1.06f + 0.14f * glow), activeGlowPaint)
            }

            // 3. 3D RadialGradient concave cap shading with distinct ABC/XYZ per-cap colors
            val customCap = palette.capColorFor(button.label)
            val baseDark = if (customCap != null) {
                Color.rgb(
                    (Color.red(customCap) * 0.58f).toInt().coerceIn(0, 255),
                    (Color.green(customCap) * 0.58f).toInt().coerceIn(0, 255),
                    (Color.blue(customCap) * 0.58f).toInt().coerceIn(0, 255),
                )
            } else {
                palette.thumbDark
            }
            val topColor = if (customCap != null) {
                if (active) customCap else Color.rgb(
                    (Color.red(customCap) + 34).coerceAtMost(255),
                    (Color.green(customCap) + 34).coerceAtMost(255),
                    (Color.blue(customCap) + 34).coerceAtMost(255),
                )
            } else if (active) {
                palette.thumbDark
            } else {
                Color.rgb(
                    (Color.red(palette.housingBg) + 28).coerceAtMost(255),
                    (Color.green(palette.housingBg) + 28).coerceAtMost(255),
                    (Color.blue(palette.housingBg) + 28).coerceAtMost(255),
                )
            }
            val centerHighlight = if (active) baseDark else topColor
            val edgeColor = if (active) topColor else baseDark
            buttonBodyPaint.shader = RadialGradient(
                bx - r * 0.25f,
                by - r * 0.28f,
                r * 1.25f,
                centerHighlight,
                edgeColor,
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(bx, by, r, buttonBodyPaint)
            buttonBodyPaint.shader = null

            // Concave finger depression ring on face caps
            val dishR = r * 0.72f
            canvas.drawCircle(bx, by, dishR, buttonBevelDarkPaint.apply { strokeWidth = 2f })
            buttonBevelDarkPaint.strokeWidth = 3.5f

            // 4. Inner specular top rim & lower shadow rim
            canvas.drawArc(
                bx - r + 2f, by - r + 2f, bx + r - 2f, by + r - 2f,
                200f, 140f, false, buttonBevelLightPaint,
            )
            canvas.drawArc(
                bx - r + 2f, by - r + 2f, bx + r - 2f, by + r - 2f,
                20f, 140f, false, buttonBevelDarkPaint,
            )

            // 5. Outer contour stroke
            val capGlow = customCap ?: palette.accentGlow
            activeStrokePaint.color = if (glow > 0.2f) palette.accentGlow else if (customCap != null) Color.argb(175, Color.red(capGlow), Color.green(capGlow), Color.blue(capGlow)) else palette.housingStroke
            activeStrokePaint.strokeWidth = 3f + glow * 1.8f
            canvas.drawCircle(bx, by, r, activeStrokePaint)

            // 6. Lettering
            val lightBg = (Color.red(topColor) * 0.299 + Color.green(topColor) * 0.587 + Color.blue(topColor) * 0.114) > 180
            textPaint.color = if (glow > 0.2f) palette.accentGlow else if (customCap != null && lightBg) 0xFF0F172A.toInt() else palette.labelText
            val ty = by - textBaselineOffset
            canvas.drawText(button.label, bx, ty + 1.5f, textShadowPaint)
            canvas.drawText(button.label, bx, ty, textPaint)

            canvas.restore()
        }
    }
}
