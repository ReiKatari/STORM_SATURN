package com.stormsaturn.emulator.ui.emulator.ui

import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.ui.emulator.input.SpeedHotkeyGestureController
import kotlin.math.roundToInt

@Composable
internal fun StormHotkeyButton(
    icon: ImageVector,
    accent: Color,
    active: Boolean,
    pulseWhenActive: Boolean = false,
    sizeDp: Dp = 40.dp,
    iconSizeDp: Dp = 20.dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    gestureController: SpeedHotkeyGestureController? = null,
) {
    val haptic = LocalHapticFeedback.current
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongClick by rememberUpdatedState(onLongClick)
    val activeAccent = lerp(Color(0xFF00E5FF), accent, 0.45f)

    val glowAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_glow",
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) activeAccent else Color.White.copy(alpha = 0.94f),
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_tint",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) activeAccent else accent.copy(alpha = 0.55f),
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_border",
    )
    val pulseScale = if (active && pulseWhenActive) {
        val inf = rememberInfiniteTransition(label = "hotkey_pulse")
        val p by inf.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "hotkey_scale",
        )
        p
    } else {
        1f
    }

    val gestureMod = if (gestureController != null) {
        Modifier.pointerInput(gestureController) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: continue
                    if (change.pressed && !change.previousPressed) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        gestureController.onDown()
                        change.consume()
                    } else if (!change.pressed && change.previousPressed) {
                        val pos = change.position
                        val inside = pos.x in -size.width * 0.2f..size.width * 1.2f &&
                            pos.y in -size.height * 0.2f..size.height * 1.2f
                        gestureController.onUp(insideBounds = inside)
                        change.consume()
                    }
                }
            }
        }
    } else {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnClick()
                },
                onLongPress = if (latestOnLongClick != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnLongClick?.invoke()
                    }
                } else {
                    null
                },
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp)
            .graphicsLayer {
                scaleX = pulseScale
                scaleY = pulseScale
            }
            .drawBehind {
                if (glowAlpha > 0.01f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                activeAccent.copy(alpha = 0.42f * glowAlpha),
                                activeAccent.copy(alpha = 0f),
                            ),
                        ),
                        radius = size.maxDimension * 0.72f,
                    )
                }
            }
            .clip(CircleShape)
            .background(
                if (active) activeAccent.copy(alpha = 0.24f) else Color(0xCC0D131D),
            )
            .border(1.2.dp, borderColor, CircleShape)
            .then(gestureMod),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(iconSizeDp),
        )
    }
}

