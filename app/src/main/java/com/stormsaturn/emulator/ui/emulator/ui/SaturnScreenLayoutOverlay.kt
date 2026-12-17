package com.stormsaturn.emulator.ui.emulator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.SaturnAspectRatio
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.domain.model.SaturnFsrQuality
import com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import java.util.UUID

@Composable
fun SaturnScreenLayoutOverlay(
    currentAspectRatio: SaturnAspectRatio,
    currentOrientationLock: String,
    availableLayouts: List<LayoutConfiguration>,
    activeLayoutId: UUID,
    onAspectRatioSelected: (SaturnAspectRatio) -> Unit,
    onOrientationLockSelected: (String) -> Unit,
    onLayoutSelected: (UUID) -> Unit,
    onOpenLayoutEditor: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onOpenBezelPicker: (() -> Unit)? = null,
    onOpenOverlayPicker: (() -> Unit)? = null,
    onOpenButtonThemePicker: () -> Unit,
    onDismiss: () -> Unit,
    onResumeGame: (() -> Unit)? = null,
    currentDepth3dMode: SaturnDepth3dMode? = null,
    currentDepth3dStrength: Int? = null,
    onDepth3dModeSelected: ((SaturnDepth3dMode) -> Unit)? = null,
    onDepth3dStrengthChanged: ((Int) -> Unit)? = null,
    currentFillFullscreen: Boolean? = null,
    currentZoomPercent: Int? = null,
    currentWidthPercent: Int? = null,
    currentHeightPercent: Int? = null,
    currentOffsetXPercent: Int? = null,
    currentOffsetYPercent: Int? = null,
    onScreenGeometryChanged: ((fillFullscreen: Boolean, zoom: Int, width: Int, height: Int, offsetX: Int, offsetY: Int) -> Unit)? = null,
    fullScreen: Boolean = true,
) {
    val context = LocalContext.current
    val colors = watermelon
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var selectedAspect by remember(currentAspectRatio) { mutableStateOf(currentAspectRatio) }
    var selectedOrientation by remember(currentOrientationLock) { mutableStateOf(currentOrientationLock) }
    var selectedLayoutId by remember(activeLayoutId) { mutableStateOf(activeLayoutId) }
    var screenViewLocked by remember { mutableStateOf(prefs.getBoolean("video_screen_view_locked", false)) }
    var fillFullscreen by remember(currentFillFullscreen) {
        mutableStateOf(currentFillFullscreen ?: prefs.getBoolean("video_fill_fullscreen", false))
    }
    var zoomPercent by remember(currentZoomPercent) {
        mutableIntStateOf((currentZoomPercent ?: prefs.getInt("video_screen_zoom_percent", 100)).coerceIn(50, 150))
    }
    var widthPercent by remember(currentWidthPercent) {
        mutableIntStateOf((currentWidthPercent ?: prefs.getInt("video_screen_width_percent", 100)).coerceIn(70, 130))
    }
    var heightPercent by remember(currentHeightPercent) {
        mutableIntStateOf((currentHeightPercent ?: prefs.getInt("video_screen_height_percent", 100)).coerceIn(70, 130))
    }
    var offsetXPercent by remember(currentOffsetXPercent) {
        mutableIntStateOf((currentOffsetXPercent ?: prefs.getInt("video_screen_offset_x_percent", 0)).coerceIn(-25, 25))
    }
    var offsetYPercent by remember(currentOffsetYPercent) {
        mutableIntStateOf((currentOffsetYPercent ?: prefs.getInt("video_screen_offset_y_percent", 0)).coerceIn(-25, 25))
    }

    fun emitGeometry(
        fill: Boolean = fillFullscreen,
        zoom: Int = zoomPercent,
        w: Int = widthPercent,
        h: Int = heightPercent,
        ox: Int = offsetXPercent,
        oy: Int = offsetYPercent,
    ) {
        fillFullscreen = fill
        zoomPercent = zoom
        widthPercent = w
        heightPercent = h
        offsetXPercent = ox
        offsetYPercent = oy
        prefs.edit()
            .putBoolean("video_fill_fullscreen", fill)
            .putInt("video_screen_zoom_percent", zoom)
            .putInt("video_screen_width_percent", w)
            .putInt("video_screen_height_percent", h)
            .putInt("video_screen_offset_x_percent", ox)
            .putInt("video_screen_offset_y_percent", oy)
            .apply()
        onScreenGeometryChanged?.invoke(fill, zoom, w, h, ox, oy)
    }
    var selectedDepthMode by remember(currentDepth3dMode) {
        mutableStateOf(
            currentDepth3dMode ?: SaturnDepth3dMode.fromNativeId(
                prefs.getString("video_depth_3d_mode", "0")?.toIntOrNull(),
            ),
        )
    }
    var selectedDepthStrength by remember(currentDepth3dStrength) {
        mutableIntStateOf(
            (currentDepth3dStrength ?: prefs.getInt("video_depth_3d_strength", 35)).coerceIn(0, 100),
        )
    }

    fun applyFallbackPostProcess(mode: SaturnDepth3dMode, strength: Int) {
        val fsrMode = (prefs.getString("video_fsr_mode", "0")?.toIntOrNull() ?: 0).coerceIn(0, 2)
        val fsrQuality = SaturnFsrQuality.fromPreference(prefs.getString("video_fsr_quality_mode", "1"))
        val fsrSharpness = prefs.getInt("video_fsr_sharpness", 30).coerceIn(0, 100)
        val frameGen = prefs.getBoolean("video_frame_gen", false)
        runCatching {
            NativeSaturnCore.nativeSetPostProcess(
                fsrMode = fsrMode,
                rcasSharpness = fsrQuality.effectiveSharpnessFactor(fsrSharpness),
                fsrQuality = fsrQuality.nativeId,
                frameGenEnabled = frameGen,
                frameGenAlpha = 0.5f,
                depth3dMode = mode.nativeId,
                depth3dFactor = strength.coerceIn(0, 100) / 100f,
            )
        }
    }

    BackHandler(onBack = onDismiss)

    val aspectLabel: (SaturnAspectRatio) -> String = { ar ->
        when (ar) {
            SaturnAspectRatio.RATIO_4_3 -> context.getString(R.string.saturn_aspect_4_3)
            SaturnAspectRatio.RATIO_16_9 -> context.getString(R.string.saturn_aspect_16_9)
            SaturnAspectRatio.RATIO_16_10 -> context.getString(R.string.saturn_aspect_16_10)
            SaturnAspectRatio.INTEGER -> context.getString(R.string.saturn_aspect_integer)
            SaturnAspectRatio.STRETCH -> context.getString(R.string.saturn_aspect_stretch)
            SaturnAspectRatio.CUSTOM -> context.getString(R.string.saturn_aspect_custom)
        }
    }

    val orientationChoices = listOf(
        AppThemeManager.ORIENTATION_AUTO to stringResource(R.string.saturn_orientation_auto),
        AppThemeManager.ORIENTATION_PORTRAIT to stringResource(R.string.saturn_orientation_portrait),
        AppThemeManager.ORIENTATION_LANDSCAPE to stringResource(R.string.saturn_orientation_landscape),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (fullScreen) colors.surface else Color.Black.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .then(
                if (fullScreen) {
                    Modifier
                } else {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                },
            )
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.ButtonB || event.key == Key.Back || event.key == Key.Escape)
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        contentAlignment = if (isLandscape && !fullScreen) Alignment.Center else Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .then(
                    when {
                        fullScreen -> Modifier.fillMaxSize()
                        isLandscape -> Modifier.widthIn(max = 760.dp).fillMaxWidth().fillMaxHeight()
                        else -> Modifier.widthIn(max = 760.dp).fillMaxWidth()
                    },
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .then(if (fullScreen) Modifier else Modifier.padding(vertical = if (isLandscape) 4.dp else 6.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.85f).dp
            Box(
                modifier = when {
                    fullScreen -> Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(colors.surface)
                    isLandscape -> Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(20.dp))
                    else -> Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = maxSheetHeight)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(20.dp))
                },
            ) {
                Column(
                    modifier = Modifier
                        .then(if (fullScreen || isLandscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                        .padding(vertical = if (isLandscape) 8.dp else 14.dp, horizontal = 16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_video),
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.screen_layout),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = colors.text,
                            )
                            Text(
                                text = stringResource(R.string.saturn_choose_layout),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Normal,
                                fontSize = 10.5.sp,
                                color = colors.text2,
                                softWrap = true,
                            )
                        }
                        if (onResumeGame != null) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .clickable(onClick = onResumeGame)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.pause_resume),
                                        tint = colors.green,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.pause_resume_button),
                                        color = colors.green,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        softWrap = true,
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.line),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {

                    // 1. Aspect Ratio Section
                    OverlaySectionLabel(stringResource(R.string.saturn_aspect_ratio_title))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SaturnAspectRatio.entries.forEach { ratio ->
                            val active = ratio == selectedAspect
                            OverlayChoiceRow(
                                label = aspectLabel(ratio),
                                selected = active,
                                icon = {
                                    SaturnAspectIcon(
                                        ratio = ratio,
                                        strokeColor = if (active) colors.green else colors.text2,
                                    )
                                },
                            ) {
                                selectedAspect = ratio
                                onAspectRatioSelected(ratio)
                            }
                        }
                    }

                    // 1.5 Screen Zoom, Size & Fullscreen Scaling Section
                    OverlaySectionLabel(stringResource(R.string.saturn_screen_geometry_title))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OverlayChoiceRow(
                            label = stringResource(R.string.saturn_fill_fullscreen_title),
                            selected = fillFullscreen,
                        ) {
                            emitGeometry(fill = !fillFullscreen)
                        }
                        GeometrySliderRow(
                            label = stringResource(R.string.saturn_screen_zoom_title),
                            value = zoomPercent,
                            valueRange = 50f..150f,
                            valueText = "$zoomPercent%",
                            onValueChange = { emitGeometry(zoom = it) },
                        )
                        GeometrySliderRow(
                            label = stringResource(R.string.saturn_screen_width_title),
                            value = widthPercent,
                            valueRange = 70f..130f,
                            valueText = "$widthPercent%",
                            onValueChange = { emitGeometry(w = it) },
                        )
                        GeometrySliderRow(
                            label = stringResource(R.string.saturn_screen_height_title),
                            value = heightPercent,
                            valueRange = 70f..130f,
                            valueText = "$heightPercent%",
                            onValueChange = { emitGeometry(h = it) },
                        )
                        GeometrySliderRow(
                            label = stringResource(R.string.saturn_screen_offset_x_title),
                            value = offsetXPercent,
                            valueRange = -25f..25f,
                            valueText = if (offsetXPercent > 0) "+$offsetXPercent%" else "$offsetXPercent%",
                            onValueChange = { emitGeometry(ox = it) },
                        )
                        GeometrySliderRow(
                            label = stringResource(R.string.saturn_screen_offset_y_title),
                            value = offsetYPercent,
                            valueRange = -25f..25f,
                            valueText = if (offsetYPercent > 0) "+$offsetYPercent%" else "$offsetYPercent%",
                            onValueChange = { emitGeometry(oy = it) },
                        )
                        OverlayActionButton(
                            icon = Icons.Filled.Refresh,
                            label = stringResource(R.string.saturn_screen_geometry_reset),
                            accent = colors.text2,
                            onClick = { emitGeometry(fill = false, zoom = 100, w = 100, h = 100, ox = 0, oy = 0) },
                        )
                    }

                    // 2. Orientation Lock Section
                    OverlaySectionLabel(stringResource(R.string.saturn_screen_orientation_lock))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        orientationChoices.forEach { (key, title) ->
                            val active = key == selectedOrientation
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) colors.greenDim else colors.surface2)
                                    .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(10.dp))
                                    .bouncingClickable {
                                        selectedOrientation = key
                                        onOrientationLockSelected(key)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = title,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) colors.green else colors.text,
                                    textAlign = TextAlign.Center,
                                    softWrap = true,
                                )
                            }
                        }
                    }

                    // 3. Available Layouts Section
                    if (availableLayouts.isNotEmpty()) {
                        OverlaySectionLabel(stringResource(R.string.saturn_choose_layout))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            availableLayouts.forEach { layout ->
                                val lid = layout.id ?: LayoutConfiguration.DEFAULT_ID
                                val active = lid == selectedLayoutId
                                OverlayChoiceRow(
                                    label = layout.name?.ifBlank { stringResource(R.string.default_layout_name) }
                                        ?: stringResource(R.string.default_layout_name),
                                    selected = active,
                                ) {
                                    selectedLayoutId = lid
                                    onLayoutSelected(lid)
                                }
                            }
                        }
                    }

                    // 4. 3D Depth Mode & Live Strength Slider
                    OverlaySectionLabel(stringResource(R.string.saturn_depth_3d_title))
                    if (selectedDepthMode != SaturnDepth3dMode.OFF) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surface2)
                                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.saturn_3d_strength_short),
                                fontFamily = SpaceGrotesk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text,
                            )
                            Slider(
                                value = selectedDepthStrength.toFloat(),
                                onValueChange = { raw ->
                                    val clamped = raw.toInt().coerceIn(0, 100)
                                    selectedDepthStrength = clamped
                                    if (onDepth3dStrengthChanged != null) {
                                        onDepth3dStrengthChanged(clamped)
                                    } else {
                                        prefs.edit().putInt("video_depth_3d_strength", clamped).apply()
                                        applyFallbackPostProcess(selectedDepthMode, clamped)
                                    }
                                },
                                valueRange = 0f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.green,
                                    activeTrackColor = colors.green,
                                    inactiveTrackColor = colors.line,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "$selectedDepthStrength%",
                                fontFamily = WatermelonMono,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.green,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SaturnDepth3dMode.entries.forEach { mode ->
                            OverlayChoiceRow(
                                label = mode.localizedName(context),
                                selected = mode == selectedDepthMode,
                            ) {
                                selectedDepthMode = mode
                                if (onDepth3dModeSelected != null) {
                                    onDepth3dModeSelected(mode)
                                } else {
                                    prefs.edit().putString("video_depth_3d_mode", mode.nativeId.toString()).apply()
                                    applyFallbackPostProcess(mode, selectedDepthStrength)
                                }
                            }
                        }
                    }

                    // 5. Visual Customizers (Editor / Bezels / 3D Skin / Button Theme)
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OverlayChoiceRow(
                            label = stringResource(R.string.screen_view_lock_title),
                            selected = screenViewLocked,
                        ) {
                            val next = !screenViewLocked
                            screenViewLocked = next
                            prefs.edit().putBoolean("video_screen_view_locked", next).apply()
                        }
                        OverlayActionButton(
                            icon = Icons.Filled.Edit,
                            label = stringResource(R.string.saturn_edit_layout),
                            accent = if (screenViewLocked) colors.text3 else colors.green,
                            onClick = { if (!screenViewLocked) onOpenLayoutEditor() },
                        )
                        if (onOpenBezelPicker != null) {
                            OverlayActionButton(
                                icon = Icons.Filled.Tv,
                                label = stringResource(R.string.saturn_image_bezel_picker_title),
                                accent = colors.text,
                                onClick = onOpenBezelPicker,
                            )
                        }
                        OverlayActionButton(
                            icon = Icons.Filled.Palette,
                            label = stringResource(R.string.saturn_skin_picker_title),
                            accent = colors.text,
                            onClick = onOpenSkinPicker,
                        )
                        if (onOpenOverlayPicker != null) {
                            OverlayActionButton(
                                icon = Icons.Filled.VideogameAsset,
                                label = stringResource(R.string.saturn_overlay_picker_title),
                                accent = colors.green,
                                onClick = onOpenOverlayPicker,
                            )
                        }
                        OverlayActionButton(
                            icon = Icons.Filled.VideogameAsset,
                            label = stringResource(R.string.button_color_theme_title),
                            accent = colors.text,
                            onClick = onOpenButtonThemePicker,
                        )
                    }
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (isLandscape) 4.dp else 6.dp))
            UnifiedBackButton(onClick = onDismiss)
            if (fullScreen) {
                Spacer(modifier = Modifier.height(if (isLandscape) 4.dp else 6.dp))
            }
        }
    }
}

