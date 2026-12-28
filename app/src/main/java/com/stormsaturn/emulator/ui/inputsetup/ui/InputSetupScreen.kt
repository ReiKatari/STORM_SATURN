package com.stormsaturn.emulator.ui.inputsetup.ui

import android.content.SharedPreferences
import com.stormsaturn.emulator.extensions.StormPopupImmersiveEffect
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Input
import com.stormsaturn.emulator.domain.model.InputConfig
import com.stormsaturn.emulator.ui.common.MelonPreviewSet
import com.stormsaturn.emulator.ui.common.WatermelonScreenScaffold
import com.stormsaturn.emulator.ui.inputsetup.InputSetupViewModel
import com.stormsaturn.emulator.ui.settings.dialogs.ButtonSwatchColors
import com.stormsaturn.emulator.ui.settings.dialogs.resolveButtonSwatches
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.StormTheme
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

private const val KEY_BUTTON_COLOR_THEME = "button_color_theme"
private const val DEFAULT_BUTTON_COLOR_THEME = "saturn_model2_jp"

@Composable
fun InputSetupScreen(
    viewModel: InputSetupViewModel,
    connectedControllerNames: List<String> = emptyList(),
    onBackClick: () -> Unit,
    onAutoMapClick: () -> Unit = {},
    onClearAllClick: () -> Unit = {},
) {
    val inputConfig by viewModel.inputConfiguration.collectAsStateWithLifecycle()
    val inputUnderConfiguration by viewModel.inputUnderAssignment.collectAsStateWithLifecycle()
    val activePlayerSlot by viewModel.activePlayerSlot.collectAsStateWithLifecycle()
    val portsSwapped by viewModel.portsSwapped.collectAsStateWithLifecycle()
    val onInputAssignedEvent = viewModel.onInputAssignedEvent

    InputSetupScreenContent(
        inputConfig = inputConfig,
        inputUnderConfiguration = inputUnderConfiguration,
        activePlayerSlot = activePlayerSlot,
        portsSwapped = portsSwapped,
        connectedControllerNames = connectedControllerNames,
        onSelectPlayerSlot = viewModel::selectPlayerSlot,
        onSwapPlayers = viewModel::swapPlayers,
        onInputAssignedEvent = onInputAssignedEvent,
        onInputClick = viewModel::startInputAssignment,
        onClearInputClick = viewModel::clearInputAssignment,
        onCancelInputConfiguration = viewModel::stopAnyAssignment,
        onBackClick = onBackClick,
        onAutoMapClick = onAutoMapClick,
        onClearAllClick = onClearAllClick,
    )
}

private val FACE_AND_DPAD_INPUTS = listOf(
    Input.A,
    Input.B,
    Input.C,
    Input.X,
    Input.Y,
    Input.Z,
    Input.UP,
    Input.DOWN,
    Input.LEFT,
    Input.RIGHT,
)

private val SHOULDER_AND_SYSTEM_INPUTS = listOf(
    Input.L,
    Input.R,
    Input.START,
    Input.DISC_SWAP,
)

private val CONSOLE_INPUT_ORDER = FACE_AND_DPAD_INPUTS + SHOULDER_AND_SYSTEM_INPUTS
private val CONSOLE_INPUTS = CONSOLE_INPUT_ORDER.toSet()

@Composable
private fun rememberActiveButtonColorThemeKey(): String {
    val context = LocalContext.current
    var themeKey by remember {
        mutableStateOf(
            runCatching {
                PreferenceManager.getDefaultSharedPreferences(context)
                    .getString(KEY_BUTTON_COLOR_THEME, DEFAULT_BUTTON_COLOR_THEME)
                    ?: DEFAULT_BUTTON_COLOR_THEME
            }.getOrDefault(DEFAULT_BUTTON_COLOR_THEME)
        )
    }

    DisposableEffect(context) {
        val prefs = runCatching { PreferenceManager.getDefaultSharedPreferences(context) }.getOrNull()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPrefs, key ->
            if (key == KEY_BUTTON_COLOR_THEME) {
                themeKey = sharedPrefs.getString(KEY_BUTTON_COLOR_THEME, DEFAULT_BUTTON_COLOR_THEME)
                    ?: DEFAULT_BUTTON_COLOR_THEME
            }
        }
        prefs?.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs?.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    return themeKey
}

