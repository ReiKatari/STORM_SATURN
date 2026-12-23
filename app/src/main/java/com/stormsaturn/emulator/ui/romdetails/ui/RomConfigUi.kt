package com.stormsaturn.emulator.ui.romdetails.ui

import com.stormsaturn.emulator.extensions.ApplyImmersiveDialogWindow

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnAspectRatio
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.domain.model.SaturnPadType
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.VideoFiltering
import com.stormsaturn.emulator.domain.model.VideoRenderer
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomInputMode
import com.stormsaturn.emulator.ui.common.component.dialog.SingleChoiceDialog
import com.stormsaturn.emulator.ui.common.component.dialog.TextInputDialog
import com.stormsaturn.emulator.ui.common.component.dialog.rememberSingleChoiceDialogState
import com.stormsaturn.emulator.ui.common.component.dialog.rememberTextInputDialogState
import com.stormsaturn.emulator.ui.inputsetup.InputSetupActivity
import com.stormsaturn.emulator.ui.layouts.LayoutSelectorActivity
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUiModel
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUiState
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUpdateEvent
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.watermelon
import java.util.UUID
import com.stormsaturn.emulator.ui.common.StormHintTrigger
import com.stormsaturn.emulator.ui.common.StormModalDialog
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow

@Composable
fun RomConfigUi(
    modifier: Modifier,
    contentPadding: PaddingValues,
    rom: Rom,
    romConfigUiState: RomConfigUiState,
    onConfigUpdate: (RomConfigUpdateEvent) -> Unit,
    onCustomInputConfigEdited: () -> Unit,
    onSettingFocused: (String, String?) -> Unit = { _, _ -> },
) {
    CompositionLocalProvider(LocalConfigFocusReporter provides onSettingFocused) {
        when (romConfigUiState) {
            is RomConfigUiState.Loading -> Box(modifier.padding(contentPadding)) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colors.secondary,
                )
            }
            is RomConfigUiState.Ready -> RomConfigContent(
                modifier = modifier,
                contentPadding = contentPadding,
                rom = rom,
                romConfig = romConfigUiState.romConfigUiModel,
                onConfigUpdate = onConfigUpdate,
                onCustomInputConfigEdited = onCustomInputConfigEdited,
            )
        }
    }
}