@Composable
internal fun SaturnHotkeyDockOverlay(
    saturnViewportRect: Rect?,
    fastForwardActive: Boolean,
    rewindActive: Boolean,
    isAnalog3dPad: Boolean,
    discCount: Int,
    inputAlpha: Float,
    visible: Boolean,
    onOpenMenu: () -> Unit,
    onQuickSave: () -> Unit,
    onQuickSaveLongPress: () -> Unit,
    onQuickLoad: () -> Unit,
    onQuickLoadLongPress: () -> Unit,
    onSetFastForwardActive: (Boolean) -> Unit,
    onOpenFastForwardWheel: () -> Unit,
    onSetRewindActive: (Boolean) -> Unit,
    onOpenRewindWheel: () -> Unit,
    onScreenshot: () -> Unit,
    onOpenLayout: () -> Unit,
    onDiscSwap: () -> Unit,
    onToggleAnalog: () -> Unit,
) {
    if (!visible) return
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val density = LocalDensity.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val latestFfActive by rememberUpdatedState(fastForwardActive)
    val latestRwActive by rememberUpdatedState(rewindActive)
    val latestSetFf by rememberUpdatedState(onSetFastForwardActive)
    val latestFfWheel by rememberUpdatedState(onOpenFastForwardWheel)
    val latestSetRw by rememberUpdatedState(onSetRewindActive)
    val latestRwWheel by rememberUpdatedState(onOpenRewindWheel)

    val ffController = remember {
        SpeedHotkeyGestureController(
            isCurrentlyActive = { latestFfActive },
            onSetActive = { active -> latestSetFf(active) },
            onOpenSpeedWheel = { latestFfWheel() },
        )
    }
    val rwController = remember {
        SpeedHotkeyGestureController(
            isCurrentlyActive = { latestRwActive },
            onSetActive = { active -> latestSetRw(active) },
            onOpenSpeedWheel = { latestRwWheel() },
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            mainHandler.post {
                ffController.onCancel()
                rwController.onCancel()
            }
        }
    }

    val safeAlpha = inputAlpha.coerceIn(0.35f, 1.0f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .alpha(safeAlpha),
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }
        val totalWidthPx = with(density) { maxWidth.toPx() }

        if (!isLandscape) {
            // Portrait: edge-to-edge full-width PortraitDockBar positioned right below the Saturn screen
            val belowScreenPx = if (saturnViewportRect != null && saturnViewportRect.height > 0) {
                saturnViewportRect.y + saturnViewportRect.height
            } else {
                (totalHeightPx * 0.42f).toInt()
            }
            val barH = 48.dp
            val barHPx = with(density) { barH.toPx() }
            val dockTopPx = (belowScreenPx + with(density) { 4.dp.toPx() })
                .coerceIn(0f, (totalHeightPx - barHPx - with(density) { 12.dp.toPx() }).coerceAtLeast(0f))
            val dockBarRect = android.graphics.RectF(0f, dockTopPx, totalWidthPx, dockTopPx + barHPx)

            Box(
                modifier = Modifier
                    .offset { IntOffset(0, dockBarRect.top.roundToInt()) }
                    .fillMaxWidth()
                    .height(barH)
                    .background(Color(0xD90A0E17))
                    .border(1.dp, Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StormHotkeyButton(
                        icon = Icons.Filled.Menu,
                        accent = Color.White,
                        active = false,
                        sizeDp = 38.dp,
                        iconSizeDp = 19.dp,
                        onClick = onOpenMenu,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.Save,
                        accent = Color(0xFF38BDF8),
                        active = false,
                        sizeDp = 38.dp,
                        iconSizeDp = 19.dp,
                        onClick = onQuickSave,
                        onLongClick = onQuickSaveLongPress,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.Upload,
                        accent = Color(0xFFA855F7),
                        active = false,
                        sizeDp = 38.dp,
                        iconSizeDp = 19.dp,
                        onClick = onQuickLoad,
                        onLongClick = onQuickLoadLongPress,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.FastForward,
                        accent = Color(0xFFF59E0B),
                        active = fastForwardActive,
                        pulseWhenActive = true,
                        sizeDp = 38.dp,
                        iconSizeDp = 19.dp,
                        onClick = { onSetFastForwardActive(!fastForwardActive) },
                        gestureController = ffController,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.History,
                        accent = Color(0xFFA855F7),
                        active = rewindActive,
                        pulseWhenActive = true,
                        sizeDp = 38.dp,
                        iconSizeDp = 19.dp,
                        onClick = { onSetRewindActive(true) },
                        gestureController = rwController,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.CameraAlt,
                        accent = Color(0xFF00E5FF),
                        active = false,
                        sizeDp = 38.dp,
                        iconSizeDp = 19.dp,
                        onClick = onScreenshot,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.AspectRatio,
                        accent = Color(0xFF10B981),
                        active = false,
                        sizeDp = 38.dp,
                        iconSizeDp = 19.dp,
                        onClick = onOpenLayout,
                    )
                    if (discCount > 1) {
                        StormHotkeyButton(
                            icon = Icons.Filled.Album,
                            accent = Color(0xFFFACC15),
                            active = false,
                            sizeDp = 38.dp,
                            iconSizeDp = 19.dp,
                            onClick = onDiscSwap,
                        )
                    } else {
                        StormHotkeyButton(
                            icon = Icons.Filled.SportsEsports,
                            accent = Color(0xFF06B6D4),
                            active = isAnalog3dPad,
                            sizeDp = 38.dp,
                            iconSizeDp = 19.dp,
                            onClick = onToggleAnalog,
                        )
                    }
                }
            }
        } else {
            // Landscape: side pillar top-wing grids safely below L/R/Start shoulders (topAnchor >= 64dp)
            val topAnchor = 68.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = topAnchor, start = 10.dp, end = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StormHotkeyButton(
                            icon = Icons.Filled.Menu,
                            accent = Color.White,
                            active = false,
                            sizeDp = 42.dp,
                            iconSizeDp = 20.dp,
                            onClick = onOpenMenu,
                        )
                        StormHotkeyButton(
                            icon = Icons.Filled.Save,
                            accent = Color(0xFF38BDF8),
                            active = false,
                            sizeDp = 42.dp,
                            iconSizeDp = 20.dp,
                            onClick = onQuickSave,
                            onLongClick = onQuickSaveLongPress,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StormHotkeyButton(
                            icon = Icons.Filled.Upload,
                            accent = Color(0xFFA855F7),
                            active = false,
                            sizeDp = 42.dp,
                            iconSizeDp = 20.dp,
                            onClick = onQuickLoad,
                            onLongClick = onQuickLoadLongPress,
                        )
                        StormHotkeyButton(
                            icon = Icons.Filled.FastForward,
                            accent = Color(0xFFF59E0B),
                            active = fastForwardActive,
                            pulseWhenActive = true,
                            sizeDp = 42.dp,
                            iconSizeDp = 20.dp,
                            onClick = { onSetFastForwardActive(!fastForwardActive) },
                            gestureController = ffController,
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StormHotkeyButton(
                            icon = Icons.Filled.History,
                            accent = Color(0xFFA855F7),
                            active = rewindActive,
                            pulseWhenActive = true,
                            sizeDp = 42.dp,
                            iconSizeDp = 20.dp,
                            onClick = { onSetRewindActive(true) },
                            gestureController = rwController,
                        )
                        StormHotkeyButton(
                            icon = Icons.Filled.CameraAlt,
                            accent = Color(0xFF00E5FF),
                            active = false,
                            sizeDp = 42.dp,
                            iconSizeDp = 20.dp,
                            onClick = onScreenshot,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StormHotkeyButton(
                            icon = Icons.Filled.AspectRatio,
                            accent = Color(0xFF10B981),
                            active = false,
                            sizeDp = 42.dp,
                            iconSizeDp = 20.dp,
                            onClick = onOpenLayout,
                        )
                        if (discCount > 1) {
                            StormHotkeyButton(
                                icon = Icons.Filled.Album,
                                accent = Color(0xFFFACC15),
                                active = false,
                                sizeDp = 42.dp,
                                iconSizeDp = 20.dp,
                                onClick = onDiscSwap,
                            )
                        } else {
                            StormHotkeyButton(
                                icon = Icons.Filled.SportsEsports,
                                accent = Color(0xFF06B6D4),
                                active = isAnalog3dPad,
                                sizeDp = 42.dp,
                                iconSizeDp = 20.dp,
                                onClick = onToggleAnalog,
                            )
                        }
                    }
                }
            }
        }
    }
}