@Composable
private fun InputSetupScreenContent(
    inputConfig: List<InputConfig>,
    inputUnderConfiguration: Input?,
    activePlayerSlot: Int = 0,
    portsSwapped: Boolean = false,
    connectedControllerNames: List<String> = emptyList(),
    onSelectPlayerSlot: (Int) -> Unit = {},
    onSwapPlayers: () -> Unit = {},
    onInputAssignedEvent: Flow<Input>,
    onInputClick: (Input) -> Unit,
    onClearInputClick: (Input) -> Unit,
    onCancelInputConfiguration: () -> Unit,
    onBackClick: () -> Unit,
    onAutoMapClick: () -> Unit = {},
    onClearAllClick: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    val activeThemeKey = rememberActiveButtonColorThemeKey()
    val swatch = remember(activeThemeKey) { resolveButtonSwatches(activeThemeKey) }
    val colors = watermelon

    BackHandler(enabled = inputUnderConfiguration != null) {
        onCancelInputConfiguration()
    }
    LaunchedEffect(Unit) {
        onInputAssignedEvent.collect {
            focusManager.moveFocus(focusDirection = FocusDirection.Down)
        }
    }

    val configByInput = remember(inputConfig) { inputConfig.associateBy { it.input } }
    val faceAndDpadConfig = remember(configByInput) {
        FACE_AND_DPAD_INPUTS.mapNotNull { configByInput[it] }
    }
    val shoulderAndSystemConfig = remember(configByInput) {
        SHOULDER_AND_SYSTEM_INPUTS.mapNotNull { configByInput[it] }
    }
    val hotkeyConfig = remember(inputConfig) {
        inputConfig.filter { it.input !in CONSOLE_INPUTS && getInputNameStringRes(it.input) != null }
    }
    val mappedConsoleCount = remember(faceAndDpadConfig, shoulderAndSystemConfig) {
        (faceAndDpadConfig + shoulderAndSystemConfig).count { it.hasKeyAssigned() }
    }
    val totalConsoleCount = faceAndDpadConfig.size + shoulderAndSystemConfig.size

    WatermelonScreenScaffold(
        title = stringResource(R.string.key_mapping),
        onBack = onBackClick,
        actions = {
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.v780_input_auto_map_title),
                        tint = colors.text,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    StormPopupImmersiveEffect()
                    DropdownMenuItem(onClick = {
                        menuExpanded = false
                        onAutoMapClick()
                    }) {
                        Text(stringResource(R.string.v780_input_auto_map_title))
                    }
                    DropdownMenuItem(onClick = {
                        menuExpanded = false
                        onClearAllClick()
                    }) {
                        Text(stringResource(R.string.v780_input_clear_all_title))
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().consumeWindowInsets(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding() + 12.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    PlayerPortSelectorHeader(
                        activePlayerSlot = activePlayerSlot,
                        portsSwapped = portsSwapped,
                        connectedControllerNames = connectedControllerNames,
                        onSelectPlayerSlot = onSelectPlayerSlot,
                        onSwapPlayers = onSwapPlayers,
                    )
                }

                item {
                    InputSummaryCard(
                        mappedCount = mappedConsoleCount,
                        totalCount = totalConsoleCount,
                        swatch = swatch,
                        onAutoMapClick = onAutoMapClick,
                        onClearAllClick = onClearAllClick,
                    )
                }

                item {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader(title = stringResource(R.string.input_group_face_dpad))
                }
                items(items = faceAndDpadConfig, key = { it.input }) { config ->
                    InputRow3D(
                        config = config,
                        swatch = swatch,
                        isBeingConfigured = config.input == inputUnderConfiguration,
                        onClick = { onInputClick(config.input) },
                        onClearClick = { onClearInputClick(config.input) },
                    )
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    SectionHeader(title = stringResource(R.string.input_group_shoulders_system))
                }
                items(items = shoulderAndSystemConfig, key = { it.input }) { config ->
                    InputRow3D(
                        config = config,
                        swatch = swatch,
                        isBeingConfigured = config.input == inputUnderConfiguration,
                        onClick = { onInputClick(config.input) },
                        onClearClick = { onClearInputClick(config.input) },
                    )
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    SectionHeader(title = stringResource(R.string.input_saturn_3d_stick_title))
                }
                item {
                    AnalogSticksInfoCard3D(swatch = swatch)
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    SectionHeader(title = stringResource(R.string.input_group_hotkeys))
                }
                items(items = hotkeyConfig, key = { it.input }) { config ->
                    InputRow3D(
                        config = config,
                        swatch = swatch,
                        isBeingConfigured = config.input == inputUnderConfiguration,
                        onClick = { onInputClick(config.input) },
                        onClearClick = { onClearInputClick(config.input) },
                    )
                }
            }

            if (inputUnderConfiguration != null) {
                WaitingForInputOverlay(
                    targetInput = inputUnderConfiguration,
                    targetName = getInputName(inputUnderConfiguration) ?: inputUnderConfiguration.name,
                    swatch = swatch,
                    onCancel = onCancelInputConfiguration,
                )
            }
        }
    }
}

