package com.stormsaturn.emulator.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.AlertDialog
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun RequestInitialFocus(focusRequester: FocusRequester) {
    LaunchedEffect(focusRequester) {
        repeat(12) {
            if (runCatching { focusRequester.requestFocus() }.isSuccess) {
                return@LaunchedEffect
            }
            delay(30)
        }
    }
}

@Composable
fun WatermelonSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = watermelon
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.green else colors.switchOff,
        animationSpec = tween(180),
        label = "switch_track",
    )
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 19.dp else 0.dp,
        animationSpec = tween(180),
        label = "switch_knob",
    )
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 25.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(trackColor)
            .let {
                if (onCheckedChange != null && enabled) {
                    it.clickable { onCheckedChange(!checked) }
                } else {
                    it
                }
            }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = knobOffset)
                .size(19.dp)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
fun WatermelonSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    Text(
        text = text.uppercase(),
        color = colors.text3,
        fontFamily = WatermelonMono,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = modifier.padding(start = 2.dp, top = 20.dp, bottom = 9.dp),
    )
}

@Composable
fun WatermelonCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = watermelon
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(15.dp)),
        content = content,
    )
}

@Composable
fun WatermelonRowSeparator() {
    val colors = watermelon
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

data class GamepadHint(val button: String?, val label: String)

@Composable
fun GamepadHintsFooter(
    hints: List<GamepadHint>,
    modifier: Modifier = Modifier,
    showTopBorder: Boolean = true,
) {
    val colors = watermelon
    Column(modifier = modifier.fillMaxWidth()) {
        if (showTopBorder) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            hints.forEach { hint ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hint.button == null) {
                        Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = null,
                            tint = colors.text3,
                            modifier = Modifier.size(15.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(17.dp)
                                .border(1.5.dp, colors.text3, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = hint.button,
                                color = colors.text3,
                                fontSize = 9.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        text = hint.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun UnifiedBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp? = null,
    iconSize: androidx.compose.ui.unit.Dp? = null,
) {
    val colors = watermelon
    val accentColor = Color(com.stormsaturn.emulator.ui.theme.AppThemeManager.getAccentColor())
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val resolvedSize = size ?: if (isLandscape) 38.dp else 42.dp
    val resolvedIconSize = iconSize ?: if (isLandscape) 19.dp else 20.dp
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val borderWidth = if (isFocused) 2.5.dp else if (isHovered) 2.dp else 1.5.dp
    val borderColor = if (isFocused) Color(0xFF00E5FF) else accentColor

    Box(
        modifier = modifier
            .size(resolvedSize)
            .clip(CircleShape)
            .background(colors.surface2)
            .border(borderWidth, borderColor, CircleShape)
            .hoverable(interactionSource)
            .focusable(interactionSource = interactionSource)
            .bouncingClickable(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = androidx.compose.ui.res.stringResource(com.stormsaturn.emulator.R.string.back),
            tint = colors.text,
            modifier = Modifier.size(resolvedIconSize),
        )
    }
}

fun Modifier.bouncingClickable(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    hapticType: HapticFeedbackType = HapticFeedbackType.TextHandleMove,
    onClick: () -> Unit,
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val currentInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by currentInteractionSource.collectIsPressedAsState()
    val isFocused by currentInteractionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else if (isFocused) 1.02f else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMedium,
            dampingRatio = Spring.DampingRatioMediumBouncy
        ),
        label = "bouncing_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = currentInteractionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                haptic.performHapticFeedback(hapticType)
                onClick()
            }
        )
}

fun settingsCategoryAccent(icon: ImageVector): Color = when (icon) {
    Icons.Filled.Memory, Icons.Filled.Speed -> Color(0xFF3B82F6)
    Icons.Filled.Videocam, Icons.Filled.Tv, Icons.Filled.GridView, Icons.Filled.Visibility,
    Icons.Filled.AspectRatio, Icons.Filled.Image, Icons.Filled.AutoFixHigh, Icons.Filled.AutoAwesome -> Color(0xFF06B6D4)
    Icons.Filled.GraphicEq, Icons.Filled.VolumeUp -> Color(0xFFA855F7)
    Icons.Filled.Gamepad, Icons.Filled.Devices, Icons.Filled.SportsEsports -> Color(0xFF10B981)
    Icons.Filled.EmojiEvents -> Color(0xFFF59E0B)
    Icons.Filled.Cable, Icons.Filled.Wifi -> Color(0xFF6366F1)
    Icons.Filled.Folder, Icons.Filled.CreateNewFolder, Icons.Filled.Storage -> Color(0xFFF97316)
    Icons.Filled.Description, Icons.Filled.Save -> Color(0xFF14B8A6)
    Icons.Filled.Settings, Icons.Filled.Palette, Icons.Filled.Language, Icons.Filled.Restore,
    Icons.Filled.Translate, Icons.Filled.GTranslate, Icons.Filled.Tune -> Color(0xFFEC4899)
    Icons.Filled.Info, Icons.Filled.Refresh, Icons.Filled.ContentCopy, Icons.Filled.LibraryBooks,
    Icons.Filled.SystemUpdate -> Color(0xFF38BDF8)
    else -> Color(0xFF38BDF8)
}

fun settingsPreferenceKeyAccent(key: String?): Color? {
    val k = key?.lowercase().orEmpty()
    if (k.isEmpty()) return null
    return when {
        k == "settings_home_system" || "firmware" in k || "bios" in k || "cpu" in k || "jit" in k || "arm" in k || "overclock" in k || "speed" in k -> Color(0xFF3B82F6)
        k == "settings_home_video" || "video" in k || "shader" in k || "renderer" in k || "display" in k || "screen" in k || "fsr" in k -> Color(0xFF06B6D4)
        k == "settings_home_audio" || "audio" in k || "sound" in k || "volume" in k || "mic" in k -> Color(0xFFA855F7)
        k == "settings_home_input" || "input" in k || "gamepad" in k || "touch" in k || "haptic" in k -> Color(0xFF10B981)
        k == "settings_home_retroachievements" || "retro" in k || "achievement" in k || k.startsWith("ra_") -> Color(0xFFF59E0B)
        k == "settings_home_multiplayer" || "multiplayer" in k || "netplay" in k || "wfc" in k || "wifi" in k || "dns" in k -> Color(0xFF6366F1)
        k == "settings_home_roms" || "rom" in k || "dir" in k || "folder" in k || "storage" in k -> Color(0xFFF97316)
        k == "settings_home_save_files" || k == "settings_home_saves" || "save" in k || "state" in k -> Color(0xFF14B8A6)
        k == "settings_home_general" || k == "settings_home_translator" || k == "settings_home_cheats" ||
            "general" in k || "theme" in k || "palette" in k || "accent" in k || "lang" in k || "translator" in k || "cheat" in k || "rewind" in k -> Color(0xFFEC4899)
        k == "settings_home_about" || "about" in k || "info" in k || "update" in k -> Color(0xFF38BDF8)
        else -> null
    }
}

@Composable
fun StormSettingsIconBadge(
    icon: ImageVector,
    accent: Color = settingsCategoryAccent(icon),
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    val badgeShape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(badgeShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.28f),
                        accent.copy(alpha = 0.14f),
                    )
                )
            )
            .border(1.dp, accent.copy(alpha = 0.45f), badgeShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun StormBottomBackBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.bg)
            .padding(vertical = if (isLandscape) 4.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        UnifiedBackButton(onClick = onBack)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun stormTopSystemBarInsets(): WindowInsets =
    WindowInsets.statusBarsIgnoringVisibility
        .union(WindowInsets.statusBars)
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Top))

