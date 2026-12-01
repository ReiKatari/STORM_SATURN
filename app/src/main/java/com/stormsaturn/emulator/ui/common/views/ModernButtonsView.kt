package com.stormsaturn.emulator.ui.common.views

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import com.stormsaturn.emulator.domain.model.Input
import kotlin.math.hypot
import kotlin.math.min

/**
 * 6-button Sega Saturn arc cluster view ("X Y Z" upper row, "A B C" lower row)
 * styled identically to STORM DS / STORM 3DS 3D beveled controls with live press glow and scale.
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

    private val buttons = listOf(
        SaturnFaceButton(Input.X, "X", 0.19f, 0.27f),
        SaturnFaceButton(Input.Y, "Y", 0.50f, 0.21f),
        SaturnFaceButton(Input.Z, "Z", 0.81f, 0.27f),
        SaturnFaceButton(Input.A, "A", 0.19f, 0.74f),
        SaturnFaceButton(Input.B, "B", 0.50f, 0.67f),
        SaturnFaceButton(Input.C, "C", 0.81f, 0.74f),
    )

    private var pressedInputs: Set<Input> = emptySet()

    private fun computeLayout(w: Float, h: Float): Pair<Float, List<Triple<SaturnFaceButton, Float, Float>>> {
        val baseRadius = (min(w / 3.3f, h / 2.25f) * 0.44f * buttonInnerScale).coerceAtLeast(12f)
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
        if (this.pressedInputs != pressedInputs) {
            this.pressedInputs = pressedInputs
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val style = ButtonThemeManager.currentStyle
        val palette = ButtonThemeManager.paletteFor(style)
        val (baseRadius, coords) = computeLayout(w, h)

        // Subtle Saturn arc backing plate matching STORM DS diamond backing plate feel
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
            val active = button.input in pressedInputs
            val r = if (active) baseRadius * 0.90f else baseRadius

            // 1. Soft drop shadow
            canvas.drawCircle(bx, by + 3.5f, r, shadowPaint)

            // 2. Active halo ring
            if (active) {
                activeGlowPaint.color = Color.argb(96, accentR, accentG, accentB)
                canvas.drawCircle(bx, by, r * 1.18f, activeGlowPaint)
            }

            // 3. Cap fill (solid beveled feel)
            buttonBodyPaint.color = if (active) palette.thumbDark else palette.housingBg
            canvas.drawCircle(bx, by, r, buttonBodyPaint)

            // 4. Inner rim bevel highlight & dark lower bevel
            canvas.drawArc(
                bx - r + 2f, by - r + 2f, bx + r - 2f, by + r - 2f,
                200f, 140f, false, buttonBevelLightPaint,
            )
            canvas.drawArc(
                bx - r + 2f, by - r + 2f, bx + r - 2f, by + r - 2f,
                20f, 140f, false, buttonBevelDarkPaint,
            )

            // 5. Outer contour stroke
            activeStrokePaint.color = if (active) palette.accentGlow else palette.housingStroke
            activeStrokePaint.strokeWidth = if (active) 4.5f else 3f
            canvas.drawCircle(bx, by, r, activeStrokePaint)

            // 6. Lettering
            textPaint.color = if (active) palette.accentGlow else palette.labelText
            val ty = by - textBaselineOffset
            canvas.drawText(button.label, bx, ty + 1.5f, textShadowPaint)
            canvas.drawText(button.label, bx, ty, textPaint)
        }
    }
}
