package com.stormsaturn.emulator.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.ui.common.StormDsPreferenceCard
import com.stormsaturn.emulator.ui.common.StormDsPreferenceCategory
import com.stormsaturn.emulator.ui.common.StormDsSeekBarPreferenceCard
import com.stormsaturn.emulator.ui.common.StormDsSwitchPreferenceCard
import com.stormsaturn.emulator.ui.emulator.ui.DpadStyle
import com.stormsaturn.emulator.ui.emulator.ui.SaturnOverlayPickerDialog
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsChoiceDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsEditTextDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showButtonColorThemePickerDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showGamepadTesterDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showMlKitModelsManagerDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showSaturnBiosCartridgeDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsRewindDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showTranslatorApiTestDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showTvCalibrationDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showUnifiedSkinBezelDialog
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import kotlin.math.roundToInt

@Composable
private fun PrefSwitch(
    prefs: SharedPreferences,
    prefsRev: Int,
    key: String,
    titleRes: Int,
    summaryRes: Int? = null,
    defaultValue: Boolean = false,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onChanged: ((Boolean) -> Unit)? = null,
) {
    val checked = if (prefsRev >= 0) prefs.getBoolean(key, defaultValue) else defaultValue
    val summary = summaryRes?.let { stringResource(it) }
    StormDsSwitchPreferenceCard(
        title = stringResource(titleRes),
        summary = summary,
        checked = checked,
        onCheckedChange = { next ->
            prefs.edit().putBoolean(key, next).apply()
            onChanged?.invoke(next)
        },
        icon = icon,
        enabled = enabled,
        hintMessage = summary,
    )
}

@Composable
private fun PrefSeekBar(
    prefs: SharedPreferences,
    prefsRev: Int,
    key: String,
    titleRes: Int,
    defaultValue: Int,
    minVal: Int,
    maxVal: Int,
    unitSuffix: String = "%",
    summaryText: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onChanged: ((Int) -> Unit)? = null,
) {
    val cur = (if (prefsRev >= 0) prefs.getInt(key, defaultValue) else defaultValue).coerceIn(minVal, maxVal)
    StormDsSeekBarPreferenceCard(
        title = stringResource(titleRes),
        summary = summaryText,
        valueText = "$cur$unitSuffix",
        value = cur.toFloat(),
        valueRange = minVal.toFloat()..maxVal.toFloat(),
        formatValue = { "${it.roundToInt()}$unitSuffix" },
        onValueChangeFinished = { next ->
            val v = next.roundToInt().coerceIn(minVal, maxVal)
            prefs.edit().putInt(key, v).apply()
            onChanged?.invoke(v)
        },
        icon = icon,
        enabled = enabled,
        hintMessage = summaryText ?: "$minVal$unitSuffix .. $maxVal$unitSuffix",
    )
}

@Composable
private fun PrefList(
    prefs: SharedPreferences,
    prefsRev: Int,
    key: String,
    titleRes: Int,
    optionsRes: Int,
    valuesRes: Int,
    defaultValue: String,
    icon: ImageVector = Icons.Filled.Tune,
    enabled: Boolean = true,
    hintRes: Int? = null,
    onChanged: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val options = stringArrayResource(optionsRes)
    val values = stringArrayResource(valuesRes)
    val currentVal = if (prefsRev >= 0) prefs.getString(key, defaultValue) ?: defaultValue else defaultValue
    val selectedIdx = values.indexOfFirst { it.equals(currentVal, ignoreCase = true) }.coerceAtLeast(0)
    val currentLabel = options.getOrNull(selectedIdx) ?: currentVal
    val title = stringResource(titleRes)
    val hint = hintRes?.let { stringResource(it) } ?: currentLabel

    StormDsPreferenceCard(
        title = title,
        summary = currentLabel,
        icon = icon,
        enabled = enabled,
        hintMessage = hint,
        onClick = {
            showSettingsComposeDialog(context) { dismiss ->
                SettingsChoiceDialogContent(
                    title = title,
                    options = options.toList(),
                    values = values.toList(),
                    selectedValue = currentVal,
                    onSelect = { picked ->
                        prefs.edit().putString(key, picked).apply()
                        onChanged?.invoke(picked)
                        dismiss()
                    },
                    onDismiss = dismiss,
                )
            }
        },
    )
}

@Composable
private fun PrefEditText(
    prefs: SharedPreferences,
    prefsRev: Int,
    key: String,
    titleRes: Int,
    defaultValue: String = "",
    isPassword: Boolean = false,
    icon: ImageVector = Icons.Filled.Tune,
) {
    val context = LocalContext.current
    val cur = if (prefsRev >= 0) prefs.getString(key, defaultValue) ?: defaultValue else defaultValue
    val title = stringResource(titleRes)
    val masked = if (isPassword && cur.isNotEmpty()) "********" else cur
    StormDsPreferenceCard(
        title = title,
        summary = masked.ifBlank { "-" },
        icon = icon,
        hintMessage = title,
        onClick = {
            showSettingsComposeDialog(context) { dismiss ->
                SettingsEditTextDialogContent(
                    title = title,
                    currentText = cur,
                    isPassword = isPassword,
                    onConfirm = { next ->
                        prefs.edit().putString(key, next).apply()
                        dismiss()
                    },
                    onDismiss = dismiss,
                )
            }
        },
    )
}

