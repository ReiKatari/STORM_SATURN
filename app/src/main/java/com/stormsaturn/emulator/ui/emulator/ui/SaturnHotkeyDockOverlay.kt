package com.stormsaturn.emulator.ui.emulator.ui

import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.ui.emulator.input.SpeedHotkeyGestureController
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import kotlin.math.roundToInt

private val STORM_HOTKEY_DOCK_BG = Color(0xEB0B0F1A)
private val STORM_HOTKEY_IDLE_BG = Color(0xCC111827)
private val STORM_HOTKEY_CRIMSON = Color(0xFFEF4444)
private val STORM_HOTKEY_REWIND_ACTIVE = Color(0xFF00E5FF)

private fun Modifier.stormTvFocusRing(
    interactionSource: MutableInteractionSource,
    shape: Shape = CircleShape,
    focusBorderColor: Color = Color(0xFF00E5FF),
    hoverBorderColor: Color = Color(0x6600E5FF),
    focusScale: Float = 1.03f,
    focusBorderWidth: Dp = 2.5.dp,
    hoverBorderWidth: Dp = 1.5.dp,
): Modifier = composed {
    val focused by interactionSource.collectIsFocusedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) focusScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "saturn_tv_focus_scale",
    )
    val tintColor by animateColorAsState(
        targetValue = if (focused) focusBorderColor.copy(alpha = 0.12f) else Color.Transparent,
        label = "saturn_tv_focus_tint",
    )
    val base = this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .hoverable(interactionSource = interactionSource)
    when {
        focused -> base
            .background(tintColor, shape)
            .border(focusBorderWidth, focusBorderColor, shape)
        hovered -> base
            .border(hoverBorderWidth, hoverBorderColor, shape)
        else -> base
    }
}

