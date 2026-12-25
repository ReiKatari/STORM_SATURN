package com.stormsaturn.emulator.ui.emulator.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.ui.theme.SpaceGroteskExtraBold
import kotlin.math.roundToInt

@Composable
internal fun ConcaveCircleButton(
    label: String,
    center: Offset,
    radius: Float,
    topColor: Color,
    bottomColor: Color,
    borderGlow: Color,
    textColor: Color,
    pressed: Boolean,
) {
    val density = LocalDensity.current
    val padPx = with(density) { 5.dp.toPx() }
    val boxR = radius + padPx
    val boxDp = with(density) { (boxR * 2f).toDp() }
    val skirtDepthPx = with(density) { 4.2.dp.toPx() }.coerceAtMost(radius * 0.20f)
    val pressAnim by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(stiffness = 780f, dampingRatio = 0.72f),
        label = "saturnCircle_$label",
    )
    val normalStrokePx = with(density) { 1.4.dp.toPx() }
    val pressedStrokePx = with(density) { 2.5.dp.toPx() }
    val skirtDark = remember(bottomColor) { lerp(bottomColor, Color.Black, 0.58f) }
    val skirtMid = remember(bottomColor) { lerp(bottomColor, Color.Black, 0.34f) }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - boxR).roundToInt(), (center.y - boxR).roundToInt()) }
            .size(boxDp)
            .drawBehind {
                val c = Offset(boxR, boxR)
                val capY = c.y + skirtDepthPx * 0.80f * pressAnim
                val capR = radius * (1f - 0.032f * pressAnim)

                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xCC030509), Color(0x88070B12), Color.Transparent),
                        Offset(c.x, c.y + skirtDepthPx * 0.45f),
                        radius + padPx * 0.85f,
                    ),
                    radius = radius + padPx * 0.85f,
                    center = Offset(c.x, c.y + skirtDepthPx * 0.45f),
                )
                drawCircle(
                    lerp(Color.White.copy(alpha = 0.14f), borderGlow.copy(alpha = 0.55f), pressAnim),
                    radius + 1.8f,
                    Offset(c.x, c.y + skirtDepthPx * 0.35f),
                    style = Stroke(width = 1.6f),
                )
                if (pressAnim > 0.01f) {
                    val glowR = radius * (1.16f + 0.14f * pressAnim)
                    drawCircle(
                        Brush.radialGradient(listOf(borderGlow.copy(alpha = 0.44f * pressAnim), Color.Transparent), Offset(c.x, capY), glowR),
                        glowR,
                        Offset(c.x, capY),
                    )
                }
                val baseSkirtY = c.y + skirtDepthPx * (1f - 0.12f * pressAnim)
                drawCircle(Color.Black.copy(alpha = 0.56f), capR * 1.01f, Offset(c.x, baseSkirtY + 2f))
                for (step in 3 downTo 1) {
                    val t = step / 3f
                    drawCircle(lerp(skirtMid, skirtDark, t), capR, Offset(c.x, capY + (baseSkirtY - capY) * t))
                }
                val capCenter = Offset(c.x, capY)
                drawCircle(
                    Brush.verticalGradient(listOf(lerp(topColor, Color.White, 0.18f), bottomColor), capY - capR, capY + capR),
                    capR,
                    capCenter,
                )
                val dishR = capR * 0.78f
                drawCircle(
                    Brush.verticalGradient(listOf(lerp(bottomColor, Color.Black, 0.24f), lerp(bottomColor, topColor, 0.65f)), capY - dishR, capY + dishR),
                    dishR,
                    capCenter,
                )
                drawArc(
                    color = lerp(Color.White.copy(alpha = 0.30f), borderGlow.copy(alpha = 0.75f), pressAnim),
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(c.x - capR + 2.5f, capY - capR + 2.5f),
                    size = Size((capR - 2.5f) * 2f, (capR - 2.5f) * 2f),
                    style = Stroke(width = 2.0f, cap = StrokeCap.Round),
                )
                drawCircle(
                    lerp(borderGlow.copy(alpha = 0.70f), borderGlow, pressAnim),
                    (capR - 0.8f).coerceAtLeast(1f),
                    capCenter,
                    style = Stroke(width = normalStrokePx + (pressedStrokePx - normalStrokePx) * pressAnim),
                )
                if (pressAnim > 0.01f) {
                    drawCircle(borderGlow.copy(alpha = 0.42f * pressAnim), dishR, capCenter, style = Stroke(width = 1.6f))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val labelFontSp = remember(radius, label, density.density) {
            val baseSp = (radius / density.density * 0.56f).coerceIn(11f, 22f)
            if (label.length >= 2) (baseSp * 0.76f).sp else baseSp.sp
        }
        Box(
            modifier = Modifier.graphicsLayer {
                val s = 1f - 0.032f * pressAnim
                scaleX = s
                scaleY = s
                translationY = skirtDepthPx * 0.80f * pressAnim
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (pressed) borderGlow else textColor,
                fontFamily = SpaceGroteskExtraBold,
                fontSize = labelFontSp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun PillButton(
    label: String,
    center: Offset,
    widthPx: Float,
    heightPx: Float,
    bgColor: Color,
    borderColor: Color,
    glowColor: Color,
    textColor: Color,
    pressed: Boolean,
) {
    val density = LocalDensity.current
    val wDp = with(density) { widthPx.toDp() }
    val hDp = with(density) { heightPx.toDp() }
    val skirtPx = with(density) { 2.6.dp.toPx() }.coerceAtMost(heightPx * 0.22f)
    val pressAnim by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(stiffness = 780f, dampingRatio = 0.72f),
        label = "saturnPill_$label",
    )
    val corner = remember(heightPx) { CornerRadius(heightPx / 2f, heightPx / 2f) }
    val normalStroke = with(density) { 1.2.dp.toPx() }
    val pressedStroke = with(density) { 2.1.dp.toPx() }
    val skirtCol = remember(bgColor) { lerp(bgColor, Color.Black, 0.56f) }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - widthPx / 2f).roundToInt(), (center.y - heightPx / 2f).roundToInt()) }
            .size(wDp, hDp)
            .drawBehind {
                val skirtOffset = skirtPx * (1f - 0.72f * pressAnim)
                drawRoundRect(Color.Black.copy(alpha = 0.50f), Offset(0f, skirtOffset + 1.5f), Size(widthPx, heightPx), corner)
                drawRoundRect(skirtCol, Offset(0f, skirtOffset), Size(widthPx, heightPx), corner)
                if (pressAnim > 0.01f) {
                    val glowR = widthPx * 0.62f
                    drawCircle(
                        Brush.radialGradient(listOf(glowColor.copy(alpha = 0.38f * pressAnim), Color.Transparent), Offset(widthPx * 0.5f, heightPx * 0.5f), glowR),
                        glowR,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = 1f - 0.05f * pressAnim
                    scaleX = s
                    scaleY = s
                    translationY = skirtPx * 0.75f * pressAnim
                }
                .drawBehind {
                    drawRoundRect(
                        Brush.verticalGradient(listOf(lerp(bgColor, Color.White, 0.12f * (1f - pressAnim)), lerp(bgColor, glowColor.copy(alpha = 0.48f), pressAnim))),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        lerp(borderColor.copy(alpha = 0.85f), glowColor, pressAnim),
                        cornerRadius = corner,
                        style = Stroke(width = normalStroke + (pressedStroke - normalStroke) * pressAnim),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (pressed) glowColor else textColor,
                fontFamily = SpaceGroteskExtraBold,
                fontSize = remember(heightPx, density.density) { (heightPx / density.density * 0.38f).coerceIn(9f, 12.5f).sp },
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun ShoulderButton(
    label: String,
    isLeft: Boolean,
    center: Offset,
    widthPx: Float,
    heightPx: Float,
    topColor: Color,
    bottomColor: Color,
    borderGlow: Color,
    textColor: Color,
    pressed: Boolean,
) {
    val density = LocalDensity.current
    val wDp = with(density) { widthPx.toDp() }
    val hDp = with(density) { heightPx.toDp() }
    val skirtPx = with(density) { 3.5.dp.toPx() }.coerceAtMost(heightPx * 0.25f)
    val pressAnim by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(stiffness = 780f, dampingRatio = 0.72f),
        label = "saturnShoulder_$label",
    )
    val normalStrokePx = with(density) { 1.4.dp.toPx() }
    val pressedStrokePx = with(density) { 2.4.dp.toPx() }

    val bumperPath = remember(isLeft, widthPx, heightPx) {
        val outerTopR = heightPx * 0.72f
        val innerTopR = heightPx * 0.28f
        val bottomR = heightPx * 0.26f
        val tl = if (isLeft) outerTopR else innerTopR
        val tr = if (isLeft) innerTopR else outerTopR
        Path().apply {
            addRoundRect(
                RoundRect(
                    Rect(0f, 0f, widthPx, heightPx),
                    CornerRadius(tl, tl),
                    CornerRadius(tr, tr),
                    CornerRadius(bottomR, bottomR),
                    CornerRadius(bottomR, bottomR),
                ),
            )
        }
    }

    Box(
        modifier = Modifier
            .offset { IntOffset((center.x - widthPx / 2f).roundToInt(), (center.y - heightPx / 2f).roundToInt()) }
            .size(wDp, hDp)
            .graphicsLayer {
                val s = 1f - 0.06f * pressAnim
                scaleX = s
                scaleY = s
                translationY = skirtPx * 0.85f * pressAnim
            }
            .drawBehind {
                if (pressAnim > 0.01f) {
                    val glowR = widthPx * 0.60f
                    drawCircle(
                        Brush.radialGradient(listOf(borderGlow.copy(alpha = 0.36f * pressAnim), Color.Transparent), Offset(widthPx * 0.5f, heightPx * 0.5f), glowR),
                        glowR,
                    )
                }
                drawPath(
                    bumperPath,
                    Brush.verticalGradient(listOf(lerp(topColor, bottomColor, pressAnim * 0.65f), lerp(bottomColor, borderGlow.copy(alpha = 0.45f), pressAnim * 0.40f)), 0f, heightPx),
                )
                drawPath(
                    bumperPath,
                    lerp(borderGlow.copy(alpha = 0.72f), borderGlow, pressAnim),
                    style = Stroke(width = normalStrokePx + (pressedStrokePx - normalStrokePx) * pressAnim, join = StrokeJoin.Round),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (pressed) borderGlow else textColor,
            fontFamily = SpaceGroteskExtraBold,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}
