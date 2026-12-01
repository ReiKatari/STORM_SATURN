package com.stormsaturn.emulator.domain.model.rom.config

import com.stormsaturn.emulator.domain.model.ControllerConfiguration
import com.stormsaturn.emulator.domain.model.SaturnAspectRatio
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.domain.model.SaturnPadType
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.VideoFiltering
import com.stormsaturn.emulator.domain.model.VideoRenderer
import java.util.UUID

data class RomConfig(
    val layoutId: UUID? = null,
    val customName: String? = null,
    val inputMode: RomInputMode = RomInputMode.GLOBAL,
    val customControllerConfiguration: ControllerConfiguration? = null,
    val coreEngine: SaturnCoreEngine? = null,
    val cartridge: SaturnCartridge? = null,
    val region: SaturnRegion? = null,
    val padTypeP1: SaturnPadType? = null,
    val hleBiosFallback: Boolean? = null,
    val sh2Cache: Boolean? = null,
    val threadedVdp: Boolean? = null,
    val videoRenderer: VideoRenderer? = null,
    val internalResolutionScaling: Int? = null,
    val videoFiltering: VideoFiltering? = null,
    val deinterlace: Boolean? = null,
    val transparentMesh: Boolean? = null,
    val widescreen169: Boolean? = null,
    val aspectRatio: SaturnAspectRatio? = null,
    val overscanCrop: Int? = null,
    val retroArchShaderPresetPath: String? = null,
    val retroArchShaderParameters: String? = null,
    val retroAchievementsEnabled: Boolean? = null,
    val depth3dMode: SaturnDepth3dMode? = null,
    val depth3dStrength: Int? = null,
    val translatorSourceLang: String? = null,
    val fastForwardSpeedMultiplier: Float? = null,
    val customVulkanDriverName: String? = null,
    val consoleModel: SaturnConsoleSystem? = null,
) {
    fun getEffectiveControllerConfiguration(globalConfiguration: ControllerConfiguration): ControllerConfiguration {
        return if (inputMode == RomInputMode.CUSTOM) {
            customControllerConfiguration ?: globalConfiguration
        } else {
            globalConfiguration
        }
    }

    companion object {
        fun default() = RomConfig()
    }
}