@Composable
internal fun StormSettingsSystemPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    settingsRepository: SettingsRepository,
    onOpenMultiplayer: () -> Unit,
    onOpenBiosDirectoryPicker: () -> Unit,
) {
    val context = LocalContext.current
    StormDsPreferenceCategory(stringResource(R.string.storm_compiler_cat))
    StormDsPreferenceCard(
        title = stringResource(R.string.storm_unified_core_title),
        summary = stringResource(R.string.storm_unified_core_summary),
        icon = Icons.Filled.Memory,
        hintMessage = stringResource(R.string.storm_unified_core_summary),
    )
    PrefList(prefs, prefsRev, "saturn_exec_profile", R.string.storm_exec_profile_title, R.array.storm_execution_profile_options, R.array.storm_execution_profile_values, "auto", Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "storm_compiler_mode", R.string.storm_compiler_mode_title, R.array.storm_compiler_mode_options, R.array.storm_compiler_mode_values, "auto", Icons.Filled.Memory)
    PrefSeekBar(prefs, prefsRev, "storm_jit_cache_mb", R.string.storm_jit_cache_mb_title, 64, 16, 256, " MB", icon = Icons.Filled.Memory)
    PrefList(prefs, prefsRev, "performance_mode", R.string.storm_perf_mode_title, R.array.saturn_perf_mode_options, R.array.saturn_perf_mode_values, "auto", Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "saturn_sh2_overclock", R.string.saturn_sh2_overclock_title, R.array.saturn_sh2_overclock_options, R.array.saturn_sh2_overclock_values, "100", Icons.Filled.Speed)
    PrefSwitch(prefs, prefsRev, "saturn_threaded_vdp", R.string.saturn_threaded_vdp_title, R.string.saturn_threaded_vdp_summary, true, Icons.Filled.Memory)
    PrefSwitch(prefs, prefsRev, "saturn_threaded_scsp", R.string.saturn_threaded_scsp_title, R.string.saturn_threaded_scsp_summary, true, Icons.Filled.GraphicEq)
    PrefSwitch(prefs, prefsRev, "saturn_rbg_compute", R.string.storm_rbg_compute_title, R.string.storm_rbg_compute_summary, true, Icons.Filled.Videocam)
    PrefSwitch(prefs, prefsRev, "saturn_fast_cd", R.string.storm_fast_cd_title, R.string.storm_fast_cd_summary, false, Icons.Filled.Speed)

    StormDsPreferenceCategory(stringResource(R.string.saturn_hardware_cat))
    PrefList(prefs, prefsRev, "saturn_console_model", R.string.saturn_console_model_title, R.array.saturn_console_model_options, R.array.saturn_console_model_values, "auto", Icons.Filled.Settings)
    StormDsPreferenceCard(
        title = stringResource(R.string.saturn_bios_manager_title),
        summary = stringResource(R.string.saturn_bios_manager_summary),
        icon = Icons.Filled.Memory,
        hintMessage = stringResource(R.string.saturn_bios_manager_summary),
        onClick = { showSaturnBiosCartridgeDialog(context, settingsRepository) },
    )
        StormDsPreferenceCard(
            title = stringResource(R.string.saturn_bios_folder_label),
            summary = settingsRepository.getBiosDirectory()?.toString() ?: "-",
            icon = Icons.Filled.Folder,
            hintMessage = stringResource(R.string.saturn_bios_folder_label),
            onClick = onOpenBiosDirectoryPicker,
        )
    PrefList(prefs, prefsRev, "saturn_region", R.string.saturn_region_title, R.array.saturn_region_options, R.array.saturn_region_values, "0", Icons.Filled.Language)
    PrefSwitch(prefs, prefsRev, "saturn_sh2_cache", R.string.saturn_sh2_cache_title, R.string.saturn_sh2_cache_summary, false, Icons.Filled.Memory)
    PrefSwitch(prefs, prefsRev, "show_boot_screen", R.string.saturn_show_boot_anim_title, R.string.saturn_show_boot_anim_summary, false, Icons.Filled.Videocam)

    StormDsPreferenceCategory(stringResource(R.string.multiplayer))
    StormDsPreferenceCard(
        title = stringResource(R.string.mp_settings_open_hub_title),
        summary = stringResource(R.string.mp_settings_open_hub_summary),
        icon = Icons.Filled.Cable,
        hintMessage = stringResource(R.string.mp_settings_open_hub_summary),
        onClick = onOpenMultiplayer,
    )
}