@Composable
private fun SaturnAspectIcon(ratio: SaturnAspectRatio, strokeColor: Color) {
    Canvas(modifier = Modifier.size(34.dp, 22.dp)) {
        val w = size.width
        val h = size.height
        val sw = 2.0f
        when (ratio) {
            SaturnAspectRatio.RATIO_4_3, SaturnAspectRatio.INTEGER -> {
                val rectW = w * 0.68f
                val left = (w - rectW) / 2f
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(left, 2f),
                    size = Size(rectW, h - 4f),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = Stroke(sw),
                )
            }
            SaturnAspectRatio.RATIO_16_10 -> {
                val rectW = w * 0.82f
                val left = (w - rectW) / 2f
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(left, 3f),
                    size = Size(rectW, h - 6f),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = Stroke(sw),
                )
            }
            SaturnAspectRatio.RATIO_16_9, SaturnAspectRatio.STRETCH -> {
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(2f, 3.5f),
                    size = Size(w - 4f, h - 7f),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = Stroke(sw),
                )
            }
            SaturnAspectRatio.CUSTOM -> {
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(3f, 3f),
                    size = Size(w - 6f, h - 6f),
                    cornerRadius = CornerRadius(3f, 3f),
                    style = Stroke(sw),
                )
                drawLine(strokeColor, Offset(7f, h / 2f), Offset(w - 7f, h / 2f), strokeWidth = 1.6f)
                drawLine(strokeColor, Offset(w / 2f, 6f), Offset(w / 2f, h - 6f), strokeWidth = 1.6f)
            }
        }
    }
}

