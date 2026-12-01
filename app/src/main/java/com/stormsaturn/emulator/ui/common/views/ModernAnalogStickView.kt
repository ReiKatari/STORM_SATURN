package com.stormsaturn.emulator.ui.common.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Sega Saturn 3D Control Pad analog stick view with STORM DS/3DS 3D cap bevel and live deflection.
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
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#55000000")
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#77FFFFFF")
    }

    private var normX: Float = 0f
    private var normY: Float = 0f
    private var active: Boolean = false

    init {
        ButtonThemeManager.init(context)
    }

    fun updateStickPosition(nx: Float, ny: Float, isActive: Boolean) {
        val cx = nx.coerceIn(-1f, 1f)
        val cy = ny.coerceIn(-1f, 1f)
        if (normX != cx || normY != cy || active != isActive) {
            normX = cx
            normY = cy
            active = isActive
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val palette = ButtonThemeManager.paletteFor(ButtonThemeManager.currentStyle)
        wellPaint.color = palette.housingBg
        strokePaint.color = if (active) palette.accentGlow else palette.housingStroke
        thumbPaint.color = if (active) palette.thumbDark else palette.thumbLight

        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) * 0.44f
        val maxTravel = r * 0.42f
        val tx = cx + normX * maxTravel
        val ty = cy + normY * maxTravel
        val thumbR = r * 0.52f

        canvas.drawCircle(cx, cy, r, wellPaint)
        canvas.drawCircle(cx, cy, r, strokePaint)
        canvas.drawCircle(tx, ty + 3f, thumbR, shadowPaint)
        canvas.drawCircle(tx, ty, thumbR, thumbPaint)
        canvas.drawArc(
            tx - thumbR + 2f, ty - thumbR + 2f, tx + thumbR - 2f, ty + thumbR - 2f,
            200f, 140f, false, highlightPaint,
        )
        canvas.drawCircle(tx, ty, thumbR, strokePaint)
    }
}