@Composable
internal fun StormSettingsVideoPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    lockVideoFiltering: Boolean,
    shaderLibraryManager: RetroArchShaderLibraryManager?,
    onOpenVulkanDrivers: () -> Unit,
) {
    val context = LocalContext.current
    StormDsPreferenceCategory(stringResource(R.string.pref_cat_renderer_3d))
    PrefList(prefs, prefsRev, "video_renderer", R.string.renderer, R.array.saturn_video_renderer_options, R.array.saturn_video_renderer_values, "vulkan", Icons.Filled.Videocam)
    PrefList(prefs, prefsRev, "video_internal_resolution", R.string.internal_resolution, R.array.saturn_resolution_options, R.array.saturn_resolution_values, "1", Icons.Filled.AspectRatio)
    PrefList(prefs, prefsRev, "video_filtering", R.string.video_filtering, R.array.saturn_video_filtering_options, R.array.saturn_video_filtering_values, "linear", Icons.Filled.Tune, enabled = !lockVideoFiltering)
    PrefList(prefs, prefsRev, "saturn_aspect_ratio", R.string.saturn_aspect_ratio_title, R.array.saturn_aspect_ratio_options, R.array.saturn_aspect_ratio_values, "4_3", Icons.Filled.AspectRatio)
    PrefSwitch(prefs, prefsRev, "saturn_widescreen_16_9", R.string.saturn_widescreen_title, R.string.saturn_widescreen_summary, false, Icons.Filled.AspectRatio)
    PrefSwitch(prefs, prefsRev, "saturn_deinterlace", R.string.saturn_deinterlace_title, R.string.saturn_deinterlace_summary, true, Icons.Filled.Videocam)
    PrefSwitch(prefs, prefsRev, "saturn_transparent_mesh", R.string.saturn_mesh_smoothing_title, R.string.saturn_mesh_smoothing_summary, true, Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "saturn_overscan_crop", R.string.saturn_overscan_crop_title, 0, 0, 16, " px", icon = Icons.Filled.AspectRatio)
    PrefSwitch(prefs, prefsRev, "video_fill_fullscreen", R.string.saturn_fill_fullscreen_title, R.string.saturn_fill_fullscreen_summary, false, Icons.Filled.AspectRatio)
    PrefSeekBar(prefs, prefsRev, "video_screen_zoom_percent", R.string.saturn_screen_zoom_title, 100, 50, 150, "%", icon = Icons.Filled.AspectRatio)
    PrefSeekBar(prefs, prefsRev, "video_screen_width_percent", R.string.saturn_screen_width_title, 100, 70, 130, "%", icon = Icons.Filled.AspectRatio)
    PrefSeekBar(prefs, prefsRev, "video_screen_height_percent", R.string.saturn_screen_height_title, 100, 70, 130, "%", icon = Icons.Filled.AspectRatio)
    PrefSeekBar(prefs, prefsRev, "video_screen_offset_x_percent", R.string.saturn_screen_offset_x_title, 0, -25, 25, "%", icon = Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "video_screen_offset_y_percent", R.string.saturn_screen_offset_y_title, 0, -25, 25, "%", icon = Icons.Filled.Tune)
    PrefList(prefs, prefsRev, "video_fsr_mode", R.string.saturn_fsr_mode_title, R.array.saturn_fsr_mode_options, R.array.saturn_fsr_mode_values, "0", Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "video_fsr_quality_mode", R.string.video_fsr_quality_mode_title, R.array.video_fsr_quality_options, R.array.video_fsr_quality_values, "1", Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "video_fsr_sharpness", R.string.video_fsr_sharpness_title, 30, 0, 100, "%", icon = Icons.Filled.Tune)
    PrefSwitch(prefs, prefsRev, "video_frame_gen", R.string.saturn_frame_gen_title, R.string.saturn_frame_gen_summary, false, Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "saturn_frame_skip", R.string.saturn_frame_skip_title, R.array.saturn_frame_skip_options, R.array.saturn_frame_skip_values, "0", Icons.Filled.Speed)

    StormDsPreferenceCategory(stringResource(R.string.v794_cat_video_depth_color))
    PrefList(prefs, prefsRev, "video_depth_3d_mode", R.string.video_vulkan_3d_depth_mode_title, R.array.saturn_depth_3d_options, R.array.saturn_depth_3d_values, "0", Icons.Filled.Videocam)
    PrefSeekBar(prefs, prefsRev, "video_depth_3d_strength", R.string.video_vulkan_3d_depth_strength_title, 35, 0, 100, "%", icon = Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "video_depth_3d_convergence", R.string.saturn_depth_3d_convergence_title, 50, 0, 100, "%", icon = Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "video_depth_3d_gyro_sensitivity", R.string.saturn_depth_3d_gyro_sens_title, 100, 10, 200, "%", icon = Icons.Filled.Tune)
    PrefSwitch(prefs, prefsRev, "video_depth_3d_invert_gyro", R.string.saturn_depth_3d_invert_gyro_title, R.string.saturn_depth_3d_invert_gyro_summary, false, Icons.Filled.Tune)

    StormDsPreferenceCategory(stringResource(R.string.saturn_postprocess_cat))
    StormDsPreferenceCard(
        title = stringResource(R.string.retroarch_shader_pack_title),
        summary = stringResource(R.string.retroarch_shader_pack_summary),
        icon = Icons.Filled.Palette,
        hintMessage = stringResource(R.string.retroarch_shader_pack_summary),
        onClick = {
            if (shaderLibraryManager != null) {
                showRetroArchShaderPackDialog(context, shaderLibraryManager)
            }
        },
    )

    StormDsPreferenceCategory(stringResource(R.string.video_vulkan_driver_category))
    StormDsPreferenceCard(
        title = stringResource(R.string.video_vulkan_driver_manager_title),
        summary = stringResource(R.string.video_vulkan_driver_manager_summary),
        icon = Icons.Filled.Memory,
        hintMessage = stringResource(R.string.video_vulkan_driver_manager_summary),
        onClick = onOpenVulkanDrivers,
    )
    PrefSwitch(prefs, prefsRev, "video_vulkan_adreno_turbo", R.string.saturn_adreno_turbo_title, R.string.saturn_adreno_turbo_summary, false, Icons.Filled.Speed)
    PrefEditText(prefs, prefsRev, "video_freedreno_fd_dev_features", R.string.freedreno_name_fd_dev_features, "", false, Icons.Filled.Tune)
    PrefEditText(prefs, prefsRev, "video_freedreno_tu_debug", R.string.freedreno_name_tu_debug, "", false, Icons.Filled.Tune)

    StormDsPreferenceCategory(stringResource(R.string.saturn_hud_skin_cat))
    StormDsPreferenceCard(
        title = stringResource(R.string.skin_bezel_unified_title),
        summary = stringResource(R.string.skin_bezel_unified_desc),
        icon = Icons.Filled.Palette,
        hintMessage = stringResource(R.string.skin_bezel_unified_desc),
        onClick = { showUnifiedSkinBezelDialog(context) },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.tv_calibration_title),
        summary = stringResource(R.string.tv_calibration_desc),
        icon = Icons.Filled.AspectRatio,
        hintMessage = stringResource(R.string.tv_calibration_desc),
        onClick = { showTvCalibrationDialog(context) },
    )
    PrefSwitch(prefs, prefsRev, "tv_calibration_background", R.string.tv_calibration_bg_toggle, R.string.tv_calibration_bg_desc, false, Icons.Filled.Palette)
    PrefList(prefs, prefsRev, "fps_counter_position", R.string.fps_counter_position, R.array.fps_counter_position_options, R.array.fps_counter_position_values, "hidden", Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "resolution_hud_position", R.string.resolution_hud_position_title, R.array.resolution_hud_position_options, R.array.resolution_hud_position_values, "hidden", Icons.Filled.AspectRatio)

    StormDsPreferenceCategory(stringResource(R.string.v780_video_maintenance_category))
    StormDsPreferenceCard(
        title = stringResource(R.string.v780_video_reset_enhancements_title),
        summary = stringResource(R.string.v780_video_reset_enhancements_summary),
        icon = Icons.Filled.RestartAlt,
        hintMessage = stringResource(R.string.v780_video_reset_enhancements_summary),
        onClick = {
            prefs.edit()
                .putString("video_internal_resolution", "1")
                .putString("video_fsr_mode", "0")
                .putBoolean("video_frame_gen", false)
                .putString("video_depth_3d_mode", "0")
                .putInt("video_screen_zoom_percent", 100)
                .putInt("video_screen_width_percent", 100)
                .putInt("video_screen_height_percent", 100)
                .putInt("video_screen_offset_x_percent", 0)
                .putInt("video_screen_offset_y_percent", 0)
                .apply()
            Toast.makeText(context, R.string.ok, Toast.LENGTH_SHORT).show()
        },
    )
}

@Composable
internal fun StormSettingsAudioPage(prefs: SharedPreferences, prefsRev: Int) {
    StormDsPreferenceCategory(stringResource(R.string.pref_cat_audio_output))
    PrefSwitch(prefs, prefsRev, "sound_enabled", R.string.enable_sound, R.string.pref_sound_enabled_summary, true, Icons.Filled.VolumeUp)
    PrefSwitch(prefs, prefsRev, "audio_mute_on_fast_forward", R.string.audio_mute_on_fast_forward_title, R.string.audio_mute_on_fast_forward_summary, true, Icons.Filled.GraphicEq)
    PrefSeekBar(prefs, prefsRev, "audio_volume", R.string.volume, 100, 0, 200, "%", icon = Icons.Filled.VolumeUp)
    PrefList(prefs, prefsRev, "audio_interpolation", R.string.audio_interpolation, R.array.audio_interpolation_options, R.array.audio_interpolation_values, "linear", Icons.Filled.GraphicEq)
    PrefList(prefs, prefsRev, "audio_latency", R.string.audio_latency, R.array.audio_latency_options, R.array.audio_latency_values, "medium", Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "audio_stereo_panorama", R.string.audio_stereo_panorama_title, R.array.audio_stereo_panorama_options, R.array.audio_stereo_panorama_values, "0", Icons.Filled.GraphicEq)
}

