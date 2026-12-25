package com.stormsaturn.emulator.ui.emulator.ui

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.RightStickMapping
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.domain.model.layout.UILayout
import com.stormsaturn.emulator.ui.common.views.ButtonThemeManager
import com.stormsaturn.emulator.ui.emulator.skin.Skin3DTouchAlignmentMapper
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class FaceBtnDef(
    val keyBit: Int,
    val label: String,
    val nx: Float,
    val ny: Float,
)

private val SATURN_FACE_BTNS = listOf(
    FaceBtnDef(NativeSaturnCore.KEY_X, "X", 0.19f, 0.27f),
    FaceBtnDef(NativeSaturnCore.KEY_Y, "Y", 0.50f, 0.21f),
    FaceBtnDef(NativeSaturnCore.KEY_Z, "Z", 0.81f, 0.27f),
    FaceBtnDef(NativeSaturnCore.KEY_A, "A", 0.19f, 0.74f),
    FaceBtnDef(NativeSaturnCore.KEY_B, "B", 0.50f, 0.67f),
    FaceBtnDef(NativeSaturnCore.KEY_C, "C", 0.81f, 0.74f),
)

private val STV_FACE_BTNS = listOf(
    FaceBtnDef(NativeSaturnCore.KEY_X, "4", 0.19f, 0.27f),
    FaceBtnDef(NativeSaturnCore.KEY_Y, "5", 0.50f, 0.21f),
    FaceBtnDef(NativeSaturnCore.KEY_Z, "6", 0.81f, 0.27f),
    FaceBtnDef(NativeSaturnCore.KEY_A, "1", 0.19f, 0.74f),
    FaceBtnDef(NativeSaturnCore.KEY_B, "2", 0.50f, 0.67f),
    FaceBtnDef(NativeSaturnCore.KEY_C, "3", 0.81f, 0.74f),
)

internal fun computeFaceButtonCenters(
    rect: ComposeRect,
    isStvArcadeMode: Boolean,
    spread: Float = 1.0f,
    innerScale: Float = 1.0f,
): Pair<Float, List<Pair<FaceBtnDef, Offset>>> {
    val w = rect.width.coerceAtLeast(1f)
    val h = rect.height.coerceAtLeast(1f)
    val baseRadius = (min(w / 3.3f, h / 2.25f) * 0.46f * innerScale.coerceIn(0.6f, 1.4f)).coerceAtLeast(14f)
    val cx = rect.left + w * 0.5f
    val cy = rect.top + h * 0.5f
    val defs = if (isStvArcadeMode) STV_FACE_BTNS else SATURN_FACE_BTNS
    val clampedSpread = spread.coerceIn(0.6f, 1.6f)
    val centers = defs.map { def ->
        val bx = cx + (rect.left + def.nx * w - cx) * clampedSpread
        val by = cy + (rect.top + def.ny * h - cy) * clampedSpread
        def to Offset(bx, by)
    }
    return baseRadius to centers
}

