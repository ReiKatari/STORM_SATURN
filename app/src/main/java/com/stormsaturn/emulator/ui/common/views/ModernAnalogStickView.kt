package com.stormsaturn.emulator.ui.common.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Sega Saturn 3D Control Pad analog stick view for layout editor preview.
 */
class ModernAnalogStickView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    init {
        ButtonThemeManager.init(context)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val palette = ButtonThemeManager.paletteFor(ButtonThemeManager.currentStyle)
        wellPaint.color = palette.housingBg
        strokePaint.color = palette.housingStroke
        thumbPaint.color = palette.thumbLight

        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) * 0.44f
        canvas.drawCircle(cx, cy, r, wellPaint)
        canvas.drawCircle(cx, cy, r, strokePaint)
        canvas.drawCircle(cx, cy, r * 0.56f, thumbPaint)
        canvas.drawCircle(cx, cy, r * 0.56f, strokePaint)
    }
}