@Composable
internal fun StormSettingsControlsPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    lockInputMapping: Boolean,
    lockInputLayout: Boolean,
    onOpenInputSetup: () -> Unit,
    onOpenLayouts: () -> Unit,
) {
    val context = LocalContext.current
    val isStv = prefs.getString("console_model", "auto")?.equals("sega_stv", ignoreCase = true) == true

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_input_layouts))
    StormDsPreferenceCard(
        title = stringResource(R.string.key_mapping),
        summary = stringResource(R.string.key_mapping_summary),
        icon = Icons.Filled.Gamepad,
        enabled = !lockInputMapping,
        hintMessage = stringResource(R.string.key_mapping_summary),
        onClick = onOpenInputSetup,
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.layouts),
        summary = stringResource(R.string.layouts_summary),
        icon = Icons.Filled.AspectRatio,
        enabled = !lockInputLayout,
        hintMessage = stringResource(R.string.layouts_summary),
        onClick = onOpenLayouts,
    )
    PrefList(prefs, prefsRev, "soft_input_behaviour", R.string.soft_input_behaviour, R.array.soft_input_behaviour_options, R.array.soft_input_behaviour, "hide_system_buttons_when_controller_connected", Icons.Filled.Gamepad)
    PrefSwitch(prefs, prefsRev, "input_disable_touch_controls", R.string.input_disable_touch_controls_title, R.string.input_disable_touch_controls_summary, false, Icons.Filled.Gamepad)
    PrefSwitch(prefs, prefsRev, "input_hide_touch_on_gamepad", R.string.input_hide_touch_on_gamepad_title, R.string.input_hide_touch_on_gamepad_summary, true, Icons.Filled.Gamepad)
    PrefSwitch(prefs, prefsRev, "input_keep_hotkeys_on_gamepad", R.string.input_keep_hotkeys_on_gamepad_title, R.string.input_keep_hotkeys_on_gamepad_summary, true, Icons.Filled.Tune)
    PrefList(prefs, prefsRev, "input_fast_forward_mode", R.string.input_fast_forward_mode_title, R.array.fast_forward_mode_entries, R.array.fast_forward_mode_values, "toggle", Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "saturn_pad_type_p1", R.string.saturn_pad_type_title, R.array.saturn_pad_type_options, R.array.saturn_pad_type_values, "0", Icons.Filled.Gamepad)
    PrefList(prefs, prefsRev, "saturn_pad_type_p2", R.string.saturn_pad_type_p2_title, R.array.saturn_pad_type_options, R.array.saturn_pad_type_values, "0", Icons.Filled.Gamepad)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_touch_controls))
    // DpadStyle selector backed by DpadStyle.PREF_DPAD_STYLE + LeftControlMode.PREF_KEY
    val allowedStyles = remember(isStv) { DpadStyle.allowedStyles(isStv) }
    val curStyle = if (prefsRev >= 0) DpadStyle.read(prefs, isStv) else DpadStyle.CROSS
    val styleLabels = allowedStyles.map { st ->
        when (st) {
            DpadStyle.CROSS -> stringResource(if (isStv) R.string.saturn_left_mode_arcade_lever else R.string.saturn_left_mode_dpad)
            DpadStyle.STICK -> stringResource(R.string.saturn_left_mode_stick)
            DpadStyle.FLOATING -> stringResource(if (isStv) R.string.saturn_left_mode_floating_arcade else R.string.saturn_left_mode_floating)
        }
    }
    StormDsPreferenceCard(
        title = stringResource(R.string.saturn_left_control_mode_title),
        summary = styleLabels.getOrNull(allowedStyles.indexOf(curStyle).coerceAtLeast(0)) ?: curStyle.prefValue,
        icon = Icons.Filled.Gamepad,
        hintMessage = stringResource(R.string.saturn_overlay_picker_subtitle),
        onClick = {
            showSettingsComposeDialog(context) { dismiss ->
                val styleVals = allowedStyles.map { it.prefValue }
                SettingsChoiceDialogContent(
                    title = context.getString(R.string.saturn_left_control_mode_title),
                    options = styleLabels,
                    values = styleVals,
                    selectedValue = curStyle.prefValue,
                    onSelect = { pickedVal ->
                        val picked = DpadStyle.fromPrefValue(pickedVal)
                        DpadStyle.write(prefs, picked, isArcadeSystem = isStv)
                        dismiss()
                    },
                    onDismiss = dismiss,
                )
            }
        },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.saturn_overlay_picker_title),
        summary = stringResource(R.string.saturn_overlay_picker_subtitle),
        icon = Icons.Filled.Gamepad,
        hintMessage = stringResource(R.string.saturn_overlay_picker_subtitle),
        onClick = { SaturnOverlayPickerDialog.show(context = context, isArcadeSystem = isStv) },
    )
    val curBtnTheme = if (prefsRev >= 0) prefs.getString("button_color_theme", "saturn_model2_jp") ?: "saturn_model2_jp" else "saturn_model2_jp"
    StormDsPreferenceCard(
        title = stringResource(R.string.button_color_theme),
        summary = curBtnTheme,
        icon = Icons.Filled.Palette,
        hintMessage = stringResource(R.string.button_color_theme),
        onClick = {
            showButtonColorThemePickerDialog(context, curBtnTheme) { picked ->
                prefs.edit().putString("button_color_theme", picked).apply()
            }
        },
    )
    PrefSwitch(prefs, prefsRev, "saturn_3d_analog_overlay", R.string.saturn_analog_pad_overlay_title, R.string.saturn_analog_pad_overlay_summary, false, Icons.Filled.Gamepad)
    PrefSwitch(prefs, prefsRev, "input_right_stick_enabled", R.string.input_right_stick_enabled_title, R.string.input_right_stick_enabled_summary, false, Icons.Filled.Gamepad)
    PrefList(prefs, prefsRev, "input_right_stick_mapping", R.string.input_right_stick_mapping_title, R.array.input_right_stick_mapping_options, R.array.input_right_stick_mapping_values, "analog_3d", Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "input_opacity", R.string.soft_input_opacity, 75, 15, 100, "%", icon = Icons.Filled.Tune) { v ->
        prefs.edit().putInt("soft_input_opacity", v).apply()
    }
    PrefSwitch(prefs, prefsRev, "input_touch_haptic_feedback_enabled", R.string.vibrate_on_touch, R.string.haptic_feedback_summary, true, Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "input_touch_haptic_feedback_strength", R.string.vibration_strength, 30, 5, 100, "%", icon = Icons.Filled.Tune)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_gamepads_sensors))
    StormDsPreferenceCard(
        title = stringResource(R.string.input_gamepad_tester_title),
        summary = stringResource(R.string.input_gamepad_tester_summary),
        icon = Icons.Filled.Gamepad,
        hintMessage = stringResource(R.string.input_gamepad_tester_summary),
        onClick = {
            val dz = prefs.getInt("input_gamepad_analog_deadzone", 15).coerceIn(5, 40)
            showGamepadTesterDialog(context, dz)
        },
    )
    PrefSeekBar(prefs, prefsRev, "input_gamepad_analog_deadzone", R.string.input_gamepad_analog_deadzone_title, 15, 5, 40, "%", icon = Icons.Filled.Tune)
    val gyroOn = if (prefsRev >= 0) prefs.getBoolean("input_gyro_aiming_enabled", false) else false
    PrefSwitch(prefs, prefsRev, "input_gyro_aiming_enabled", R.string.input_gyro_aiming_title, R.string.input_gyro_aiming_summary, false, Icons.Filled.Tune)
    if (gyroOn) {
        PrefList(prefs, prefsRev, "input_gyro_activation_mode", R.string.input_gyro_activation_mode_title, R.array.input_gyro_activation_mode_options, R.array.input_gyro_activation_mode_values, "always", Icons.Filled.Tune)
        PrefSeekBar(prefs, prefsRev, "input_gyro_sensitivity_x", R.string.input_gyro_sensitivity_x_title, 125, 25, 300, "%", icon = Icons.Filled.Tune)
        PrefSeekBar(prefs, prefsRev, "input_gyro_sensitivity_y", R.string.input_gyro_sensitivity_y_title, 125, 25, 300, "%", icon = Icons.Filled.Tune)
        PrefSwitch(prefs, prefsRev, "input_gyro_invert_x", R.string.input_gyro_invert_x_title, R.string.input_gyro_invert_x_summary, false, Icons.Filled.Tune)
        PrefSwitch(prefs, prefsRev, "input_gyro_invert_y", R.string.input_gyro_invert_y_title, R.string.input_gyro_invert_y_summary, false, Icons.Filled.Tune)
        PrefSeekBar(prefs, prefsRev, "input_gyro_deadzone_x", R.string.input_gyro_deadzone_x_title, 15, 0, 50, "%", icon = Icons.Filled.Tune)
        PrefSeekBar(prefs, prefsRev, "input_gyro_deadzone_y", R.string.input_gyro_deadzone_y_title, 15, 0, 50, "%", icon = Icons.Filled.Tune)
    }
    PrefSwitch(prefs, prefsRev, "input_turbo_macros_enabled", R.string.input_turbo_macros_title, R.string.input_turbo_macros_summary, false, Icons.Filled.Speed)
    PrefSwitch(prefs, prefsRev, "input_chord_hotkeys_enabled", R.string.pref_input_chord_hotkeys_title, R.string.pref_input_chord_hotkeys_summary, true, Icons.Filled.Gamepad)
    PrefList(prefs, prefsRev, "input_turbo_frequency_hz", R.string.pref_input_turbo_frequency_title, R.array.pref_input_turbo_frequency_entries, R.array.pref_input_turbo_frequency_values, "15", Icons.Filled.Speed)
}

