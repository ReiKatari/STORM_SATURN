package com.stormsaturn.emulator.ui.settings.dialogs

import android.app.Dialog
import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Checkbox
import androidx.compose.material.CheckboxDefaults
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.common.StormSettingsIconBadge
import com.stormsaturn.emulator.ui.common.StormTvCalibrationFullscreenDialog
import com.stormsaturn.emulator.ui.common.TvCalibrationMode
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.installImmersiveGuard
import com.stormsaturn.emulator.extensions.showImmersive
import com.stormsaturn.emulator.ui.theme.LocalWatermelonColors
import com.stormsaturn.emulator.ui.theme.StormTheme
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding

fun showSettingsComposeDialog(
    context: Context,
    onDismiss: (() -> Unit)? = null,
    fullScreen: Boolean = false,
    content: @Composable (dismiss: () -> Unit) -> Unit
): Dialog {
    val dialog = ComponentDialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.window?.apply {
        setBackgroundDrawable(ColorDrawable(if (fullScreen) AndroidColor.BLACK else AndroidColor.TRANSPARENT))
        setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        installImmersiveGuard()
    }

    val lifecycleOwner = context as? LifecycleOwner
    val lifecycleObserver = if (lifecycleOwner != null) {
        object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
            }
        }.also { lifecycleOwner.lifecycle.addObserver(it) }
    } else {
        null
    }
    dialog.setOnDismissListener {
        if (lifecycleOwner != null && lifecycleObserver != null) {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
        onDismiss?.invoke()
    }

    val composeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        setContent {
            StormTheme {
                content { dialog.dismiss() }
            }
        }
    }

    dialog.setContentView(composeView)
    dialog.showImmersive()
    dialog.window?.installImmersiveGuard()
    return dialog
}

@Composable
fun SettingsDialogScaffold(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Tune,
    onDismiss: () -> Unit,
    fullScreen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp

    if (fullScreen) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = if (isLandscape) 8.dp else 12.dp,
                            bottom = if (isLandscape) 8.dp else 10.dp,
                        ),
                ) {
                    StormSettingsIconBadge(icon = icon, size = 36.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold,
                            softWrap = true,
                        )
                        if (subtitle != null) {
                            Spacer(Modifier.height(if (isLandscape) 2.dp else 4.dp))
                            Text(
                                text = subtitle,
                                color = colors.text2,
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                softWrap = true,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.line)
                )

                content()
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.line)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg)
                    .padding(vertical = if (isLandscape) 4.dp else 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                com.stormsaturn.emulator.ui.common.UnifiedBackButton(
                    onClick = onDismiss,
                )
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .imePadding(),
            contentAlignment = if (isLandscape) Alignment.Center else Alignment.BottomCenter,
        ) {
            val maxPanelHeight = if (isLandscape) maxHeight else maxHeight * 0.85f
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .then(if (isLandscape) Modifier.fillMaxHeight().padding(vertical = 4.dp) else Modifier.padding(bottom = 6.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { /* consume inner clicks */ },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            // Main Panel Card (Header + Content)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isLandscape) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f, fill = false).heightIn(max = maxPanelHeight))
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = if (isLandscape) 4.dp else 12.dp,
                        bottom = if (isLandscape) 4.dp else 6.dp,
                    )
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.2.dp, colors.line, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = if (isLandscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                    // Header Bar
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = if (isLandscape) 10.dp else 14.dp,
                                bottom = if (isLandscape) 8.dp else 12.dp,
                            ),
                    ) {
                        StormSettingsIconBadge(icon = icon, size = 36.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 16.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                softWrap = true,
                            )
                            if (subtitle != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = subtitle,
                                    color = colors.text2,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    softWrap = true,
                                )
                            }
                        }
                    }

                    // Divider
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.line)
                    )

                    // Body
                    content()
                }
            }

            // Unified Bottom Circular Back Arrow
            com.stormsaturn.emulator.ui.common.UnifiedBackButton(
                onClick = onDismiss,
            )
        }
        }
    }
}

