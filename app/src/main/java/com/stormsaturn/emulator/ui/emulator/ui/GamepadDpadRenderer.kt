package com.stormsaturn.emulator.ui.emulator.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.ui.common.views.ButtonStylePalette
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun saturnPaletteColors(p: ButtonStylePalette): SaturnComposeButtonColors = SaturnComposeButtonColors(
    housingBg = Color(p.housingBg),
    housingStroke = Color(p.housingStroke),
    labelColor = Color(p.labelText),
    thumbLight = Color(p.thumbLight),
    thumbDark = Color(p.thumbDark),
    glow = Color(p.accentGlow),
)

internal data class SaturnComposeButtonColors(
    val housingBg: Color,
    val housingStroke: Color,
    val labelColor: Color,
    val thumbLight: Color,
    val thumbDark: Color,
    val glow: Color,
)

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
        quadraticTo(x2, y0, x2, y0 + rOut)
        lineTo(x2, y1 - rIn)
        quadraticTo(x2, y1, x2 + rIn, y1)
        lineTo(x3 - rOut, y1)
        quadraticTo(x3, y1, x3, y1 + rOut)
        lineTo(x3, y2 - rOut)
        quadraticTo(x3, y2, x3 - rOut, y2)
        lineTo(x2 + rIn, y2)
        quadraticTo(x2, y2, x2, y2 + rIn)
        lineTo(x2, y3 - rOut)
        quadraticTo(x2, y3, x2 - rOut, y3)
        lineTo(x1 + rOut, y3)
        quadraticTo(x1, y3, x1, y3 - rOut)
        lineTo(x1, y2 + rIn)
        quadraticTo(x1, y2, x1 - rIn, y2)
        lineTo(x0 + rOut, y2)
        quadraticTo(x0, y2, x0, y2 - rOut)
        lineTo(x0, y1 + rOut)
        quadraticTo(x0, y1, x0 + rOut, y1)
        lineTo(x1 - rIn, y1)
        quadraticTo(x1, y1, x1, y1 - rIn)
        lineTo(x1, y0 + rOut)
        quadraticTo(x1, y0, x1 + rOut, y0)
        close()
    }
}

private fun buildDirectionalWedgePath(
    armCenter: Offset,
    dirX: Float,
    dirY: Float,
    width: Float,
    depth: Float,
): Path {
    val px = -dirY
    val py = dirX
    val tip = Offset(armCenter.x + dirX * depth * 0.72f, armCenter.y + dirY * depth * 0.72f)
    val baseL = Offset(armCenter.x - dirX * depth * 0.48f + px * width * 0.5f, armCenter.y - dirY * depth * 0.48f + py * width * 0.5f)
    val baseR = Offset(armCenter.x - dirX * depth * 0.48f - px * width * 0.5f, armCenter.y - dirY * depth * 0.48f - py * width * 0.5f)
    return Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(baseL.x, baseL.y)
        lineTo(baseR.x, baseR.y)
        close()
    }
}