@Composable
internal fun StormSettingsTranslatorPage(prefs: SharedPreferences, prefsRev: Int) {
    val context = LocalContext.current
    StormDsPreferenceCategory(stringResource(R.string.category_translator))
    PrefSwitch(prefs, prefsRev, "translator_enabled", R.string.translator_enabled, R.string.translator_enabled_summary, false, Icons.Filled.Translate)
    PrefList(prefs, prefsRev, "translator_engine", R.string.translator_engine, R.array.translator_engine_options, R.array.translator_engine_values, "google", Icons.Filled.Translate)
    PrefList(prefs, prefsRev, "translator_source_lang", R.string.translator_source_lang, R.array.translator_source_lang_options, R.array.translator_source_lang_values, "auto", Icons.Filled.Language)
    PrefList(prefs, prefsRev, "translator_target_lang", R.string.translator_target_lang, R.array.translator_target_lang_options, R.array.translator_target_lang_values, "ru", Icons.Filled.Language)
    PrefList(prefs, prefsRev, "translator_default_zone", R.string.translator_default_zone_title, R.array.translator_default_zone_options, R.array.translator_default_zone_values, "both", Icons.Filled.AspectRatio)
    PrefList(prefs, prefsRev, "translator_trigger_mode", R.string.translator_trigger_mode, R.array.translator_trigger_mode_options, R.array.translator_trigger_mode_values, "on_demand", Icons.Filled.Tune)
    PrefSwitch(prefs, prefsRev, "translator_pause_on_translate", R.string.translator_pause_on_translate, R.string.translator_pause_on_translate_summary, true, Icons.Filled.Tune)
    PrefSwitch(prefs, prefsRev, "translator_show_floating_button", R.string.translator_show_floating_button, R.string.translator_show_floating_button_summary, false, Icons.Filled.Translate)
    PrefSeekBar(prefs, prefsRev, "translator_floating_button_opacity", R.string.translator_floating_button_opacity, 35, 10, 100, "%", icon = Icons.Filled.Tune)
    StormDsPreferenceCard(
        title = stringResource(R.string.translator_test_api_title),
        summary = stringResource(R.string.translator_test_api_summary),
        icon = Icons.Filled.Translate,
        hintMessage = stringResource(R.string.translator_test_api_summary),
        onClick = { showTranslatorApiTestDialog(context) },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.translator_mlkit_models_title),
        summary = stringResource(R.string.translator_mlkit_models_summary_loading),
        icon = Icons.Filled.Folder,
        hintMessage = stringResource(R.string.translator_mlkit_models_title),
        onClick = { showMlKitModelsManagerDialog(context) { } },
    )

    StormDsPreferenceCategory(stringResource(R.string.category_translator_tts))
    PrefSwitch(prefs, prefsRev, "translator_tts_enabled", R.string.translator_tts_enabled, R.string.translator_tts_enabled_summary, false, Icons.Filled.VolumeUp)
    PrefList(prefs, prefsRev, "translator_tts_voice_engine", R.string.translator_tts_voice_engine_title, R.array.translator_tts_voice_engine_options, R.array.translator_tts_voice_engine_values, "neural_edge", Icons.Filled.GraphicEq)
    PrefList(prefs, prefsRev, "translator_tts_lang", R.string.translator_tts_lang_title, R.array.translator_tts_lang_options, R.array.translator_tts_lang_values, "auto", Icons.Filled.Language)
    PrefList(prefs, prefsRev, "translator_local_voice_model", R.string.translator_local_voice_model_title, R.array.translator_tts_voices_entries_v792, R.array.translator_tts_voices_values_v792, "auto_gender_neural", Icons.Filled.GraphicEq)
    PrefSeekBar(prefs, prefsRev, "translator_voice_pitch", R.string.translator_voice_pitch_title, 0, -50, 50, "%", icon = Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "translator_local_voice_pitch_variance", R.string.translator_local_voice_pitch_variance_title, 65, 0, 100, "%", icon = Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "translator_tts_speed", R.string.translator_tts_speed_title, 100, 50, 200, "%", icon = Icons.Filled.Speed)

    StormDsPreferenceCategory(stringResource(R.string.translator_overlay_style))
    PrefList(prefs, prefsRev, "translator_overlay_style", R.string.translator_overlay_style, R.array.translator_overlay_style_options, R.array.translator_overlay_style_values, "smart_background_match", Icons.Filled.Palette)
    PrefSeekBar(prefs, prefsRev, "translator_bubble_opacity", R.string.translator_bubble_opacity, 90, 20, 100, "%", icon = Icons.Filled.Tune)
    PrefSeekBar(prefs, prefsRev, "translator_font_size_scale", R.string.translator_font_size_scale, 100, 60, 160, "%", icon = Icons.Filled.Tune)

    StormDsPreferenceCategory(stringResource(R.string.translator_api_keys_category))
    PrefEditText(prefs, prefsRev, "translator_deepl_key", R.string.translator_deepl_key, "", true, Icons.Filled.Settings)
    PrefEditText(prefs, prefsRev, "translator_custom_ai_key", R.string.translator_custom_ai_key, "", true, Icons.Filled.Settings)
    PrefEditText(prefs, prefsRev, "translator_custom_ai_endpoint", R.string.translator_custom_ai_endpoint, "https://api.openai.com/v1/chat/completions", false, Icons.Filled.Cable)
    PrefEditText(prefs, prefsRev, "translator_custom_ai_model", R.string.translator_custom_ai_model, "gpt-4o-mini", false, Icons.Filled.Memory)
}

