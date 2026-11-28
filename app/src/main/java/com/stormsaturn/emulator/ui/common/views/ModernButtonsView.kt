package com.stormsaturn.emulator.ui.common.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.stormsaturn.emulator.domain.model.Input
import kotlin.math.min

/**
 * 6-button Sega Saturn arc cluster preview/editor view ("X Y Z" upper row, "A B C" lower row).
 */
class ModernButtonsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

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

    private var pressedInputs: Set<Input> = emptySet()

    private val textBounds = android.graphics.Rect()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private data class SaturnFaceButton(
        val input: Input,
        val label: String,
        val nx: Float,
        val ny: Float,
    )

    private val buttons = listOf(
        SaturnFaceButton(Input.X, "X", 0.20f, 0.27f),
        SaturnFaceButton(Input.Y, "Y", 0.50f, 0.21f),
        SaturnFaceButton(Input.Z, "Z", 0.80f, 0.27f),
        SaturnFaceButton(Input.A, "A", 0.20f, 0.72f),
        SaturnFaceButton(Input.B, "B", 0.50f, 0.65f),
        SaturnFaceButton(Input.C, "C", 0.80f, 0.72f),
    )

    init {
        ButtonThemeManager.init(context)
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

        val palette = ButtonThemeManager.paletteFor(ButtonThemeManager.currentStyle)
        val baseRadius = (min(w, h) * 0.145f * buttonInnerScale).coerceAtLeast(10f)
        val centerX = w / 2f
        val centerY = h / 2f
        textPaint.textSize = baseRadius * 0.92f

        buttons.forEach { button ->
            val active = button.input in pressedInputs
            bgPaint.color = if (active) palette.thumbDark else palette.housingBg
            strokePaint.color = if (active) palette.accentGlow else palette.housingStroke
            textPaint.color = if (active) palette.accentGlow else palette.labelText

            val bx = centerX + (button.nx * w - centerX) * buttonSpread
            val by = centerY + (button.ny * h - centerY) * buttonSpread
            val radius = if (active) baseRadius * 0.92f else baseRadius
            canvas.drawCircle(bx, by, radius, bgPaint)
            canvas.drawCircle(bx, by, radius, strokePaint)
            textPaint.getTextBounds(button.label, 0, button.label.length, textBounds)
            canvas.drawText(
                button.label,
                bx - textBounds.exactCenterX(),
                by - textBounds.exactCenterY(),
                textPaint,
            )
        }
    }
}
