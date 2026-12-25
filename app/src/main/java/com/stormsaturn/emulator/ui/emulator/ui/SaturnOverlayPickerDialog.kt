package com.stormsaturn.emulator.ui.emulator.ui

import android.app.Dialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.input.LeftControlMode
import com.stormsaturn.emulator.ui.common.WatermelonSwitch
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsDialogScaffold
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.theme.LocalWatermelonColors
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono

object SaturnOverlayPickerDialog {
    fun show(
        context: Context,
        isArcadeSystem: Boolean,
        onModeSelected: ((LeftControlMode) -> Unit)? = null,
        onOpenButtonTheme: (() -> Unit)? = null,
    ): Dialog {
        return showSettingsComposeDialog(context, fullScreen = true) { dismiss ->
            SaturnOverlayPickerContent(
                isArcadeSystem = isArcadeSystem,
                onModeSelected = onModeSelected,
                onOpenButtonTheme = onOpenButtonTheme,
                onDismiss = dismiss,
            )
        }
    }
}

@Composable
internal fun SaturnOverlayPickerContent(
    isArcadeSystem: Boolean,
    onModeSelected: ((LeftControlMode) -> Unit)?,
    onOpenButtonTheme: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalWatermelonColors.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }

    val allowedModes = remember(isArcadeSystem) { LeftControlMode.allowedModes(isArcadeSystem) }
    var selectedMode by remember(isArcadeSystem) {
        val raw = prefs.getInt(
            LeftControlMode.PREF_KEY,
            if (prefs.getBoolean("pref_touch_dpad_stick_mode", false)) 1 else 0,
        )
        mutableStateOf(LeftControlMode.normalize(LeftControlMode.fromPrefValue(raw), isArcadeSystem))
    }
    var autoHideOnGamepad by remember {
        mutableStateOf(prefs.getBoolean("input_hide_touch_on_gamepad", true))
    }
    var keepHotkeysOnGamepad by remember {
        mutableStateOf(prefs.getBoolean("input_keep_hotkeys_on_gamepad", true))
    }
    var opacityPct by remember {
        mutableIntStateOf(prefs.getInt("input_opacity", 75).coerceIn(15, 100))
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.saturn_overlay_picker_title),
        subtitle = stringResource(R.string.saturn_overlay_picker_subtitle),
        icon = Icons.Filled.Gamepad,
        onDismiss = onDismiss,
        fullScreen = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.saturn_left_control_mode_title).uppercase(),
                color = colors.text3,
                fontFamily = WatermelonMono,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                allowedModes.forEach { mode ->
                    val active = mode == selectedMode
                    val (titleRes, descRes, icon) = modeMeta(mode, isArcadeSystem)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) colors.green.copy(alpha = 0.14f) else colors.surface2)
                            .border(
                                width = if (active) 2.dp else 1.dp,
                                color = if (active) colors.green else colors.line,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable {
                                selectedMode = mode
                                DpadStyle.write(
                                    prefs = prefs,
                                    style = DpadStyle.fromLeftControlMode(mode, isArcadeSystem),
                                    isArcadeSystem = isArcadeSystem,
                                )
                                onModeSelected?.invoke(mode)
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (active) colors.green else colors.text2,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(titleRes),
                            color = if (active) colors.green else colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            softWrap = true,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(descRes),
                            color = colors.text2,
                            fontFamily = SpaceGrotesk,
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            softWrap = true,
                        )
                        if (active) {
                            Spacer(Modifier.height(6.dp))
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = colors.green,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Auto-hide touch overlay on gamepad connect (Rule 24: default ON)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !autoHideOnGamepad
                            autoHideOnGamepad = next
                            prefs.edit().putBoolean("input_hide_touch_on_gamepad", next).apply()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = stringResource(R.string.input_hide_touch_on_gamepad_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.input_hide_touch_on_gamepad_summary),
                            color = colors.text2,
                            fontFamily = SpaceGrotesk,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        )
                    }
                    WatermelonSwitch(
                        checked = autoHideOnGamepad,
                        onCheckedChange = { next ->
                            autoHideOnGamepad = next
                            prefs.edit().putBoolean("input_hide_touch_on_gamepad", next).apply()
                        },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val next = !keepHotkeysOnGamepad
                            keepHotkeysOnGamepad = next
                            prefs.edit().putBoolean("input_keep_hotkeys_on_gamepad", next).apply()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = stringResource(R.string.input_keep_hotkeys_on_gamepad_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.input_keep_hotkeys_on_gamepad_summary),
                            color = colors.text2,
                            fontFamily = SpaceGrotesk,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        )
                    }
                    WatermelonSwitch(
                        checked = keepHotkeysOnGamepad,
                        onCheckedChange = { next ->
                            keepHotkeysOnGamepad = next
                            prefs.edit().putBoolean("input_keep_hotkeys_on_gamepad", next).apply()
                        },
                    )
                }
            }

            // Opacity slider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.soft_input_opacity),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "$opacityPct%",
                        color = colors.green,
                        fontFamily = WatermelonMono,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Slider(
                    value = opacityPct.toFloat(),
                    onValueChange = { raw ->
                        val v = raw.toInt().coerceIn(15, 100)
                        opacityPct = v
                        prefs.edit()
                            .putInt("input_opacity", v)
                            .putInt("soft_input_opacity", v)
                            .apply()
                    },
                    valueRange = 15f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.green,
                        activeTrackColor = colors.green,
                        inactiveTrackColor = colors.line,
                    ),
                )
            }

            if (onOpenButtonTheme != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                        .clickable { onOpenButtonTheme() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.Palette, contentDescription = null, tint = colors.green, modifier = Modifier.size(20.dp))
                    Text(
                        text = stringResource(R.string.button_color_theme_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun modeMeta(mode: LeftControlMode, isArcadeSystem: Boolean): Triple<Int, Int, ImageVector> {
    return when (mode) {
        LeftControlMode.DPAD_OR_LEVER -> if (isArcadeSystem) {
            Triple(
                R.string.saturn_left_mode_arcade_lever,
                R.string.saturn_left_mode_arcade_lever_desc,
                Icons.Filled.SportsEsports,
            )
        } else {
            Triple(
                R.string.saturn_left_mode_dpad,
                R.string.saturn_left_mode_dpad_desc,
                Icons.Filled.Gamepad,
            )
        }
        LeftControlMode.VIRTUAL_STICK -> Triple(
            R.string.saturn_left_mode_stick,
            R.string.saturn_left_mode_stick_desc,
            Icons.Filled.RadioButtonChecked,
        )
        LeftControlMode.FLOATING_STICK -> if (isArcadeSystem) {
            Triple(
                R.string.saturn_left_mode_floating_arcade,
                R.string.saturn_left_mode_floating_arcade_desc,
                Icons.Filled.TouchApp,
            )
        } else {
            Triple(
                R.string.saturn_left_mode_floating,
                R.string.saturn_left_mode_floating_desc,
                Icons.Filled.TouchApp,
            )
        }
    }
}
