package com.stormsaturn.emulator.ui.romdetails

import android.content.Context
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.domain.repositories.LayoutsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUiModel

class RomDetailsUiMapper(
    private val context: Context,
    private val layoutsRepository: LayoutsRepository,
) {
    suspend fun mapRomConfigToUi(
        romConfig: RomConfig,
        settingsRepository: SettingsRepository,
    ): RomConfigUiModel {
        val installedDrivers = runCatching { settingsRepository.getInstalledVulkanDrivers() }.getOrDefault(emptyList())
        val driverOptions = buildList<Pair<String?, String>> {
            add(null to "")
            add("__SYSTEM__" to "")
            installedDrivers.forEach { d ->
                add(d.driverName to d.displayName)
            }
        }
        val globalDriverLabel = if (settingsRepository.getVulkanDriverMode() == com.stormsaturn.emulator.domain.model.VulkanDriverMode.CUSTOM) {
            settingsRepository.getCustomVulkanDriverDisplayName()
        } else {
            null
        }
        val isAdreno = runCatching {
            com.stormsaturn.emulator.impl.AdrenoVulkanDriverSupport.supportsCustomDrivers(context)
        }.getOrDefault(true)
        return RomConfigUiModel(
            customName = romConfig.customName,
            layoutId = romConfig.layoutId,
            layoutName = romConfig.layoutId?.let { layoutsRepository.getLayout(it)?.name },
            globalLayoutName = layoutsRepository.getGlobalLayoutPlaceholder().name,
            inputMode = romConfig.inputMode,
            coreEngine = romConfig.coreEngine,
            globalCoreEngine = settingsRepository.getSaturnCoreEngine(),
            cartridge = romConfig.cartridge,
            globalCartridge = settingsRepository.getSaturnCartridge(),
            region = romConfig.region,
            globalRegion = settingsRepository.getSaturnRegion(),
            padTypeP1 = romConfig.padTypeP1,
            globalPadTypeP1 = settingsRepository.getSaturnPadTypeP1(),
            hleBiosFallback = romConfig.hleBiosFallback,
            globalHleBiosFallback = settingsRepository.isHleBiosFallbackEnabled(),
            sh2Cache = romConfig.sh2Cache,
            globalSh2Cache = settingsRepository.isSh2CacheEnabled(),
            threadedVdp = romConfig.threadedVdp,
            globalThreadedVdp = settingsRepository.isThreadedVdpEnabled(),
            videoRenderer = romConfig.videoRenderer,
            globalVideoRenderer = settingsRepository.getCurrentVideoRenderer(),
            internalResolutionScaling = romConfig.internalResolutionScaling,
            globalInternalResolutionScaling = settingsRepository.getCurrentInternalResolutionScaling(),
            videoFiltering = romConfig.videoFiltering,
            globalVideoFiltering = settingsRepository.getCurrentVideoFiltering(),
            deinterlace = romConfig.deinterlace,
            globalDeinterlace = settingsRepository.isDeinterlaceEnabled(),
            transparentMesh = romConfig.transparentMesh,
            globalTransparentMesh = settingsRepository.isTransparentMeshEnabled(),
            widescreen169 = romConfig.widescreen169,
            globalWidescreen169 = settingsRepository.isWidescreen169Enabled(),
            aspectRatio = romConfig.aspectRatio,
            globalAspectRatio = settingsRepository.getSaturnAspectRatio(),
            overscanCrop = romConfig.overscanCrop,
            globalOverscanCrop = settingsRepository.getOverscanCrop(),
            retroArchShaderPresetPath = romConfig.retroArchShaderPresetPath,
            globalRetroArchShaderPresetPath = settingsRepository.getSaturnShaderPreset(),
            retroAchievementsEnabled = romConfig.retroAchievementsEnabled,
            globalRetroAchievementsEnabled = settingsRepository.isRetroAchievementsEnabled(),
            depth3dMode = romConfig.depth3dMode,
            globalDepth3dMode = settingsRepository.getDepth3dMode(),
            depth3dStrength = romConfig.depth3dStrength,
            globalDepth3dStrength = settingsRepository.getDepth3dStrength(),
            customVulkanDriverName = romConfig.customVulkanDriverName,
            globalVulkanDriverDisplayName = globalDriverLabel,
            availableVulkanDrivers = driverOptions,
            isCustomVulkanDriverSupported = isAdreno,
        )
    }
}
