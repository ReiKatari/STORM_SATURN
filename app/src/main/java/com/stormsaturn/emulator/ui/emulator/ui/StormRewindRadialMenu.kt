package com.stormsaturn.emulator.ui.emulator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class RadialSpeedOption(
    val multiplier: Float,
    val label: String,
)

val REWIND_RADIAL_SPEED_OPTIONS = listOf(
    RadialSpeedOption(0.5f, "0.5x"),
    RadialSpeedOption(1.0f, "1x"),
    RadialSpeedOption(1.5f, "1.5x"),
    RadialSpeedOption(2.0f, "2x"),
    RadialSpeedOption(3.0f, "3x"),
    RadialSpeedOption(4.0f, "4x"),
)

val FAST_FORWARD_RADIAL_SPEED_OPTIONS = listOf(
    RadialSpeedOption(0.5f, "0.5x"),
    RadialSpeedOption(1.0f, "1x"),
    RadialSpeedOption(2.0f, "2x"),
    RadialSpeedOption(3.0f, "3x"),
    RadialSpeedOption(4.0f, "4x"),
    RadialSpeedOption(5.0f, "5x"),
    RadialSpeedOption(6.0f, "6x"),
    RadialSpeedOption(-1.0f, "MAX"),
)

@Composable
fun StormRewindRadialMenu(
    currentMultiplier: Float,
    onSelect: (RadialSpeedOption) -> Unit,
    onDismiss: () -> Unit,
) {
    StormSpeedRadialWheel(
        title = stringResource(R.string.rewind_speed_title),
        centerIcon = Icons.Filled.FastRewind,
        accentColor = Color(0xFF00E5FF),
        options = REWIND_RADIAL_SPEED_OPTIONS,
        currentMultiplier = currentMultiplier,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

@Composable
fun StormFastForwardRadialMenu(
    currentMultiplier: Float,
    onSelect: (RadialSpeedOption) -> Unit,
    onDismiss: () -> Unit,
) {
    StormSpeedRadialWheel(
        title = stringResource(R.string.fast_forward_max_speed),
        centerIcon = Icons.Filled.FastForward,
        accentColor = Color(0xFFF59E0B),
        options = FAST_FORWARD_RADIAL_SPEED_OPTIONS,
        currentMultiplier = currentMultiplier,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

@Composable
private fun StormSpeedRadialWheel(
    title: String,
    centerIcon: ImageVector,
    accentColor: Color,
    options: List<RadialSpeedOption>,
    currentMultiplier: Float,
    onSelect: (RadialSpeedOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    val wheelScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.72f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "radial_wheel_scale",
    )

    BackHandler(onBack = onDismiss)

    val selectedOpt = options.firstOrNull { opt ->
        if (opt.multiplier <= 0f) currentMultiplier <= 0f
        else abs(currentMultiplier - opt.multiplier) < 0.08f
    } ?: options.first()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .graphicsLayer {
                    scaleX = wheelScale
                    scaleY = wheelScale
                    alpha = wheelScale.coerceIn(0f, 1f)
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE0B1220))
                    .border(1.dp, accentColor.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = title,
                    color = accentColor,
                    fontFamily = SpaceGrotesk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(14.dp))

            val wheelSize = if (options.size > 8) 276.dp else 256.dp
            val orbitRadiusDp = if (options.size > 8) 98.dp else 88.dp
            val nodeSize = if (options.size > 8) 46.dp else 54.dp
            val density = LocalDensity.current
            val orbitRadiusPx = with(density) { orbitRadiusDp.toPx() }
            val nodeHalfPx = with(density) { (nodeSize / 2).toPx() }
            val wheelCenterPx = with(density) { (wheelSize / 2).toPx() }

            Box(
                modifier = Modifier.size(wheelSize),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.18f),
                                Color(0xE60B1220),
                                Color(0xCC070C16),
                            ),
                            center = c,
                            radius = size.minDimension / 2f,
                        ),
                        radius = size.minDimension / 2f,
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.45f),
                        radius = orbitRadiusPx,
                        style = Stroke(width = 2.5f),
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.28f),
                        radius = size.minDimension / 2f - 2f,
                        style = Stroke(width = 2f),
                    )

                    options.forEachIndexed { idx, opt ->
                        val isCur = opt == selectedOpt
                        val angle = (-90.0 + idx * (360.0 / options.size)) * (PI / 180.0)
                        val nx = c.x + (cos(angle) * orbitRadiusPx).toFloat()
                        val ny = c.y + (sin(angle) * orbitRadiusPx).toFloat()
                        drawLine(
                            color = if (isCur) accentColor.copy(alpha = 0.85f) else accentColor.copy(alpha = 0.22f),
                            start = c,
                            end = Offset(nx, ny),
                            strokeWidth = if (isCur) 4f else 2f,
                        )
                    }
                }

                // Center Hub
                Column(
                    modifier = Modifier
                        .size(72.dp)
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xFF0E1728))
                        .border(2.dp, accentColor, CircleShape)
                        .clickable { onDismiss() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = centerIcon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = selectedOpt.label,
                        color = Color.White,
                        fontFamily = WatermelonMono,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }

                // Radial Speed Nodes
                options.forEachIndexed { idx, opt ->
                    val isCur = opt == selectedOpt
                    val angle = (-90.0 + idx * (360.0 / options.size)) * (PI / 180.0)
                    val xPx = (wheelCenterPx + cos(angle) * orbitRadiusPx - nodeHalfPx).roundToInt()
                    val yPx = (wheelCenterPx + sin(angle) * orbitRadiusPx - nodeHalfPx).roundToInt()

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(xPx, yPx) }
                            .size(nodeSize)
                            .shadow(if (isCur) 10.dp else 4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(if (isCur) accentColor else Color(0xFF162033))
                            .border(
                                width = if (isCur) 2.dp else 1.2.dp,
                                color = if (isCur) Color.White else accentColor.copy(alpha = 0.65f),
                                shape = CircleShape,
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSelect(opt)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = opt.label,
                            color = if (isCur) Color(0xFF07101C) else Color.White,
                            fontFamily = WatermelonMono,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }
    }
}