@Composable
internal fun StormSettingsRaPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    onOpenRaLogin: () -> Unit,
) {
    val raUser = if (prefsRev >= 0) prefs.getString("ra_username", "").orEmpty() else ""
    StormDsPreferenceCategory(stringResource(R.string.retroachievements))
    StormDsPreferenceCard(
        title = stringResource(R.string.login_with_retro_achievements),
        summary = raUser.ifBlank { stringResource(R.string.v793_ra_login_required) },
        icon = Icons.Filled.EmojiEvents,
        hintMessage = stringResource(R.string.retroachievements_summary),
        onClick = onOpenRaLogin,
    )
    PrefSwitch(prefs, prefsRev, "ra_enabled", R.string.enable_retroachievements, R.string.enable_retroachievements_summary, true, Icons.Filled.EmojiEvents)
    PrefSwitch(prefs, prefsRev, "ra_hardcore_enabled", R.string.hardcore_mode, R.string.hardcore_mode_summary, false, Icons.Filled.EmojiEvents)
    PrefSwitch(prefs, prefsRev, "ra_rich_presence", R.string.enable_rich_presence, R.string.rich_presence_summary, true, Icons.Filled.Info)
    PrefSwitch(prefs, prefsRev, "ra_unofficial_enabled", R.string.show_unofficial_achievements, R.string.show_unofficial_achievements_summary, false, Icons.Filled.Info)
    PrefSwitch(prefs, prefsRev, "ra_encore_enabled", R.string.enable_encore_mode, R.string.enable_encore_mode_summary, false, Icons.Filled.RestartAlt)
    PrefList(prefs, prefsRev, "ra_offline_backend", R.string.ra_offline_backend_title, R.array.ra_offline_backend_options, R.array.ra_offline_backend_values, "built_in", Icons.Filled.Memory)
    PrefSwitch(prefs, prefsRev, "ra_offline_softcore_enabled", R.string.offline_ra_softcore_enabled, R.string.offline_ra_softcore_enabled_summary, true, Icons.Filled.EmojiEvents)
    PrefSwitch(prefs, prefsRev, "ra_active_challenge_indicators", R.string.show_active_challenge_indicators, R.string.show_active_challenge_indicators_summary, true, Icons.Filled.Info)
    PrefSwitch(prefs, prefsRev, "ra_progress_indicators", R.string.show_progress_indicators, R.string.show_progress_indicators_summary, true, Icons.Filled.Info)
    PrefSwitch(prefs, prefsRev, "ra_leaderboard_indicators", R.string.show_leaderboard_indicators, R.string.show_leaderboard_indicators_summary, true, Icons.Filled.Info)

    StormDsPreferenceCategory(stringResource(R.string.ra_cat_notifications))
    PrefList(prefs, prefsRev, "ra_notification_position", R.string.ra_notification_position_title, R.array.ra_notification_position_options, R.array.ra_notification_position_values, "top", Icons.Filled.Tune)
    PrefList(prefs, prefsRev, "ra_notification_style", R.string.ra_notification_style_title, R.array.ra_notification_style_options, R.array.ra_notification_style_values, "detailed", Icons.Filled.Palette)
    PrefList(prefs, prefsRev, "ra_notification_sound", R.string.ra_notification_sound_title, R.array.ra_notification_sound_options, R.array.ra_notification_sound_values, "chime", Icons.Filled.VolumeUp)
}

