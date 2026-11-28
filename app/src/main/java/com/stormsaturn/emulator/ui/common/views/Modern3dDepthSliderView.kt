package com.stormsaturn.emulator.ui.common.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Compact 3D Depth slider track preview for layout editor.
 */
class Modern3dDepthSliderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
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
        bgPaint.color = palette.housingBg
        strokePaint.color = palette.housingStroke
        thumbPaint.color = palette.accentGlow

        val rect = RectF(4f, 4f, w - 4f, h - 4f)
        val corner = w * 0.4f
        canvas.drawRoundRect(rect, corner, corner, bgPaint)
        canvas.drawRoundRect(rect, corner, corner, strokePaint)
        canvas.drawCircle(w / 2f, h * 0.62f, w * 0.28f, thumbPaint)
    }
}