@Composable
private fun PlayerPortSelectorHeader(
    activePlayerSlot: Int,
    portsSwapped: Boolean,
    connectedControllerNames: List<String>,
    onSelectPlayerSlot: (Int) -> Unit,
    onSwapPlayers: () -> Unit,
) {
    val colors = watermelon
    val p1Cyan = Color(0xFF00E5FF)
    val p2Emerald = Color(0xFF10B981)
    val p1Device = if (portsSwapped) connectedControllerNames.getOrNull(1) else connectedControllerNames.getOrNull(0)
    val p2Device = if (portsSwapped) connectedControllerNames.getOrNull(0) else connectedControllerNames.getOrNull(1)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerSlotCard(
                title = stringResource(R.string.player_1),
                badge = "1P",
                deviceName = p1Device ?: stringResource(R.string.gamepad_p1_fallback_touch),
                connected = p1Device != null,
                accent = p1Cyan,
                selected = activePlayerSlot == 0,
                onClick = { onSelectPlayerSlot(0) },
                modifier = Modifier.weight(1f),
            )

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (portsSwapped) p2Emerald.copy(alpha = 0.2f) else colors.surface2)
                    .border(1.2.dp, if (portsSwapped) p2Emerald else colors.line, CircleShape)
                    .clickable(onClick = onSwapPlayers),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.SwapHoriz,
                    contentDescription = stringResource(R.string.swap_players),
                    tint = if (portsSwapped) p2Emerald else colors.text,
                    modifier = Modifier.size(20.dp),
                )
            }

            PlayerSlotCard(
                title = stringResource(R.string.player_2),
                badge = "2P",
                deviceName = p2Device ?: stringResource(R.string.gamepad_p2_waiting),
                connected = p2Device != null,
                accent = p2Emerald,
                selected = activePlayerSlot == 1,
                onClick = { onSelectPlayerSlot(1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PlayerSlotCard(
    title: String,
    badge: String,
    deviceName: String,
    connected: Boolean,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else colors.surface2)
            .border(if (selected) 1.6.dp else 1.dp, if (selected) accent else colors.line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.22f))
                .border(1.dp, accent.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = badge,
                color = accent,
                fontFamily = SpaceGrotesk,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    color = if (selected) accent else colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (connected) accent else colors.text3.copy(alpha = 0.5f)),
                )
            }
            Text(
                text = deviceName,
                color = colors.text2,
                fontFamily = SpaceGrotesk,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun InputSummaryCard(
    mappedCount: Int,
    totalCount: Int,
    swatch: ButtonSwatchColors,
    onAutoMapClick: () -> Unit,
    onClearAllClick: () -> Unit,
) {
    val colors = watermelon
    val cardShape = RoundedCornerShape(16.dp)
    val autoMapFocus = remember { FocusRequester() }
    val clearAllFocus = remember { FocusRequester() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.shadow.copy(alpha = if (colors.isDark) 0.55f else 0.16f))
            .padding(bottom = 3.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Brush.verticalGradient(listOf(colors.surface2, colors.surface)))
                .border(
                    width = 1.2.dp,
                    color = swatch.glow.copy(alpha = if (colors.isDark) 0.40f else 0.32f),
                    shape = cardShape,
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Mini3DCap("X", swatch.capX, swatch.glow)
                        Mini3DCap("Y", swatch.capY, swatch.glow)
                        Mini3DCap("Z", swatch.capB, swatch.glow)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Mini3DCap("A", swatch.capA, swatch.glow)
                        Mini3DCap("B", swatch.capB, swatch.glow)
                        Mini3DCap("C", swatch.capA, swatch.glow)
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.key_mapping),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.greenDim)
                            .border(1.dp, colors.green.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "$mappedCount / $totalCount",
                            color = colors.green,
                            fontFamily = SpaceGrotesk,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Elevated3DActionButton(
                    label = stringResource(R.string.v780_input_auto_map_title),
                    icon = Icons.Filled.AutoFixHigh,
                    accent = colors.green,
                    onClick = onAutoMapClick,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(autoMapFocus)
                        .focusProperties { end = clearAllFocus },
                )
                Elevated3DActionButton(
                    label = stringResource(R.string.v780_input_clear_all_title),
                    icon = Icons.Filled.DeleteOutline,
                    accent = colors.red,
                    onClick = onClearAllClick,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(clearAllFocus)
                        .focusProperties { start = autoMapFocus },
                )
            }
        }
    }
}