internal fun resolveAlignedComponentRects(
    context: Context,
    uiLayout: UILayout,
    containerW: Float,
    containerH: Float,
    isLandscape: Boolean,
    skinAssetPathOrId: String?,
    leftHandedMirror: Boolean,
    viewportBottomFloorPx: Float,
): Map<LayoutComponent, ComposeRect> {
    val rawList = uiLayout.mainScreenLayout.components.orEmpty()
    val out = LinkedHashMap<LayoutComponent, ComposeRect>(rawList.size)
    for (pos in rawList) {
        if (pos.component.isScreen()) continue
        val r = pos.rect
        val x = if (leftHandedMirror) (containerW - r.x - r.width).coerceIn(0f, (containerW - r.width).coerceAtLeast(0f)) else r.x.toFloat()
        out[pos.component] = ComposeRect(x, r.y.toFloat(), x + r.width.toFloat(), (r.y + r.height).toFloat())
    }
    if (!skinAssetPathOrId.isNullOrBlank() && containerW > 1f && containerH > 1f) {
        val regions = Skin3DTouchAlignmentMapper.resolveComposeRegions(
            context = context,
            skinAssetPathOrId = skinAssetPathOrId,
            isLandscape = isLandscape,
            containerWidth = containerW,
            containerHeight = containerH,
        )
        if (regions.isNotEmpty()) {
            fun align(comp: LayoutComponent, region: ComposeRect?) {
                val orig = out[comp] ?: return
                if (region == null) return
                val w = orig.width
                val h = orig.height
                val cx = if (leftHandedMirror) (containerW - region.center.x) else region.center.x
                val cy = region.center.y
                val tx = (cx - w * 0.5f).coerceIn(0f, (containerW - w).coerceAtLeast(0f))
                val minY = viewportBottomFloorPx.coerceIn(0f, (containerH - h).coerceAtLeast(0f))
                val ty = (cy - h * 0.5f).coerceIn(minY, (containerH - h).coerceAtLeast(minY))
                out[comp] = ComposeRect(tx, ty, tx + w, ty + h)
            }
            align(LayoutComponent.DPAD, regions["dpad"])
            align(LayoutComponent.ANALOG_STICK, regions["dpad"])
            align(LayoutComponent.BUTTON_L, regions["l"])
            align(LayoutComponent.BUTTON_R, regions["r"])
            align(LayoutComponent.BUTTON_START, regions["start"])
            val faceRegs = listOfNotNull(regions["a"], regions["b"], regions["c"], regions["x"], regions["y"], regions["z"])
            if (faceRegs.isNotEmpty()) {
                var l = faceRegs.minOf { it.left }
                var t = faceRegs.minOf { it.top }
                var r = faceRegs.maxOf { it.right }
                var b = faceRegs.maxOf { it.bottom }
                align(LayoutComponent.BUTTONS, ComposeRect(l, t, r, b))
            }
        }
    }
    return out
}

private fun computeDpadBitmask(center: Offset, radius: Float, pos: Offset): Int {
    val dx = pos.x - center.x
    val dy = pos.y - center.y
    val dist = hypot(dx, dy)
    if (dist < radius * 0.16f) return 0
    val angle = (Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 360.0) % 360.0
    var mask = 0
    if (angle in 202.5..337.5) mask = mask or NativeSaturnCore.KEY_UP
    if (angle in 22.5..157.5) mask = mask or NativeSaturnCore.KEY_DOWN
    if (angle in 112.5..247.5) mask = mask or NativeSaturnCore.KEY_LEFT
    if (angle <= 67.5 || angle >= 292.5) mask = mask or NativeSaturnCore.KEY_RIGHT
    return mask
}

private fun computeStickVector(center: Offset, radius: Float, pos: Offset): Pair<Float, Float> {
    val maxTravel = (radius * 0.72f).coerceAtLeast(1f)
    val dx = pos.x - center.x
    val dy = pos.y - center.y
    val dist = hypot(dx, dy)
    if (dist <= 1f) return 0f to 0f
    val clamped = min(dist, maxTravel) / maxTravel
    return ((dx / dist) * clamped) to ((dy / dist) * clamped)
}