@Composable
internal fun StormHotkeyButton(
    icon: ImageVector,
    accent: Color,
    active: Boolean,
    borderGlow: Color = STORM_HOTKEY_CRIMSON,
    activeBorderGlow: Color = borderGlow,
    pulseWhenActive: Boolean = false,
    sizeDp: Dp = 34.dp,
    iconSizeDp: Dp = (sizeDp * 0.53f).coerceIn(13.dp, 26.dp),
    contentDescription: String? = null,
    speedBadgeText: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    gestureController: SpeedHotkeyGestureController? = null,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnLongClick by rememberUpdatedState(onLongClick)
    val activeAccent = lerp(activeBorderGlow, accent, 0.35f)

    val glowAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_glow",
    )
    val scaleAnim by animateFloatAsState(
        targetValue = if (active) 1.05f else 1.0f,
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_scale_anim",
    )
    val bgColor by animateColorAsState(
        targetValue = if (active) lerp(STORM_HOTKEY_IDLE_BG, activeAccent, 0.30f) else STORM_HOTKEY_IDLE_BG,
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_bg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) lerp(activeAccent, Color.White, 0.25f) else accent,
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_tint",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) activeAccent else borderGlow.copy(alpha = 0.44f),
        animationSpec = tween(durationMillis = 220),
        label = "hotkey_border",
    )
    val pulseAlpha = if (active && pulseWhenActive) {
        val inf = rememberInfiniteTransition(label = "hotkey_pulse")
        val p by inf.animateFloat(
            initialValue = 0.48f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "hotkey_pulse_phase",
        )
        p
    } else {
        1.0f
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
                scaleX = scaleAnim
                scaleY = scaleAnim
            }
            .drawBehind {
                if (glowAlpha > 0.01f) {
                    val haloR = size.minDimension * (0.68f + 0.14f * pulseAlpha)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                activeAccent.copy(alpha = 0.42f * glowAlpha * pulseAlpha),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = haloR,
                        ),
                        radius = haloR,
                        center = center,
                    )
                }
            }
            .clip(CircleShape)
            .background(bgColor)
            .border(width = if (active) 1.6.dp else 1.0.dp, color = borderColor, shape = CircleShape)
            .hoverable(interactionSource)
            .stormTvFocusRing(interactionSource, shape = CircleShape)
            .focusable(interactionSource = interactionSource)
            .then(gestureMod),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSizeDp),
        )
        if (!speedBadgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(1.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xEE0B1220))
                    .border(0.6.dp, activeAccent.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = speedBadgeText,
                    color = Color.White,
                    fontFamily = WatermelonMono,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun formatSpeedBadge(mult: Float): String = when {
    mult <= 0f -> "MAX"
    mult == 0.5f -> "0.5x"
    mult == 1.5f -> "1.5x"
    else -> "${mult.toInt()}x"
}

@Composable
internal fun SaturnHotkeyDockOverlay(
    saturnViewportRect: Rect?,
    fastForwardActive: Boolean,
    fastForwardMultiplier: Float = -1f,
    rewindActive: Boolean,
    rewindSpeedMultiplier: Float = 1.0f,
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
    val ffBadge = if (fastForwardActive) formatSpeedBadge(fastForwardMultiplier) else null
    val rwBadge = if (rewindActive) formatSpeedBadge(rewindSpeedMultiplier) else null
    val a11yMenu = stringResource(R.string.a11y_hotkey_menu)
    val a11ySave = stringResource(R.string.a11y_hotkey_save)
    val a11yLoad = stringResource(R.string.a11y_hotkey_load)
    val a11yFf = stringResource(R.string.a11y_hotkey_ff)
    val a11yRewind = stringResource(R.string.a11y_hotkey_rewind)
    val a11yScreenshot = stringResource(R.string.a11y_hotkey_screenshot)
    val a11yLayout = stringResource(R.string.input_cycle_layout)
    val a11yDiscSwap = stringResource(R.string.disc_swap)
    val a11yMode = stringResource(R.string.a11y_hotkey_mode)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .alpha(safeAlpha),
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }
        val totalWidthPx = with(density) { maxWidth.toPx() }

        if (!isLandscape) {
            // PortraitDockBar: unified edge-to-edge 48dp circular hotkey strip with subtle top/bottom crimson hairlines
            val barH = 48.dp
            val baseBtnDp = 40.dp
            val fitBtnDp = ((maxWidth - 12.dp - 28.dp) / 8f).coerceIn(34.dp, 42.dp)
            val portraitBtnDp = minOf(baseBtnDp, fitBtnDp).coerceIn(34.dp, 42.dp)
            val portraitIconDp = (portraitBtnDp * 0.52f).coerceIn(17.dp, 22.dp)
            val statusTopPx = WindowInsets.statusBars
                .union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Top)
                .getTop(density)
                .toFloat()
            val barHPx = with(density) { barH.toPx() }
            val gapPx = with(density) { 4.dp.toPx() }
            val rawDockTopPx = if (saturnViewportRect != null && saturnViewportRect.height > 0) {
                (saturnViewportRect.y + saturnViewportRect.height).toFloat() + gapPx
            } else {
                statusTopPx + (totalWidthPx * 0.75f) + gapPx
            }
            val dockTopPx = rawDockTopPx.coerceIn(
                statusTopPx,
                (totalHeightPx - barHPx).coerceAtLeast(statusTopPx),
            )
            val hairlineColor = STORM_HOTKEY_CRIMSON.copy(alpha = 0.28f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, dockTopPx.roundToInt()) }
                    .height(barH)
                    .background(STORM_HOTKEY_DOCK_BG, androidx.compose.ui.graphics.RectangleShape)
                    .drawBehind {
                        val sw = 0.8.dp.toPx()
                        drawLine(hairlineColor, Offset(0f, sw * 0.5f), Offset(size.width, sw * 0.5f), strokeWidth = sw)
                        drawLine(hairlineColor, Offset(0f, size.height - sw * 0.5f), Offset(size.width, size.height - sw * 0.5f), strokeWidth = sw)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing
                                .only(WindowInsetsSides.Horizontal)
                                .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                        )
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StormHotkeyButton(
                        icon = Icons.Filled.Menu,
                        accent = Color.White,
                        active = false,
                        sizeDp = portraitBtnDp,
                        iconSizeDp = portraitIconDp,
                        contentDescription = a11yMenu,
                        onClick = onOpenMenu,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.Save,
                        accent = Color(0xFF38BDF8),
                        active = false,
                        sizeDp = portraitBtnDp,
                        iconSizeDp = portraitIconDp,
                        contentDescription = a11ySave,
                        onClick = onQuickSave,
                        onLongClick = onQuickSaveLongPress,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.Upload,
                        accent = Color(0xFFA855F7),
                        active = false,
                        sizeDp = portraitBtnDp,
                        iconSizeDp = portraitIconDp,
                        contentDescription = a11yLoad,
                        onClick = onQuickLoad,
                        onLongClick = onQuickLoadLongPress,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.FastForward,
                        accent = STORM_HOTKEY_CRIMSON,
                        active = fastForwardActive,
                        pulseWhenActive = true,
                        sizeDp = portraitBtnDp,
                        iconSizeDp = portraitIconDp,
                        contentDescription = a11yFf,
                        speedBadgeText = ffBadge,
                        onClick = { onSetFastForwardActive(!fastForwardActive) },
                        gestureController = ffController,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.History,
                        accent = Color(0xFFA855F7),
                        borderGlow = STORM_HOTKEY_CRIMSON,
                        activeBorderGlow = STORM_HOTKEY_REWIND_ACTIVE,
                        active = rewindActive,
                        pulseWhenActive = true,
                        sizeDp = portraitBtnDp,
                        iconSizeDp = portraitIconDp,
                        contentDescription = a11yRewind,
                        speedBadgeText = rwBadge,
                        onClick = { onSetRewindActive(true) },
                        gestureController = rwController,
                    )
                    StormHotkeyButton(
                        icon = Icons.Filled.CameraAlt,
                        accent = Color(0xFF00E5FF),
                        active = false,
                        sizeDp = portraitBtnDp,
                        iconSizeDp = portraitIconDp,
                        contentDescription = a11yScreenshot,
                        onClick = onScreenshot,
                    )
                    if (discCount > 1) {
                        StormHotkeyButton(
                            icon = Icons.Filled.Album,
                            accent = Color(0xFF10B981),
                            active = false,
                            sizeDp = portraitBtnDp,
                            iconSizeDp = portraitIconDp,
                            contentDescription = a11yDiscSwap,
                            onClick = onDiscSwap,
                            onLongClick = onOpenLayout,
                        )
                    } else {
                        StormHotkeyButton(
                            icon = Icons.Filled.AspectRatio,
                            accent = Color(0xFF10B981),
                            active = false,
                            sizeDp = portraitBtnDp,
                            iconSizeDp = portraitIconDp,
                            contentDescription = a11yLayout,
                            onClick = onOpenLayout,
                        )
                    }
                    StormHotkeyButton(
                        icon = Icons.Filled.SportsEsports,
                        accent = STORM_HOTKEY_CRIMSON,
                        active = isAnalog3dPad,
                        sizeDp = portraitBtnDp,
                        iconSizeDp = portraitIconDp,
                        contentDescription = a11yMode,
                        onClick = onToggleAnalog,
                        onLongClick = if (discCount > 1) onOpenLayout else null,
                    )
                }
            }
        } else {
            // Landscape: top-left 2x2 + top-right 2x2 circular hotkey clusters ABOVE shoulders (>=12dp clearance)
            val topAnchor = 6.dp
            val wingBtnDp = if (saturnViewportRect != null && saturnViewportRect.width > 0) {
                val leftPillarPx = saturnViewportRect.x.coerceAtLeast(0)
                val rightPillarPx = (totalWidthPx.roundToInt() - saturnViewportRect.x - saturnViewportRect.width).coerceAtLeast(0)
                val minPillarDp = with(density) { minOf(leftPillarPx, rightPillarPx).toDp() }
                val fitWingDp = ((minPillarDp - 18.dp) / 2f).coerceIn(38.dp, 46.dp)
                minOf(44.dp, fitWingDp).coerceIn(38.dp, 46.dp)
            } else {
                44.dp
            }
            val wingIconDp = (wingBtnDp * 0.53f).coerceIn(13.dp, 26.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.statusBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top),
                    )
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing
                            .only(WindowInsetsSides.Horizontal)
                            .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                    )
                    .padding(top = topAnchor, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StormHotkeyButton(
                            icon = Icons.Filled.Menu,
                            accent = Color.White,
                            active = false,
                            sizeDp = wingBtnDp,
                            iconSizeDp = wingIconDp,
                            contentDescription = a11yMenu,
                            onClick = onOpenMenu,
                        )
                        StormHotkeyButton(
                            icon = Icons.Filled.Save,
                            accent = Color(0xFF38BDF8),
                            active = false,
                            sizeDp = wingBtnDp,
                            iconSizeDp = wingIconDp,
                            contentDescription = a11ySave,
                            onClick = onQuickSave,
                            onLongClick = onQuickSaveLongPress,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StormHotkeyButton(
                            icon = Icons.Filled.Upload,
                            accent = Color(0xFFA855F7),
                            active = false,
                            sizeDp = wingBtnDp,
                            iconSizeDp = wingIconDp,
                            contentDescription = a11yLoad,
                            onClick = onQuickLoad,
                            onLongClick = onQuickLoadLongPress,
                        )
                        StormHotkeyButton(
                            icon = Icons.Filled.FastForward,
                            accent = STORM_HOTKEY_CRIMSON,
                            active = fastForwardActive,
                            pulseWhenActive = true,
                            sizeDp = wingBtnDp,
                            iconSizeDp = wingIconDp,
                            contentDescription = a11yFf,
                            speedBadgeText = ffBadge,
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
                            borderGlow = STORM_HOTKEY_CRIMSON,
                            activeBorderGlow = STORM_HOTKEY_REWIND_ACTIVE,
                            active = rewindActive,
                            pulseWhenActive = true,
                            sizeDp = wingBtnDp,
                            iconSizeDp = wingIconDp,
                            contentDescription = a11yRewind,
                            speedBadgeText = rwBadge,
                            onClick = { onSetRewindActive(true) },
                            gestureController = rwController,
                        )
                        StormHotkeyButton(
                            icon = Icons.Filled.CameraAlt,
                            accent = Color(0xFF00E5FF),
                            active = false,
                            sizeDp = wingBtnDp,
                            iconSizeDp = wingIconDp,
                            contentDescription = a11yScreenshot,
                            onClick = onScreenshot,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (discCount > 1) {
                            StormHotkeyButton(
                                icon = Icons.Filled.Album,
                                accent = Color(0xFF10B981),
                                active = false,
                                sizeDp = wingBtnDp,
                                iconSizeDp = wingIconDp,
                                contentDescription = a11yDiscSwap,
                                onClick = onDiscSwap,
                                onLongClick = onOpenLayout,
                            )
                        } else {
                            StormHotkeyButton(
                                icon = Icons.Filled.AspectRatio,
                                accent = Color(0xFF10B981),
                                active = false,
                                sizeDp = wingBtnDp,
                                iconSizeDp = wingIconDp,
                                contentDescription = a11yLayout,
                                onClick = onOpenLayout,
                            )
                        }
                        StormHotkeyButton(
                            icon = Icons.Filled.SportsEsports,
                            accent = STORM_HOTKEY_CRIMSON,
                            active = isAnalog3dPad,
                            sizeDp = wingBtnDp,
                            iconSizeDp = wingIconDp,
                            contentDescription = a11yMode,
                            onClick = onToggleAnalog,
                            onLongClick = if (discCount > 1) onOpenLayout else null,
                        )
                    }
                }
            }
        }
    }
}
