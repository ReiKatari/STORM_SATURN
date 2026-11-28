package com.stormsaturn.emulator.ui.romdetails.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.*
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUiModel
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUiState
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUpdateEvent
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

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
    when (romConfigUiState) {
        is RomConfigUiState.Loading -> Box(modifier.padding(contentPadding), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = watermelon.green)
        }
        is RomConfigUiState.Ready -> RomConfigContent(
            modifier = modifier,
            contentPadding = contentPadding,
            rom = rom,
            model = romConfigUiState.romConfigUiModel,
            onConfigUpdate = onConfigUpdate,
        )
    }
}

@Composable
private fun RomConfigContent(
    modifier: Modifier,
    contentPadding: PaddingValues,
    rom: Rom,
    model: RomConfigUiModel,
    onConfigUpdate: (RomConfigUpdateEvent) -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RomSaturnToolsCard(
            rom = rom,
            selectedCoreEngine = model.coreEngine,
            onSelectCoreEngine = { onConfigUpdate(RomConfigUpdateEvent.CoreEngineUpdate(it)) },
        )

        ConfigSection(stringResource(R.string.saturn_cfg_section_hardware)) {
            ChipChoiceRow(
                title = stringResource(R.string.saturn_cartridge_title),
                options = listOf(null to stringResource(R.string.saturn_cfg_global_fmt, model.globalCartridge.displayName)) +
                    SaturnCartridge.entries.map { it to it.displayName },
                selected = model.cartridge,
                onSelect = { onConfigUpdate(RomConfigUpdateEvent.CartridgeUpdate(it)) },
            )
            ChipChoiceRow(
                title = stringResource(R.string.saturn_region_title),
                options = listOf(null to stringResource(R.string.saturn_cfg_global_fmt, model.globalRegion.code)) +
                    SaturnRegion.entries.map { it to it.displayName },
                selected = model.region,
                onSelect = { onConfigUpdate(RomConfigUpdateEvent.RegionUpdate(it)) },
            )
            ChipChoiceRow(
                title = stringResource(R.string.saturn_pad_type_title),
                options = listOf(null to stringResource(R.string.saturn_cfg_global_fmt, model.globalPadTypeP1.displayName)) +
                    SaturnPadType.entries.map { it to it.displayName },
                selected = model.padTypeP1,
                onSelect = { onConfigUpdate(RomConfigUpdateEvent.PadTypeUpdate(it)) },
            )
            TriStateToggleRow(stringResource(R.string.saturn_sh2_cache_title), model.sh2Cache, model.globalSh2Cache) {
                onConfigUpdate(RomConfigUpdateEvent.Sh2CacheUpdate(it))
            }
            TriStateToggleRow(stringResource(R.string.saturn_threaded_vdp_title), model.threadedVdp, model.globalThreadedVdp) {
                onConfigUpdate(RomConfigUpdateEvent.ThreadedVdpUpdate(it))
            }
            TriStateToggleRow(stringResource(R.string.saturn_hle_bios_title), model.hleBiosFallback, model.globalHleBiosFallback) {
                onConfigUpdate(RomConfigUpdateEvent.HleBiosFallbackUpdate(it))
            }
        }

        ConfigSection(stringResource(R.string.saturn_cfg_section_video)) {
            val rendererLabel = { r: VideoRenderer ->
                when (r) {
                    VideoRenderer.VULKAN -> context.getString(R.string.saturn_cfg_renderer_vulkan)
                    VideoRenderer.OPENGL -> context.getString(R.string.saturn_cfg_renderer_gles)
                    VideoRenderer.SOFTWARE -> context.getString(R.string.saturn_renderer_software)
                    VideoRenderer.COMPUTE -> "Compute"
                }
            }
            ChipChoiceRow(
                title = stringResource(R.string.saturn_cfg_renderer),
                options = listOf(
                    null to stringResource(R.string.saturn_cfg_global_fmt, rendererLabel(model.globalVideoRenderer)),
                    VideoRenderer.VULKAN to stringResource(R.string.saturn_cfg_renderer_vulkan),
                    VideoRenderer.OPENGL to stringResource(R.string.saturn_cfg_renderer_gles),
                    VideoRenderer.SOFTWARE to stringResource(R.string.saturn_renderer_software),
                ),
                selected = model.videoRenderer,
                onSelect = { onConfigUpdate(RomConfigUpdateEvent.VideoRendererUpdate(it)) },
            )
            ChipChoiceRow(
                title = stringResource(R.string.saturn_cfg_internal_resolution),
                options = listOf(
                    null to stringResource(R.string.saturn_cfg_global_fmt, "${model.globalInternalResolutionScaling}x"),
                    1 to "1x",
                    2 to "2x",
                    3 to "3x",
                    4 to "4x",
                    6 to "6x",
                    8 to "8x",
                ),
                selected = model.internalResolutionScaling,
                onSelect = { onConfigUpdate(RomConfigUpdateEvent.InternalResolutionScalingUpdate(it)) },
            )
            ChipChoiceRow(
                title = stringResource(R.string.saturn_aspect_ratio_title),
                options = listOf(null to stringResource(R.string.saturn_cfg_global_fmt, model.globalAspectRatio.displayLabel(context))) +
                    SaturnAspectRatio.entries.map { it to it.displayLabel(context) },
                selected = model.aspectRatio,
                onSelect = { onConfigUpdate(RomConfigUpdateEvent.AspectRatioUpdate(it)) },
            )
            ChipChoiceRow(
                title = stringResource(R.string.saturn_depth_3d_title),
                options = listOf(null to stringResource(R.string.saturn_cfg_global_fmt, model.globalDepth3dMode.displayName)) +
                    SaturnDepth3dMode.entries.map { it to it.displayName },
                selected = model.depth3dMode,
                onSelect = { onConfigUpdate(RomConfigUpdateEvent.Depth3dModeUpdate(it)) },
            )
            TriStateToggleRow(stringResource(R.string.saturn_deinterlace_title), model.deinterlace, model.globalDeinterlace) {
                onConfigUpdate(RomConfigUpdateEvent.DeinterlaceUpdate(it))
            }
            TriStateToggleRow(stringResource(R.string.saturn_mesh_smoothing_title), model.transparentMesh, model.globalTransparentMesh) {
                onConfigUpdate(RomConfigUpdateEvent.TransparentMeshUpdate(it))
            }
            TriStateToggleRow(stringResource(R.string.saturn_widescreen_title), model.widescreen169, model.globalWidescreen169) {
                onConfigUpdate(RomConfigUpdateEvent.Widescreen169Update(it))
            }
        }

        ConfigSection(stringResource(R.string.retroachievements)) {
            TriStateToggleRow(stringResource(R.string.label_rom_config_retroachievements_for_rom), model.retroAchievementsEnabled, model.globalRetroAchievementsEnabled) {
                onConfigUpdate(RomConfigUpdateEvent.RetroAchievementsEnabledUpdate(it))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.red.copy(alpha = 0.14f))
                .border(1.dp, colors.red.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .clickable { onConfigUpdate(RomConfigUpdateEvent.ResetToDefaults(preserveCustomName = true)) }
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.saturn_cfg_reset_overrides), color = colors.red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ConfigSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = watermelon
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title.uppercase(),
            color = colors.green,
            fontFamily = SpaceGrotesk,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
        )
        content()
    }
}

@Composable
private fun <T> ChipChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val colors = watermelon
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = title, color = colors.text2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) colors.green.copy(alpha = 0.16f) else colors.surface2)
                    .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(8.dp))
                    .clickable { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = label,
                    color = if (active) colors.green else colors.text,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun TriStateToggleRow(
    title: String,
    value: Boolean?,
    globalDefault: Boolean,
    onSelect: (Boolean?) -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, color = colors.text, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        val onStr = stringResource(R.string.saturn_cfg_on)
        val offStr = stringResource(R.string.saturn_cfg_off)
        val label = when (value) {
            null -> stringResource(R.string.saturn_cfg_global_fmt, if (globalDefault) onStr else offStr)
            true -> onStr
            false -> offStr
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface2)
                .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                .clickable {
                    val next = when (value) {
                        null -> true
                        true -> false
                        false -> null
                    }
                    onSelect(next)
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(text = label, color = colors.green, fontFamily = WatermelonMono, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