@Composable
fun stormBottomSystemBarInsets(): WindowInsets =
    WindowInsets.navigationBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom))

@Composable
fun stormHorizontalSafeInsets(): WindowInsets =
    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)

@Composable
fun stormAllSystemBarsInsets(): WindowInsets =
    stormTopSystemBarInsets()
        .union(stormBottomSystemBarInsets())
        .union(stormHorizontalSafeInsets())

fun Modifier.stormTopSystemBarPadding(): Modifier = composed {
    this.windowInsetsPadding(stormTopSystemBarInsets())
}

fun Modifier.stormBottomSystemBarPadding(): Modifier = composed {
    this.windowInsetsPadding(stormBottomSystemBarInsets())
}

fun Modifier.stormHorizontalSafePadding(): Modifier = composed {
    this.windowInsetsPadding(stormHorizontalSafeInsets())
}

fun Modifier.stormAllSystemBarsPadding(): Modifier = composed {
    this.windowInsetsPadding(stormAllSystemBarsInsets())
}

@Composable
fun StormHintTrigger(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    tint: Color = watermelon.text3,
    iconSize: Dp = 17.dp,
) {
    val colors = watermelon
    var showDialog by remember { mutableStateOf(false) }
    val interactionSource = remember(title) { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(interactionSource = interactionSource, indication = LocalIndication.current) {
                showDialog = true
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = title,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
    if (showDialog) {
        StormModalDialog(
            onDismissRequest = { showDialog = false },
            backgroundColor = colors.surface2,
            contentColor = colors.text,
            title = {
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            },
            text = {
                Text(
                    text = message,
                    color = colors.text2,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(
                        text = stringResource(R.string.ok),
                        color = colors.green,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
        )
    }
}

fun Modifier.stormTvFocusRing(
    interactionSource: MutableInteractionSource,
    shape: Shape = RoundedCornerShape(12.dp),
    focusBorderColor: Color = Color(0xFF00E5FF),
    hoverBorderColor: Color = Color(0x6600E5FF),
    focusScale: Float = 1.02f,
    focusBorderWidth: Dp = 2.dp,
    hoverBorderWidth: Dp = 1.2.dp,
): Modifier = composed {
    val focused by interactionSource.collectIsFocusedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) focusScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "storm_tv_focus_scale",
    )
    val base = this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
    when {
        focused -> base.border(focusBorderWidth, focusBorderColor, shape)
        hovered -> base.border(hoverBorderWidth, hoverBorderColor, shape)
        else -> base
    }
}

@Composable
fun StormDsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    WatermelonSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun StormDsPreferenceCategory(
    title: String,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    Text(
        text = title.uppercase(),
        color = colors.green,
        fontFamily = SpaceGrotesk,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.0.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun StormDsPreferenceCard(
    title: String,
    summary: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
    horizontalPadding: Dp = 16.dp,
    hintTitle: String? = null,
    hintMessage: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(13.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val bgColor = if (isFocused || isPressed) colors.surface3 else colors.surface2
    val contentAlpha = if (enabled) 1f else 0.42f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clip(shape)
                .background(bgColor)
                .border(1.dp, colors.line, shape)
                .stormTvFocusRing(interactionSource, shape = shape)
                .let { base ->
                    if (onClick != null) {
                        base.clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            enabled = enabled,
                            onClick = onClick,
                        )
                    } else {
                        base
                    }
                }
                .padding(start = 15.dp, end = 12.dp, top = 11.dp, bottom = 11.dp)
                .alpha(contentAlpha),
        ) {
            if (icon != null) {
                StormSettingsIconBadge(
                    icon = icon,
                    accent = iconTint ?: settingsCategoryAccent(icon),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        color = colors.text2,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            if (!hintMessage.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                StormHintTrigger(title = hintTitle ?: title, message = hintMessage)
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
    }
}

@Composable
fun StormDsSwitchPreferenceCard(
    title: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
    horizontalPadding: Dp = 16.dp,
    hintTitle: String? = null,
    hintMessage: String? = null,
) {
    StormDsPreferenceCard(
        title = title,
        summary = summary,
        icon = icon,
        iconTint = iconTint,
        enabled = enabled,
        horizontalPadding = horizontalPadding,
        hintTitle = hintTitle,
        hintMessage = hintMessage,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            StormDsSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        },
    )
}

@Composable
fun StormDsSeekBarPreferenceCard(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: (Float) -> Unit,
    formatValue: (Float) -> String = { it.toInt().toString() },
    steps: Int = 0,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    horizontalPadding: Dp = 16.dp,
    summary: String? = null,
    hintTitle: String? = null,
    hintMessage: String? = null,
) {
    val colors = watermelon
    var showDialog by remember { mutableStateOf(false) }
    var inlineSliderValue by remember(value) {
        mutableFloatStateOf(value.coerceIn(valueRange.start, valueRange.endInclusive))
    }
    val shape = RoundedCornerShape(13.dp)
    val contentAlpha = if (enabled) 1f else 0.42f
    val headerSrc = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line, shape)
                .stormTvFocusRing(headerSrc, shape = shape)
                .padding(start = 15.dp, end = 12.dp, top = 11.dp, bottom = 9.dp)
                .alpha(contentAlpha),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = headerSrc,
                        indication = LocalIndication.current,
                        enabled = enabled,
                    ) { showDialog = true },
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!summary.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = summary,
                            color = colors.text2,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                if (!hintMessage.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    StormHintTrigger(title = hintTitle ?: title, message = hintMessage)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            ) {
                Slider(
                    value = inlineSliderValue,
                    onValueChange = { inlineSliderValue = it },
                    onValueChangeFinished = {
                        if (enabled) onValueChangeFinished(inlineSliderValue)
                    },
                    valueRange = valueRange,
                    steps = steps,
                    enabled = enabled,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.green,
                        activeTrackColor = colors.green,
                        inactiveTrackColor = colors.switchOff,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = formatValue(inlineSliderValue),
                    color = colors.text2,
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }

    if (showDialog) {
        var sliderValue by remember(value) {
            mutableFloatStateOf(value.coerceIn(valueRange.start, valueRange.endInclusive))
        }
        val onAccentColor = if (colors.green.luminance() > 0.5f) Color(0xFF0A0A0F) else Color.White
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1f)
        val stepDelta = if (steps > 0) span / (steps + 1).toFloat() else (span / 20f).coerceAtLeast(1f)
        StormModalDialog(
            onDismissRequest = { showDialog = false },
            backgroundColor = colors.surface2,
            contentColor = colors.text,
            title = {
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (valueText.isNotBlank()) {
                        Text(text = valueText, color = colors.text2, fontSize = 12.sp)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface3)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .clickable { sliderValue = (sliderValue - stepDelta).coerceIn(valueRange.start, valueRange.endInclusive) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("-", color = colors.text, fontFamily = SpaceGrotesk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = formatValue(sliderValue),
                            color = colors.green,
                            fontFamily = SpaceGrotesk,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(min = 72.dp),
                        )
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface3)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .clickable { sliderValue = (sliderValue + stepDelta).coerceIn(valueRange.start, valueRange.endInclusive) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+", color = colors.text, fontFamily = SpaceGrotesk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Slider(
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = valueRange,
                        steps = steps,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.green,
                            activeTrackColor = colors.green,
                            inactiveTrackColor = colors.line,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        inlineSliderValue = sliderValue
                        onValueChangeFinished(sliderValue)
                        showDialog = false
                    },
                ) {
                    Text(
                        text = stringResource(R.string.ok),
                        color = if (colors.green.luminance() > 0.2f) colors.green else onAccentColor,
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(text = stringResource(R.string.cancel), color = colors.text2)
                }
            },
        )
    }
}