private fun DrawScope.drawEmbossedWedge(
    c: Offset,
    armDist: Float,
    armWidth: Float,
    dirX: Float,
    dirY: Float,
    anim: Float,
    style: SaturnComposeButtonColors,
) {
    val armCenter = Offset(c.x + dirX * armDist, c.y + dirY * armDist)
    val w = armWidth * 0.34f
    val d = armWidth * 0.21f
    drawPath(buildDirectionalWedgePath(Offset(armCenter.x, armCenter.y + 1.2f), dirX, dirY, w, d), Color.Black.copy(alpha = 0.52f))
    val wedge = buildDirectionalWedgePath(armCenter, dirX, dirY, w, d)
    val activeFill = lerp(lerp(style.housingBg, style.labelColor, 0.28f), style.glow, anim)
    drawPath(wedge, color = activeFill)
    if (anim > 0.01f) {
        drawPath(wedge, color = style.glow.copy(alpha = 0.85f * anim), style = Stroke(width = 1.6f, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawCenterThumbCradle(
    c: Offset,
    cradleR: Float,
    tiltX: Float,
    tiltY: Float,
    press: Float,
    style: SaturnComposeButtonColors,
) {
    val focus = Offset(c.x - tiltX * cradleR * 0.24f, c.y + 1.4f - tiltY * cradleR * 0.24f)
    drawCircle(
        brush = Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.54f), style.housingBg.copy(alpha = 0.82f)), center = focus, radius = cradleR),
        radius = cradleR,
        center = c,
    )
    val crescentAngle = if (hypot(tiltX, tiltY) > 0.05f) {
        Math.toDegrees(atan2((-tiltY).toDouble(), (-tiltX).toDouble())).toFloat() - 55f
    } else 205f
    drawArc(
        color = lerp(Color.White.copy(alpha = 0.18f), style.glow.copy(alpha = 0.45f), press * 0.5f),
        startAngle = crescentAngle,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(c.x - cradleR, c.y - cradleR),
        size = Size(cradleR * 2f, cradleR * 2f),
        style = Stroke(width = 1.5f, cap = StrokeCap.Round),
    )
}

@Composable
internal fun Modern3DDpad(
    center: Offset,
    radius: Float,
    style: SaturnComposeButtonColors,
    touchMask: Int,
) {
    val density = LocalDensity.current
    val upPressed = (touchMask and NativeSaturnCore.KEY_UP) != 0
    val downPressed = (touchMask and NativeSaturnCore.KEY_DOWN) != 0
    val leftPressed = (touchMask and NativeSaturnCore.KEY_LEFT) != 0
    val rightPressed = (touchMask and NativeSaturnCore.KEY_RIGHT) != 0

    val dpadSpring = remember { spring<Float>(stiffness = 780f, dampingRatio = 0.72f) }
    val upAnim by animateFloatAsState(if (upPressed) 1f else 0f, dpadSpring, label = "saturnDpadUp")
    val downAnim by animateFloatAsState(if (downPressed) 1f else 0f, dpadSpring, label = "saturnDpadDown")
    val leftAnim by animateFloatAsState(if (leftPressed) 1f else 0f, dpadSpring, label = "saturnDpadLeft")
    val rightAnim by animateFloatAsState(if (rightPressed) 1f else 0f, dpadSpring, label = "saturnDpadRight")

    val skirtDepthPx = with(density) { 5.5.dp.toPx() }.coerceAtMost(radius * 0.10f)
    val armWidth = radius * 0.56f
    val armLen = radius * 1.78f
    val outerCornerR = armWidth * 0.21f
    val innerFilletR = armWidth * 0.16f
    val bevelInsetPx = with(density) { 2.8.dp.toPx() }
    val boxHalf = radius * 1.12f
    val boxDp = with(density) { (boxHalf * 2f).toDp() }
    val normalStrokePx = with(density) { 1.4.dp.toPx() }
    val pressedStrokePx = with(density) { 2.3.dp.toPx() }

    val crossPathLocal = remember(boxHalf, armWidth, armLen, outerCornerR, innerFilletR) {
        buildUnifiedCrossPath(boxHalf, boxHalf, armWidth, armLen, outerCornerR, innerFilletR)
    }
    val innerCrossPathLocal = remember(boxHalf, armWidth, armLen, outerCornerR, innerFilletR, bevelInsetPx) {
        buildUnifiedCrossPath(
            cx = boxHalf,
            cy = boxHalf,
            armWidth = (armWidth - bevelInsetPx * 2f).coerceAtLeast(8f),
            armLen = (armLen - bevelInsetPx * 2f).coerceAtLeast(16f),
            outerCornerRadius = (outerCornerR - bevelInsetPx * 0.4f).coerceAtLeast(1f),
            innerFilletRadius = (innerFilletR + bevelInsetPx * 0.3f).coerceAtLeast(1f),
        )
    }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - boxHalf).roundToInt(), (center.y - boxHalf).roundToInt()) }
            .size(boxDp),
    ) {
        // Stationary socket housing + 5-step 3D extruded skirt
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(boxHalf, boxHalf)
            val tiltX = rightAnim - leftAnim
            val tiltY = downAnim - upAnim
            val press = maxOf(upAnim, downAnim, leftAnim, rightAnim)
            val pad = (armWidth * 0.14f).coerceIn(4f, 11f)
            val sockPath = buildUnifiedCrossPath(c.x, c.y + 1.5f, armWidth + pad * 2f, armLen + pad * 2f, outerCornerR + pad * 0.35f, (innerFilletR - pad * 0.15f).coerceAtLeast(1.5f))
            drawPath(sockPath, Color(0xD805070B))
            drawPath(sockPath, Color.Black.copy(alpha = 0.72f), style = Stroke(width = 2.4f))
            drawPath(sockPath, lerp(style.housingStroke.copy(alpha = 0.38f), style.glow.copy(alpha = 0.70f), press * 0.50f), style = Stroke(width = 1.5f))

            val capAnchor = Offset(
                c.x + tiltX * skirtDepthPx * 0.14f,
                c.y + press * skirtDepthPx * 0.36f + tiltY * skirtDepthPx * 0.22f,
            )
            val skirtBase = Offset(
                c.x - tiltX * skirtDepthPx * 0.24f,
                c.y + skirtDepthPx * (1f - 0.30f * downAnim + 0.22f * upAnim),
            )
            val skirtDark = lerp(style.housingBg, Color.Black, 0.62f)
            val skirtMid = lerp(style.housingBg, Color.Black, 0.38f)
            drawPath(buildUnifiedCrossPath(skirtBase.x, skirtBase.y + 3f, armWidth, armLen, outerCornerR, innerFilletR), Color.Black.copy(alpha = 0.56f))
            for (step in 5 downTo 1) {
                val t = step / 5f
                val lx = skirtBase.x + (capAnchor.x - skirtBase.x) * (1f - t)
                val ly = skirtBase.y + (capAnchor.y - skirtBase.y) * (1f - t)
                drawPath(buildUnifiedCrossPath(lx, ly, armWidth, armLen, outerCornerR, innerFilletR), lerp(skirtMid, skirtDark, t))
            }
        }

        // Physical 3D perspective tilt via Compose graphicsLayer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val tiltX = rightAnim - leftAnim
                    val tiltY = downAnim - upAnim
                    val press = maxOf(upAnim, downAnim, leftAnim, rightAnim)
                    rotationX = -tiltY * 8.5f
                    rotationY = tiltX * 8.5f
                    cameraDistance = 28f * density.density
                    scaleX = 1f - 0.015f * press
                    scaleY = 1f - 0.015f * press
                    translationX = tiltX * skirtDepthPx * 0.14f
                    translationY = press * skirtDepthPx * 0.36f + tiltY * skirtDepthPx * 0.22f
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val c = Offset(boxHalf, boxHalf)
                val tiltX = rightAnim - leftAnim
                val tiltY = downAnim - upAnim
                val press = maxOf(upAnim, downAnim, leftAnim, rightAnim)
                val strokeW = normalStrokePx + (pressedStrokePx - normalStrokePx) * press
                val halfArmL = armLen * 0.5f
                val armDist = armLen * 0.33f
                val lightTop = lerp(style.thumbDark, Color.White, 0.14f)
                val darkBot = lerp(style.housingBg, Color.Black, 0.20f)
                val lx = (-tiltX).coerceIn(-1f, 1f)
                val ly = (-1f - tiltY * 0.6f).coerceIn(-1.4f, 0.6f)

                clipPath(crossPathLocal) {
                    drawPath(
                        crossPathLocal,
                        brush = Brush.linearGradient(
                            colors = listOf(lightTop, style.thumbDark, darkBot),
                            start = Offset(c.x + lx * halfArmL, c.y + ly * halfArmL),
                            end = Offset(c.x - lx * halfArmL, c.y - ly * halfArmL),
                        ),
                    )
                    if (press > 0.01f) {
                        val glowCenter = Offset(c.x + tiltX * halfArmL * 0.62f, c.y + tiltY * halfArmL * 0.62f)
                        drawCircle(
                            brush = Brush.radialGradient(listOf(style.glow.copy(alpha = 0.50f * press), Color.Transparent), glowCenter, armLen * 0.50f),
                            radius = armLen * 0.50f,
                            center = glowCenter,
                        )
                    }
                }
                val satinTop = lerp(style.thumbDark, style.housingBg, 0.25f)
                val satinBot = lerp(style.housingBg, Color.Black, 0.12f)
                clipPath(innerCrossPathLocal) {
                    drawPath(
                        innerCrossPathLocal,
                        brush = Brush.linearGradient(
                            colors = listOf(satinTop, satinBot),
                            start = Offset(c.x - tiltX * halfArmL * 0.4f, c.y - halfArmL * 0.85f - tiltY * 14f),
                            end = Offset(c.x + tiltX * halfArmL * 0.4f, c.y + halfArmL * 0.85f + tiltY * 14f),
                        ),
                    )
                }
                drawPath(innerCrossPathLocal, Color.White.copy(alpha = 0.10f), style = Stroke(width = 1.2f, join = StrokeJoin.Round))
                drawPath(crossPathLocal, lerp(style.housingStroke.copy(alpha = 0.68f), style.glow, press), style = Stroke(width = strokeW, join = StrokeJoin.Round))
                drawEmbossedWedge(c, armDist, armWidth, 0f, -1f, upAnim, style)
                drawEmbossedWedge(c, armDist, armWidth, 0f, 1f, downAnim, style)
                drawEmbossedWedge(c, armDist, armWidth, -1f, 0f, leftAnim, style)
                drawEmbossedWedge(c, armDist, armWidth, 1f, 0f, rightAnim, style)
                drawCenterThumbCradle(c, armWidth * 0.35f, tiltX, tiltY, press, style)
            }
        }
    }
}

