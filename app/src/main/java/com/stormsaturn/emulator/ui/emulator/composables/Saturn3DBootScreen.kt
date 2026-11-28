package com.stormsaturn.emulator.ui.emulator.composables

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono

@Composable
fun Saturn3DBootScreen(
    gameTitle: String,
    coreLabel: String,
    statusText: String = stringResource(R.string.saturn_booting_status),
    contentAlpha: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "saturn_3d_boot")
    val ringAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "ring_spin",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(contentAlpha)
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0F1B33), Color(0xFF060913), Color(0xFF020306)),
                    radius = 1200f,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            // 3D Sega Saturn Planet + Orbiting Ring + Disc
            Box(
                modifier = Modifier.size(210.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val planetR = size.minDimension * 0.25f

                    // Outer ambient Saturn halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color(0x5500E5FF), Color(0x223B82F6), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = size.minDimension * 0.48f * pulse,
                        ),
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.48f * pulse,
                    )

                    val rad = Math.toRadians(ringAngle.toDouble())
                    val localX = (planetR * 1.85f * kotlin.math.cos(rad)).toFloat()
                    val localY = (planetR * 0.52f * kotlin.math.sin(rad)).toFloat()
                    val tiltRad = Math.toRadians(-22.0)
                    val cosTilt = kotlin.math.cos(tiltRad).toFloat()
                    val sinTilt = kotlin.math.sin(tiltRad).toFloat()
                    val orbitX = cx + (localX * cosTilt - localY * sinTilt)
                    val orbitY = cy + (localX * sinTilt + localY * cosTilt)
                    val sparkInFront = kotlin.math.sin(rad) >= 0.0

                    // Layer 1: Back half of tilted -22f Saturn orbital ring behind sphere
                    rotate(degrees = -22f, pivot = Offset(cx, cy)) {
                        drawArc(
                            color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                            startAngle = 180f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = Offset(cx - planetR * 2.0f, cy - planetR * 0.55f),
                            size = Size(planetR * 4.0f, planetR * 1.10f),
                            style = Stroke(width = 10f, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = Color(0xFF93C5FD).copy(alpha = 0.65f),
                            startAngle = 180f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = Offset(cx - planetR * 1.65f, cy - planetR * 0.44f),
                            size = Size(planetR * 3.3f, planetR * 0.88f),
                            style = Stroke(width = 5f, cap = StrokeCap.Round),
                        )
                    }
                    if (!sparkInFront) {
                        drawCircle(color = Color(0xFF00E5FF).copy(alpha = 0.65f), radius = 8f, center = Offset(orbitX, orbitY))
                        drawCircle(color = Color(0xFFE0F2FE), radius = 4f, center = Offset(orbitX, orbitY))
                    }

                    // Layer 2: 3D Shaded Saturn Sphere + glowing electric cyan STORM lightning bolt at center
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF93C5FD),
                                Color(0xFF2563EB),
                                Color(0xFF0F172A),
                            ),
                            center = Offset(cx - planetR * 0.35f, cy - planetR * 0.35f),
                            radius = planetR * 1.4f,
                        ),
                        center = Offset(cx, cy),
                        radius = planetR,
                    )
                    drawCircle(
                        color = Color(0xFF38BDF8).copy(alpha = 0.45f),
                        center = Offset(cx, cy),
                        radius = planetR,
                        style = Stroke(width = 2.2f),
                    )
                    val boltPath = Path().apply {
                        moveTo(cx + planetR * 0.12f, cy - planetR * 0.52f)
                        lineTo(cx - planetR * 0.24f, cy + planetR * 0.04f)
                        lineTo(cx + planetR * 0.02f, cy + planetR * 0.04f)
                        lineTo(cx - planetR * 0.14f, cy + planetR * 0.54f)
                        lineTo(cx + planetR * 0.26f, cy - planetR * 0.06f)
                        lineTo(cx - planetR * 0.01f, cy - planetR * 0.06f)
                        close()
                    }
                    drawPath(
                        path = boltPath,
                        color = Color(0xFF00E5FF).copy(alpha = 0.42f * pulse.coerceIn(0.85f, 1.15f)),
                        style = Stroke(width = 8f, join = StrokeJoin.Round),
                    )
                    drawPath(path = boltPath, color = Color(0xFF00E5FF))
                    drawPath(
                        path = boltPath,
                        color = Color(0xFFE0F2FE),
                        style = Stroke(width = 1.6f, join = StrokeJoin.Round),
                    )

                    // Layer 3: Front half of tilted -22f Saturn orbital ring in front of sphere + orbiting spark
                    rotate(degrees = -22f, pivot = Offset(cx, cy)) {
                        drawArc(
                            color = Color(0xFF38BDF8).copy(alpha = 0.72f),
                            startAngle = 0f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = Offset(cx - planetR * 2.0f, cy - planetR * 0.55f),
                            size = Size(planetR * 4.0f, planetR * 1.10f),
                            style = Stroke(width = 10f, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = Color(0xFFE0F2FE).copy(alpha = 0.90f),
                            startAngle = 0f,
                            sweepAngle = 180f,
                            useCenter = false,
                            topLeft = Offset(cx - planetR * 1.65f, cy - planetR * 0.44f),
                            size = Size(planetR * 3.3f, planetR * 0.88f),
                            style = Stroke(width = 5f, cap = StrokeCap.Round),
                        )
                    }
                    if (sparkInFront) {
                        drawCircle(color = Color(0xFF00E5FF).copy(alpha = 0.45f), radius = 11f, center = Offset(orbitX, orbitY))
                        drawCircle(color = Color(0xFF00E5FF), radius = 6f, center = Offset(orbitX, orbitY))
                        drawCircle(color = Color.White, radius = 2.6f, center = Offset(orbitX, orbitY))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "STORM SATURN",
                color = Color(0xFF00E5FF),
                fontFamily = SpaceGrotesk,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = gameTitle,
                color = Color.White,
                fontFamily = SpaceGrotesk,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF0F172A))
                    .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = coreLabel,
                    color = Color(0xFF93C5FD),
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(
                color = Color(0xFF00E5FF),
                backgroundColor = Color(0xFF1E293B),
                modifier = Modifier.width(220.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = statusText,
                color = Color(0xFF94A3B8),
                fontFamily = WatermelonMono,
                fontSize = 11.sp,
            )
        }
    }
}
