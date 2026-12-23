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
    private val socketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val socketRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val skirtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dishStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val specularArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val specArcRect = RectF()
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

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun lerpColor(startColor: Int, endColor: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(startColor) + (Color.alpha(endColor) - Color.alpha(startColor)) * f).toInt().coerceIn(0, 255)
        val r = (Color.red(startColor) + (Color.red(endColor) - Color.red(startColor)) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(startColor) + (Color.green(endColor) - Color.green(startColor)) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(startColor) + (Color.blue(endColor) - Color.blue(startColor)) * f).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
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

        val density = resources.displayMetrics.density
        val padPx = 6f * density
        val normalStrokePx = (1.4f * density).coerceAtLeast(1.4f)
        val pressedStrokePx = (2.5f * density).coerceAtLeast(2.5f)
        val targetPressedScale = 0.90f

        textPaint.textSize = baseRadius * 0.86f
        textShadowPaint.textSize = textPaint.textSize
        val textBaselineOffset = (textPaint.descent() + textPaint.ascent()) / 2f

        coords.forEach { (button, bx, by) ->
            val scale = buttonScales[button.input] ?: 1.0f
            val glow = buttonGlows[button.input] ?: 0.0f
            val active = (button.input in pressedInputs) || (button.input in stickyLockedInputs)
            val pressAnim = ((1f - scale) / (1f - targetPressedScale)).coerceIn(0f, 1f)
            val effGlow = maxOf(pressAnim, glow)
            val r = baseRadius * 0.94f
            val skirtDepth = (4.4f * density).coerceAtMost(r * 0.20f)
            val capY = by + skirtDepth * 0.80f * pressAnim
            val capScale = 1f - 0.032f * pressAnim
            val capR = r * capScale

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
                Color.rgb(
                    (Color.red(customCap) + 34).coerceAtMost(255),
                    (Color.green(customCap) + 34).coerceAtMost(255),
                    (Color.blue(customCap) + 34).coerceAtMost(255),
                )
            } else {
                Color.rgb(
                    (Color.red(palette.housingBg) + 28).coerceAtMost(255),
                    (Color.green(palette.housingBg) + 28).coerceAtMost(255),
                    (Color.blue(palette.housingBg) + 28).coerceAtMost(255),
                )
            }
            val borderGlow = if (customCap != null) lerpColor(customCap, palette.accentGlow, effGlow) else palette.accentGlow

            // 1. Soft dark radial contact shadow socket + subtle rim stroke
            val sockCenterY = by + skirtDepth * 0.45f
            val sockR = r + padPx * 0.85f
            socketPaint.shader = RadialGradient(
                bx,
                sockCenterY,
                sockR,
                intArrayOf(0xCC030509.toInt(), 0x88070B12.toInt(), Color.TRANSPARENT),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(bx, sockCenterY, sockR, socketPaint)
            socketPaint.shader = null
            socketRimPaint.strokeWidth = (1.6f * density).coerceAtLeast(1.6f)
            socketRimPaint.color = lerpColor(Color.argb(36, 255, 255, 255), withAlpha(borderGlow, 0.55f), effGlow)
            canvas.drawCircle(bx, by + skirtDepth * 0.35f, r + 1.8f, socketRimPaint)

            // 2. Pressed radial glow halo
            if (effGlow > 0.01f) {
                val glowR = r * (1.16f + 0.14f * effGlow)
                activeGlowPaint.shader = RadialGradient(
                    bx,
                    capY,
                    glowR,
                    withAlpha(borderGlow, 0.44f * effGlow),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(bx, capY, glowR, activeGlowPaint)
                activeGlowPaint.shader = null
            }

            // 3. 3-step extruded 3D dark skirt
            val baseSkirtY = by + skirtDepth * (1f - 0.12f * pressAnim)
            val skirtDark = lerpColor(baseDark, Color.BLACK, 0.58f)
            val skirtMid = lerpColor(baseDark, Color.BLACK, 0.34f)
            skirtPaint.color = Color.argb(143, 0, 0, 0)
            canvas.drawCircle(bx, baseSkirtY + 2f, capR * 1.01f, skirtPaint)
            for (step in 3 downTo 1) {
                val t = step / 3f
                skirtPaint.color = lerpColor(skirtMid, skirtDark, t)
                canvas.drawCircle(bx, capY + (baseSkirtY - capY) * t, capR, skirtPaint)
            }

            // 4. Beveled outer vertical/radial gradient cap
            val outerTop = if (active) baseDark else lerpColor(topColor, Color.WHITE, 0.18f)
            val outerBot = if (active) topColor else baseDark
            buttonBodyPaint.shader = LinearGradient(
                bx,
                capY - capR,
                bx,
                capY + capR,
                outerTop,
                outerBot,
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(bx, capY, capR, buttonBodyPaint)
            buttonBodyPaint.shader = null

            // 5. Sculpted inner thumb dish (0.78f * capR)
            val dishR = capR * 0.78f
            dishPaint.shader = LinearGradient(
                bx,
                capY - dishR,
                bx,
                capY + dishR,
                lerpColor(baseDark, Color.BLACK, 0.24f),
                lerpColor(baseDark, topColor, 0.65f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(bx, capY, dishR, dishPaint)
            dishPaint.shader = null

            // 6. Upper specular highlight arc (205..335 deg)
            val specInset = (2.5f * density).coerceAtMost(capR * 0.15f)
            specularArcPaint.strokeWidth = (2.0f * density).coerceAtLeast(2.0f)
            specularArcPaint.color = lerpColor(Color.argb(76, 255, 255, 255), withAlpha(borderGlow, 0.75f), effGlow)
            specArcRect.set(
                bx - capR + specInset,
                capY - capR + specInset,
                bx + capR - specInset,
                capY + capR - specInset,
            )
            canvas.drawArc(specArcRect, 205f, 130f, false, specularArcPaint)

            // 7. Crisp border + pressed dish ring
            val idleBorder = if (customCap != null) withAlpha(customCap, 0.70f) else palette.housingStroke
            activeStrokePaint.color = lerpColor(idleBorder, borderGlow, effGlow)
            activeStrokePaint.strokeWidth = normalStrokePx + (pressedStrokePx - normalStrokePx) * effGlow
            canvas.drawCircle(bx, capY, (capR - 0.8f).coerceAtLeast(1f), activeStrokePaint)
            if (effGlow > 0.01f) {
                dishStrokePaint.strokeWidth = (1.6f * density).coerceAtLeast(1.6f)
                dishStrokePaint.color = withAlpha(borderGlow, 0.42f * effGlow)
                canvas.drawCircle(bx, capY, dishR, dishStrokePaint)
            }

            // 8. Lettering moved down to capY and scaled in sync
            val lightBg = (Color.red(topColor) * 0.299 + Color.green(topColor) * 0.587 + Color.blue(topColor) * 0.114) > 180
            textPaint.color = if (effGlow > 0.2f) palette.accentGlow else if (customCap != null && lightBg) 0xFF0F172A.toInt() else palette.labelText
            canvas.save()
            canvas.translate(bx, capY)
            canvas.scale(capScale, capScale)
            canvas.drawText(button.label, 0f, -textBaselineOffset + 1.5f, textShadowPaint)
            canvas.drawText(button.label, 0f, -textBaselineOffset, textPaint)
            canvas.restore()
        }
    }
}
