package com.stormsaturn.emulator.ui.layouteditor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AlignHorizontalCenter
import androidx.compose.material.icons.filled.AlignVerticalCenter
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.domain.model.layout.PositionedLayoutComponent
import com.stormsaturn.emulator.ui.common.StormHintTrigger
import com.stormsaturn.emulator.ui.common.StormModalDialog
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.views.ButtonThemeManager
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinOverlayView
import com.stormsaturn.emulator.ui.emulator.ui.ConcaveCircleButton
import com.stormsaturn.emulator.ui.emulator.ui.Modern3DDpad
import com.stormsaturn.emulator.ui.emulator.ui.ModernAnalogStick
import com.stormsaturn.emulator.ui.emulator.ui.PillButton
import com.stormsaturn.emulator.ui.emulator.ui.ShoulderButton
import com.stormsaturn.emulator.ui.emulator.ui.computeFaceButtonCenters
import com.stormsaturn.emulator.ui.emulator.ui.saturnPaletteColors
import com.stormsaturn.emulator.ui.layouteditor.LayoutEditorActivity.MenuOption
import com.stormsaturn.emulator.ui.layouteditor.model.LayoutTarget
import com.stormsaturn.emulator.ui.layouteditor.ui.LayoutBackgroundDialog
import com.stormsaturn.emulator.ui.layouteditor.ui.LayoutComponentsVisibilityDialog
import com.stormsaturn.emulator.ui.layouteditor.ui.LayoutEditorMenuDialog
import com.stormsaturn.emulator.ui.layouteditor.ui.LayoutPropertiesDialog
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.SpaceGroteskExtraBold
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import com.stormsaturn.emulator.utils.getLayoutComponentName
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun StormComposeLayoutEditor(
    viewModel: LayoutEditorViewModel,
    onOpenBackgroundPicker: (LayoutTarget, UUID?) -> Unit,
    onExit: () -> Unit,
    onSizeChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val colors = watermelon
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }

    val currentLayoutState by viewModel.currentLayout.collectAsState()
    val currentConfig by viewModel.currentLayoutConfiguration.collectAsState()
    val bgProperties by viewModel.mainScreenBackgroundProperties.collectAsState()
    val hasUnsavedFromVm by viewModel.hasUnsavedChanges.collectAsState()

    val components = remember { mutableStateListOf<PositionedLayoutComponent>() }
    val undoStack = remember { mutableStateListOf<List<PositionedLayoutComponent>>() }
    var selectedComponent by remember { mutableStateOf<LayoutComponent?>(null) }
    var isDirty by remember { mutableStateOf(false) }
    var snapToGrid by remember { mutableStateOf(prefs.getBoolean("layout_editor_snap_to_grid", true)) }
    var showMenuDialog by remember { mutableStateOf(false) }
    var showVisibilityDialog by remember { mutableStateOf(false) }
    var showPropertiesDialog by remember { mutableStateOf(false) }
    var showBackgroundDialog by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var lastResetToken by remember { mutableStateOf(-1L) }

    val skinEnabled = remember {
        prefs.getBoolean("console_skin_enabled", false) ||
            prefs.getBoolean("auto_skin_bezel_orientation", false)
    }

    LaunchedEffect(currentLayoutState?.layout, currentLayoutState?.layoutResetToken) {
        val st = currentLayoutState ?: return@LaunchedEffect
        val incoming = st.layout.mainScreenLayout.components.orEmpty()
        if (lastResetToken != st.layoutResetToken || components.isEmpty()) {
            components.clear()
            components.addAll(incoming)
            undoStack.clear()
            selectedComponent = null
            lastResetToken = st.layoutResetToken
            isDirty = false
        }
    }

    val palette = remember(context) {
        ButtonThemeManager.init(context)
        ButtonThemeManager.paletteFor(ButtonThemeManager.currentStyle)
    }
    val btnColors = remember(palette) { saturnPaletteColors(palette) }

    fun pushUndo() {
        undoStack.add(components.toList())
        if (undoStack.size > 24) undoStack.removeAt(0)
    }

    fun persistToVm() {
        viewModel.saveLayoutToCurrentConfiguration(components.toList(), null)
        isDirty = true
    }

    fun updateItem(comp: LayoutComponent, transform: (PositionedLayoutComponent) -> PositionedLayoutComponent) {
        val idx = components.indexOfFirst { it.component == comp }
        if (idx >= 0) {
            components[idx] = transform(components[idx])
        }
    }

    fun saveAndExit() {
        viewModel.saveLayoutToCurrentConfiguration(components.toList(), null)
        scope.launch {
            viewModel.saveCurrentLayout()
            onExit()
        }
    }

    fun saveAsNewAndExit() {
        viewModel.saveLayoutToCurrentConfiguration(components.toList(), null)
        scope.launch {
            viewModel.saveCurrentLayoutAsNew()
            onExit()
        }
    }

    fun requestExit() {
        if (isDirty || hasUnsavedFromVm || undoStack.isNotEmpty()) {
            showExitConfirm = true
        } else {
            onExit()
        }
    }

    BackHandler {
        if (selectedComponent != null) {
            selectedComponent = null
        } else {
            requestExit()
        }
    }

    val snapStepPx = with(density) { 8.dp.toPx() }.coerceAtLeast(4f)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0814)),
    ) {
        val wPx = constraints.maxWidth.coerceAtLeast(1)
        val hPx = constraints.maxHeight.coerceAtLeast(1)

        LaunchedEffect(wPx, hPx) {
            onSizeChanged(wPx, hPx)
        }

        if (skinEnabled) {
            val previewScreen = components.firstOrNull { it.component == LayoutComponent.SATURN_SCREEN }?.rect
            SaturnSkinOverlayView(
                screenRect = previewScreen,
                modifier = Modifier.fillMaxSize().alpha(0.55f),
            )
        }

        // Grid + center snap guides
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (snapToGrid) {
                val step = snapStepPx * 4f
                val gridColor = Color.White.copy(alpha = 0.06f)
                var x = step
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            drawLine(
                Color(0x6600E5FF),
                Offset(size.width * 0.5f, 0f),
                Offset(size.width * 0.5f, size.height),
                strokeWidth = 1.4f,
                pathEffect = dash,
            )
            drawLine(
                Color(0x6600E5FF),
                Offset(0f, size.height * 0.5f),
                Offset(size.width, size.height * 0.5f),
                strokeWidth = 1.4f,
                pathEffect = dash,
            )
        }

        // Background tap deselects
        val bgInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(interactionSource = bgInteraction, indication = null) { selectedComponent = null },
        )

        // Interactive draggable components (screens first, controls above)
        val sorted = components.sortedBy { if (it.isScreen()) 0 else if (it.onTop) 2 else 1 }
        sorted.forEach { item ->
            val isSelected = selectedComponent == item.component
            val r = item.rect
            val compW = r.width.coerceAtLeast(16)
            val compH = r.height.coerceAtLeast(16)
            val borderCol = when {
                isSelected && item.locked -> Color(0xFFF59E0B)
                isSelected -> Color(0xFF00E5FF)
                item.locked -> Color(0x88F59E0B)
                else -> Color.White.copy(alpha = 0.25f)
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(r.x, r.y) }
                    .size(with(density) { compW.toDp() }, with(density) { compH.toDp() })
                    .alpha(item.alpha.coerceIn(0.2f, 1.0f))
                    .pointerInput(item.component, item.locked, snapToGrid, wPx, hPx) {
                        detectDragGestures(
                            onDragStart = {
                                selectedComponent = item.component
                                if (!item.locked) pushUndo()
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (item.locked) return@detectDragGestures
                                updateItem(item.component) { cur ->
                                    val rawX = cur.rect.x + dragAmount.x
                                    val rawY = cur.rect.y + dragAmount.y
                                    var nx = rawX
                                    var ny = rawY
                                    if (snapToGrid) {
                                        nx = (nx / snapStepPx).roundToInt() * snapStepPx
                                        ny = (ny / snapStepPx).roundToInt() * snapStepPx
                                        val cxDiff = abs((nx + cur.rect.width * 0.5f) - wPx * 0.5f)
                                        if (cxDiff < snapStepPx * 1.1f) nx = (wPx - cur.rect.width) * 0.5f
                                        val cyDiff = abs((ny + cur.rect.height * 0.5f) - hPx * 0.5f)
                                        if (cyDiff < snapStepPx * 1.1f) ny = (hPx - cur.rect.height) * 0.5f
                                    }
                                    val clampedX = nx.roundToInt().coerceIn(0, (wPx - cur.rect.width).coerceAtLeast(0))
                                    val clampedY = ny.roundToInt().coerceIn(0, (hPx - cur.rect.height).coerceAtLeast(0))
                                    cur.copy(rect = cur.rect.copy(x = clampedX, y = clampedY))
                                }
                            },
                            onDragEnd = {
                                if (!item.locked) persistToVm()
                            },
                        )
                    }
                    .clickable { selectedComponent = item.component }
                    .border(if (isSelected) 2.dp else 1.dp, borderCol, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val localCenter = Offset(compW * 0.5f, compH * 0.5f)
                when (item.component) {
                    LayoutComponent.SATURN_SCREEN -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0x660F172A)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "SATURN 4:3",
                                color = Color(0xFF00E5FF),
                                fontFamily = SpaceGroteskExtraBold,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                    LayoutComponent.DPAD -> {
                        Modern3DDpad(
                            center = localCenter,
                            radius = min(compW, compH) * 0.44f,
                            style = btnColors,
                            touchMask = 0,
                        )
                    }
                    LayoutComponent.ANALOG_STICK, LayoutComponent.RIGHT_STICK -> {
                        ModernAnalogStick(
                            center = localCenter,
                            radius = min(compW, compH) * 0.44f,
                            normX = 0f,
                            normY = 0f,
                            active = false,
                            isArcadeLever = false,
                            style = btnColors,
                            centerBadge = if (item.component == LayoutComponent.RIGHT_STICK) "R" else null,
                        )
                    }
                    LayoutComponent.BUTTONS -> {
                        val localRect = ComposeRect(0f, 0f, compW.toFloat(), compH.toFloat())
                        val (btnR, centers) = computeFaceButtonCenters(localRect, isStvArcadeMode = false)
                        Box(modifier = Modifier.fillMaxSize()) {
                            centers.forEach { (def, c) ->
                                val custom = palette.capColorFor(def.label)
                                ConcaveCircleButton(
                                    label = def.label,
                                    center = c,
                                    radius = btnR * 0.90f,
                                    topColor = custom?.let { Color(it) } ?: btnColors.thumbLight,
                                    bottomColor = btnColors.thumbDark,
                                    borderGlow = custom?.let { Color(it) } ?: btnColors.glow,
                                    textColor = btnColors.labelColor,
                                    pressed = false,
                                )
                            }
                        }
                    }
                    LayoutComponent.BUTTON_L, LayoutComponent.BUTTON_R -> {
                        ShoulderButton(
                            label = if (item.component == LayoutComponent.BUTTON_L) "L" else "R",
                            isLeft = item.component == LayoutComponent.BUTTON_L,
                            center = localCenter,
                            widthPx = compW.toFloat(),
                            heightPx = compH.toFloat(),
                            topColor = btnColors.thumbLight,
                            bottomColor = btnColors.housingBg,
                            borderGlow = btnColors.glow,
                            textColor = btnColors.labelColor,
                            pressed = false,
                        )
                    }
                    else -> {
                        val shortLabel = when (item.component) {
                            LayoutComponent.BUTTON_START -> "START"
                            LayoutComponent.BUTTON_COMBO_1 -> "ABC"
                            LayoutComponent.BUTTON_COMBO_2 -> "XYZ"
                            else -> item.component.name.removePrefix("BUTTON_").take(6)
                        }
                        PillButton(
                            label = shortLabel,
                            center = localCenter,
                            widthPx = compW.toFloat(),
                            heightPx = compH.toFloat(),
                            bgColor = btnColors.housingBg,
                            borderColor = btnColors.housingStroke,
                            glowColor = btnColors.glow,
                            textColor = btnColors.labelColor,
                            pressed = false,
                        )
                    }
                }
            }
        }

        // Top compact Compose toolbar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xE00B0F1A))
                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = {
                    if (undoStack.isNotEmpty()) {
                        val prev = undoStack.removeAt(undoStack.lastIndex)
                        components.clear()
                        components.addAll(prev)
                        persistToVm()
                    }
                },
                enabled = undoStack.isNotEmpty(),
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = stringResource(R.string.action_layout_undo),
                    tint = if (undoStack.isNotEmpty()) colors.text else colors.text3,
                )
            }
            IconButton(
                onClick = {
                    val next = !snapToGrid
                    snapToGrid = next
                    prefs.edit().putBoolean("layout_editor_snap_to_grid", next).apply()
                },
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    Icons.Filled.GridOn,
                    contentDescription = stringResource(R.string.layout_snap_to_grid),
                    tint = if (snapToGrid) Color(0xFF00E5FF) else colors.text2,
                )
            }
            IconButton(onClick = { showVisibilityDialog = true }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.Visibility, contentDescription = stringResource(R.string.toggle_visibility), tint = colors.text)
            }
            IconButton(
                onClick = {
                    pushUndo()
                    viewModel.resetLayout()
                },
                modifier = Modifier.size(38.dp),
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = stringResource(R.string.reset_default), tint = colors.text)
            }
            IconButton(onClick = { showMenuDialog = true }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.menu), tint = colors.text)
            }
            StormHintTrigger(
                title = stringResource(R.string.layouts),
                message = stringResource(R.string.action_layout_multiselect_summary),
                tint = colors.text2,
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.green)
                    .clickable { saveAndExit() }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF0A0A0F), modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.save),
                        color = Color(0xFF0A0A0F),
                        fontFamily = SpaceGrotesk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Bottom inspector bar when a component is selected
        val sel = selectedComponent?.let { c -> components.firstOrNull { it.component == c } }
        if (sel == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                UnifiedBackButton(onClick = { requestExit() })
            }
        }
        if (sel != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEB0B0F1A))
                    .border(1.dp, Color(0x6600E5FF), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = context.getString(getLayoutComponentName(sel.component)),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${sel.rect.x},${sel.rect.y} (${sel.rect.width}x${sel.rect.height})",
                        color = colors.text2,
                        fontFamily = WatermelonMono,
                        fontSize = 10.5.sp,
                    )
                    IconButton(
                        onClick = {
                            pushUndo()
                            updateItem(sel.component) { cur ->
                                cur.copy(rect = cur.rect.copy(x = ((wPx - cur.rect.width) / 2).coerceAtLeast(0)))
                            }
                            persistToVm()
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Filled.AlignHorizontalCenter, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            pushUndo()
                            updateItem(sel.component) { cur ->
                                cur.copy(rect = cur.rect.copy(y = ((hPx - cur.rect.height) / 2).coerceAtLeast(0)))
                            }
                            persistToVm()
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Filled.AlignVerticalCenter, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            pushUndo()
                            updateItem(sel.component) { it.copy(locked = !it.locked) }
                            persistToVm()
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            if (sel.locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            contentDescription = null,
                            tint = if (sel.locked) Color(0xFFF59E0B) else colors.text2,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (!sel.isScreen()) {
                        IconButton(
                            onClick = {
                                pushUndo()
                                components.removeAll { it.component == sel.component }
                                selectedComponent = null
                                persistToVm()
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = colors.red, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Scale slider
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.label_size),
                        color = colors.text2,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(62.dp),
                    )
                    val curScale = (sel.rect.width.toFloat() / min(wPx, hPx).coerceAtLeast(1).toFloat()).coerceIn(0.08f, 0.95f)
                    Slider(
                        value = curScale,
                        onValueChange = { nextRatio ->
                            if (sel.locked) return@Slider
                            val targetW = (min(wPx, hPx) * nextRatio).roundToInt().coerceIn(36, wPx)
                            val aspect = sel.rect.height.toFloat() / sel.rect.width.coerceAtLeast(1).toFloat()
                            val targetH = (targetW * aspect).roundToInt().coerceIn(28, hPx)
                            updateItem(sel.component) { cur ->
                                val cx = cur.rect.x + cur.rect.width / 2
                                val cy = cur.rect.y + cur.rect.height / 2
                                cur.copy(
                                    rect = Rect(
                                        x = (cx - targetW / 2).coerceIn(0, (wPx - targetW).coerceAtLeast(0)),
                                        y = (cy - targetH / 2).coerceIn(0, (hPx - targetH).coerceAtLeast(0)),
                                        width = targetW,
                                        height = targetH,
                                    ),
                                )
                            }
                        },
                        onValueChangeFinished = { persistToVm() },
                        valueRange = 0.08f..0.95f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF00E5FF),
                            activeTrackColor = Color(0xFF00E5FF),
                        ),
                        modifier = Modifier.weight(1f).height(26.dp),
                    )
                    Text(
                        text = "${(curScale * 100f).roundToInt()}%",
                        color = colors.text,
                        fontFamily = WatermelonMono,
                        fontSize = 10.5.sp,
                        modifier = Modifier.width(38.dp),
                    )
                }

                // Alpha slider
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.soft_input_opacity),
                        color = colors.text2,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(62.dp),
                    )
                    Slider(
                        value = sel.alpha.coerceIn(0.2f, 1.0f),
                        onValueChange = { nextA ->
                            updateItem(sel.component) { it.copy(alpha = nextA) }
                        },
                        onValueChangeFinished = { persistToVm() },
                        valueRange = 0.2f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.green,
                            activeTrackColor = colors.green,
                        ),
                        modifier = Modifier.weight(1f).height(26.dp),
                    )
                    Text(
                        text = "${(sel.alpha * 100f).roundToInt()}%",
                        color = colors.text,
                        fontFamily = WatermelonMono,
                        fontSize = 10.5.sp,
                        modifier = Modifier.width(38.dp),
                    )
                }
            }
        }
    }

    if (showMenuDialog) {
        LayoutEditorMenuDialog(
            snapToGrid = snapToGrid,
            canUndo = undoStack.isNotEmpty(),
            canSaveAsNew = viewModel.canSaveLayoutAsNew(),
            onToggleSnapToGrid = { enabled ->
                snapToGrid = enabled
                prefs.edit().putBoolean("layout_editor_snap_to_grid", enabled).apply()
            },
            onDismiss = { showMenuDialog = false },
            onOptionSelected = { option ->
                showMenuDialog = false
                when (option) {
                    MenuOption.UNDO -> {
                        if (undoStack.isNotEmpty()) {
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            components.clear()
                            components.addAll(prev)
                            persistToVm()
                        }
                    }
                    MenuOption.PROPERTIES -> showPropertiesDialog = true
                    MenuOption.BACKGROUNDS -> showBackgroundDialog = true
                    MenuOption.REVERT -> {
                        viewModel.revertLayoutChanges()
                        lastResetToken = -1L
                        isDirty = false
                    }
                    MenuOption.RESET -> {
                        pushUndo()
                        viewModel.resetLayout()
                    }
                    MenuOption.SAVE_AS_NEW -> saveAsNewAndExit()
                    MenuOption.SAVE_AND_EXIT -> saveAndExit()
                    MenuOption.EXIT_WITHOUT_SAVING -> onExit()
                    else -> Unit
                }
            },
        )
    }

    if (showVisibilityDialog) {
        LayoutComponentsVisibilityDialog(
            instantiatedComponents = components.map { it.component }.toSet(),
            onToggleComponent = { comp, enable ->
                pushUndo()
                if (enable) {
                    if (components.none { it.component == comp }) {
                        val sizePx = with(density) { 56.dp.toPx() }.roundToInt()
                        val dm = context.resources.displayMetrics
                        val cwPx = dm.widthPixels.coerceAtLeast(1)
                        val chPx = dm.heightPixels.coerceAtLeast(1)
                        components.add(
                            PositionedLayoutComponent(
                                rect = Rect(
                                    x = ((cwPx - sizePx) / 2).coerceAtLeast(0),
                                    y = ((chPx - sizePx) / 2).coerceAtLeast(0),
                                    width = sizePx,
                                    height = sizePx,
                                ),
                                component = comp,
                            ),
                        )
                    }
                } else if (!comp.isScreen()) {
                    components.removeAll { it.component == comp }
                    if (selectedComponent == comp) selectedComponent = null
                }
                persistToVm()
            },
            onDismiss = { showVisibilityDialog = false },
        )
    }

    if (showPropertiesDialog) {
        currentConfig?.let { cfg ->
            LayoutPropertiesDialog(
                layoutConfiguration = cfg,
                onDismiss = { showPropertiesDialog = false },
                onSave = { name, orientation, useCustomOpacity, opacity ->
                    viewModel.savePropertiesToCurrentConfiguration(name, orientation, useCustomOpacity, opacity)
                    showPropertiesDialog = false
                    isDirty = true
                },
            )
        }
    }

    if (showBackgroundDialog) {
        bgProperties?.let { bp ->
            LayoutBackgroundDialog(
                backgroundId = bp.backgroundId,
                backgroundMode = bp.backgroundMode,
                loadBackgroundName = { viewModel.getBackgroundName(it) },
                onOpenBackgroundPicker = { onOpenBackgroundPicker(LayoutTarget.MAIN_SCREEN, bp.backgroundId) },
                onBackgroundModeUpdate = { viewModel.setBackgroundPropertiesBackgroundMode(LayoutTarget.MAIN_SCREEN, it) },
                onDismiss = {
                    viewModel.resetBackgroundProperties(LayoutTarget.MAIN_SCREEN)
                    showBackgroundDialog = false
                },
                onSave = {
                    viewModel.saveBackgroundToCurrentConfiguration(LayoutTarget.MAIN_SCREEN)
                    showBackgroundDialog = false
                    isDirty = true
                },
            )
        }
    }

    if (showExitConfirm) {
        StormModalDialog(
            onDismissRequest = { showExitConfirm = false },
            backgroundColor = colors.surface2,
            contentColor = colors.text,
            title = {
                Text(
                    text = stringResource(R.string.exit_without_saving),
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.layout_unsaved_changes_message),
                    color = colors.text2,
                )
            },
            confirmButton = {
                TextButton(onClick = { showExitConfirm = false; saveAndExit() }) {
                    Text(stringResource(R.string.save_and_exit), color = colors.green, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false; onExit() }) {
                    Text(stringResource(R.string.exit_without_saving), color = colors.red)
                }
            },
        )
    }
}
