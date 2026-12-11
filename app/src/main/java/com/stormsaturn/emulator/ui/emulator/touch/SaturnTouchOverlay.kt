package com.stormsaturn.emulator.ui.emulator.touch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.ui.common.views.ButtonThemeManager
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun SaturnTouchOverlay(
    analogPadActive: Boolean,
    depth3dMode: SaturnDepth3dMode,
    depth3dStrength: Int,
    translatorActive: Boolean,
    onDepth3dStrengthChanged: (Int) -> Unit,
    onMaskChanged: (Int) -> Unit,
    onAnalogChanged: (Int, Int) -> Unit,
    onQuickSave: () -> Unit,
    onQuickLoad: () -> Unit,
    onRewind: () -> Unit,
    onFastForwardToggle: () -> Unit,
    onDiscSwap: () -> Unit,
    onTranslate: () -> Unit,
    onPause: () -> Unit,
    onToggleAnalogPad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttonTheme = remember { ButtonThemeManager.currentStyle }
    val palette = remember(buttonTheme) { ButtonThemeManager.paletteFor(buttonTheme) }
    val pointerMasks = remember { mutableStateMapOf<Long, Int>() }
    val activeDpadPointer = remember { mutableStateOf<Long?>(null) }
    var dpadCenter by remember { mutableStateOf(Offset.Zero) }
    var dpadSize by remember { mutableStateOf(IntSize.Zero) }
    var analogThumbOffset by remember { mutableStateOf(Offset.Zero) }

    // Extra / auxiliary buttons are hidden by default for a clean non-overlapping viewport
    var extraButtonsVisible by remember { mutableStateOf(false) }

    val buttonBounds = remember { mutableStateMapOf<String, Pair<Offset, IntSize>>() }

    val latestOnMaskChanged by rememberUpdatedState(onMaskChanged)
    val latestOnAnalogChanged by rememberUpdatedState(onAnalogChanged)
    val latestOnQuickSave by rememberUpdatedState(onQuickSave)
    val latestOnQuickLoad by rememberUpdatedState(onQuickLoad)
    val latestOnRewind by rememberUpdatedState(onRewind)
    val latestOnFastForward by rememberUpdatedState(onFastForwardToggle)
    val latestOnDiscSwap by rememberUpdatedState(onDiscSwap)
    val latestOnTranslate by rememberUpdatedState(onTranslate)
    val latestOnPause by rememberUpdatedState(onPause)
    val latestOnToggleAnalog by rememberUpdatedState(onToggleAnalogPad)

    fun maskForTag(tag: String): Int = when (tag) {
        "A" -> NativeSaturnCore.KEY_A
        "B" -> NativeSaturnCore.KEY_B
        "C" -> NativeSaturnCore.KEY_C
        "X" -> NativeSaturnCore.KEY_X
        "Y" -> NativeSaturnCore.KEY_Y
        "Z" -> NativeSaturnCore.KEY_Z
        "L" -> NativeSaturnCore.KEY_L
        "R" -> NativeSaturnCore.KEY_R
        "START" -> NativeSaturnCore.KEY_START
        "COMBO1" -> NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_B or NativeSaturnCore.KEY_C
        "COMBO2" -> NativeSaturnCore.KEY_X or NativeSaturnCore.KEY_Y or NativeSaturnCore.KEY_Z
        else -> 0
    }

    fun recomputeMask() {
        var total = 0
        for (v in pointerMasks.values) total = total or v
        latestOnMaskChanged(total)
    }

    fun updateDpadOrStick(pos: Offset) {
        if (dpadSize.width <= 0 || dpadSize.height <= 0) return
        val cx = dpadCenter.x + dpadSize.width / 2f
        val cy = dpadCenter.y + dpadSize.height / 2f
        val radius = min(dpadSize.width, dpadSize.height) / 2f
        val dx = pos.x - cx
        val dy = pos.y - cy
        if (analogPadActive) {
            val dist = hypot(dx, dy)
            val clamped = min(dist, radius)
            val scale = if (dist > 0.001f) clamped / dist else 0f
            val ox = dx * scale
            val oy = dy * scale
            analogThumbOffset = Offset(ox, oy)
            val normX = ((ox / radius) * 32767f).toInt().coerceIn(-32767, 32767)
            val normY = ((oy / radius) * 32767f).toInt().coerceIn(-32767, 32767)
            latestOnAnalogChanged(normX, normY)
        } else {
            var dirMask = 0
            val dead = radius * 0.24f
            if (dx < -dead) dirMask = dirMask or NativeSaturnCore.KEY_LEFT
            if (dx > dead) dirMask = dirMask or NativeSaturnCore.KEY_RIGHT
            if (dy < -dead) dirMask = dirMask or NativeSaturnCore.KEY_UP
            if (dy > dead) dirMask = dirMask or NativeSaturnCore.KEY_DOWN
            val pid = activeDpadPointer.value ?: return
            pointerMasks[pid] = dirMask
            recomputeMask()
        }
    }

    fun hitTestAction(pos: Offset): String? {
        for ((tag, bounds) in buttonBounds) {
            val (origin, sz) = bounds
            if (pos.x >= origin.x && pos.x <= origin.x + sz.width &&
                pos.y >= origin.y && pos.y <= origin.y + sz.height
            ) {
                return tag
            }
        }
        return null
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(analogPadActive, extraButtonsVisible) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            val pid = change.id.value
                            val pos = change.position
                            when {
                                change.pressed && !change.previousPressed -> {
                                    val inDpad = dpadSize.width > 0 &&
                                        pos.x >= dpadCenter.x && pos.x <= dpadCenter.x + dpadSize.width &&
                                        pos.y >= dpadCenter.y && pos.y <= dpadCenter.y + dpadSize.height
                                    if (inDpad && activeDpadPointer.value == null) {
                                        activeDpadPointer.value = pid
                                        updateDpadOrStick(pos)
                                        change.consume()
                                    } else {
                                        val tag = hitTestAction(pos)
                                        if (tag != null) {
                                            when (tag) {
                                                "QSAVE" -> latestOnQuickSave()
                                                "QLOAD" -> latestOnQuickLoad()
                                                "REWIND" -> latestOnRewind()
                                                "FF" -> latestOnFastForward()
                                                "DISC" -> latestOnDiscSwap()
                                                "TRANSLATE" -> latestOnTranslate()
                                                "PAUSE" -> latestOnPause()
                                                "ANALOG_TOGGLE" -> latestOnToggleAnalog()
                                                "EXTRA_TOGGLE" -> {
                                                    buttonBounds.clear()
                                                    extraButtonsVisible = !extraButtonsVisible
                                                }
                                                else -> {
                                                    pointerMasks[pid] = maskForTag(tag)
                                                    recomputeMask()
                                                }
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                                change.pressed -> {
                                    if (activeDpadPointer.value == pid) {
                                        updateDpadOrStick(pos)
                                        change.consume()
                                    } else if (pointerMasks.containsKey(pid)) {
                                        val tag = hitTestAction(pos)
                                        val newMask = if (tag != null) maskForTag(tag) else 0
                                        if (pointerMasks[pid] != newMask) {
                                            pointerMasks[pid] = newMask
                                            recomputeMask()
                                        }
                                        change.consume()
                                    }
                                }
                                !change.pressed && change.previousPressed -> {
                                    if (activeDpadPointer.value == pid) {
                                        activeDpadPointer.value = null
                                        analogThumbOffset = Offset.Zero
                                        latestOnAnalogChanged(0, 0)
                                    }
                                    if (pointerMasks.remove(pid) != null) {
                                        recomputeMask()
                                    }
                                }
                            }
                        }
                    }
                }
            },
    ) {
        val isPortrait = maxHeight >= maxWidth
        val availWidthDp = maxWidth
        // Generous ergonomic button sizes mathematically constrained to never overlap
        val dpadSizeDp = if (isPortrait) {
            min(168f, (availWidthDp.value - 20f) * 0.45f).coerceAtLeast(138f).dp
        } else {
            168.dp
        }
        val primaryFaceBtnDp = if (isPortrait) {
            min(56f, ((availWidthDp.value - 24f) * 0.50f - 16f) / 3f).coerceAtLeast(46f).dp
        } else {
            58.dp
        }
        val secondaryFaceBtnDp = (primaryFaceBtnDp.value - 5f).coerceAtLeast(42f).dp
        val shoulderWidthDp = if (isPortrait) 74.dp else 82.dp
        val shoulderHeightDp = if (isPortrait) 38.dp else 42.dp
        val startGapAboveInPortrait = availWidthDp < 440.dp

        val housingBg = Color(palette.housingBg)
        val housingStroke = Color(palette.housingStroke)
        val labelColor = Color(palette.labelText)
        val accentColor = Color(palette.accentGlow)

        fun Modifier.trackBounds(tag: String): Modifier = onGloballyPositioned { coords ->
            buttonBounds[tag] = coords.positionInRoot() to coords.size
        }

        // Top Bar: Compact Pause & Extra Drawer toggle (L / R sit ergonomic on lower rails in portrait)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (isPortrait) Arrangement.Center else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isPortrait) {
                    SaturnShoulderButton(
                        label = "L",
                        width = shoulderWidthDp,
                        height = shoulderHeightDp,
                        bg = housingBg,
                        stroke = housingStroke,
                        fg = labelColor,
                        modifier = Modifier.trackBounds("L"),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SaturnQuickIcon("PAUSE", Icons.Filled.Pause, housingBg, housingStroke, labelColor, Modifier.trackBounds("PAUSE"))
                    SaturnQuickIcon(
                        "EXTRA_TOGGLE",
                        if (extraButtonsVisible) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        housingBg,
                        housingStroke,
                        if (extraButtonsVisible) accentColor else labelColor,
                        Modifier.trackBounds("EXTRA_TOGGLE"),
                    )
                }

                if (!isPortrait) {
                    SaturnShoulderButton(
                        label = "R",
                        width = shoulderWidthDp,
                        height = shoulderHeightDp,
                        bg = housingBg,
                        stroke = housingStroke,
                        fg = labelColor,
                        modifier = Modifier.trackBounds("R"),
                    )
                }
            }

            if (extraButtonsVisible) {
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xDC090D16))
                        .border(1.2.dp, housingStroke.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SaturnQuickIcon("QSAVE", Icons.Filled.Save, housingBg, housingStroke, labelColor, Modifier.trackBounds("QSAVE"))
                        SaturnQuickIcon("QLOAD", Icons.Filled.Restore, housingBg, housingStroke, labelColor, Modifier.trackBounds("QLOAD"))
                        SaturnQuickIcon("REWIND", Icons.Filled.FastRewind, housingBg, housingStroke, labelColor, Modifier.trackBounds("REWIND"))
                        SaturnQuickIcon("FF", Icons.Filled.FastForward, housingBg, housingStroke, labelColor, Modifier.trackBounds("FF"))
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SaturnQuickIcon("DISC", Icons.Filled.Album, housingBg, housingStroke, accentColor, Modifier.trackBounds("DISC"))
                        SaturnQuickIcon("ANALOG", Icons.Filled.Gamepad, housingBg, housingStroke, if (analogPadActive) accentColor else labelColor, Modifier.trackBounds("ANALOG_TOGGLE"))
                        SaturnQuickIcon("TRANSLATE", Icons.Filled.Translate, housingBg, housingStroke, if (translatorActive) accentColor else labelColor, Modifier.trackBounds("TRANSLATE"))
                    }
                }
            }
        }

        // Optional Live 3D Depth Slider when 3D Depth Mode != OFF
        if (depth3dMode != SaturnDepth3dMode.OFF) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (extraButtonsVisible) 102.dp else 58.dp)
                    .width(210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xB8090D16))
                    .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("3D", color = accentColor, fontFamily = WatermelonMono, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = depth3dStrength.toFloat(),
                    onValueChange = { onDepth3dStrengthChanged(it.toInt().coerceIn(0, 100)) },
                    valueRange = 0f..100f,
                    modifier = Modifier.weight(1f).height(28.dp),
                )
                Text("$depth3dStrength", color = Color.White, fontFamily = WatermelonMono, fontSize = 10.sp)
            }
        }

        // Bottom Controls Deck: Guaranteed Non-Overlapping Layout
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isPortrait) {
                // Ergonomic L / START / R rail cleanly separated above D-Pad and 6-button cluster
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SaturnShoulderButton(
                        label = "L",
                        width = shoulderWidthDp,
                        height = shoulderHeightDp,
                        bg = housingBg,
                        stroke = housingStroke,
                        fg = labelColor,
                        modifier = Modifier.trackBounds("L"),
                    )
                    if (startGapAboveInPortrait) {
                        SaturnPillButton("START", housingBg, accentColor, labelColor, Modifier.trackBounds("START"))
                    }
                    SaturnShoulderButton(
                        label = "R",
                        width = shoulderWidthDp,
                        height = shoulderHeightDp,
                        bg = housingBg,
                        stroke = housingStroke,
                        fg = labelColor,
                        modifier = Modifier.trackBounds("R"),
                    )
                }
            }

            if (extraButtonsVisible) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SaturnPillButton("ABC", housingBg, housingStroke, labelColor, Modifier.trackBounds("COMBO1"))
                        SaturnPillButton("XYZ", housingBg, housingStroke, labelColor, Modifier.trackBounds("COMBO2"))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                // Left: Larger D-Pad or 3D Analog Stick
                Box(
                    modifier = Modifier
                        .size(dpadSizeDp)
                        .onGloballyPositioned { coords ->
                            dpadCenter = coords.positionInRoot()
                            dpadSize = coords.size
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val curDpadMask = activeDpadPointer.value?.let { pointerMasks[it] } ?: 0
                    val upAnim by animateFloatAsState(if ((curDpadMask and NativeSaturnCore.KEY_UP) != 0) 1f else 0f, spring(stiffness = 900f, dampingRatio = 0.72f), label = "satUp")
                    val downAnim by animateFloatAsState(if ((curDpadMask and NativeSaturnCore.KEY_DOWN) != 0) 1f else 0f, spring(stiffness = 900f, dampingRatio = 0.72f), label = "satDown")
                    val leftAnim by animateFloatAsState(if ((curDpadMask and NativeSaturnCore.KEY_LEFT) != 0) 1f else 0f, spring(stiffness = 900f, dampingRatio = 0.72f), label = "satLeft")
                    val rightAnim by animateFloatAsState(if ((curDpadMask and NativeSaturnCore.KEY_RIGHT) != 0) 1f else 0f, spring(stiffness = 900f, dampingRatio = 0.72f), label = "satRight")
                    if (analogPadActive) {
                        // Authentic 8-Way Arcade Lever / 3D Analog Stick
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension * 0.47f
                            val c = center
                            val octo = Path().apply {
                                for (i in 0 until 8) {
                                    val a = Math.toRadians(i * 45.0 + 22.5)
                                    val px = c.x + (cos(a) * r).toFloat()
                                    val py = c.y + (sin(a) * r).toFloat()
                                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                                }
                                close()
                            }
                            drawCircle(color = Color(0xBB060912), radius = r, center = c)
                            drawPath(octo, color = housingStroke, style = Stroke(3.2f, join = StrokeJoin.Round))
                            val washerC = Offset(c.x + analogThumbOffset.x * 0.24f, c.y + analogThumbOffset.y * 0.24f)
                            drawCircle(color = Color(0xE00A0D16), radius = r * 0.42f, center = washerC)
                            val ballC = c + analogThumbOffset
                            val ballR = r * 0.46f
                            drawLine(
                                brush = Brush.linearGradient(listOf(Color(0xFF475569), Color(0xFFE2E8F0), Color(0xFF64748B)), washerC, ballC),
                                start = washerC,
                                end = ballC,
                                strokeWidth = r * 0.18f,
                                cap = StrokeCap.Round,
                            )
                            val hi = Offset(ballC.x - ballR * 0.30f, ballC.y - ballR * 0.32f)
                            drawCircle(
                                brush = Brush.radialGradient(listOf(lerp(accentColor, Color.White, 0.35f), accentColor, Color(0xFF0A0D16)), hi, ballR * 1.55f),
                                radius = ballR,
                                center = ballC,
                            )
                            drawCircle(color = accentColor, radius = ballR, center = ballC, style = Stroke(2.2f))
                        }
                    } else {
                        // Straight Inward-Depressing 3D D-Pad (no perspective skew)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val armW = size.width * 0.34f
                            val hw = armW * 0.5f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val hl = size.minDimension * 0.44f
                            val press = maxOf(upAnim, downAnim, leftAnim, rightAnim)
                            drawCircle(color = housingBg.copy(alpha = 0.52f), radius = size.minDimension * 0.48f)
                            drawCircle(color = lerp(housingStroke, accentColor, press * 0.6f), radius = size.minDimension * 0.48f, style = Stroke(2.2f))
                            drawRoundRect(
                                color = housingBg,
                                topLeft = Offset(cx - hw, cy - hl),
                                size = Size(armW, hl * 2f),
                                cornerRadius = CornerRadius(14f, 14f),
                            )
                            drawRoundRect(
                                color = housingBg,
                                topLeft = Offset(cx - hl, cy - hw),
                                size = Size(hl * 2f, armW),
                                cornerRadius = CornerRadius(14f, 14f),
                            )
                            fun drawRecess(anim: Float, tl: Offset, sz: Size, start: Offset, end: Offset) {
                                if (anim <= 0.01f) return
                                drawRoundRect(
                                    brush = Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.50f * anim), Color.Transparent), start, end),
                                    topLeft = tl, size = sz, cornerRadius = CornerRadius(12f, 12f),
                                )
                                drawRoundRect(
                                    color = accentColor.copy(alpha = 0.32f * anim),
                                    topLeft = tl, size = sz, cornerRadius = CornerRadius(12f, 12f),
                                )
                            }
                            drawRecess(upAnim, Offset(cx - hw, cy - hl), Size(armW, hl - hw * 0.4f), Offset(cx, cy - hl), Offset(cx, cy - hw * 0.4f))
                            drawRecess(downAnim, Offset(cx - hw, cy + hw * 0.4f), Size(armW, hl - hw * 0.4f), Offset(cx, cy + hl), Offset(cx, cy + hw * 0.4f))
                            drawRecess(leftAnim, Offset(cx - hl, cy - hw), Size(hl - hw * 0.4f, armW), Offset(cx - hl, cy), Offset(cx - hw * 0.4f, cy))
                            drawRecess(rightAnim, Offset(cx + hw * 0.4f, cy - hw), Size(hl - hw * 0.4f, armW), Offset(cx + hl, cy), Offset(cx + hw * 0.4f, cy))
                            drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = armW * 0.30f, center = Offset(cx, cy))
                            drawCircle(color = lerp(housingStroke, accentColor, press * 0.5f), radius = armW * 0.30f, center = Offset(cx, cy), style = Stroke(1.6f))
                        }
                    }
                }

                if (!isPortrait || !startGapAboveInPortrait) {
                    Box(
                        modifier = Modifier.padding(bottom = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SaturnPillButton("START", housingBg, accentColor, labelColor, Modifier.trackBounds("START"))
                    }
                }

                // Right: Authentic Sega Saturn 6-Button Arc with clear spacing
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        SaturnRoundButton("X", secondaryFaceBtnDp, housingBg, housingStroke, labelColor, Modifier.offset(y = 4.dp).trackBounds("X"))
                        SaturnRoundButton("Y", secondaryFaceBtnDp, housingBg, housingStroke, labelColor, Modifier.trackBounds("Y"))
                        SaturnRoundButton("Z", secondaryFaceBtnDp, housingBg, housingStroke, labelColor, Modifier.offset(y = (-4).dp).trackBounds("Z"))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        SaturnRoundButton("A", primaryFaceBtnDp, housingBg, accentColor, labelColor, Modifier.offset(y = 4.dp).trackBounds("A"))
                        SaturnRoundButton("B", primaryFaceBtnDp, housingBg, accentColor, labelColor, Modifier.trackBounds("B"))
                        SaturnRoundButton("C", primaryFaceBtnDp, housingBg, accentColor, labelColor, Modifier.offset(y = (-4).dp).trackBounds("C"))
                    }
                }
            }
        }
    }
}

@Composable
private fun SaturnShoulderButton(
    label: String,
    width: Dp,
    height: Dp,
    bg: Color,
    stroke: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(width, height)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.5.dp, stroke, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = fg, fontFamily = SpaceGrotesk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SaturnRoundButton(
    label: String,
    size: Dp,
    bg: Color,
    stroke: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.5.dp, stroke, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = fg, fontFamily = SpaceGrotesk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SaturnPillButton(
    label: String,
    bg: Color,
    stroke: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(68.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(bg)
            .border(1.2.dp, stroke, RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = fg, fontFamily = WatermelonMono, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SaturnQuickIcon(
    tag: String,
    icon: ImageVector,
    bg: Color,
    stroke: Color,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.2.dp, stroke.copy(alpha = 0.78f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = tag, tint = tint, modifier = Modifier.size(22.dp))
    }
}