enum class RomConfigCategory(@androidx.annotation.StringRes val titleRes: Int) {
    ALL(R.string.v870_rom_config_cat_all),
    SYSTEM_CORE(R.string.v870_rom_config_cat_sys),
    GRAPHICS_VULKAN(R.string.v870_rom_config_cat_gfx),
    CONTROLS_LAYOUT(R.string.v870_rom_config_cat_aud),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RomConfigContent(
    modifier: Modifier,
    contentPadding: PaddingValues,
    rom: Rom,
    romConfig: RomConfigUiModel,
    onConfigUpdate: (RomConfigUpdateEvent) -> Unit,
    onCustomInputConfigEdited: () -> Unit,
) {
    val context = LocalContext.current
    val colors = watermelon
    var selectedFilter by remember { mutableStateOf(RomConfigCategory.ALL) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    val renameDialogState = rememberTextInputDialogState()
    val consoleModelDialogState = rememberSingleChoiceDialogState<SaturnConsoleSystem>()
    val romModelPrefKey = remember(rom) {
        "rom_console_model_${rom.retroAchievementsHash.ifBlank { rom.fileName }}"
    }
    var selectedConsoleModel by remember(romModelPrefKey) {
        val raw = PreferenceManager.getDefaultSharedPreferences(context).getString(romModelPrefKey, null)
        mutableStateOf(
            SaturnConsoleSystem.entries.firstOrNull { it.prefValue.equals(raw, ignoreCase = true) }
                ?: SaturnConsoleSystem.AUTO,
        )
    }
    val romExecProfilePrefKey = remember(rom) {
        "rom_exec_profile_${rom.retroAchievementsHash.ifBlank { rom.fileName }}"
    }
    var selectedExecProfile by remember(romExecProfilePrefKey) {
        mutableStateOf(
            PreferenceManager.getDefaultSharedPreferences(context).getString(romExecProfilePrefKey, null),
        )
    }
    val execProfileDialogState = rememberSingleChoiceDialogState<String?>()
    val cartridgeDialogState = rememberSingleChoiceDialogState<SaturnCartridge?>()
    val regionDialogState = rememberSingleChoiceDialogState<SaturnRegion?>()
    val hleBiosDialogState = rememberSingleChoiceDialogState<Boolean?>()
    val sh2CacheDialogState = rememberSingleChoiceDialogState<Boolean?>()
    val threadedVdpDialogState = rememberSingleChoiceDialogState<Boolean?>()

    val customVulkanDriverDialogState = rememberSingleChoiceDialogState<String?>()
    val videoRendererDialogState = rememberSingleChoiceDialogState<VideoRenderer?>()
    val internalResolutionDialogState = rememberSingleChoiceDialogState<Int?>()
    val videoFilteringDialogState = rememberSingleChoiceDialogState<VideoFiltering?>()
    val deinterlaceDialogState = rememberSingleChoiceDialogState<Boolean?>()
    val transparentMeshDialogState = rememberSingleChoiceDialogState<Boolean?>()
    val widescreenDialogState = rememberSingleChoiceDialogState<Boolean?>()
    val aspectRatioDialogState = rememberSingleChoiceDialogState<SaturnAspectRatio?>()
    val overscanCropDialogState = rememberSingleChoiceDialogState<Int?>()
    val depth3dModeDialogState = rememberSingleChoiceDialogState<SaturnDepth3dMode?>()
    val depth3dStrengthDialogState = rememberSingleChoiceDialogState<Int?>()
    val retroArchPresetPathDialogState = rememberTextInputDialogState()

    val padTypeDialogState = rememberSingleChoiceDialogState<SaturnPadType?>()
    val inputModeDialogState = rememberSingleChoiceDialogState<RomInputMode>()
    val retroAchievementsDialogState = rememberSingleChoiceDialogState<Boolean?>()

    val customInputSetupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        onCustomInputConfigEdited()
    }
    val layoutSelectorLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val layoutId = result.data?.getStringExtra(LayoutSelectorActivity.KEY_SELECTED_LAYOUT_ID)?.let { UUID.fromString(it) }
            onConfigUpdate(RomConfigUpdateEvent.LayoutUpdate(layoutId))
        }
    }

    val saturnResolutionOptions = stringArrayResource(R.array.saturn_resolution_options)
    val saturnResolutionValues = stringArrayResource(R.array.saturn_resolution_values).mapNotNull { it.toIntOrNull() }
    val execProfileOptions = stringArrayResource(R.array.storm_execution_profile_options)
    val execProfileValues = stringArrayResource(R.array.storm_execution_profile_values)
    val videoFilteringOptions = stringArrayResource(R.array.video_filtering_options)
    val inputModeOptions = stringArrayResource(R.array.rom_input_mode_options)

    fun execProfileLabel(value: String): String {
        val normalized = if (value.equals("ymir_threaded", ignoreCase = true)) "storm_threaded" else value
        val idx = execProfileValues.indexOfFirst { it.equals(normalized, ignoreCase = true) }
        return execProfileOptions.getOrNull(idx) ?: execProfileOptions.firstOrNull().orEmpty()
    }

    val globalExecProfileValue = remember {
        PreferenceManager.getDefaultSharedPreferences(context).getString("saturn_exec_profile", "auto") ?: "auto"
    }

    fun useGlobalWithValue(value: String): String =
        context.getString(R.string.use_global_preference_with_value, value)

    fun boolLabel(value: Boolean?, globalValue: Boolean): String = when (value) {
        true -> context.getString(R.string.on)
        false -> context.getString(R.string.off)
        null -> useGlobalWithValue(context.getString(if (globalValue) R.string.on else R.string.off))
    }

    fun rendererName(renderer: VideoRenderer): String = when (renderer) {
        VideoRenderer.VULKAN -> "Vulkan"
        VideoRenderer.OPENGL -> "OpenGL"
        VideoRenderer.SOFTWARE -> context.getString(R.string.saturn_renderer_software)
        VideoRenderer.COMPUTE -> "Compute"
    }

    fun resolutionLabel(scale: Int): String {
        val idx = saturnResolutionValues.indexOf(scale)
        return saturnResolutionOptions.getOrNull(idx) ?: "${scale}x"
    }

    fun filteringLabel(filtering: VideoFiltering): String =
        videoFilteringOptions.getOrNull(filtering.ordinal) ?: filtering.name

    val effectiveRenderer = romConfig.videoRenderer ?: romConfig.globalVideoRenderer
    val effectiveFiltering = romConfig.videoFiltering ?: romConfig.globalVideoFiltering
    val filteringItems = remember(effectiveRenderer) {
        listOf(null) + VideoFiltering.entries.filter { it.isSupportedByRenderer(effectiveRenderer) }
    }
    val rendererItems = remember {
        listOf(null, VideoRenderer.VULKAN, VideoRenderer.OPENGL)
    }

    val activeOverridesCount = remember(romConfig, selectedExecProfile) {
        var count = 0
        if (romConfig.customName != null) count++
        if (selectedExecProfile != null || romConfig.coreEngine != null) count++
        if (romConfig.cartridge != null) count++
        if (romConfig.region != null) count++
        if (romConfig.hleBiosFallback != null) count++
        if (romConfig.sh2Cache != null) count++
        if (romConfig.threadedVdp != null) count++
        if (romConfig.customVulkanDriverName != null) count++
        if (romConfig.videoRenderer != null) count++
        if (romConfig.internalResolutionScaling != null) count++
        if (romConfig.videoFiltering != null) count++
        if (romConfig.deinterlace != null) count++
        if (romConfig.transparentMesh != null) count++
        if (romConfig.widescreen169 != null) count++
        if (romConfig.aspectRatio != null) count++
        if (romConfig.overscanCrop != null) count++
        if (romConfig.depth3dMode != null) count++
        if (romConfig.depth3dStrength != null) count++
        if (romConfig.retroArchShaderPresetPath != null) count++
        if (romConfig.padTypeP1 != null) count++
        if (romConfig.inputMode != RomInputMode.GLOBAL) count++
        if (romConfig.layoutId != null) count++
        if (romConfig.retroAchievementsEnabled != null) count++
        count
    }

    val showSystem = selectedFilter == RomConfigCategory.ALL || selectedFilter == RomConfigCategory.SYSTEM_CORE
    val showGraphics = selectedFilter == RomConfigCategory.ALL || selectedFilter == RomConfigCategory.GRAPHICS_VULKAN
    val showControls = selectedFilter == RomConfigCategory.ALL || selectedFilter == RomConfigCategory.CONTROLS_LAYOUT

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = contentPadding.calculateStartPadding(LocalLayoutDirection.current),
                end = contentPadding.calculateEndPadding(LocalLayoutDirection.current),
            ),
    ) {
        // Summary Banner Card (exact STORM DS parity)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (activeOverridesCount > 0) colors.green.copy(alpha = 0.12f) else colors.surface2)
                .border(
                    width = 1.dp,
                    color = if (activeOverridesCount > 0) colors.green.copy(alpha = 0.45f) else colors.line,
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (activeOverridesCount > 0) colors.green.copy(alpha = 0.22f) else colors.surface3),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = null,
                        tint = if (activeOverridesCount > 0) colors.green else colors.text3,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeOverridesCount > 0) {
                            stringResource(R.string.v870_rom_config_overrides_count, activeOverridesCount)
                        } else {
                            stringResource(R.string.v870_rom_config_using_global)
                        },
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (activeOverridesCount > 0) {
                            stringResource(R.string.v870_rom_config_overrides_desc)
                        } else {
                            stringResource(R.string.v870_rom_config_global_desc)
                        },
                        color = colors.text3,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                    )
                }
                StormHintTrigger(
                    title = stringResource(R.string.rom_config),
                    message = stringResource(
                        if (activeOverridesCount > 0) {
                            R.string.v870_rom_config_overrides_desc
                        } else {
                            R.string.v870_rom_config_global_desc
                        },
                    ),
                )
            }
        }

        // Quick Category Filter Bar (exact STORM DS parity)
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RomConfigCategory.entries.forEach { cat ->
                val isSelected = selectedFilter == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) colors.green.copy(alpha = 0.22f) else colors.surface2)
                        .border(
                            width = if (isSelected) 1.dp else 0.5.dp,
                            color = if (isSelected) colors.green else colors.line,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .clickable { selectedFilter = cat }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(cat.titleRes),
                        color = if (isSelected) colors.green else colors.text2,
                        fontSize = 11.5.sp,
                        fontFamily = SpaceGrotesk,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        if (showSystem) {
            ConfigSection(title = stringResource(R.string.rom_details_configuration_tab)) {
                if (!rom.isCloudSgw) {
                    ConfigRow(
                        title = stringResource(R.string.label_rom_config_custom_name),
                        value = romConfig.customName ?: rom.name,
                        showDivider = false,
                        onClick = {
                            renameDialogState.show(
                                initialText = romConfig.customName ?: rom.name,
                                onConfirm = { newName ->
                                    onConfigUpdate(RomConfigUpdateEvent.CustomNameUpdate(newName.ifBlank { null }))
                                },
                            )
                        },
                    )
                }
                ConfigRow(
                    title = stringResource(R.string.saturn_console_model_title),
                    value = if (selectedConsoleModel == SaturnConsoleSystem.AUTO) {
                        val detected = SaturnConsoleSystem.detectForMetadata(
                            fileName = rom.fileName,
                            romName = rom.name,
                            format = if (rom.fileName.endsWith(".zip", ignoreCase = true)) "STV" else "",
                        )
                        "${selectedConsoleModel.localizedName(context)} (${detected.badgeLabel})"
                    } else {
                        selectedConsoleModel.localizedName(context)
                    },
                    showDivider = true,
                    onClick = {
                        consoleModelDialogState.show(
                            title = context.getString(R.string.saturn_console_model_title),
                            items = SaturnConsoleSystem.entries,
                            labelOf = { model ->
                                if (model == SaturnConsoleSystem.AUTO) {
                                    context.getString(R.string.saturn_console_auto)
                                } else {
                                    model.localizedName(context)
                                }
                            },
                            selected = selectedConsoleModel,
                            onSelect = { chosen ->
                                selectedConsoleModel = chosen
                                val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                                if (chosen == SaturnConsoleSystem.AUTO) {
                                    prefs.edit().remove(romModelPrefKey).apply()
                                } else {
                                    prefs.edit().putString(romModelPrefKey, chosen.prefValue).apply()
                                }
                            },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.storm_exec_profile_title),
                    value = selectedExecProfile?.let { execProfileLabel(it) }
                        ?: useGlobalWithValue(execProfileLabel(globalExecProfileValue)),
                    showDivider = true,
                    onClick = {
                        execProfileDialogState.show(
                            title = context.getString(R.string.storm_exec_profile_title),
                            items = listOf(null) + execProfileValues.toList(),
                            labelOf = { chosen ->
                                chosen?.let { execProfileLabel(it) }
                                    ?: useGlobalWithValue(execProfileLabel(globalExecProfileValue))
                            },
                            selected = selectedExecProfile,
                            onSelect = { chosen ->
                                selectedExecProfile = chosen
                                val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                                if (chosen == null) {
                                    prefs.edit().remove(romExecProfilePrefKey).apply()
                                    onConfigUpdate(RomConfigUpdateEvent.CoreEngineUpdate(null))
                                } else {
                                    prefs.edit().putString(romExecProfilePrefKey, chosen).apply()
                                    onConfigUpdate(RomConfigUpdateEvent.CoreEngineUpdate(SaturnCoreEngine.UNIFIED))
                                    if (chosen == "storm_threaded" || chosen == "ymir_threaded" || chosen == "hw_upscale") {
                                        onConfigUpdate(RomConfigUpdateEvent.ThreadedVdpUpdate(true))
                                    }
                                }
                            },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_cartridge_title),
                    value = romConfig.cartridge?.displayName ?: useGlobalWithValue(romConfig.globalCartridge.displayName),
                    showDivider = true,
                    onClick = {
                        cartridgeDialogState.show(
                            title = context.getString(R.string.saturn_cartridge_title),
                            items = listOf(null) + SaturnCartridge.entries,
                            labelOf = { it?.displayName ?: useGlobalWithValue(romConfig.globalCartridge.displayName) },
                            selected = romConfig.cartridge,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.CartridgeUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_region_title),
                    value = romConfig.region?.displayName ?: useGlobalWithValue(romConfig.globalRegion.displayName),
                    showDivider = true,
                    onClick = {
                        regionDialogState.show(
                            title = context.getString(R.string.saturn_region_title),
                            items = listOf(null) + SaturnRegion.entries,
                            labelOf = { it?.displayName ?: useGlobalWithValue(romConfig.globalRegion.displayName) },
                            selected = romConfig.region,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.RegionUpdate(it)) },
                        )
                    },
                )
            }

            ConfigSection(title = stringResource(R.string.saturn_cfg_section_hardware)) {
                ConfigRow(
                    title = stringResource(R.string.saturn_sh2_cache_title),
                    value = boolLabel(romConfig.sh2Cache, romConfig.globalSh2Cache),
                    showDivider = false,
                    hintMessage = stringResource(R.string.saturn_sh2_cache_summary),
                    onClick = {
                        sh2CacheDialogState.show(
                            title = context.getString(R.string.saturn_sh2_cache_title),
                            items = listOf(null, true, false),
                            labelOf = { boolLabel(it, romConfig.globalSh2Cache) },
                            selected = romConfig.sh2Cache,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.Sh2CacheUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_threaded_vdp_title),
                    value = boolLabel(romConfig.threadedVdp, romConfig.globalThreadedVdp),
                    showDivider = true,
                    hintMessage = stringResource(R.string.saturn_threaded_vdp_summary),
                    onClick = {
                        threadedVdpDialogState.show(
                            title = context.getString(R.string.saturn_threaded_vdp_title),
                            items = listOf(null, true, false),
                            labelOf = { boolLabel(it, romConfig.globalThreadedVdp) },
                            selected = romConfig.threadedVdp,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.ThreadedVdpUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_hle_bios_title),
                    value = boolLabel(romConfig.hleBiosFallback, romConfig.globalHleBiosFallback),
                    showDivider = true,
                    hintMessage = stringResource(R.string.saturn_hle_bios_summary),
                    onClick = {
                        hleBiosDialogState.show(
                            title = context.getString(R.string.saturn_hle_bios_title),
                            items = listOf(null, true, false),
                            labelOf = { boolLabel(it, romConfig.globalHleBiosFallback) },
                            selected = romConfig.hleBiosFallback,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.HleBiosFallbackUpdate(it)) },
                        )
                    },
                )
            }

            ConfigSection(title = stringResource(R.string.label_rom_config_retroachievements)) {
                ConfigRow(
                    title = stringResource(R.string.label_rom_config_retroachievements_for_rom),
                    value = retroAchievementsModeLabel(
                        context = context,
                        value = romConfig.retroAchievementsEnabled,
                        globalEnabled = romConfig.globalRetroAchievementsEnabled,
                    ),
                    showDivider = false,
                    onClick = {
                        retroAchievementsDialogState.show(
                            title = context.getString(R.string.label_rom_config_retroachievements_for_rom),
                            items = listOf(null, true, false),
                            labelOf = { value ->
                                retroAchievementsModeLabel(
                                    context = context,
                                    value = value,
                                    globalEnabled = romConfig.globalRetroAchievementsEnabled,
                                )
                            },
                            selected = romConfig.retroAchievementsEnabled,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.RetroAchievementsEnabledUpdate(it)) },
                        )
                    },
                )
            }
        }

        if (showGraphics) {
            ConfigSection(title = stringResource(R.string.label_rom_config_video)) {
                val globalVulkanDisplayLabel = romConfig.globalVulkanDriverDisplayName
                    ?: stringResource(R.string.vulkan_driver_system_title)
                val vulkanDriverLabel = if (!romConfig.isCustomVulkanDriverSupported) {
                    stringResource(R.string.rom_config_vulkan_driver_blocked_value)
                } else {
                    when (romConfig.customVulkanDriverName) {
                        null -> useGlobalWithValue(globalVulkanDisplayLabel)
                        "__SYSTEM__" -> stringResource(R.string.rom_config_vulkan_driver_system)
                        else -> romConfig.availableVulkanDrivers.firstOrNull { it.first == romConfig.customVulkanDriverName }?.second
                            ?: romConfig.customVulkanDriverName.orEmpty()
                    }
                }
                ConfigRow(
                    title = stringResource(R.string.rom_config_vulkan_driver),
                    value = vulkanDriverLabel,
                    enabled = romConfig.isCustomVulkanDriverSupported,
                    showDivider = false,
                    onClick = {
                        if (!romConfig.isCustomVulkanDriverSupported) return@ConfigRow
                        customVulkanDriverDialogState.show(
                            title = context.getString(R.string.rom_config_vulkan_driver),
                            items = romConfig.availableVulkanDrivers.map { it.first },
                            labelOf = { driverId ->
                                when (driverId) {
                                    null -> useGlobalWithValue(globalVulkanDisplayLabel)
                                    "__SYSTEM__" -> context.getString(R.string.rom_config_vulkan_driver_system)
                                    else -> romConfig.availableVulkanDrivers.firstOrNull { it.first == driverId }?.second ?: (driverId ?: "")
                                }
                            },
                            selected = romConfig.customVulkanDriverName,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.CustomVulkanDriverUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.video_renderer),
                    value = romConfig.videoRenderer?.let(::rendererName)
                        ?: useGlobalWithValue(rendererName(romConfig.globalVideoRenderer)),
                    showDivider = true,
                    onClick = {
                        videoRendererDialogState.show(
                            title = context.getString(R.string.video_renderer),
                            items = rendererItems,
                            labelOf = { r -> r?.let(::rendererName) ?: useGlobalWithValue(rendererName(romConfig.globalVideoRenderer)) },
                            selected = romConfig.videoRenderer,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.VideoRendererUpdate(it)) },
                        )
                    },
                )
                AnimatedVisibility(visible = effectiveRenderer != VideoRenderer.SOFTWARE) {
                    ConfigRow(
                        title = stringResource(R.string.internal_resolution),
                        value = romConfig.internalResolutionScaling?.let(::resolutionLabel)
                            ?: useGlobalWithValue(resolutionLabel(romConfig.globalInternalResolutionScaling)),
                        showDivider = true,
                        onClick = {
                            internalResolutionDialogState.show(
                                title = context.getString(R.string.internal_resolution),
                                items = listOf(null) + saturnResolutionValues,
                                labelOf = { s ->
                                    s?.let(::resolutionLabel)
                                        ?: useGlobalWithValue(resolutionLabel(romConfig.globalInternalResolutionScaling))
                                },
                                selected = romConfig.internalResolutionScaling,
                                onSelect = { onConfigUpdate(RomConfigUpdateEvent.InternalResolutionScalingUpdate(it)) },
                            )
                        },
                    )
                }
                ConfigRow(
                    title = stringResource(R.string.video_filtering),
                    value = romConfig.videoFiltering?.let(::filteringLabel)
                        ?: useGlobalWithValue(filteringLabel(romConfig.globalVideoFiltering)),
                    showDivider = true,
                    onClick = {
                        videoFilteringDialogState.show(
                            title = context.getString(R.string.video_filtering),
                            items = filteringItems,
                            labelOf = { f ->
                                f?.let(::filteringLabel) ?: useGlobalWithValue(filteringLabel(romConfig.globalVideoFiltering))
                            },
                            selected = romConfig.videoFiltering,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.VideoFilteringUpdate(it)) },
                        )
                    },
                )
                AnimatedVisibility(visible = effectiveRenderer != VideoRenderer.SOFTWARE && effectiveFiltering == VideoFiltering.RETROARCH) {
                    ConfigRow(
                        title = stringResource(R.string.video_retroarch_shader_preset_title),
                        value = romConfig.retroArchShaderPresetPath
                            ?: useGlobalWithValue(romConfig.globalRetroArchShaderPresetPath ?: stringResource(R.string.not_set)),
                        showDivider = true,
                        onClick = {
                            retroArchPresetPathDialogState.show(
                                initialText = romConfig.retroArchShaderPresetPath.orEmpty(),
                                onConfirm = {
                                    onConfigUpdate(RomConfigUpdateEvent.RetroArchShaderPresetPathUpdate(it.ifBlank { null }))
                                },
                            )
                        },
                    )
                }
                ConfigRow(
                    title = stringResource(R.string.saturn_aspect_ratio_title),
                    value = romConfig.aspectRatio?.displayLabel(context)
                        ?: useGlobalWithValue(romConfig.globalAspectRatio.displayLabel(context)),
                    showDivider = true,
                    onClick = {
                        aspectRatioDialogState.show(
                            title = context.getString(R.string.saturn_aspect_ratio_title),
                            items = listOf(null) + SaturnAspectRatio.entries,
                            labelOf = {
                                it?.displayLabel(context)
                                    ?: useGlobalWithValue(romConfig.globalAspectRatio.displayLabel(context))
                            },
                            selected = romConfig.aspectRatio,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.AspectRatioUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_overscan_crop_title),
                    value = romConfig.overscanCrop?.let { "$it px" }
                        ?: useGlobalWithValue("${romConfig.globalOverscanCrop} px"),
                    showDivider = true,
                    hintMessage = stringResource(R.string.saturn_overscan_crop_summary),
                    onClick = {
                        overscanCropDialogState.show(
                            title = context.getString(R.string.saturn_overscan_crop_title),
                            items = listOf(null, 0, 4, 8, 12, 16),
                            labelOf = { v ->
                                v?.let { "$it px" } ?: useGlobalWithValue("${romConfig.globalOverscanCrop} px")
                            },
                            selected = romConfig.overscanCrop,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.OverscanCropUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_deinterlace_title),
                    value = boolLabel(romConfig.deinterlace, romConfig.globalDeinterlace),
                    showDivider = true,
                    hintMessage = stringResource(R.string.saturn_deinterlace_summary),
                    onClick = {
                        deinterlaceDialogState.show(
                            title = context.getString(R.string.saturn_deinterlace_title),
                            items = listOf(null, true, false),
                            labelOf = { boolLabel(it, romConfig.globalDeinterlace) },
                            selected = romConfig.deinterlace,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.DeinterlaceUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_mesh_smoothing_title),
                    value = boolLabel(romConfig.transparentMesh, romConfig.globalTransparentMesh),
                    showDivider = true,
                    hintMessage = stringResource(R.string.saturn_mesh_smoothing_summary),
                    onClick = {
                        transparentMeshDialogState.show(
                            title = context.getString(R.string.saturn_mesh_smoothing_title),
                            items = listOf(null, true, false),
                            labelOf = { boolLabel(it, romConfig.globalTransparentMesh) },
                            selected = romConfig.transparentMesh,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.TransparentMeshUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_widescreen_title),
                    value = boolLabel(romConfig.widescreen169, romConfig.globalWidescreen169),
                    showDivider = true,
                    hintMessage = stringResource(R.string.saturn_widescreen_summary),
                    onClick = {
                        widescreenDialogState.show(
                            title = context.getString(R.string.saturn_widescreen_title),
                            items = listOf(null, true, false),
                            labelOf = { boolLabel(it, romConfig.globalWidescreen169) },
                            selected = romConfig.widescreen169,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.Widescreen169Update(it)) },
                        )
                    },
                )
            }

            ConfigSection(title = stringResource(R.string.saturn_depth_3d_title)) {
                ConfigRow(
                    title = stringResource(R.string.saturn_depth_3d_title),
                    value = romConfig.depth3dMode?.localizedName(context)
                        ?: useGlobalWithValue(romConfig.globalDepth3dMode.localizedName(context)),
                    showDivider = false,
                    onClick = {
                        depth3dModeDialogState.show(
                            title = context.getString(R.string.saturn_depth_3d_title),
                            items = listOf(null) + SaturnDepth3dMode.entries,
                            labelOf = {
                                it?.localizedName(context) ?: useGlobalWithValue(romConfig.globalDepth3dMode.localizedName(context))
                            },
                            selected = romConfig.depth3dMode,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.Depth3dModeUpdate(it)) },
                        )
                    },
                )
                ConfigRow(
                    title = stringResource(R.string.saturn_depth_3d_strength_title),
                    value = romConfig.depth3dStrength?.let { "$it%" }
                        ?: useGlobalWithValue("${romConfig.globalDepth3dStrength}%"),
                    showDivider = true,
                    onClick = {
                        depth3dStrengthDialogState.show(
                            title = context.getString(R.string.saturn_depth_3d_strength_title),
                            items = listOf(null, 15, 25, 35, 50, 75, 100),
                            labelOf = { s ->
                                s?.let { "$it%" } ?: useGlobalWithValue("${romConfig.globalDepth3dStrength}%")
                            },
                            selected = romConfig.depth3dStrength,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.Depth3dStrengthUpdate(it)) },
                        )
                    },
                )
            }
        }

        if (showControls) {
            ConfigSection(title = stringResource(R.string.label_rom_config_input_mode)) {
                ConfigRow(
                    title = stringResource(R.string.saturn_pad_type_title),
                    value = romConfig.padTypeP1?.displayName ?: useGlobalWithValue(romConfig.globalPadTypeP1.displayName),
                    showDivider = false,
                    onClick = {
                        padTypeDialogState.show(
                            title = context.getString(R.string.saturn_pad_type_title),
                            items = listOf(null) + SaturnPadType.entries,
                            labelOf = { it?.displayName ?: useGlobalWithValue(romConfig.globalPadTypeP1.displayName) },
                            selected = romConfig.padTypeP1,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.PadTypeUpdate(it)) },
                        )
                    },
                )
                val globalInputModeLabel = stringResource(R.string.global_controller_mapping)
                ConfigRow(
                    title = stringResource(R.string.label_rom_config_input_mode),
                    value = if (romConfig.inputMode == RomInputMode.GLOBAL) {
                        useGlobalWithValue(globalInputModeLabel)
                    } else {
                        inputModeOptions.getOrNull(romConfig.inputMode.ordinal) ?: romConfig.inputMode.name
                    },
                    showDivider = true,
                    onClick = {
                        inputModeDialogState.show(
                            title = context.getString(R.string.label_rom_config_input_mode),
                            items = RomInputMode.entries.toList(),
                            labelOf = {
                                if (it == RomInputMode.GLOBAL) {
                                    useGlobalWithValue(globalInputModeLabel)
                                } else {
                                    inputModeOptions.getOrNull(it.ordinal) ?: it.name
                                }
                            },
                            selected = romConfig.inputMode,
                            onSelect = { onConfigUpdate(RomConfigUpdateEvent.InputModeUpdate(it)) },
                        )
                    },
                )
                AnimatedVisibility(visible = romConfig.inputMode == RomInputMode.CUSTOM) {
                    ConfigRow(
                        title = stringResource(R.string.label_rom_config_custom_input_mapping),
                        value = stringResource(R.string.edit),
                        showDivider = true,
                        onClick = {
                            customInputSetupLauncher.launch(InputSetupActivity.getRomCustomIntent(context, rom))
                        },
                    )
                }
            }

            ConfigSection(title = stringResource(R.string.layouts)) {
                val globalLayoutLabel = romConfig.globalLayoutName ?: stringResource(R.string.not_set)
                ConfigRow(
                    title = stringResource(R.string.layouts),
                    value = romConfig.layoutName ?: useGlobalWithValue(globalLayoutLabel),
                    showDivider = false,
                    onClick = {
                        val intent = Intent(context, LayoutSelectorActivity::class.java).apply {
                            putExtra(LayoutSelectorActivity.KEY_SELECTED_LAYOUT_ID, romConfig.layoutId?.toString())
                        }
                        layoutSelectorLauncher.launch(intent)
                    },
                )
            }
        }

        if (activeOverridesCount > 0) {
            ConfigSection(title = stringResource(R.string.reset_rom_config_section)) {
                ConfigRow(
                    title = stringResource(R.string.reset_rom_config_title),
                    value = stringResource(R.string.action_reset),
                    showDivider = false,
                    onClick = { showResetConfirmDialog = true },
                )
            }
        }

        Spacer(Modifier.height(contentPadding.calculateBottomPadding() + 96.dp))
    }

    if (showResetConfirmDialog) {
        StormModalDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            backgroundColor = colors.surface,
            title = {
                Text(
                    text = stringResource(R.string.reset_rom_config_title),
                    color = colors.text,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.reset_rom_config_confirm_message),
                    color = colors.text2,
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                ApplyImmersiveDialogWindow()
                TextButton(
                    onClick = {
                        showResetConfirmDialog = false
                        selectedConsoleModel = SaturnConsoleSystem.AUTO
                        selectedExecProfile = null
                        PreferenceManager.getDefaultSharedPreferences(context).edit()
                            .remove(romModelPrefKey)
                            .remove(romExecProfilePrefKey)
                            .apply()
                        onConfigUpdate(RomConfigUpdateEvent.ResetToDefaults(preserveCustomName = true))
                    },
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = colors.red,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.text3,
                    )
                }
            },
        )
    }

    TextInputDialog(
        title = stringResource(R.string.label_rom_config_custom_name),
        dialogState = renameDialogState,
        textValidator = { true },
        onDelete = { onConfigUpdate(RomConfigUpdateEvent.CustomNameUpdate(null)) },
    )
    TextInputDialog(
        title = stringResource(R.string.video_retroarch_shader_preset_title),
        dialogState = retroArchPresetPathDialogState,
        textValidator = { true },
        onDelete = { onConfigUpdate(RomConfigUpdateEvent.RetroArchShaderPresetPathUpdate(null)) },
    )
    SingleChoiceDialog(consoleModelDialogState)
    SingleChoiceDialog(execProfileDialogState)
    SingleChoiceDialog(cartridgeDialogState)
    SingleChoiceDialog(regionDialogState)
    SingleChoiceDialog(hleBiosDialogState)
    SingleChoiceDialog(sh2CacheDialogState)
    SingleChoiceDialog(threadedVdpDialogState)
    SingleChoiceDialog(customVulkanDriverDialogState)
    SingleChoiceDialog(videoRendererDialogState)
    SingleChoiceDialog(internalResolutionDialogState)
    SingleChoiceDialog(videoFilteringDialogState)
    SingleChoiceDialog(deinterlaceDialogState)
    SingleChoiceDialog(transparentMeshDialogState)
    SingleChoiceDialog(widescreenDialogState)
    SingleChoiceDialog(aspectRatioDialogState)
    SingleChoiceDialog(overscanCropDialogState)
    SingleChoiceDialog(depth3dModeDialogState)
    SingleChoiceDialog(depth3dStrengthDialogState)
    SingleChoiceDialog(padTypeDialogState)
    SingleChoiceDialog(inputModeDialogState)
    SingleChoiceDialog(retroAchievementsDialogState)
}

private fun retroAchievementsModeLabel(context: Context, value: Boolean?, globalEnabled: Boolean): String {
    return when (value) {
        null -> context.getString(
            if (globalEnabled) {
                R.string.retro_achievements_global_enabled
            } else {
                R.string.retro_achievements_global_disabled
            },
        )
        true -> context.getString(
            if (globalEnabled) {
                R.string.retro_achievements_enabled
            } else {
                R.string.retro_achievements_enabled_global_disabled
            },
        )
        false -> context.getString(R.string.retro_achievements_disabled)
    }
}