@Composable
fun SettingsChoiceDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Tune,
    options: List<CharSequence>,
    values: List<CharSequence>,
    selectedValue: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    fullScreen: Boolean = false,
) {
    val colors = LocalWatermelonColors.current

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
        fullScreen = fullScreen,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            options.forEachIndexed { index, option ->
                // Skip entries without a matching value so a label is never saved as the value
                val optVal = values.getOrNull(index)?.toString() ?: return@forEachIndexed
                val isSelected = optVal == selectedValue
                val shape = RoundedCornerShape(12.dp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(shape)
                        .background(if (isSelected) colors.greenDim else colors.surface2)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) colors.green.copy(alpha = 0.75f) else colors.line,
                            shape = shape,
                        )
                        .clickable {
                            onSelect(optVal)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = option.toString(),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        softWrap = true,
                        modifier = Modifier.weight(1f),
                    )

                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsEditTextDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Edit,
    currentText: String,
    isPassword: Boolean = false,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var textValue by remember { mutableStateOf(currentText) }

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.2.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                BasicTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    textStyle = TextStyle(
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    cursorBrush = SolidColor(colors.green),
                    singleLine = true,
                    visualTransformation = if (isPassword) {
                        androidx.compose.ui.text.input.PasswordVisualTransformation()
                    } else {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    },
                    keyboardOptions = if (isPassword) {
                        androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                        )
                    } else {
                        androidx.compose.foundation.text.KeyboardOptions.Default
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.green)
                    .clickable {
                        onConfirm(textValue)
                        onDismiss()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ok),
                    color = colors.bg,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun SettingsMultiChoiceDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Checklist,
    options: List<CharSequence>,
    values: List<CharSequence>,
    selectedValues: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val currentSelected = remember { mutableStateMapOf<String, Boolean>().apply {
        values.forEach { v -> this[v.toString()] = v.toString() in selectedValues }
    } }

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            options.forEachIndexed { index, option ->
                // Skip entries without a matching value so a label is never saved as the value
                val optVal = values.getOrNull(index)?.toString() ?: return@forEachIndexed
                val isChecked = currentSelected[optVal] == true
                val shape = RoundedCornerShape(12.dp)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(shape)
                        .background(if (isChecked) colors.greenDim else colors.surface2)
                        .border(
                            width = if (isChecked) 1.5.dp else 1.dp,
                            color = if (isChecked) colors.green.copy(alpha = 0.75f) else colors.line,
                            shape = shape,
                        )
                        .clickable {
                            currentSelected[optVal] = !isChecked
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { currentSelected[optVal] = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = colors.green,
                            uncheckedColor = colors.text3,
                            checkmarkColor = colors.bg,
                        ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = option.toString(),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (isChecked) FontWeight.Bold else FontWeight.Medium,
                        softWrap = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.green)
                    .clickable {
                        val result = currentSelected.filter { it.value }.keys.toSet()
                        onConfirm(result)
                        onDismiss()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ok),
                    color = colors.bg,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun SettingsSeekBarDialogContent(
    title: String,
    subtitle: String? = null,
    icon: ImageVector = Icons.Filled.Tune,
    currentValue: Int,
    minValue: Int,
    maxValue: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var sliderValue by remember { mutableFloatStateOf(currentValue.toFloat()) }

    SettingsDialogScaffold(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = sliderValue.toInt().toString(),
                color = colors.green,
                fontFamily = SpaceGrotesk,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )

            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                valueRange = minValue.toFloat()..maxValue.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = colors.green,
                    activeTrackColor = colors.green,
                    inactiveTrackColor = colors.line,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.green)
                    .clickable {
                        onConfirm(sliderValue.toInt())
                        onDismiss()
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ok),
                    color = colors.bg,
                    fontFamily = SpaceGrotesk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

fun showSettingsRewindDialog(context: Context, onUpdated: (() -> Unit)? = null): Dialog {
    return showSettingsComposeDialog(context = context, onDismiss = onUpdated) { dismiss ->
        SettingsRewindDialogContent(
            context = context,
            onDismiss = dismiss,
        )
    }
}

@Composable
fun SettingsRewindDialogContent(
    context: Context,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val sharedPreferences = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }

    var isRewindEnabled by remember {
        mutableStateOf(sharedPreferences.getBoolean("enable_rewind", true))
    }
    var rewindPeriod by remember {
        mutableIntStateOf(sharedPreferences.getInt("rewind_period", 5).coerceIn(1, 60))
    }
    var rewindWindow by remember {
        val rawWindow = sharedPreferences.getInt("rewind_window", 60)
        val normalized = if (rawWindow in 1..9) rawWindow * 10 else rawWindow
        mutableIntStateOf(normalized.coerceIn(10, 300))
    }
    var rewindSpeed by remember {
        val raw = runCatching { sharedPreferences.getString("rewind_speed_multiplier", null)?.toFloatOrNull() }.getOrNull()
            ?: runCatching { sharedPreferences.getFloat("rewind_speed_multiplier", 1.0f) }.getOrNull()
            ?: 1.0f
        mutableFloatStateOf(raw.coerceIn(0.5f, 4.0f))
    }

    val maxStates = (rewindWindow / rewindPeriod).coerceAtLeast(1)
    val approxMemoryMb = maxStates * 20

    SettingsDialogScaffold(
        title = stringResource(R.string.rewind_dialog_title),
        subtitle = stringResource(R.string.rewind_dialog_subtitle),
        icon = Icons.Filled.Schedule,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Enable Rewind Card
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, if (isRewindEnabled) colors.green else colors.line, RoundedCornerShape(12.dp))
                    .clickable {
                        isRewindEnabled = !isRewindEnabled
                        sharedPreferences.edit().putBoolean("enable_rewind", isRewindEnabled).apply()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.rewind_enable_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isRewindEnabled) stringResource(R.string.rewind_status_enabled) else stringResource(R.string.rewind_status_disabled),
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 10.sp,
                    )
                }
                Checkbox(
                    checked = isRewindEnabled,
                    onCheckedChange = {
                        isRewindEnabled = it
                        sharedPreferences.edit().putBoolean("enable_rewind", isRewindEnabled).apply()
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.green,
                        uncheckedColor = colors.text3,
                        checkmarkColor = colors.bg,
                    ),
                )
            }

            if (isRewindEnabled) {
                // Rewind Period (Save Interval) Slider Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.rewind_save_interval),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(R.string.seconds_short, rewindPeriod),
                            color = colors.green,
                            fontFamily = WatermelonMono,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = rewindPeriod.toFloat(),
                        onValueChange = {
                            rewindPeriod = it.toInt()
                            sharedPreferences.edit().putInt("rewind_period", rewindPeriod).apply()
                        },
                        valueRange = 1f..60f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.green,
                            activeTrackColor = colors.green,
                            inactiveTrackColor = colors.line,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Rewind Window (Buffer Length) Slider Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.rewind_history_depth),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = stringResource(R.string.seconds_short, rewindWindow),
                            color = colors.green,
                            fontFamily = WatermelonMono,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = rewindWindow.toFloat(),
                        onValueChange = {
                            val snapped = (((it.toInt() + 5) / 10) * 10).coerceIn(10, 300)
                            rewindWindow = snapped
                            sharedPreferences.edit().putInt("rewind_window", rewindWindow).apply()
                        },
                        valueRange = 10f..300f,
                        steps = 28,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.green,
                            activeTrackColor = colors.green,
                            inactiveTrackColor = colors.line,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Rewind Speed Multiplier Selector Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.rewind_speed_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "${if (rewindSpeed % 1f == 0f) rewindSpeed.toInt().toString() else rewindSpeed.toString()}x",
                            color = colors.green,
                            fontFamily = WatermelonMono,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val speeds = listOf(0.5f to "0.5x", 1.0f to "1x", 1.5f to "1.5x", 2.0f to "2x", 3.0f to "3x", 4.0f to "4x")
                        speeds.forEach { (spd, label) ->
                            val selected = kotlin.math.abs(rewindSpeed - spd) < 0.08f
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colors.green else colors.bg)
                                    .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(8.dp))
                                    .clickable {
                                        rewindSpeed = spd
                                        sharedPreferences.edit().putString("rewind_speed_multiplier", spd.toString()).apply()
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) colors.bg else colors.text2,
                                    fontFamily = WatermelonMono,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                // Memory Info Card
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2.copy(alpha = 0.6f))
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = colors.text3,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.rewind_memory_estimate, approxMemoryMb, maxStates),
                        color = colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsRetroAchievementsLoginDialogContent(
    existingUsername: String?,
    onLogin: (username: String, password: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var username by rememberSaveable { mutableStateOf(existingUsername.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    SettingsDialogScaffold(
        title = stringResource(R.string.login_with_retro_achievements),
        subtitle = stringResource(R.string.retroachievements_login_summary),
        icon = Icons.Filled.EmojiEvents,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Username Field
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.username),
                    color = colors.text2,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(
                            width = 1.2.dp,
                            color = if (username.isNotEmpty()) colors.green.copy(alpha = 0.65f) else colors.line,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (username.isEmpty()) {
                            Text(
                                text = stringResource(R.string.username),
                                color = colors.text3,
                                fontFamily = SpaceGrotesk,
                                fontSize = 14.5.sp,
                            )
                        }
                        BasicTextField(
                            value = username,
                            onValueChange = { username = it },
                            textStyle = TextStyle(
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(colors.green),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Password Field
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.password),
                    color = colors.text2,
                    fontFamily = SpaceGrotesk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(
                            width = 1.2.dp,
                            color = if (password.isNotEmpty()) colors.green.copy(alpha = 0.65f) else colors.line,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (password.isEmpty()) {
                            Text(
                                text = stringResource(R.string.password),
                                color = colors.text3,
                                fontFamily = SpaceGrotesk,
                                fontSize = 14.5.sp,
                            )
                        }
                        BasicTextField(
                            value = password,
                            onValueChange = { password = it },
                            textStyle = TextStyle(
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(colors.green),
                            singleLine = true,
                            visualTransformation = if (passwordVisible) {
                                androidx.compose.ui.text.input.VisualTransformation.None
                            } else {
                                androidx.compose.ui.text.input.PasswordVisualTransformation()
                            },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = null,
                        tint = colors.text3,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { passwordVisible = !passwordVisible },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                        .clickable { onDismiss() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.green)
                        .clickable {
                            onLogin(username.trim(), password)
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.login),
                        color = colors.bg,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsConfirmDialogContent(
    title: String,
    message: String,
    confirmText: String,
    cancelText: String? = null,
    icon: ImageVector = Icons.Filled.EmojiEvents,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onCancel: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val actionColor = if (isDestructive) colors.red else colors.green

    SettingsDialogScaffold(
        title = title,
        icon = icon,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = message,
                color = colors.text2,
                fontFamily = SpaceGrotesk,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (cancelText != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                            .clickable {
                                onCancel?.invoke()
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = cancelText,
                            color = colors.text2,
                            fontFamily = SpaceGrotesk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(actionColor)
                        .clickable {
                            onConfirm()
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = confirmText,
                        color = if (isDestructive) Color.White else colors.bg,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

fun showUnifiedSkinBezelDialog(context: Context, onDismiss: (() -> Unit)? = null): Dialog {
    return showSettingsComposeDialog(context = context, onDismiss = onDismiss) { dismiss ->
        UnifiedSkinBezelDialog(onDismiss = dismiss)
    }
}

@Composable
fun UnifiedSkinBezelDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = LocalWatermelonColors.current
    val prefs = remember(context) { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }

    var autoOrient by remember { mutableStateOf(prefs.getBoolean("auto_skin_bezel_orientation", false)) }
    var skinEnabled by remember { mutableStateOf(prefs.getBoolean("console_skin_enabled", false)) }
    var skinStyle by remember { mutableStateOf(prefs.getString("console_skin_theme", "aurora_auto_theme") ?: "aurora_auto_theme") }
    var bezelEnabled by remember { mutableStateOf(prefs.getBoolean("image_bezel_enabled", false)) }
    var bezelStyle by remember { mutableStateOf(prefs.getString("image_bezel_id", "hardware_art") ?: "hardware_art") }

    val skinEntries = stringArrayResource(R.array.console_skin_entries_v792)
    val skinValues = stringArrayResource(R.array.console_skin_values_v792)
    val bezelOptions = remember(context) {
        listOf(
            "hardware_art" to context.getString(R.string.saturn_bezel_style_hardware_art),
            "classic_cartridge" to context.getString(R.string.saturn_bezel_style_classic_cartridge),
            "super_border" to context.getString(R.string.saturn_bezel_style_super_border),
            "cyber_arcade" to context.getString(R.string.saturn_bezel_style_cyber_arcade),
            "museum_dark" to context.getString(R.string.saturn_bezel_style_museum_dark),
            "retro_magazine" to context.getString(R.string.saturn_bezel_style_retro_magazine),
        )
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.skin_bezel_unified_title),
        subtitle = stringResource(R.string.skin_bezel_unified_desc),
        icon = Icons.Filled.Palette,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .clickable {
                        val next = !autoOrient
                        autoOrient = next
                        if (!next) {
                            skinEnabled = false
                            bezelEnabled = false
                            prefs.edit()
                                .putBoolean("auto_skin_bezel_orientation", false)
                                .putBoolean("console_skin_enabled", false)
                                .putBoolean("video_console_skin_enabled", false)
                                .putBoolean("image_bezel_enabled", false)
                                .putBoolean("video_bezel_enabled", false)
                                .apply()
                        } else {
                            skinEnabled = true
                            bezelEnabled = true
                            prefs.edit()
                                .putBoolean("auto_skin_bezel_orientation", true)
                                .putBoolean("console_skin_enabled", true)
                                .putBoolean("video_console_skin_enabled", true)
                                .putBoolean("image_bezel_enabled", true)
                                .putBoolean("video_bezel_enabled", true)
                                .apply()
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.auto_skin_bezel_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.skin_bezel_auto_cascade_hint),
                        color = colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.sp,
                    )
                }
                Switch(
                    checked = autoOrient,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(checkedThumbColor = colors.green, checkedTrackColor = colors.greenDim),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !skinEnabled
                            skinEnabled = next
                            if (next && !autoOrient && bezelEnabled) {
                                bezelEnabled = false
                                prefs.edit().putBoolean("image_bezel_enabled", false).putBoolean("video_bezel_enabled", false).apply()
                            }
                            prefs.edit().putBoolean("console_skin_enabled", next).putBoolean("video_console_skin_enabled", next).apply()
                        },
                ) {
                    Text(
                        text = stringResource(R.string.saturn_skin_enable_3d),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = skinEnabled,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.green, checkedTrackColor = colors.greenDim),
                    )
                }
                if (skinEnabled) {
                    skinValues.forEachIndexed { idx, valueKey ->
                        val label = skinEntries.getOrNull(idx) ?: valueKey
                        val selected = skinStyle == valueKey
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) colors.greenDim else colors.bg)
                                .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(9.dp))
                                .clickable {
                                    skinStyle = valueKey
                                    prefs.edit().putString("console_skin_theme", valueKey).apply()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (selected) colors.green else colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !bezelEnabled
                            bezelEnabled = next
                            if (next && !autoOrient && skinEnabled) {
                                skinEnabled = false
                                prefs.edit().putBoolean("console_skin_enabled", false).putBoolean("video_console_skin_enabled", false).apply()
                            }
                            prefs.edit().putBoolean("image_bezel_enabled", next).putBoolean("video_bezel_enabled", next).apply()
                        },
                ) {
                    Text(
                        text = stringResource(R.string.saturn_image_bezel_enable),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = bezelEnabled,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.green, checkedTrackColor = colors.greenDim),
                    )
                }
                if (bezelEnabled) {
                    bezelOptions.forEach { (valueKey, label) ->
                        val selected = bezelStyle == valueKey
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) colors.greenDim else colors.bg)
                                .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(9.dp))
                                .clickable {
                                    bezelStyle = valueKey
                                    prefs.edit().putString("image_bezel_id", valueKey).apply()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (selected) colors.green else colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

fun showTvCalibrationDialog(context: Context, onDismiss: (() -> Unit)? = null): Dialog {
    return showSettingsComposeDialog(context = context, onDismiss = onDismiss, fullScreen = true) { dismiss ->
        val prefs = remember(context) { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
        val initMode = remember {
            val saved = TvCalibrationMode.fromId(prefs.getString("tv_calibration_mode", TvCalibrationMode.WHITE_SNOW.id))
            if (saved == TvCalibrationMode.OFF) TvCalibrationMode.WHITE_SNOW else saved
        }
        val initBg = remember { prefs.getBoolean("tv_calibration_background", false) }
        var lastMode by remember { mutableStateOf(initMode) }
        StormTvCalibrationFullscreenDialog(
            initialMode = initMode,
            backgroundEnabled = initBg,
            onSelectMode = { mode ->
                lastMode = mode
                prefs.edit().putString("tv_calibration_mode", mode.id).commit()
            },
            onToggleBackground = { bg ->
                val editor = prefs.edit().putBoolean("tv_calibration_background", bg)
                if (bg) {
                    editor.putString("tv_calibration_mode", lastMode.id)
                }
                editor.commit()
            },
            onDismiss = dismiss,
            titleText = stringResource(R.string.tv_calibration_title),
            backgroundToggleLabel = stringResource(R.string.tv_calibration_bg_toggle),
            hudHintText = stringResource(R.string.tv_calibration_hud_hint),
            closeLabel = stringResource(R.string.close),
        )
    }
}