@Composable
private fun Elevated3DActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val btnShape = RoundedCornerShape(11.dp)

    Box(
        modifier = modifier
            .clip(btnShape)
            .background(colors.shadow.copy(alpha = if (colors.isDark) 0.55f else 0.16f))
            .padding(bottom = 2.5.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(btnShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
                            colors.surface2,
                        )
                    )
                )
                .border(
                    width = if (isFocused) 1.8.dp else 1.1.dp,
                    color = if (isFocused) accent else accent.copy(alpha = 0.48f),
                    shape = btnShape,
                )
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Mini3DCap(
    letter: String,
    capColors: Pair<Color, Color>,
    glow: Color,
) {
    val fg = if (capColors.first.luminance() > 0.62f) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(capColors.second.copy(alpha = 0.8f))
            .padding(bottom = 1.5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(capColors.first, capColors.second)))
                .border(1.dp, glow.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = letter,
                color = fg,
                fontFamily = SpaceGrotesk,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
private fun AnalogSticksInfoCard3D(swatch: ButtonSwatchColors) {
    val colors = watermelon
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.shadow.copy(alpha = if (colors.isDark) 0.42f else 0.12f))
            .padding(bottom = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(colors.surface2, colors.surface)))
                .border(1.dp, swatch.glow.copy(alpha = 0.36f), shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(swatch.capX.first, swatch.capX.second)))
                    .border(1.4.dp, swatch.glow, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.SportsEsports,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.input_saturn_3d_stick_title),
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.input_saturn_3d_stick_summary),
                    color = colors.text2,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    softWrap = true,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(colors.green),
        )
        Text(
            text = title.uppercase(),
            color = colors.text2,
            fontFamily = SpaceGrotesk,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
        )
    }
}

private data class SaturnCapSpec(
    val capColors: Pair<Color, Color>,
    val shape: Shape,
    val textLabel: String?,
    val icon: ImageVector?,
)