@Composable
internal fun StormSettingsCheatsPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    onOpenCheatsImport: () -> Unit,
    onSearchCheatsDatabase: () -> Unit,
    onClearCheatsDatabase: () -> Unit,
) {
    StormDsPreferenceCategory(stringResource(R.string.cheats))
    PrefSwitch(prefs, prefsRev, "cheats_enabled", R.string.enable_cheats, R.string.pref_enable_cheats_summary, true, Icons.Filled.Code)
    StormDsPreferenceCard(
        title = stringResource(R.string.import_cheats),
        summary = stringResource(R.string.import_cheats_summary),
        icon = Icons.Filled.Folder,
        hintMessage = stringResource(R.string.import_cheats_summary),
        onClick = onOpenCheatsImport,
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.cheats_search_database_title),
        summary = stringResource(R.string.cheats_search_database_summary),
        icon = Icons.Filled.Search,
        hintMessage = stringResource(R.string.cheats_search_database_summary),
        onClick = onSearchCheatsDatabase,
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.cheats_clear_database_title),
        summary = stringResource(R.string.cheats_clear_database_summary),
        icon = Icons.Filled.Delete,
        hintMessage = stringResource(R.string.cheats_clear_database_summary),
        onClick = onClearCheatsDatabase,
    )
}

@Composable
internal fun StormSettingsLibraryPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    onOpenRomDirectoryPicker: () -> Unit,
) {
    val dirs = if (prefsRev >= 0) prefs.getStringSet("rom_search_dirs", emptySet()) ?: emptySet() else emptySet()
    StormDsPreferenceCategory(stringResource(R.string.category_roms))
    StormDsPreferenceCard(
        title = stringResource(R.string.rom_search_directories),
        summary = if (dirs.isEmpty()) stringResource(R.string.saturn_rom_dirs_summary) else "${dirs.size}: ${dirs.first()}",
        icon = Icons.Filled.Folder,
        hintMessage = stringResource(R.string.saturn_rom_dirs_summary),
        onClick = onOpenRomDirectoryPicker,
    )
    PrefList(prefs, prefsRev, "rom_icon_filtering", R.string.rom_icon_filtering, R.array.rom_icon_filtering_options, R.array.rom_icon_filtering_values, "none", Icons.Filled.Tune)
    PrefList(prefs, prefsRev, "rom_display_name_mode", R.string.rom_display_name_mode, R.array.rom_display_name_mode_options, R.array.rom_display_name_mode_values, "internal_name", Icons.Filled.Description)
    PrefList(prefs, prefsRev, "rom_view_mode", R.string.rom_view_mode, R.array.rom_view_mode_options, R.array.rom_view_mode_values, "list", Icons.Filled.AspectRatio)
    PrefList(prefs, prefsRev, "rom_card_style", R.string.rom_card_style_title, R.array.rom_card_style_options, R.array.rom_card_style_values, "glassmorphism", Icons.Filled.Palette)
    PrefSwitch(prefs, prefsRev, "rom_libretro_covers_enabled", R.string.rom_libretro_covers_enabled_title, R.string.rom_libretro_covers_enabled_summary, true, Icons.Filled.Palette)
    PrefSwitch(prefs, prefsRev, "rom_ra_covers_enabled", R.string.rom_ra_cover_enabled, R.string.rom_ra_cover_enabled_summary, true, Icons.Filled.EmojiEvents)
    PrefSwitch(prefs, prefsRev, "rom_ra_badges_enabled", R.string.rom_ra_badges_enabled_title, R.string.rom_ra_badges_enabled_summary, true, Icons.Filled.EmojiEvents)
    PrefSwitch(prefs, prefsRev, "sgw_direct_play_enabled", R.string.sgw_direct_play_title, R.string.sgw_direct_play_summary, false, Icons.Filled.Cable)
}

@Composable
internal fun StormSettingsSaveFilesPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    onOpenSavesDirectoryPicker: () -> Unit,
) {
    StormDsPreferenceCategory(stringResource(R.string.category_save_files))
    StormDsPreferenceCard(
        title = stringResource(R.string.saturn_backup_saves_title),
        summary = stringResource(R.string.saturn_backup_saves_summary),
        icon = Icons.Filled.Description,
        hintMessage = stringResource(R.string.saturn_backup_saves_summary),
    )
    PrefSwitch(prefs, prefsRev, "save_next_to_rom_file", R.string.save_next_rom, null, false, Icons.Filled.Folder)
    StormDsPreferenceCard(
        title = stringResource(R.string.save_file_directory),
        summary = prefs.getString("save_file_dir", null) ?: "-",
        icon = Icons.Filled.Folder,
        hintMessage = stringResource(R.string.save_file_directory),
        onClick = onOpenSavesDirectoryPicker,
    )
    PrefList(prefs, prefsRev, "save_state_location", R.string.save_state_location, R.array.save_state_locations, R.array.save_state_location_values, "internal_dir", Icons.Filled.Save)
    PrefSwitch(prefs, prefsRev, "auto_save_state_on_exit", R.string.auto_save_state_on_exit, R.string.auto_save_state_on_exit_summary, false, Icons.Filled.Save)
    PrefSwitch(prefs, prefsRev, "auto_load_state_on_launch", R.string.auto_load_state_on_launch, R.string.auto_load_state_on_launch_summary, false, Icons.Filled.Save)
    PrefList(prefs, prefsRev, "periodic_auto_save_interval_minutes", R.string.periodic_auto_save_interval, R.array.periodic_auto_save_intervals, R.array.periodic_auto_save_interval_values, "0", Icons.Filled.Speed)
}

