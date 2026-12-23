package com.stormsaturn.emulator.ui.common.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import com.stormsaturn.emulator.domain.model.Input
import kotlin.math.min

class ModernDpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), IAnimatedInputView {

    init {
        ButtonThemeManager.init(context)
    }

    // Background well / shadow
    private val wellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#330F1117")
    }

    private val wellStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.parseColor("#33FFFFFF")
    }

    // Main D-Pad Body
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E6232730")
    }

    private val bevelLightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#80FFFFFF")
    }

    private val bevelDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#80000000")
    }

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#59000000")
    }

    // Center concave dish
    private val centerDishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#CC1A1C22")
    }

    private val centerDishRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#4DFFFFFF")
    }

    // Active Arm Press Glow
    private val activeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#6600E5FF")
    }

    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.parseColor("#FF00E5FF")
    }

    // Directional Arrow Indicators
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F0F4F8")
    }

    private val arrowShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#80000000")
    }

    private val dpadInputs = listOf(Input.UP, Input.LEFT, Input.DOWN, Input.RIGHT)
    private val directionScales = mutableMapOf<Input, Float>()
    private val directionGlows = mutableMapOf<Input, Float>()
    private val directionAnimators = mutableMapOf<Input, ValueAnimator>()
    private val pressInterpolator = android.view.animation.DecelerateInterpolator(1.5f)
    private val releaseInterpolator = android.view.animation.OvershootInterpolator(1.3f)
    var isStvArcadeMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }
    var leftControlMode: Int = 0 // 0=Saturn Disc/Cross, 1=Stick, 2=Invisible Floating Stick
        set(value) {
            if (field != value) {
                field = value.coerceIn(0, 2)
                invalidate()
            }
        }
    private var prevPressedDpad: Set<Input> = emptySet()

    private val stickyLockedInputs = mutableSetOf<Input>()
    private val holdTimerRunnables = mutableMapOf<Input, Runnable>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val dpadCamera = Camera()
    private val dpadMatrix = Matrix()
    private val skirtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerBevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerBevelStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val socketFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xD805070B.toInt()
    }
    private val socketShadowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(184, 0, 0, 0)
    }
    private val socketRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val arrowActiveStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val cradleCrescentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val cradleBounds = RectF()

    init {
        dpadInputs.forEach { input ->
            directionScales[input] = 1.0f
            directionGlows[input] = 0.0f
        }
    }

    private fun animateDirection(input: Input, pressed: Boolean) {
        directionAnimators.remove(input)?.cancel()
        val startScale = directionScales[input] ?: 1.0f
        val targetScale = if (pressed) 0.90f else 1.0f
        val startGlow = directionGlows[input] ?: 0.0f
        val targetGlow = if (pressed || input in stickyLockedInputs) 1.0f else 0.0f

        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (pressed) 70L else 120L
            interpolator = if (pressed) pressInterpolator else releaseInterpolator
            addUpdateListener { va ->
                val t = va.animatedFraction
                directionScales[input] = startScale + (targetScale - startScale) * t
                directionGlows[input] = (startGlow + (targetGlow - startGlow) * t).coerceIn(0f, 1f)
                invalidate()
            }
            start()
        }
        directionAnimators[input] = anim
    }

    override fun updatePressedInputs(pressedInputs: Set<Input>) {
        if (prevPressedDpad == pressedInputs) return
        val prev = prevPressedDpad
        prevPressedDpad = pressedInputs
        dpadInputs.forEach { input ->
            val isPressed = input in pressedInputs
            val wasPressed = input in prev

            if (isPressed && !wasPressed) {
                stickyLockedInputs.remove(input)
                val holdRunnable = Runnable {
                    stickyLockedInputs.add(input)
                    directionGlows[input] = 1.0f
                    invalidate()
                }
                holdTimerRunnables.remove(input)?.let { mainHandler.removeCallbacks(it) }
                holdTimerRunnables[input] = holdRunnable
                mainHandler.postDelayed(holdRunnable, 3000L)
                animateDirection(input, pressed = true)
            } else if (!isPressed && wasPressed) {
                holdTimerRunnables.remove(input)?.let { mainHandler.removeCallbacks(it) }
                stickyLockedInputs.remove(input)
                animateDirection(input, pressed = false)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val size = min(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val armWidth = size * 0.29f
        val armLength = size * 0.43f
        val cornerRadius = size * 0.05f

        val style = ButtonThemeManager.currentStyle
        val p = ButtonThemeManager.paletteFor(style)
        bodyPaint.color = p.thumbDark
        bevelLightPaint.color = p.housingStroke
        centerDishPaint.color = p.housingBg
        wellPaint.color = p.housingBg
        wellStrokePaint.color = p.housingStroke

        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val rawMode = if (leftControlMode != 0) {
            leftControlMode
        } else {
            val savedMode = prefs.getInt(
                com.stormsaturn.emulator.domain.model.input.LeftControlMode.PREF_KEY,
                if (prefs.getBoolean("pref_touch_dpad_stick_mode", false)) 1 else 0,
            )
            savedMode
        }
        val effMode = com.stormsaturn.emulator.domain.model.input.LeftControlMode.normalize(
            com.stormsaturn.emulator.domain.model.input.LeftControlMode.fromPrefValue(rawMode),
            isStvArcadeMode,
        ).prefValue

        // Authentic 8-way red ball-top arcade lever for Sega ST-V (Astro City)
        if (isStvArcadeMode && effMode != 2) {
            val gateR = armLength * 1.04f
            canvas.drawCircle(cx, cy, gateR, wellPaint)
            canvas.drawCircle(cx, cy, gateR, wellStrokePaint)
            val washerR = gateR * 0.56f
            val washerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                setStyle(Paint.Style.FILL)
                color = Color.parseColor("#E614171F")
            }
            canvas.drawCircle(cx, cy, washerR, washerPaint)
            canvas.drawCircle(cx, cy, washerR, centerDishRimPaint)
            for (deg in 0 until 360 step 45) {
                val rad = Math.toRadians(deg.toDouble())
                val r0 = gateR * 0.80f
                val r1 = gateR * 0.96f
                canvas.drawLine(
                    cx + (kotlin.math.cos(rad) * r0).toFloat(),
                    cy + (kotlin.math.sin(rad) * r0).toFloat(),
                    cx + (kotlin.math.cos(rad) * r1).toFloat(),
                    cy + (kotlin.math.sin(rad) * r1).toFloat(),
                    wellStrokePaint,
                )
            }
            val dx = (directionGlows[Input.RIGHT] ?: 0f) - (directionGlows[Input.LEFT] ?: 0f)
            val dy = (directionGlows[Input.DOWN] ?: 0f) - (directionGlows[Input.UP] ?: 0f)
            val norm = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
            val ux = if (norm > 1f) dx / norm else dx
            val uy = if (norm > 1f) dy / norm else dy
            val deflect = armLength * 0.44f
            val bx = cx + ux * deflect
            val by = cy + uy * deflect
            val ballR = armLength * 0.44f
            val shaftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                setStyle(Paint.Style.STROKE)
                strokeWidth = size * 0.085f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(cx, cy, bx, by, Color.parseColor("#FF525A66"), Color.parseColor("#FFDCE4EE"), Shader.TileMode.CLAMP)
            }
            canvas.drawLine(cx, cy, bx, by, shaftPaint)
            canvas.drawCircle(bx + size * 0.025f, by + size * 0.045f, ballR * 1.02f, shadowPaint)
            val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                setStyle(Paint.Style.FILL)
                shader = RadialGradient(
                    bx - ballR * 0.30f, by - ballR * 0.32f, ballR * 1.25f,
                    intArrayOf(Color.parseColor("#FFFF6B6B"), Color.parseColor("#FFE51C23"), Color.parseColor("#FF7F0000")),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(bx, by, ballR, ballPaint)
            val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                setStyle(Paint.Style.FILL)
                color = Color.argb(175, 255, 255, 255)
            }
            canvas.drawCircle(bx - ballR * 0.32f, by - ballR * 0.34f, ballR * 0.22f, specPaint)
            return
        }

        // Invisible Floating Stick mode
        if (effMode == 2) {
            val maxG = dpadInputs.maxOf { directionGlows[it] ?: 0f }
            val ringAlpha = (28 + (maxG * 140f).toInt()).coerceIn(28, 200)
            val faintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                setStyle(Paint.Style.STROKE)
                strokeWidth = 2.5f
                color = Color.argb(ringAlpha, Color.red(p.accentGlow), Color.green(p.accentGlow), Color.blue(p.accentGlow))
            }
            canvas.drawCircle(cx, cy, armLength * 0.92f, faintStroke)
            if (maxG > 0.02f) {
                val offsetX = ((directionGlows[Input.RIGHT] ?: 0f) - (directionGlows[Input.LEFT] ?: 0f)) * (armLength * 0.42f)
                val offsetY = ((directionGlows[Input.DOWN] ?: 0f) - (directionGlows[Input.UP] ?: 0f)) * (armLength * 0.42f)
                val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    setStyle(Paint.Style.FILL)
                    color = Color.argb((maxG * 175f).toInt().coerceIn(0, 220), Color.red(p.accentGlow), Color.green(p.accentGlow), Color.blue(p.accentGlow))
                }
                canvas.drawCircle(cx + offsetX, cy + offsetY, armLength * 0.36f, thumbPaint)
            }
            return
        }

        val isStickMode = (effMode == 1)
        if (isStickMode) {
            // Draw outer circular track
            canvas.drawCircle(cx, cy, armLength * 1.05f, wellPaint)
            canvas.drawCircle(cx, cy, armLength * 1.05f, wellStrokePaint)

            // Draw directional tick marks on ring
            val tickLen = armLength * 0.12f
            canvas.drawLine(cx, cy - armLength * 1.05f, cx, cy - armLength * 1.05f + tickLen, wellStrokePaint)
            canvas.drawLine(cx, cy + armLength * 1.05f, cx, cy + armLength * 1.05f - tickLen, wellStrokePaint)
            canvas.drawLine(cx - armLength * 1.05f, cy, cx - armLength * 1.05f + tickLen, cy, wellStrokePaint)
            canvas.drawLine(cx + armLength * 1.05f, cy, cx + armLength * 1.05f - tickLen, cy, wellStrokePaint)

            val offsetX = ((directionGlows[Input.RIGHT] ?: 0f) - (directionGlows[Input.LEFT] ?: 0f)) * (armLength * 0.38f)
            val offsetY = ((directionGlows[Input.DOWN] ?: 0f) - (directionGlows[Input.UP] ?: 0f)) * (armLength * 0.38f)
            val stickScale = dpadInputs.mapNotNull { directionScales[it] }.minOrNull() ?: 1.0f
            val stickCx = cx + offsetX
            val stickCy = cy + offsetY
            val stickRadius = armLength * 0.58f * stickScale

            // Shifting contact shadow
            canvas.drawCircle(stickCx + 2.5f * stickScale, stickCy + 4.5f * stickScale, stickRadius, shadowPaint)

            // Active glow using themed accent
            val maxStickGlow = dpadInputs.maxOf { directionGlows[it] ?: 0f }
            if (maxStickGlow > 0f) {
                activeGlowPaint.color = Color.argb(
                    (maxStickGlow * 130f).toInt().coerceIn(0, 255),
                    Color.red(p.accentGlow),
                    Color.green(p.accentGlow),
                    Color.blue(p.accentGlow),
                )
                canvas.drawCircle(stickCx, stickCy, stickRadius * 1.15f, activeGlowPaint)
            }

            // Cap body & bevel
            canvas.drawCircle(stickCx, stickCy, stickRadius, bodyPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius, bevelLightPaint)

            // Concave thumb dish
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.68f, centerDishPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.68f, centerDishRimPaint)
            canvas.drawCircle(stickCx, stickCy, stickRadius * 0.25f, bevelLightPaint)
            return
        }

        val density = resources.displayMetrics.density
        val upGlow = directionGlows[Input.UP] ?: 0f
        val downGlow = directionGlows[Input.DOWN] ?: 0f
        val leftGlow = directionGlows[Input.LEFT] ?: 0f
        val rightGlow = directionGlows[Input.RIGHT] ?: 0f
        val tiltX = rightGlow - leftGlow
        val tiltY = downGlow - upGlow
        val press = maxOf(upGlow, downGlow, leftGlow, rightGlow).coerceIn(0f, 1f)

        val skirtDepthPx = (5.5f * density).coerceAtMost(size * 0.042f)
        val crossArmLen = (armLength * 2f).coerceAtMost(size * 0.84f)
        val outerCornerR = (armWidth * 0.21f).coerceAtLeast(cornerRadius)
        val innerFilletR = (armWidth * 0.16f).coerceAtLeast(2f)

        // 1. Recessed dark cross socket housing + subtle rim border
        val socketPad = (armWidth * 0.14f).coerceIn(4f, (size - crossArmLen) * 0.38f)
        val socketPath = buildUnifiedCrossPath(
            cx = cx,
            cy = cy + 1.5f,
            armWidth = armWidth + socketPad * 2f,
            armLen = crossArmLen + socketPad * 2f,
            outerCornerRadius = outerCornerR + socketPad * 0.35f,
            innerFilletRadius = (innerFilletR - socketPad * 0.15f).coerceAtLeast(1.5f),
        )
        canvas.drawPath(socketPath, socketFillPaint)
        socketShadowStrokePaint.strokeWidth = (2.4f * density).coerceAtLeast(2f)
        canvas.drawPath(socketPath, socketShadowStrokePaint)
        socketRimPaint.strokeWidth = (1.5f * density).coerceAtLeast(1.5f)
        socketRimPaint.color = lerpColor(
            withAlpha(p.housingStroke, 0.38f),
            withAlpha(p.accentGlow, 0.70f),
            press * 0.50f,
        )
        canvas.drawPath(socketPath, socketRimPaint)

        // 2. 5-step extruded 3D dark skirt underneath dynamically shifting opposite tilt and compressing on press
        val capOffsetX = tiltX * skirtDepthPx * 0.14f
        val capOffsetY = press * skirtDepthPx * 0.36f + tiltY * skirtDepthPx * 0.22f
        val capAnchorX = cx + capOffsetX
        val capAnchorY = cy + capOffsetY
        val skirtBaseX = cx - tiltX * skirtDepthPx * 0.24f
        val skirtBaseY = cy + skirtDepthPx * (1f - 0.30f * downGlow + 0.22f * upGlow)
        val skirtDark = lerpColor(p.housingBg, Color.BLACK, 0.62f)
        val skirtMid = lerpColor(p.housingBg, Color.BLACK, 0.38f)

        val baseShadowPath = buildUnifiedCrossPath(
            cx = skirtBaseX,
            cy = skirtBaseY + 3f,
            armWidth = armWidth,
            armLen = crossArmLen,
            outerCornerRadius = outerCornerR,
            innerFilletRadius = innerFilletR,
        )
        skirtPaint.color = Color.argb(143, 0, 0, 0)
        canvas.drawPath(baseShadowPath, skirtPaint)

        for (step in 5 downTo 1) {
            val t = step / 5f
            val lx = skirtBaseX + (capAnchorX - skirtBaseX) * (1f - t)
            val ly = skirtBaseY + (capAnchorY - skirtBaseY) * (1f - t)
            val stepPath = buildUnifiedCrossPath(
                cx = lx,
                cy = ly,
                armWidth = armWidth,
                armLen = crossArmLen,
                outerCornerRadius = outerCornerR,
                innerFilletRadius = innerFilletR,
            )
            skirtPaint.color = lerpColor(skirtMid, skirtDark, t)
            canvas.drawPath(stepPath, skirtPaint)
        }

        // 3. Visible physical 3D perspective tilt + directional translation + slight press sink
        val crossPath = buildUnifiedCrossPath(
            cx = cx,
            cy = cy,
            armWidth = armWidth,
            armLen = crossArmLen,
            outerCornerRadius = outerCornerR,
            innerFilletRadius = innerFilletR,
        )
        val bevelInsetPx = (2.8f * density).coerceAtMost(armWidth * 0.14f)
        val innerCrossPath = buildUnifiedCrossPath(
            cx = cx,
            cy = cy,
            armWidth = (armWidth - bevelInsetPx * 2f).coerceAtLeast(8f),
            armLen = (crossArmLen - bevelInsetPx * 2f).coerceAtLeast(16f),
            outerCornerRadius = (outerCornerR - bevelInsetPx * 0.4f).coerceAtLeast(1f),
            innerFilletRadius = (innerFilletR + bevelInsetPx * 0.3f).coerceAtLeast(1f),
        )

        val capScale = 1f - 0.015f * press
        dpadCamera.save()
        dpadCamera.setLocation(0f, 0f, -28f)
        dpadCamera.rotateX(-tiltY * 8.5f)
        dpadCamera.rotateY(tiltX * 8.5f)
        dpadCamera.getMatrix(dpadMatrix)
        dpadCamera.restore()
        dpadMatrix.preScale(capScale, capScale)
        dpadMatrix.preTranslate(-cx, -cy)
        dpadMatrix.postTranslate(cx + capOffsetX, cy + capOffsetY)

        canvas.save()
        canvas.concat(dpadMatrix)

        // Sculpted beveled outer top cap
        val halfArmL = crossArmLen * 0.5f
        val lightTop = lerpColor(p.thumbDark, Color.WHITE, 0.14f)
        val darkBot = lerpColor(p.housingBg, Color.BLACK, 0.20f)
        val lx = (-tiltX).coerceIn(-1f, 1f)
        val ly = (-1f - tiltY * 0.6f).coerceIn(-1.4f, 0.6f)

        canvas.save()
        canvas.clipPath(crossPath)
        bodyPaint.shader = LinearGradient(
            cx + lx * halfArmL,
            cy + ly * halfArmL,
            cx - lx * halfArmL,
            cy - ly * halfArmL,
            intArrayOf(lightTop, p.thumbDark, darkBot),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(crossPath, bodyPaint)
        bodyPaint.shader = null

        if (press > 0.01f) {
            val glowCenterX = cx + tiltX * halfArmL * 0.62f
            val glowCenterY = cy + tiltY * halfArmL * 0.62f
            activeGlowPaint.shader = RadialGradient(
                glowCenterX,
                glowCenterY,
                crossArmLen * 0.50f,
                withAlpha(p.accentGlow, 0.50f * press),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(glowCenterX, glowCenterY, crossArmLen * 0.50f, activeGlowPaint)
            activeGlowPaint.shader = null
        }

        // Individual arm directional press glow accents
        val hw = armWidth * 0.5f
        val hl = halfArmL
        dpadInputs.forEach { input ->
            val glow = directionGlows[input] ?: 0f
            if (glow > 0.01f) {
                activeGlowPaint.color = withAlpha(p.accentGlow, glow * 0.42f)
                val armRect = when (input) {
                    Input.UP -> RectF(cx - hw, cy - hl, cx + hw, cy - hw)
                    Input.DOWN -> RectF(cx - hw, cy + hw, cx + hw, cy + hl)
                    Input.LEFT -> RectF(cx - hl, cy - hw, cx - hw, cy + hw)
                    Input.RIGHT -> RectF(cx + hw, cy - hw, cx + hl, cy + hw)
                    else -> null
                }
                if (armRect != null) {
                    canvas.drawRoundRect(armRect, outerCornerR, outerCornerR, activeGlowPaint)
                }
            }
        }
        canvas.restore()

        // Inner bevel cross
        val satinTop = lerpColor(p.thumbDark, p.housingBg, 0.25f)
        val satinBot = lerpColor(p.housingBg, Color.BLACK, 0.12f)
        canvas.save()
        canvas.clipPath(innerCrossPath)
        innerBevelPaint.shader = LinearGradient(
            cx - tiltX * halfArmL * 0.4f,
            cy - halfArmL * 0.85f - tiltY * 14f,
            cx + tiltX * halfArmL * 0.4f,
            cy + halfArmL * 0.85f + tiltY * 14f,
            satinTop,
            satinBot,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(innerCrossPath, innerBevelPaint)
        innerBevelPaint.shader = null
        canvas.restore()

        innerBevelStrokePaint.strokeWidth = (1.2f * density).coerceAtLeast(1.2f)
        innerBevelStrokePaint.color = Color.argb(26, 255, 255, 255)
        canvas.drawPath(innerCrossPath, innerBevelStrokePaint)

        // Crisp outer rim stroke
        val normalStrokePx = (1.4f * density).coerceAtLeast(1.4f)
        val pressedStrokePx = (2.3f * density).coerceAtLeast(2.3f)
        activeStrokePaint.strokeWidth = normalStrokePx + (pressedStrokePx - normalStrokePx) * press
        activeStrokePaint.strokeJoin = Paint.Join.ROUND
        activeStrokePaint.color = lerpColor(withAlpha(p.housingStroke, 0.68f), p.accentGlow, press)
        canvas.drawPath(crossPath, activeStrokePaint)

        // Directional arrows brightening/glowing when pressed
        val arrowDist = crossArmLen * 0.33f
        val arrowSize = armWidth * 0.19f
        val idleArrowCol = lerpColor(p.housingBg, p.labelText, 0.32f)
        drawArrow(canvas, cx, cy - arrowDist, arrowSize, 0f, upGlow, idleArrowCol, p.accentGlow)
        drawArrow(canvas, cx + arrowDist, cy, arrowSize, 90f, rightGlow, idleArrowCol, p.accentGlow)
        drawArrow(canvas, cx, cy + arrowDist, arrowSize, 180f, downGlow, idleArrowCol, p.accentGlow)
        drawArrow(canvas, cx - arrowDist, cy, arrowSize, 270f, leftGlow, idleArrowCol, p.accentGlow)

        // Recessed center thumb dish
        val dishRadius = armWidth * 0.35f
        val focusX = cx - tiltX * dishRadius * 0.24f
        val focusY = cy + 1.4f - tiltY * dishRadius * 0.24f
        centerDishPaint.shader = RadialGradient(
            focusX,
            focusY,
            dishRadius,
            Color.argb(138, 0, 0, 0),
            withAlpha(p.housingBg, 0.82f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, dishRadius, centerDishPaint)
        centerDishPaint.shader = null

        val crescentAngle = if (kotlin.math.hypot(tiltX.toDouble(), tiltY.toDouble()) > 0.05) {
            Math.toDegrees(kotlin.math.atan2((-tiltY).toDouble(), (-tiltX).toDouble())).toFloat() - 55f
        } else {
            205f
        }
        cradleCrescentPaint.strokeWidth = (1.5f * density).coerceAtLeast(1.5f)
        cradleCrescentPaint.color = lerpColor(Color.argb(46, 255, 255, 255), withAlpha(p.accentGlow, 0.45f), press * 0.5f)
        cradleBounds.set(cx - dishRadius, cy - dishRadius, cx + dishRadius, cy + dishRadius)
        canvas.drawArc(cradleBounds, crescentAngle, 110f, false, cradleCrescentPaint)

        canvas.restore()
    }

    private fun buildUnifiedCrossPath(
        cx: Float,
        cy: Float,
        armWidth: Float,
        armLen: Float,
        outerCornerRadius: Float,
        innerFilletRadius: Float,
    ): Path {
        val hw = armWidth * 0.5f
        val hl = armLen * 0.5f
        val maxCorner = (hl - hw) * 0.45f
        val rOut = outerCornerRadius.coerceIn(1f, minOf(hw * 0.85f, maxCorner))
        val rIn = innerFilletRadius.coerceIn(1f, (hl - hw - rOut).coerceAtLeast(1f))

        val x0 = cx - hl
        val x1 = cx - hw
        val x2 = cx + hw
        val x3 = cx + hl
        val y0 = cy - hl
        val y1 = cy - hw
        val y2 = cy + hw
        val y3 = cy + hl

        return Path().apply {
            moveTo(x1 + rOut, y0)
            lineTo(x2 - rOut, y0)
            quadTo(x2, y0, x2, y0 + rOut)
            lineTo(x2, y1 - rIn)
            quadTo(x2, y1, x2 + rIn, y1)
            lineTo(x3 - rOut, y1)
            quadTo(x3, y1, x3, y1 + rOut)
            lineTo(x3, y2 - rOut)
            quadTo(x3, y2, x3 - rOut, y2)
            lineTo(x2 + rIn, y2)
            quadTo(x2, y2, x2, y2 + rIn)
            lineTo(x2, y3 - rOut)
            quadTo(x2, y3, x2 - rOut, y3)
            lineTo(x1 + rOut, y3)
            quadTo(x1, y3, x1, y3 - rOut)
            lineTo(x1, y2 + rIn)
            quadTo(x1, y2, x1 - rIn, y2)
            lineTo(x0 + rOut, y2)
            quadTo(x0, y2, x0, y2 - rOut)
            lineTo(x0, y1 + rOut)
            quadTo(x0, y1, x0 + rOut, y1)
            lineTo(x1 - rIn, y1)
            quadTo(x1, y1, x1, y1 - rIn)
            lineTo(x1, y0 + rOut)
            quadTo(x1, y0, x1 + rOut, y0)
            close()
        }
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

    private fun drawArrow(
        canvas: Canvas,
        x: Float,
        y: Float,
        size: Float,
        angle: Float,
        glow: Float,
        idleColor: Int,
        glowColor: Int,
    ) {
        canvas.save()
        canvas.rotate(angle, x, y)

        val path = Path().apply {
            moveTo(x, y - size * 1.05f)
            lineTo(x + size * 0.88f, y + size * 0.65f)
            lineTo(x - size * 0.88f, y + size * 0.65f)
            close()
        }

        canvas.save()
        canvas.translate(0f, 1.2f)
        canvas.drawPath(path, arrowShadowPaint)
        canvas.restore()

        arrowPaint.color = lerpColor(idleColor, glowColor, glow)
        canvas.drawPath(path, arrowPaint)
        if (glow > 0.01f) {
            arrowActiveStrokePaint.strokeWidth = 1.6f
            arrowActiveStrokePaint.color = withAlpha(glowColor, 0.85f * glow)
            canvas.drawPath(path, arrowActiveStrokePaint)
        }

        canvas.restore()
    }

    private val prefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "pref_touch_dpad_stick_mode" || key == "button_color_theme") {
            postInvalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onDetachedFromWindow() {
        holdTimerRunnables.values.forEach { mainHandler.removeCallbacks(it) }
        holdTimerRunnables.clear()
        directionAnimators.values.forEach { it.cancel() }
        directionAnimators.clear()
        stickyLockedInputs.clear()
        super.onDetachedFromWindow()
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .unregisterOnSharedPreferenceChangeListener(prefListener)
    }
}