@Composable
internal fun ModernAnalogStick(
    center: Offset,
    radius: Float,
    normX: Float,
    normY: Float,
    active: Boolean,
    isArcadeLever: Boolean,
    style: SaturnComposeButtonColors,
    centerBadge: String? = null,
) {
    val density = LocalDensity.current
    val animX by animateFloatAsState(normX.coerceIn(-1f, 1f), spring(stiffness = 780f, dampingRatio = 0.68f), label = "stickX")
    val animY by animateFloatAsState(normY.coerceIn(-1f, 1f), spring(stiffness = 780f, dampingRatio = 0.68f), label = "stickY")
    val boxHalf = radius * 1.15f
    val boxDp = with(density) { (boxHalf * 2f).toDp() }
    val glowAlpha by animateFloatAsState(if (active) 1f else 0f, spring(stiffness = 500f), label = "stickGlow")

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - boxHalf).roundToInt(), (center.y - boxHalf).roundToInt()) }
            .size(boxDp)
            .graphicsLayer {
                rotationX = -animY * 6.5f
                rotationY = animX * 6.5f
                cameraDistance = 24f * density.density
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(boxHalf, boxHalf)
            val gateR = radius * 0.96f
            drawCircle(style.housingBg, gateR, c)
            drawCircle(lerp(style.housingStroke, style.glow, glowAlpha), gateR, c, style = Stroke(width = 2.6f))
            if (isArcadeLever) {
                val washerR = gateR * 0.54f
                drawCircle(Color(0xE614171F), washerR, c)
                drawCircle(Color.White.copy(alpha = 0.30f), washerR, c, style = Stroke(width = 2.2f))
                for (deg in 0 until 360 step 45) {
                    val rad = Math.toRadians(deg.toDouble())
                    drawLine(
                        style.housingStroke.copy(alpha = 0.65f),
                        Offset(c.x + (cos(rad) * gateR * 0.80f).toFloat(), c.y + (sin(rad) * gateR * 0.80f).toFloat()),
                        Offset(c.x + (cos(rad) * gateR * 0.95f).toFloat(), c.y + (sin(rad) * gateR * 0.95f).toFloat()),
                        strokeWidth = 2.0f,
                    )
                }
                val bx = c.x + animX * gateR * 0.44f
                val by = c.y + animY * gateR * 0.44f
                val ballR = gateR * 0.42f
                drawLine(
                    Brush.linearGradient(listOf(Color(0xFF525A66), Color(0xFFDCE4EE)), c, Offset(bx, by)),
                    c, Offset(bx, by), strokeWidth = radius * 0.16f, cap = StrokeCap.Round,
                )
                drawCircle(Color.Black.copy(alpha = 0.42f), ballR * 1.02f, Offset(bx + 3f, by + 6f))
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color(0xFFFF6B6B), Color(0xFFE51C23), Color(0xFF7F0000)),
                        Offset(bx - ballR * 0.30f, by - ballR * 0.32f),
                        ballR * 1.25f,
                    ),
                    ballR, Offset(bx, by),
                )
                drawCircle(Color.White.copy(alpha = 0.70f), ballR * 0.22f, Offset(bx - ballR * 0.32f, by - ballR * 0.34f))
            } else {
                drawCircle(style.housingStroke.copy(alpha = 0.38f), gateR * 0.72f, c, style = Stroke(width = 1.6f))
                drawCircle(style.housingStroke.copy(alpha = 0.38f), gateR * 0.42f, c, style = Stroke(width = 1.6f))
                for (i in 0 until 8) {
                    val angle = i * (Math.PI / 4.0)
                    val tick = if (i % 2 == 0) gateR * 0.14f else gateR * 0.08f
                    drawLine(
                        style.housingStroke.copy(alpha = 0.50f),
                        Offset(c.x + (cos(angle) * gateR).toFloat(), c.y + (sin(angle) * gateR).toFloat()),
                        Offset(c.x + (cos(angle) * (gateR - tick)).toFloat(), c.y + (sin(angle) * (gateR - tick)).toFloat()),
                        strokeWidth = 1.8f,
                    )
                }
                val tx = c.x + animX * gateR * 0.42f
                val ty = c.y + animY * gateR * 0.42f
                val thumbR = gateR * 0.52f
                drawCircle(Color.Black.copy(alpha = 0.42f), thumbR, Offset(tx - animX * 2f, ty + 4f - animY * 2f))
                drawCircle(
                    Brush.radialGradient(
                        listOf(if (active) style.thumbDark else style.thumbLight, style.thumbDark),
                        Offset(tx - thumbR * 0.25f, ty - thumbR * 0.28f),
                        thumbR * 1.25f,
                    ),
                    thumbR, Offset(tx, ty),
                )
                drawArc(
                    Color.White.copy(alpha = 0.45f), 200f, 140f, false,
                    Offset(tx - thumbR + 2f, ty - thumbR + 2f),
                    Size((thumbR - 2f) * 2f, (thumbR - 2f) * 2f),
                    style = Stroke(width = 2.4f, cap = StrokeCap.Round),
                )
                drawCircle(lerp(style.housingStroke, style.glow, glowAlpha), thumbR, Offset(tx, ty), style = Stroke(width = 2.2f))
                if (centerBadge != null) {
                    drawCircle(style.glow.copy(alpha = 0.22f), thumbR * 0.42f, Offset(tx, ty))
                }
            }
        }
    }
}