@Composable
private fun OverlaySectionLabel(text: String) {
    val colors = watermelon
    Text(
        text = text.uppercase(),
        fontFamily = WatermelonMono,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = colors.text3,
        modifier = Modifier.padding(top = 14.dp, bottom = 7.dp, start = 2.dp),
    )
}

@Composable
private fun OverlayChoiceRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.greenDim else colors.surface2)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.green.copy(alpha = 0.7f) else colors.line,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                icon()
            }
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = label,
            fontFamily = SpaceGrotesk,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.text else colors.text.copy(alpha = 0.9f),
            softWrap = true,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.green, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun OverlayActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
            .bouncingClickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
        Text(
            text = label,
            fontFamily = SpaceGrotesk,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.text,
            softWrap = true,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun GeometrySliderRow(
    label: String,
    value: Int,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Int) -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            fontFamily = SpaceGrotesk,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.text,
            modifier = Modifier.widthIn(min = 104.dp, max = 148.dp),
            softWrap = true,
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { raw ->
                onValueChange(raw.toInt().coerceIn(valueRange.start.toInt(), valueRange.endInclusive.toInt()))
            },
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colors.green,
                activeTrackColor = colors.green,
                inactiveTrackColor = colors.line,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = valueText,
            fontFamily = WatermelonMono,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = colors.green,
        )
    }
}