@Composable
internal fun StormSettingsGeneralPage(
    prefs: SharedPreferences,
    prefsRev: Int,
    onOpenPauseCustomizer: () -> Unit,
    onOpenExportSettings: () -> Unit,
    onOpenImportSettings: () -> Unit,
) {
    val context = LocalContext.current
    StormDsPreferenceCategory(stringResource(R.string.pref_cat_appearance))
    PrefList(prefs, prefsRev, "app_language", R.string.app_language, R.array.app_language_options, R.array.app_language_values, "default", Icons.Filled.Language, hintRes = R.string.app_language_summary)
    PrefList(prefs, prefsRev, "theme", R.string.theme, R.array.theme_options, R.array.theme_values, "dark", Icons.Filled.Palette) {
        AppThemeManager.init(context)
    }
    PrefList(prefs, prefsRev, "theme_accent_color", R.string.theme_accent_color_title, R.array.theme_accent_color_options, R.array.theme_accent_color_values, "theme_default", Icons.Filled.Palette) {
        AppThemeManager.init(context)
    }
    PrefList(prefs, prefsRev, "screen_orientation_lock", R.string.pref_screen_orientation_lock_title, R.array.screen_orientation_lock_options, R.array.screen_orientation_lock_values, "auto", Icons.Filled.AspectRatio)

    StormDsPreferenceCategory(stringResource(R.string.v794_cat_general_pause_menu))
    PrefSwitch(prefs, prefsRev, "extended_pause_menu_enabled", R.string.pref_extended_pause_menu_title, R.string.pref_extended_pause_menu_summary, false, Icons.Filled.Settings)
    StormDsPreferenceCard(
        title = stringResource(R.string.v792_general_pause_menu_title),
        summary = stringResource(R.string.v792_general_pause_menu_summary),
        icon = Icons.Filled.Tune,
        hintMessage = stringResource(R.string.v792_general_pause_menu_summary),
        onClick = onOpenPauseCustomizer,
    )
    PrefList(prefs, prefsRev, "fast_forward_speed_multiplier", R.string.fast_forward_max_speed, R.array.fast_forward_speed_multiplier_options, R.array.fast_forward_speed_multiplier_values, "-1", Icons.Filled.Speed)
    PrefList(prefs, prefsRev, "rewind_speed_multiplier", R.string.rewind_speed_title, R.array.rewind_speed_multiplier_options, R.array.rewind_speed_multiplier_values, "1.0", Icons.Filled.Speed)
    StormDsPreferenceCard(
        title = stringResource(R.string.rewind),
        summary = stringResource(R.string.rewind_speed_title),
        icon = Icons.Filled.RestartAlt,
        hintMessage = stringResource(R.string.rewind),
        onClick = { showSettingsRewindDialog(context) },
    )
    PrefSwitch(prefs, prefsRev, "enable_sustained_performance", R.string.sustained_performance_mode, R.string.sustained_performance_mode_summary, false, Icons.Filled.Speed)

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_backup_restore))
    StormDsPreferenceCard(
        title = stringResource(R.string.storm_backup_export_title),
        summary = stringResource(R.string.storm_backup_export_summary),
        icon = Icons.Filled.Save,
        hintMessage = stringResource(R.string.storm_backup_export_summary),
        onClick = onOpenExportSettings,
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.storm_import_restore_title),
        summary = stringResource(R.string.storm_import_restore_summary),
        icon = Icons.Filled.Folder,
        hintMessage = stringResource(R.string.storm_import_restore_summary),
        onClick = onOpenImportSettings,
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.v780_settings_reset_defaults_title),
        summary = stringResource(R.string.v780_settings_reset_defaults_summary),
        icon = Icons.Filled.RestartAlt,
        hintMessage = stringResource(R.string.v780_settings_reset_defaults_summary),
        onClick = {
            prefs.edit().clear().apply()
            Toast.makeText(context, R.string.ok, Toast.LENGTH_SHORT).show()
        },
    )
}

@Composable
internal fun StormSettingsAboutPage(prefs: SharedPreferences, prefsRev: Int) {
    val context = LocalContext.current
    val appVer = remember {
        (runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "2.4.17")
            .removePrefix("v").removePrefix("V")
    }
    StormDsPreferenceCategory(stringResource(R.string.about_app_title))
    StormDsPreferenceCard(
        title = stringResource(R.string.version),
        summary = appVer,
        icon = Icons.Filled.Info,
        hintMessage = "STORM SATURN $appVer",
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.v780_about_copy_diagnostics_title),
        summary = stringResource(R.string.v780_about_copy_diagnostics_summary),
        icon = Icons.Filled.ContentCopy,
        hintMessage = stringResource(R.string.v780_about_copy_diagnostics_summary),
        onClick = {
            val diag = "STORM SATURN $appVer | Android ${android.os.Build.VERSION.RELEASE} | ${android.os.Build.SUPPORTED_ABIS.firstOrNull()} | ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("STORM SATURN Diagnostics", diag))
            Toast.makeText(context, R.string.ok, Toast.LENGTH_SHORT).show()
        },
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.about_github_title),
        summary = stringResource(R.string.saturn_about_github_summary),
        icon = Icons.Filled.Cable,
        hintMessage = stringResource(R.string.saturn_about_github_summary),
        onClick = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://stormgamesworld.ru")))
            }
        },
    )

    StormDsPreferenceCategory(stringResource(R.string.pref_cat_updates))
    StormDsPreferenceCard(
        title = stringResource(R.string.v800_check_updates_title),
        summary = stringResource(R.string.v800_check_updates_summary),
        icon = Icons.Filled.SystemUpdate,
        hintMessage = stringResource(R.string.v800_check_updates_summary),
        onClick = { ManualUpdateChecker.checkNow(context) },
    )
    PrefSwitch(prefs, prefsRev, "github_check_for_updates", R.string.check_for_updates, R.string.check_for_updates_summary, true, Icons.Filled.SystemUpdate)
    PrefList(prefs, prefsRev, "github_update_channel", R.string.update_channel_title, R.array.update_channel_options, R.array.update_channel_values, "stable", Icons.Filled.Tune)
    PrefList(prefs, prefsRev, "update_download_source", R.string.update_download_source_title, R.array.update_download_source_options, R.array.update_download_source_values, "ask", Icons.Filled.Cable)

    StormDsPreferenceCategory(stringResource(R.string.about_credits_title))
    StormDsPreferenceCard(
        title = stringResource(R.string.saturn_credits_ymir_title),
        summary = stringResource(R.string.saturn_credits_ymir_summary),
        icon = Icons.Filled.Memory,
        hintMessage = stringResource(R.string.saturn_credits_ymir_summary),
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.vulkan_driver_hub_title),
        summary = "Khronos Vulkan, Mesa Freedreno / Turnip, PanVK, bylaws (libadrenotools)",
        icon = Icons.Filled.Videocam,
        hintMessage = "Khronos Vulkan, Mesa Freedreno / Turnip, PanVK, bylaws (libadrenotools)",
    )
    StormDsPreferenceCard(
        title = stringResource(R.string.about_credits_libraries_title),
        summary = stringResource(R.string.saturn_credits_libraries_summary),
        icon = Icons.Filled.Description,
        hintMessage = stringResource(R.string.saturn_credits_libraries_summary),
    )
}
