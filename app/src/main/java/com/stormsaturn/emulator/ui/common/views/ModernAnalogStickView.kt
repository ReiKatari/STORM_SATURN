package com.stormsaturn.emulator.ui.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import com.stormsaturn.emulator.domain.model.Input
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Sega Saturn 3D Control Pad analog stick view with STORM DS/3DS 3D cap bevel,
 * concentric gate rings, 8 cardinal/diagonal ticks, and spring-return physics.
 */
class ModernAnalogStickView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

    private val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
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
    var isRightStick: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private var returnAnimator: ValueAnimator? = null
    private val springInterpolator = OvershootInterpolator(1.35f)

    init {
        ButtonThemeManager.init(context)
    }

    override fun updatePressedInputs(pressedInputs: Set<Input>) {
        if (pressedInputs.isEmpty() && active) {
            updateStickPosition(0f, 0f, isActive = false)
        }
    }

    fun updateStickPosition(nx: Float, ny: Float, isActive: Boolean) {
        val cx = nx.coerceIn(-1f, 1f)
        val cy = ny.coerceIn(-1f, 1f)
        if (isActive) {
            returnAnimator?.cancel()
            if (normX != cx || normY != cy || active != isActive) {
                normX = cx
                normY = cy
                active = true
                invalidate()
            }
        } else {
            active = false
            val startX = normX
            val startY = normY
            if (startX == 0f && startY == 0f) {
                invalidate()
                return
            }
            returnAnimator?.cancel()
            returnAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 145L
                interpolator = springInterpolator
                addUpdateListener { va ->
                    val f = 1f - va.animatedFraction
                    normX = startX * f
                    normY = startY * f
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        returnAnimator?.cancel()
        returnAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val palette = ButtonThemeManager.paletteFor(ButtonThemeManager.currentStyle)
        wellPaint.color = palette.housingBg
        strokePaint.color = if (active) palette.accentGlow else palette.housingStroke
        ringPaint.color = Color.argb(
            95,
            Color.red(palette.housingStroke),
            Color.green(palette.housingStroke),
            Color.blue(palette.housingStroke),
        )

        val cx = w / 2f
        val cy = h / 2f
        val r = min(w, h) * 0.44f
        val maxTravel = r * 0.42f
        val tx = cx + normX * maxTravel
        val ty = cy + normY * maxTravel
        val thumbR = r * 0.52f

        // Outer gate well + concentric 3D Control Pad guide rings
        canvas.drawCircle(cx, cy, r, wellPaint)
        canvas.drawCircle(cx, cy, r, strokePaint)
        canvas.drawCircle(cx, cy, r * 0.72f, ringPaint)
        canvas.drawCircle(cx, cy, r * 0.42f, ringPaint)

        // 8 cardinal & diagonal ticks on the gate perimeter
        for (i in 0 until 8) {
            val angle = i * (Math.PI / 4.0)
            val tickLen = if (i % 2 == 0) r * 0.14f else r * 0.08f
            val x1 = cx + (r * cos(angle)).toFloat()
            val y1 = cy + (r * sin(angle)).toFloat()
            val x2 = cx + ((r - tickLen) * cos(angle)).toFloat()
            val y2 = cy + ((r - tickLen) * sin(angle)).toFloat()
            canvas.drawLine(x1, y1, x2, y2, ringPaint)
        }

        // Shifting shadow + 3D radial cap
        canvas.drawCircle(tx - normX * 2f, ty + 3.5f - normY * 2f, thumbR, shadowPaint)
        thumbPaint.shader = RadialGradient(
            tx - thumbR * 0.25f,
            ty - thumbR * 0.28f,
            thumbR * 1.25f,
            if (active) palette.thumbDark else palette.thumbLight,
            palette.thumbDark,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(tx, ty, thumbR, thumbPaint)
        thumbPaint.shader = null
        canvas.drawCircle(tx, ty, thumbR * 0.64f, ringPaint)
        canvas.drawArc(
            tx - thumbR + 2f, ty - thumbR + 2f, tx + thumbR - 2f, ty + thumbR - 2f,
            200f, 140f, false, highlightPaint,
        )
        canvas.drawCircle(tx, ty, thumbR, strokePaint)
        if (isRightStick) {
            badgePaint.color = Color.argb(175, 255, 255, 255)
            badgePaint.textSize = thumbR * 0.72f
            val fm = badgePaint.fontMetrics
            val baseline = ty - (fm.ascent + fm.descent) / 2f
            canvas.drawText("R", tx, baseline, badgePaint)
        }
    }
}