@Composable
fun StormComposeGamepadOverlay(
    uiLayout: UILayout?,
    saturnViewportRect: Rect?,
    isStvArcadeMode: Boolean,
    dpadStyle: DpadStyle,
    analogPadActive: Boolean,
    rightStickEnabled: Boolean,
    rightStickMapping: RightStickMapping,
    inputAlpha: Float,
    hapticsEnabled: Boolean,
    visible: Boolean,
    leftHandedMirror: Boolean = false,
    skinAssetPathOrId: String? = null,
    themeRevision: Int = 0,
    buttonSpread: Float = 1.0f,
    buttonInnerScale: Float = 1.0f,
    onKeyMaskChanged: (Int) -> Unit,
    onAnalogChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiLayout == null) return
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }

    val latestOnKeyMask by rememberUpdatedState(onKeyMaskChanged)
    val latestOnAnalog by rememberUpdatedState(onAnalogChanged)
    val latestHaptics by rememberUpdatedState(hapticsEnabled)

    val effDpadStyle = remember(dpadStyle, isStvArcadeMode) {
        DpadStyle.normalize(dpadStyle, isStvArcadeMode)
    }
    val palette = remember(themeRevision, prefs) {
        ButtonThemeManager.init(context)
        ButtonThemeManager.paletteFor(ButtonThemeManager.currentStyle)
    }
    val colors = remember(palette) { saturnPaletteColors(palette) }

    var activeTouchMask by remember { mutableIntStateOf(0) }
    var leftStickX by remember { mutableFloatStateOf(0f) }
    var leftStickY by remember { mutableFloatStateOf(0f) }
    var leftStickActive by remember { mutableStateOf(false) }
    var floatingOrigin by remember { mutableStateOf<Offset?>(null) }
    var rightStickX by remember { mutableFloatStateOf(0f) }
    var rightStickY by remember { mutableFloatStateOf(0f) }
    var rightStickActive by remember { mutableStateOf(false) }

    val fadeAlpha by animateFloatAsState(
        targetValue = if (visible) inputAlpha.coerceIn(0.15f, 1.0f) else 0f,
        animationSpec = tween(180),
        label = "saturnComposeOverlayAlpha",
    )

    DisposableEffect(Unit) {
        onDispose {
            latestOnKeyMask(0)
            latestOnAnalog(0, 0)
        }
    }

    if (fadeAlpha <= 0.01f) return

    BoxWithConstraints(modifier = modifier.fillMaxSize().alpha(fadeAlpha)) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val isLandscape = containerW > containerH
        val dockFloorPx = if (!isLandscape && saturnViewportRect != null) {
            (saturnViewportRect.y + saturnViewportRect.height).toFloat() + with(density) { 56.dp.toPx() }
        } else {
            0f
        }
        val rects = remember(uiLayout, containerW, containerH, isLandscape, skinAssetPathOrId, leftHandedMirror, dockFloorPx) {
            resolveAlignedComponentRects(
                context = context,
                uiLayout = uiLayout,
                containerW = containerW,
                containerH = containerH,
                isLandscape = isLandscape,
                skinAssetPathOrId = skinAssetPathOrId,
                leftHandedMirror = leftHandedMirror,
                viewportBottomFloorPx = dockFloorPx,
            )
        }

        val dpadRect = rects[LayoutComponent.DPAD] ?: rects[LayoutComponent.ANALOG_STICK]
        val buttonsRect = rects[LayoutComponent.BUTTONS]
        val lRect = rects[LayoutComponent.BUTTON_L]
        val rRect = rects[LayoutComponent.BUTTON_R]
        val startRect = rects[LayoutComponent.BUTTON_START]
        val combo1Rect = rects[LayoutComponent.BUTTON_COMBO_1]
        val combo2Rect = rects[LayoutComponent.BUTTON_COMBO_2]
        val rightStickRect = rects[LayoutComponent.RIGHT_STICK]?.takeIf { rightStickEnabled && !isStvArcadeMode }

        val faceLayout = remember(buttonsRect, isStvArcadeMode, buttonSpread, buttonInnerScale) {
            buttonsRect?.let { computeFaceButtonCenters(it, isStvArcadeMode, buttonSpread, buttonInnerScale) }
        }

        val useAnalogLeft = (effDpadStyle == DpadStyle.STICK && !isStvArcadeMode) || (analogPadActive && !isStvArcadeMode && effDpadStyle != DpadStyle.FLOATING)
        val isFloating = effDpadStyle == DpadStyle.FLOATING

        val pointerTouchMod = if (!visible) {
            Modifier
        } else {
            Modifier.pointerInput(rects, isStvArcadeMode, effDpadStyle, analogPadActive, rightStickEnabled, rightStickMapping, faceLayout) {
                var lastMask = 0
                var lastLx = 0
                var lastLy = 0
                var floatingPointerId: PointerId? = null
                var rightStickPointerId: PointerId? = null

                fun emitMask(nextMask: Int) {
                    if (nextMask != lastMask) {
                        val added = nextMask and lastMask.inv()
                        if (latestHaptics && added != 0) {
                            view.performHapticFeedback(
                                HapticFeedbackConstants.KEYBOARD_TAP,
                                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                            )
                        }
                        lastMask = nextMask
                        activeTouchMask = nextMask
                        latestOnKeyMask(nextMask)
                    }
                }

                fun emitAnalog(nx: Float, ny: Float) {
                    val lx = (nx * 32767f).roundToInt().coerceIn(-32768, 32767)
                    val ly = (ny * 32767f).roundToInt().coerceIn(-32768, 32767)
                    if (lx != lastLx || ly != lastLy) {
                        lastLx = lx
                        lastLy = ly
                        latestOnAnalog(lx, ly)
                    }
                }

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        var nextMask = 0
                        var nextLx = 0f
                        var nextLy = 0f
                        var lActive = false
                        var nextRx = 0f
                        var nextRy = 0f
                        var rActive = false

                        val pressedChanges = event.changes.filter { it.pressed }
                        val pressedIds = pressedChanges.mapTo(HashSet()) { it.id }

                        if (floatingPointerId != null && floatingPointerId !in pressedIds) {
                            floatingPointerId = null
                            floatingOrigin = null
                        }
                        if (rightStickPointerId != null && rightStickPointerId !in pressedIds) {
                            rightStickPointerId = null
                        }

                        var anyConsumed = false
                        for (ch in pressedChanges) {
                            val p = ch.position
                            var hit = false

                            // 1. Face buttons (6-button Saturn / ST-V arc)
                            if (faceLayout != null) {
                                val (btnR, centers) = faceLayout
                                val hitDist = btnR * 1.38f
                                var best: FaceBtnDef? = null
                                var bestD = hitDist
                                for ((def, c) in centers) {
                                    val d = hypot(p.x - c.x, p.y - c.y)
                                    if (d <= bestD) {
                                        bestD = d
                                        best = def
                                    }
                                }
                                if (best != null) {
                                    nextMask = nextMask or best.keyBit
                                    hit = true
                                }
                            }

                            // 2. Shoulder / ST-V Coin / Service / Start / Combo
                            if (!hit && lRect != null && lRect.inflate(8f).contains(p)) {
                                nextMask = nextMask or if (isStvArcadeMode) NativeSaturnCore.KEY_COIN else NativeSaturnCore.KEY_L
                                hit = true
                            }
                            if (!hit && rRect != null && rRect.inflate(8f).contains(p)) {
                                nextMask = nextMask or if (isStvArcadeMode) NativeSaturnCore.KEY_SERVICE else NativeSaturnCore.KEY_R
                                hit = true
                            }
                            if (!hit && startRect != null && startRect.inflate(8f).contains(p)) {
                                nextMask = nextMask or NativeSaturnCore.KEY_START
                                hit = true
                            }
                            if (!hit && combo1Rect != null && combo1Rect.inflate(6f).contains(p)) {
                                nextMask = nextMask or if (isStvArcadeMode) {
                                    NativeSaturnCore.KEY_TEST
                                } else {
                                    NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_B or NativeSaturnCore.KEY_C
                                }
                                hit = true
                            }
                            if (!hit && combo2Rect != null && !isStvArcadeMode && combo2Rect.inflate(6f).contains(p)) {
                                nextMask = nextMask or (NativeSaturnCore.KEY_X or NativeSaturnCore.KEY_Y or NativeSaturnCore.KEY_Z)
                                hit = true
                            }

                            // 3. Right stick (disabled on ST-V)
                            if (!hit && rightStickRect != null && (ch.id == rightStickPointerId || rightStickRect.inflate(14f).contains(p))) {
                                rightStickPointerId = ch.id
                                val sr = min(rightStickRect.width, rightStickRect.height) * 0.48f
                                val (vx, vy) = computeStickVector(rightStickRect.center, sr, p)
                                nextRx = vx
                                nextRy = vy
                                rActive = true
                                if (rightStickMapping == RightStickMapping.DPAD) {
                                    if (vy < -0.35f) nextMask = nextMask or NativeSaturnCore.KEY_UP
                                    if (vy > 0.35f) nextMask = nextMask or NativeSaturnCore.KEY_DOWN
                                    if (vx < -0.35f) nextMask = nextMask or NativeSaturnCore.KEY_LEFT
                                    if (vx > 0.35f) nextMask = nextMask or NativeSaturnCore.KEY_RIGHT
                                }
                                hit = true
                            }

                            // 4. Floating stick (left half outside viewport)
                            val minFloatingY = if (!isLandscape && saturnViewportRect != null) {
                                (saturnViewportRect.y + saturnViewportRect.height).toFloat()
                            } else {
                                0f
                            }
                            if (!hit && isFloating && (ch.id == floatingPointerId || (floatingPointerId == null && p.x < containerW * 0.48f && p.y > minFloatingY))) {
                                if (floatingPointerId == null) {
                                    floatingPointerId = ch.id
                                    floatingOrigin = p
                                }
                                val origin = floatingOrigin ?: p
                                val rad = (dpadRect?.let { min(it.width, it.height) * 0.48f } ?: with(density) { 64.dp.toPx() })
                                val (vx, vy) = computeStickVector(origin, rad, p)
                                nextLx = vx
                                nextLy = vy
                                lActive = true
                                if (isStvArcadeMode || !analogPadActive) {
                                    nextMask = nextMask or computeDpadBitmask(origin, rad, p)
                                }
                                hit = true
                            }

                            // 5. Fixed D-Pad / Arcade Lever / Virtual Stick
                            if (!hit && !isFloating && dpadRect != null && dpadRect.inflate(18f).contains(p)) {
                                val rad = min(dpadRect.width, dpadRect.height) * 0.48f
                                val (vx, vy) = computeStickVector(dpadRect.center, rad, p)
                                nextLx = vx
                                nextLy = vy
                                lActive = true
                                if (isStvArcadeMode || !useAnalogLeft) {
                                    nextMask = nextMask or computeDpadBitmask(dpadRect.center, rad, p)
                                } else {
                                    if (vy < -0.45f) nextMask = nextMask or NativeSaturnCore.KEY_UP
                                    if (vy > 0.45f) nextMask = nextMask or NativeSaturnCore.KEY_DOWN
                                    if (vx < -0.45f) nextMask = nextMask or NativeSaturnCore.KEY_LEFT
                                    if (vx > 0.45f) nextMask = nextMask or NativeSaturnCore.KEY_RIGHT
                                }
                                hit = true
                            }

                            if (hit) {
                                ch.consume()
                                anyConsumed = true
                            }
                        }

                        leftStickX = nextLx
                        leftStickY = nextLy
                        leftStickActive = lActive
                        rightStickX = nextRx
                        rightStickY = nextRy
                        rightStickActive = rActive
                        emitMask(nextMask)
                        emitAnalog(
                            if (lActive) nextLx else if (rActive && rightStickMapping == RightStickMapping.ANALOG_3D) nextRx else 0f,
                            if (lActive) nextLy else if (rActive && rightStickMapping == RightStickMapping.ANALOG_3D) nextRy else 0f,
                        )
                        if (anyConsumed) {
                            event.changes.forEach { if (!it.pressed) it.consume() }
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize().then(pointerTouchMod)) {
            // Left control: D-Pad / 8-way ST-V Lever / Virtual Stick / Floating Stick
            if (dpadRect != null) {
                val rad = min(dpadRect.width, dpadRect.height) * 0.46f
                if (isFloating) {
                    floatingOrigin?.let { origin ->
                        Box(modifier = Modifier.fillMaxSize().alpha(0.62f)) {
                            ModernAnalogStick(
                                center = origin,
                                radius = rad,
                                normX = leftStickX,
                                normY = leftStickY,
                                active = leftStickActive,
                                isArcadeLever = isStvArcadeMode,
                                style = colors,
                            )
                        }
                    }
                } else if (isStvArcadeMode || useAnalogLeft) {
                    ModernAnalogStick(
                        center = dpadRect.center,
                        radius = rad,
                        normX = leftStickX,
                        normY = leftStickY,
                        active = leftStickActive,
                        isArcadeLever = isStvArcadeMode,
                        style = colors,
                    )
                } else {
                    Modern3DDpad(
                        center = dpadRect.center,
                        radius = rad,
                        style = colors,
                        touchMask = activeTouchMask,
                    )
                }
            }

            // Right analog stick (Saturn only)
            if (rightStickRect != null) {
                ModernAnalogStick(
                    center = rightStickRect.center,
                    radius = min(rightStickRect.width, rightStickRect.height) * 0.46f,
                    normX = rightStickX,
                    normY = rightStickY,
                    active = rightStickActive,
                    isArcadeLever = false,
                    style = colors,
                    centerBadge = "R",
                )
            }

            // 6-button arc cluster backing plate + SpaceGrotesk ExtraBold caps
            if (buttonsRect != null && faceLayout != null) {
                val (btnR, centers) = faceLayout
                val pad = btnR * 0.30f
                val cornerDp = with(density) { (btnR * 0.85f).toDp() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset((buttonsRect.left + pad).roundToInt(), (buttonsRect.top + pad).roundToInt()) }
                        .size(
                            with(density) { (buttonsRect.width - pad * 2f).coerceAtLeast(1f).toDp() },
                            with(density) { (buttonsRect.height - pad * 2f).coerceAtLeast(1f).toDp() },
                        )
                        .clip(RoundedCornerShape(cornerDp))
                        .background(colors.housingBg.copy(alpha = 0.22f))
                        .border(1.dp, colors.glow.copy(alpha = 0.28f), RoundedCornerShape(cornerDp)),
                )
                centers.forEach { (def, center) ->
                    val customInt = palette.capColorFor(def.label)
                    val topCol = if (customInt != null) Color(customInt) else colors.thumbLight
                    val botCol = if (customInt != null) Color(customInt).copy(red = Color(customInt).red * 0.58f, green = Color(customInt).green * 0.58f, blue = Color(customInt).blue * 0.58f) else colors.thumbDark
                    val isDarkLabel = customInt != null && ((android.graphics.Color.red(customInt) * 0.299 + android.graphics.Color.green(customInt) * 0.587 + android.graphics.Color.blue(customInt) * 0.114) > 180)
                    ConcaveCircleButton(
                        label = def.label,
                        center = center,
                        radius = btnR * 0.94f,
                        topColor = topCol,
                        bottomColor = botCol,
                        borderGlow = if (customInt != null) Color(customInt) else colors.glow,
                        textColor = if (isDarkLabel) Color(0xFF0F172A) else colors.labelColor,
                        pressed = (activeTouchMask and def.keyBit) != 0,
                    )
                }
            }

            // L / COIN
            if (lRect != null) {
                val lPressed = (activeTouchMask and (if (isStvArcadeMode) NativeSaturnCore.KEY_COIN else NativeSaturnCore.KEY_L)) != 0
                if (isStvArcadeMode) {
                    PillButton(
                        label = "COIN",
                        center = lRect.center,
                        widthPx = lRect.width,
                        heightPx = lRect.height,
                        bgColor = colors.housingBg,
                        borderColor = colors.housingStroke,
                        glowColor = colors.glow,
                        textColor = colors.labelColor,
                        pressed = lPressed,
                    )
                } else {
                    ShoulderButton(
                        label = "L",
                        isLeft = !leftHandedMirror,
                        center = lRect.center,
                        widthPx = lRect.width,
                        heightPx = lRect.height,
                        topColor = colors.thumbLight,
                        bottomColor = colors.housingBg,
                        borderGlow = colors.glow,
                        textColor = colors.labelColor,
                        pressed = lPressed,
                    )
                }
            }

            // R / SVC
            if (rRect != null) {
                val rPressed = (activeTouchMask and (if (isStvArcadeMode) NativeSaturnCore.KEY_SERVICE else NativeSaturnCore.KEY_R)) != 0
                if (isStvArcadeMode) {
                    PillButton(
                        label = "SVC",
                        center = rRect.center,
                        widthPx = rRect.width,
                        heightPx = rRect.height,
                        bgColor = colors.housingBg,
                        borderColor = colors.housingStroke,
                        glowColor = colors.glow,
                        textColor = colors.labelColor,
                        pressed = rPressed,
                    )
                } else {
                    ShoulderButton(
                        label = "R",
                        isLeft = leftHandedMirror,
                        center = rRect.center,
                        widthPx = rRect.width,
                        heightPx = rRect.height,
                        topColor = colors.thumbLight,
                        bottomColor = colors.housingBg,
                        borderGlow = colors.glow,
                        textColor = colors.labelColor,
                        pressed = rPressed,
                    )
                }
            }

            // START / 1P
            if (startRect != null) {
                PillButton(
                    label = if (isStvArcadeMode) "1P" else "START",
                    center = startRect.center,
                    widthPx = startRect.width,
                    heightPx = startRect.height,
                    bgColor = palette.startColor?.let { Color(it).copy(alpha = 0.72f) } ?: colors.housingBg,
                    borderColor = colors.housingStroke,
                    glowColor = colors.glow,
                    textColor = colors.labelColor,
                    pressed = (activeTouchMask and NativeSaturnCore.KEY_START) != 0,
                )
            }

            // COMBO_1 / TEST
            if (combo1Rect != null) {
                val c1Mask = if (isStvArcadeMode) NativeSaturnCore.KEY_TEST else (NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_B or NativeSaturnCore.KEY_C)
                PillButton(
                    label = if (isStvArcadeMode) "TEST" else "ABC",
                    center = combo1Rect.center,
                    widthPx = combo1Rect.width,
                    heightPx = combo1Rect.height,
                    bgColor = colors.housingBg,
                    borderColor = colors.housingStroke,
                    glowColor = colors.glow,
                    textColor = colors.labelColor,
                    pressed = (activeTouchMask and c1Mask) == c1Mask,
                )
            }

            // COMBO_2 (Saturn only)
            if (combo2Rect != null && !isStvArcadeMode) {
                val c2Mask = NativeSaturnCore.KEY_X or NativeSaturnCore.KEY_Y or NativeSaturnCore.KEY_Z
                PillButton(
                    label = "XYZ",
                    center = combo2Rect.center,
                    widthPx = combo2Rect.width,
                    heightPx = combo2Rect.height,
                    bgColor = colors.housingBg,
                    borderColor = colors.housingStroke,
                    glowColor = colors.glow,
                    textColor = colors.labelColor,
                    pressed = (activeTouchMask and c2Mask) == c2Mask,
                )
            }

            // Subtle floating hint ring when idle in floating mode
            if (isFloating && floatingOrigin == null && dpadRect != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val rad = min(dpadRect.width, dpadRect.height) * 0.36f
                    drawCircle(colors.glow.copy(alpha = 0.16f), rad, dpadRect.center, style = Stroke(width = 2.0f))
                }
            }
        }
    }
}
