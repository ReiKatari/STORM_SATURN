package com.stormsaturn.emulator.ui.emulator.touch

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.ui.common.views.ButtonThemeManager
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Authentic Sega Saturn 6-Button Touch Overlay (X Y Z upper arc + A B C lower arc,
 * D-Pad, switchable 3D Control Pad Analog Stick, L/R shoulders, START, Combo 1/2,
 * Quick Actions, and live 3D Depth Slider).
 *
 * Uses stable pointerInput(Unit) + rememberUpdatedState + per-pointer multi-touch routing
 * so quick actions and face buttons work simultaneously while holding D-Pad/A/B/C.
 */
@Composable
fun SaturnTouchOverlay(
    analogPadActive: Boolean,
    depth3dMode: SaturnDepth3dMode,
    depth3dStrength: Int,
    translatorActive: Boolean = false,
    onDepth3dStrengthChanged: (Int) -> Unit,
    onMaskChanged: (Int) -> Unit,
    onAnalogChanged: (Int, Int) -> Unit,
    onQuickSave: () -> Unit,
    onQuickLoad: () -> Unit,
    onRewind: () -> Unit,
    onFastForwardToggle: () -> Unit,
    onDiscSwap: () -> Unit,
    onTranslate: () -> Unit = {},
    onPause: () -> Unit,
    onToggleAnalogPad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var opacityPercent by remember { mutableIntStateOf(prefs.getInt("soft_input_opacity", 75).coerceIn(15, 100)) }
    var styleTick by remember { mutableIntStateOf(0) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "soft_input_opacity" -> opacityPercent = sp.getInt(key, 75).coerceIn(15, 100)
                "button_color_theme" -> {
                    ButtonThemeManager.init(context)
                    styleTick++
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val palette = remember(styleTick) { ButtonThemeManager.paletteFor(ButtonThemeManager.currentStyle) }
    val overlayAlpha = opacityPercent / 100f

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

    val buttonBounds = remember { mutableStateMapOf<String, Pair<Offset, IntSize>>() }
    val pointerMasks = remember { mutableStateMapOf<Long, Int>() }
    var dpadCenter by remember { mutableStateOf(Offset.Zero) }
    var dpadSize by remember { mutableStateOf(IntSize.Zero) }
    var analogThumbOffset by remember { mutableStateOf(Offset.Zero) }

    fun recomputeMask() {
        var combined = 0
        for (m in pointerMasks.values) combined = combined or m
        latestOnMaskChanged(combined)
    }

    fun hitTestAction(pos: Offset): String? {
        for ((tag, rect) in buttonBounds) {
            val (topLeft, sz) = rect
            if (pos.x >= topLeft.x && pos.x <= topLeft.x + sz.width &&
                pos.y >= topLeft.y && pos.y <= topLeft.y + sz.height
            ) {
                return tag
            }
        }
        return null
    }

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

    fun dpadMaskForOffset(pos: Offset): Int {
        if (dpadSize.width <= 0 || dpadSize.height <= 0) return 0
        val cx = dpadCenter.x + dpadSize.width / 2f
        val cy = dpadCenter.y + dpadSize.height / 2f
        val dx = pos.x - cx
        val dy = pos.y - cy
        val radius = minOf(dpadSize.width, dpadSize.height) / 2f
        if (hypot(dx, dy) < radius * 0.20f) return 0
        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).let { if (it < 0) it + 360.0 else it }
        var mask = 0
        if (angleDeg >= 337.5 || angleDeg < 22.5) mask = mask or NativeSaturnCore.KEY_RIGHT
        else if (angleDeg < 67.5) mask = mask or NativeSaturnCore.KEY_RIGHT or NativeSaturnCore.KEY_DOWN
        else if (angleDeg < 112.5) mask = mask or NativeSaturnCore.KEY_DOWN
        else if (angleDeg < 157.5) mask = mask or NativeSaturnCore.KEY_DOWN or NativeSaturnCore.KEY_LEFT
        else if (angleDeg < 202.5) mask = mask or NativeSaturnCore.KEY_LEFT
        else if (angleDeg < 247.5) mask = mask or NativeSaturnCore.KEY_LEFT or NativeSaturnCore.KEY_UP
        else if (angleDeg < 292.5) mask = mask or NativeSaturnCore.KEY_UP
        else mask = mask or NativeSaturnCore.KEY_UP or NativeSaturnCore.KEY_RIGHT
        return mask
    }

    fun isInsideDpad(pos: Offset): Boolean {
        return pos.x >= dpadCenter.x && pos.x <= dpadCenter.x + dpadSize.width &&
            pos.y >= dpadCenter.y && pos.y <= dpadCenter.y + dpadSize.height
    }

    val activeAnalogPad by rememberUpdatedState(analogPadActive)
    val activeDpadPointer = remember { mutableStateOf<Long?>(null) }
    var overlayRootOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(overlayAlpha)
            .onGloballyPositioned { coords ->
                overlayRootOffset = coords.positionInRoot()
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            val pid = change.id.value
                            val pos = change.position + overlayRootOffset
                            when {
                                change.pressed && !change.previousPressed -> {
                                    // ACTION_DOWN / ACTION_POINTER_DOWN: dispatch one-shot quick actions immediately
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
                                            else -> {
                                                pointerMasks[pid] = maskForTag(tag)
                                                recomputeMask()
                                            }
                                        }
                                        change.consume()
                                    } else if (isInsideDpad(pos)) {
                                        activeDpadPointer.value = pid
                                        if (activeAnalogPad) {
                                            val cx = dpadCenter.x + dpadSize.width / 2f
                                            val cy = dpadCenter.y + dpadSize.height / 2f
                                            val maxR = minOf(dpadSize.width, dpadSize.height) * 0.42f
                                            val dist = hypot(pos.x - cx, pos.y - cy).coerceAtMost(maxR)
                                            val ang = atan2(pos.y - cy, pos.x - cx)
                                            val ox = cos(ang) * dist
                                            val oy = sin(ang) * dist
                                            analogThumbOffset = Offset(ox, oy)
                                            val ax = ((ox / maxR) * 127f).roundToInt().coerceIn(-128, 127)
                                            val ay = ((oy / maxR) * 127f).roundToInt().coerceIn(-128, 127)
                                            latestOnAnalogChanged(ax, ay)
                                        } else {
                                            pointerMasks[pid] = dpadMaskForOffset(pos)
                                            recomputeMask()
                                        }
                                        change.consume()
                                    }
                                }
                                change.pressed -> {
                                    if (activeDpadPointer.value == pid) {
                                        if (activeAnalogPad) {
                                            val cx = dpadCenter.x + dpadSize.width / 2f
                                            val cy = dpadCenter.y + dpadSize.height / 2f
                                            val maxR = minOf(dpadSize.width, dpadSize.height) * 0.42f
                                            val dist = hypot(pos.x - cx, pos.y - cy).coerceAtMost(maxR)
                                            val ang = atan2(pos.y - cy, pos.x - cx)
                                            val ox = cos(ang) * dist
                                            val oy = sin(ang) * dist
                                            analogThumbOffset = Offset(ox, oy)
                                            val ax = ((ox / maxR) * 127f).roundToInt().coerceIn(-128, 127)
                                            val ay = ((oy / maxR) * 127f).roundToInt().coerceIn(-128, 127)
                                            latestOnAnalogChanged(ax, ay)
                                        } else {
                                            pointerMasks[pid] = dpadMaskForOffset(pos)
                                            recomputeMask()
                                        }
                                        change.consume()
                                    } else {
                                        val tag = hitTestAction(pos)
                                        val newMask = if (tag != null) maskForTag(tag) else 0
                                        if (pointerMasks.containsKey(pid)) {
                                            if (pointerMasks[pid] != newMask) {
                                                pointerMasks[pid] = newMask
                                                recomputeMask()
                                            }
                                            change.consume()
                                        }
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
        val housingBg = Color(palette.housingBg)
        val housingStroke = Color(palette.housingStroke)
        val labelColor = Color(palette.labelText)
        val accentColor = Color(palette.accentGlow)

        fun Modifier.trackBounds(tag: String): Modifier = onGloballyPositioned { coords ->
            buttonBounds[tag] = coords.positionInRoot() to coords.size
        }

        // Top Bar: L Shoulder + Quick Action Cluster + R Shoulder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SaturnRoundButton(
                label = "L",
                size = 54.dp,
                bg = housingBg,
                stroke = housingStroke,
                fg = labelColor,
                modifier = Modifier.trackBounds("L"),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SaturnQuickIcon("QSAVE", Icons.Filled.Save, housingBg, housingStroke, labelColor, Modifier.trackBounds("QSAVE"))
                SaturnQuickIcon("QLOAD", Icons.Filled.Restore, housingBg, housingStroke, labelColor, Modifier.trackBounds("QLOAD"))
                SaturnQuickIcon("REWIND", Icons.Filled.FastRewind, housingBg, housingStroke, labelColor, Modifier.trackBounds("REWIND"))
                SaturnQuickIcon("FF", Icons.Filled.FastForward, housingBg, housingStroke, labelColor, Modifier.trackBounds("FF"))
                SaturnQuickIcon("DISC", Icons.Filled.Album, housingBg, housingStroke, accentColor, Modifier.trackBounds("DISC"))
                SaturnQuickIcon("ANALOG", Icons.Filled.Gamepad, housingBg, housingStroke, if (analogPadActive) accentColor else labelColor, Modifier.trackBounds("ANALOG_TOGGLE"))
                SaturnQuickIcon("TRANSLATE", Icons.Filled.Translate, housingBg, housingStroke, if (translatorActive) accentColor else labelColor, Modifier.trackBounds("TRANSLATE"))
                SaturnQuickIcon("PAUSE", Icons.Filled.Pause, housingBg, housingStroke, labelColor, Modifier.trackBounds("PAUSE"))
            }

            SaturnRoundButton(
                label = "R",
                size = 54.dp,
                bg = housingBg,
                stroke = housingStroke,
                fg = labelColor,
                modifier = Modifier.trackBounds("R"),
            )
        }

        // Optional Live 3D Depth Slider when 3D Depth Mode != OFF
        if (depth3dMode != SaturnDepth3dMode.OFF) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 74.dp)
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

        // Bottom Controls: Left D-Pad / 3D Analog Stick + Center START/Combos + Right Authentic 6-Button Arc
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            // Left: D-Pad OR 3D Control Pad Analog Stick
            Box(
                modifier = Modifier
                    .size(148.dp)
                    .onGloballyPositioned { coords ->
                        dpadCenter = coords.positionInRoot()
                        dpadSize = coords.size
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (analogPadActive) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(color = housingBg, radius = size.minDimension * 0.46f)
                        drawCircle(color = housingStroke, radius = size.minDimension * 0.46f, style = androidx.compose.ui.graphics.drawscope.Stroke(4f))
                        drawCircle(
                            color = accentColor.copy(alpha = 0.85f),
                            radius = size.minDimension * 0.22f,
                            center = center + analogThumbOffset,
                        )
                    }
                } else {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val armW = size.width * 0.34f
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        drawCircle(color = housingBg.copy(alpha = 0.45f), radius = size.minDimension * 0.48f)
                        drawRoundRect(
                            color = housingBg,
                            topLeft = Offset(cx - armW / 2f, size.height * 0.08f),
                            size = androidx.compose.ui.geometry.Size(armW, size.height * 0.84f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                        )
                        drawRoundRect(
                            color = housingBg,
                            topLeft = Offset(size.width * 0.08f, cy - armW / 2f),
                            size = androidx.compose.ui.geometry.Size(size.width * 0.84f, armW),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(14f, 14f),
                        )
                        drawCircle(color = housingStroke, radius = armW * 0.26f, center = Offset(cx, cy))
                    }
                }
            }

            // Center: Combo 1, START, Combo 2
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SaturnPillButton("ABC", housingBg, housingStroke, labelColor, Modifier.trackBounds("COMBO1"))
                    SaturnPillButton("XYZ", housingBg, housingStroke, labelColor, Modifier.trackBounds("COMBO2"))
                }
                SaturnPillButton("START", housingBg, accentColor, labelColor, Modifier.trackBounds("START"))
            }

            // Right: Authentic Sega Saturn 6-Button Curved Arc (X Y Z top, A B C bottom)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SaturnRoundButton("X", 48.dp, housingBg, housingStroke, labelColor, Modifier.offset(y = 6.dp).trackBounds("X"))
                    SaturnRoundButton("Y", 48.dp, housingBg, housingStroke, labelColor, Modifier.trackBounds("Y"))
                    SaturnRoundButton("Z", 48.dp, housingBg, housingStroke, labelColor, Modifier.offset(y = (-4).dp).trackBounds("Z"))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SaturnRoundButton("A", 54.dp, housingBg, accentColor, labelColor, Modifier.offset(y = 6.dp).trackBounds("A"))
                    SaturnRoundButton("B", 54.dp, housingBg, accentColor, labelColor, Modifier.trackBounds("B"))
                    SaturnRoundButton("C", 54.dp, housingBg, accentColor, labelColor, Modifier.offset(y = (-4).dp).trackBounds("C"))
                }
            }
        }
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
            .border(1.8.dp, stroke, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 15.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
        )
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
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.5.dp, stroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontFamily = WatermelonMono,
            fontSize = 11.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
        )
    }
}

@Composable
private fun SaturnQuickIcon(
    tag: String,
    icon: ImageVector,
    bg: Color,
    stroke: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, stroke, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = tag, tint = fg, modifier = Modifier.size(15.dp))
    }
}