@Composable
private fun ConsoleButtonCap3D(
    input: Input,
    swatch: ButtonSwatchColors,
    size: Dp = 42.dp,
    isHighlighted: Boolean = false,
) {
    val colors = watermelon
    val dpadColors = Color(0xFF334155) to Color(0xFF0F172A)
    val shoulderColors = Color(0xFF475569) to Color(0xFF1E293B)
    val systemColors = Color(0xFF283244) to Color(0xFF111827)

    val spec: SaturnCapSpec = when (input) {
        Input.A -> SaturnCapSpec(swatch.capA, CircleShape, "A", null)
        Input.B -> SaturnCapSpec(swatch.capB, CircleShape, "B", null)
        Input.C -> SaturnCapSpec(swatch.capA.first.copy(alpha = 0.92f) to swatch.capB.second, CircleShape, "C", null)
        Input.X -> SaturnCapSpec(swatch.capX, CircleShape, "X", null)
        Input.Y -> SaturnCapSpec(swatch.capY, CircleShape, "Y", null)
        Input.Z -> SaturnCapSpec(swatch.capY.first.copy(alpha = 0.92f) to swatch.capX.second, CircleShape, "Z", null)
        Input.UP -> SaturnCapSpec(dpadColors, RoundedCornerShape(10.dp), null, Icons.Filled.KeyboardArrowUp)
        Input.DOWN -> SaturnCapSpec(dpadColors, RoundedCornerShape(10.dp), null, Icons.Filled.KeyboardArrowDown)
        Input.LEFT -> SaturnCapSpec(dpadColors, RoundedCornerShape(10.dp), null, Icons.AutoMirrored.Filled.KeyboardArrowLeft)
        Input.RIGHT -> SaturnCapSpec(dpadColors, RoundedCornerShape(10.dp), null, Icons.AutoMirrored.Filled.KeyboardArrowRight)
        Input.L -> SaturnCapSpec(shoulderColors, RoundedCornerShape(topStart = 12.dp, topEnd = 6.dp, bottomStart = 8.dp, bottomEnd = 8.dp), "L", null)
        Input.R -> SaturnCapSpec(shoulderColors, RoundedCornerShape(topStart = 6.dp, topEnd = 12.dp, bottomStart = 8.dp, bottomEnd = 8.dp), "R", null)
        Input.START -> SaturnCapSpec(systemColors, RoundedCornerShape(50), "START", null)
        Input.DISC_SWAP -> SaturnCapSpec(systemColors, RoundedCornerShape(50), null, Icons.Filled.Album)
        Input.PAUSE -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Pause)
        Input.FAST_FORWARD, Input.HOLD_FAST_FORWARD -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.FastForward)
        Input.RESET -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Refresh)
        Input.TOGGLE_SOFT_INPUT -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.VisibilityOff)
        Input.CYCLE_LAYOUT -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Layers)
        Input.QUICK_SAVE -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Save)
        Input.QUICK_LOAD -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Upload)
        Input.REWIND -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.History)
        Input.TRANSLATE -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Translate)
        Input.LOCK_ROTATION -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.ScreenRotation)
        Input.TOGGLE_ANALOG_STICK, Input.TOGGLE_EXTRA_BUTTONS -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.SportsEsports)
        Input.SLOW_MOTION -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.SlowMotionVideo)
        Input.FRAME_ADVANCE -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.SkipNext)
        Input.TAKE_SCREENSHOT -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.CameraAlt)
        Input.TOGGLE_HARDWARE_TURBO -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Bolt)
        else -> SaturnCapSpec(colors.surface3 to colors.surface2, RoundedCornerShape(11.dp), null, Icons.Filled.Settings)
    }

    val isFaceButton = input in listOf(Input.A, Input.B, Input.C, Input.X, Input.Y, Input.Z)
    val rimColor = when {
        isHighlighted -> colors.green
        isFaceButton -> swatch.glow.copy(alpha = 0.88f)
        input in CONSOLE_INPUTS -> swatch.glow.copy(alpha = 0.50f)
        else -> colors.green.copy(alpha = 0.45f)
    }
    val fgColor = when {
        isFaceButton -> if (spec.capColors.first.luminance() > 0.62f) Color(0xFF0F172A) else Color(0xFFF8FAFC)
        input in CONSOLE_INPUTS -> if (spec.capColors.first.luminance() > 0.62f) Color(0xFF0F172A) else Color(0xFFF8FAFC)
        else -> colors.green
    }

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (isFaceButton || isHighlighted) {
            val glowColor = if (isHighlighted) colors.green else swatch.glow
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(listOf(glowColor.copy(alpha = 0.34f), Color.Transparent)),
                        spec.shape,
                    ),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp)
                .clip(spec.shape)
                .background(spec.capColors.second.copy(alpha = 0.85f))
                .padding(bottom = 2.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(spec.shape)
                    .background(Brush.verticalGradient(listOf(spec.capColors.first, spec.capColors.second)))
                    .border(width = if (isHighlighted) 1.8.dp else 1.2.dp, color = rimColor, shape = spec.shape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(0.78f)
                        .fillMaxHeight(0.45f)
                        .padding(top = 2.dp)
                        .clip(spec.shape)
                        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.Transparent))),
                )

                if (spec.textLabel != null) {
                    Text(
                        text = spec.textLabel,
                        color = fgColor,
                        fontFamily = SpaceGrotesk,
                        fontSize = when {
                            spec.textLabel.length > 2 -> 9.sp
                            size >= 50.dp -> 18.sp
                            else -> 14.5.sp
                        },
                        fontWeight = FontWeight.ExtraBold,
                    )
                } else if (spec.icon != null) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(if (size >= 50.dp) 26.dp else 20.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InputRow3D(
    config: InputConfig,
    swatch: ButtonSwatchColors,
    isBeingConfigured: Boolean,
    onClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    val (main, clear) = remember { FocusRequester.createRefs() }
    val colors = watermelon
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    val assignments = remember(config.assignment, config.altAssignment) {
        listOf(config.assignment, config.altAssignment).filter { it != InputConfig.Assignment.None }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.shadow.copy(alpha = if (colors.isDark) 0.42f else 0.12f))
            .padding(bottom = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        if (isFocused || isBeingConfigured) {
                            listOf(colors.surface3, colors.surface2)
                        } else {
                            listOf(colors.surface2, colors.surface)
                        }
                    )
                )
                .border(
                    width = if (isFocused || isBeingConfigured) 2.dp else 1.dp,
                    color = when {
                        isFocused || isBeingConfigured -> colors.green
                        assignments.isNotEmpty() -> colors.line
                        else -> colors.surface3
                    },
                    shape = shape,
                )
                .focusRequester(main)
                .focusProperties {
                    end = if (config.hasKeyAssigned()) clear else FocusRequester.Default
                }
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                .padding(start = 12.dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
        ) {
            ConsoleButtonCap3D(
                input = config.input,
                swatch = swatch,
                size = 42.dp,
                isHighlighted = isFocused || isBeingConfigured,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = getInputName(config.input) ?: config.input.name,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (isBeingConfigured) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(colors.greenDim)
                            .border(1.dp, colors.green, RoundedCornerShape(7.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.press_any_button),
                            color = colors.green,
                            fontFamily = SpaceGrotesk,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                } else if (assignments.isEmpty()) {
                    UnmappedDashedChip(text = stringResource(R.string.not_set))
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        assignments.forEach { assignment ->
                            PhysicalKeycapChip3D(assignment = assignment)
                        }
                    }
                }
            }

            if (config.hasKeyAssigned()) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surface3.copy(alpha = 0.7f))
                        .border(1.dp, colors.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(clear)
                            .focusProperties { start = main },
                        onClick = onClearClick,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = stringResource(R.string.clear),
                            tint = colors.text2,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnmappedDashedChip(text: String) {
    val colors = watermelon
    val dashColor = colors.text3.copy(alpha = 0.45f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(colors.surface.copy(alpha = 0.45f))
            .drawBehind {
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                    ),
                )
            }
            .padding(horizontal = 9.dp, vertical = 3.5.dp),
    ) {
        Text(
            text = text,
            color = colors.text3,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun PhysicalKeycapChip3D(
    assignment: InputConfig.Assignment,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val chipShape = RoundedCornerShape(7.dp)
    val (icon, label) = remember(assignment) { formatAssignmentChip(assignment) }

    Box(
        modifier = modifier
            .clip(chipShape)
            .background(colors.shadow.copy(alpha = if (colors.isDark) 0.60f else 0.18f))
            .padding(bottom = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(chipShape)
                .background(Brush.verticalGradient(listOf(colors.surface3, colors.surface2)))
                .border(1.dp, colors.green.copy(alpha = 0.35f), chipShape)
                .padding(horizontal = 8.dp, vertical = 3.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.green,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatAssignmentChip(assignment: InputConfig.Assignment): Pair<ImageVector, String> {
    return when (assignment) {
        is InputConfig.Assignment.Key -> {
            val raw = KeyEvent.keyCodeToString(assignment.keyCode)
            val isGamepad = raw.contains("BUTTON_") || raw.contains("DPAD_")
            val clean = raw
                .removePrefix("KEYCODE_")
                .replace("BUTTON_", "")
                .replace("_", " ")
                .trim()
            (if (isGamepad) Icons.Filled.Gamepad else Icons.Filled.Keyboard) to clean
        }
        is InputConfig.Assignment.Axis -> {
            val cleanAxis = MotionEvent.axisToString(assignment.axisCode)
                .removePrefix("AXIS_")
                .replace("_", " ")
                .trim()
            val sign = if (assignment.direction == InputConfig.Assignment.Axis.Direction.NEGATIVE) "-" else "+"
            Icons.Filled.SwapHoriz to "$cleanAxis$sign"
        }
        is InputConfig.Assignment.Chord -> {
            val modStr = KeyEvent.keyCodeToString(assignment.modifierKeyCode)
                .removePrefix("KEYCODE_")
                .replace("BUTTON_", "")
                .replace("_", " ")
                .trim()
            val trigStr = KeyEvent.keyCodeToString(assignment.triggerKeyCode)
                .removePrefix("KEYCODE_")
                .replace("BUTTON_", "")
                .replace("_", " ")
                .trim()
            Icons.Filled.Bolt to "$modStr + $trigStr"
        }
        InputConfig.Assignment.None -> Icons.Filled.Keyboard to ""
    }
}

@Composable
private fun WaitingForInputOverlay(
    targetInput: Input,
    targetName: String,
    swatch: ButtonSwatchColors,
    onCancel: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.verticalGradient(listOf(colors.surface2, colors.surface)))
                .border(1.5.dp, colors.green, RoundedCornerShape(20.dp))
                .padding(horizontal = 26.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ConsoleButtonCap3D(
                input = targetInput,
                swatch = swatch,
                size = 56.dp,
                isHighlighted = true,
            )
            Text(
                text = targetName,
                color = colors.green,
                fontFamily = SpaceGrotesk,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.waiting_for_input),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(2.dp))
            TextButton(onClick = onCancel) {
                Text(stringResource(android.R.string.cancel), color = colors.green, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun getInputNameStringRes(input: Input): Int? {
    return when (input) {
        Input.A -> R.string.input_a
        Input.B -> R.string.input_b
        Input.C -> R.string.input_c
        Input.X -> R.string.input_x
        Input.Y -> R.string.input_y
        Input.Z -> R.string.input_z
        Input.LEFT -> R.string.input_left
        Input.RIGHT -> R.string.input_right
        Input.UP -> R.string.input_up
        Input.DOWN -> R.string.input_down
        Input.L -> R.string.input_l
        Input.R -> R.string.input_r
        Input.START -> R.string.input_start
        Input.DISC_SWAP -> R.string.input_disc_swap
        Input.PAUSE -> R.string.input_pause
        Input.FAST_FORWARD -> R.string.input_fast_forward
        Input.HOLD_FAST_FORWARD -> R.string.input_hold_fast_forward
        Input.RESET -> R.string.input_reset
        Input.TOGGLE_SOFT_INPUT -> R.string.input_toggle_soft_input
        Input.CYCLE_LAYOUT -> R.string.input_cycle_layout
        Input.QUICK_SAVE -> R.string.input_quick_save
        Input.QUICK_LOAD -> R.string.input_quick_load
        Input.REWIND -> R.string.rewind
        Input.TRANSLATE -> R.string.input_translate
        Input.LOCK_ROTATION -> R.string.input_lock_rotation
        Input.TOGGLE_EXTRA_BUTTONS -> R.string.input_toggle_extra_buttons
        Input.TOGGLE_ANALOG_STICK -> R.string.input_toggle_analog_stick
        Input.SLOW_MOTION -> R.string.input_slow_motion
        Input.FRAME_ADVANCE -> R.string.input_frame_advance
        Input.TAKE_SCREENSHOT -> R.string.input_take_screenshot
        Input.TOGGLE_HARDWARE_TURBO -> R.string.input_toggle_hardware_turbo
        Input.COMBO_1 -> R.string.input_combo_1
        Input.COMBO_2 -> R.string.input_combo_2
        else -> null
    }
}

@Composable
private fun getInputName(input: Input): String? {
    val resource = getInputNameStringRes(input) ?: return null
    return stringResource(resource)
}

@MelonPreviewSet
@Composable
private fun PreviewInputSetupScreen() {
    StormTheme {
        InputSetupScreenContent(
            inputConfig = listOf(
                InputConfig(Input.A, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_A)),
                InputConfig(Input.B, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_B)),
                InputConfig(Input.C, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_R2)),
                InputConfig(Input.X, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_X)),
                InputConfig(Input.Y, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_Y)),
                InputConfig(Input.Z, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_L2)),
                InputConfig(Input.UP, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_UP)),
                InputConfig(Input.DOWN, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_DOWN)),
                InputConfig(Input.LEFT, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_LEFT)),
                InputConfig(Input.RIGHT, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_RIGHT)),
            ),
            inputUnderConfiguration = null,
            onInputAssignedEvent = emptyFlow(),
            onInputClick = { },
            onClearInputClick = { },
            onCancelInputConfiguration = { },
            onBackClick = { },
        )
    }
}
