package com.stormsaturn.emulator.ui.romdetails.model

import com.stormsaturn.emulator.domain.model.*
import com.stormsaturn.emulator.domain.model.rom.config.RomInputMode
import java.util.UUID

sealed class RomConfigUpdateEvent {
    data class CustomNameUpdate(val customName: String?) : RomConfigUpdateEvent()
    data class InputModeUpdate(val inputMode: RomInputMode) : RomConfigUpdateEvent()
    data class LayoutUpdate(val newLayoutId: UUID?) : RomConfigUpdateEvent()
    data class CoreEngineUpdate(val coreEngine: SaturnCoreEngine?) : RomConfigUpdateEvent()
    data class CartridgeUpdate(val cartridge: SaturnCartridge?) : RomConfigUpdateEvent()
    data class RegionUpdate(val region: SaturnRegion?) : RomConfigUpdateEvent()
    data class PadTypeUpdate(val padType: SaturnPadType?) : RomConfigUpdateEvent()
    data class HleBiosFallbackUpdate(val enabled: Boolean?) : RomConfigUpdateEvent()
    data class Sh2CacheUpdate(val enabled: Boolean?) : RomConfigUpdateEvent()
    data class ThreadedVdpUpdate(val enabled: Boolean?) : RomConfigUpdateEvent()
    data class VideoRendererUpdate(val videoRenderer: VideoRenderer?) : RomConfigUpdateEvent()
    data class InternalResolutionScalingUpdate(val internalResolutionScaling: Int?) : RomConfigUpdateEvent()
    data class VideoFilteringUpdate(val videoFiltering: VideoFiltering?) : RomConfigUpdateEvent()
    data class DeinterlaceUpdate(val enabled: Boolean?) : RomConfigUpdateEvent()
    data class TransparentMeshUpdate(val enabled: Boolean?) : RomConfigUpdateEvent()
    data class Widescreen169Update(val enabled: Boolean?) : RomConfigUpdateEvent()
    data class AspectRatioUpdate(val aspectRatio: SaturnAspectRatio?) : RomConfigUpdateEvent()
    data class OverscanCropUpdate(val lines: Int?) : RomConfigUpdateEvent()
    data class RetroArchShaderPresetPathUpdate(val presetPath: String?) : RomConfigUpdateEvent()
    data class RetroAchievementsEnabledUpdate(val enabled: Boolean?) : RomConfigUpdateEvent()
    data class Depth3dModeUpdate(val mode: SaturnDepth3dMode?) : RomConfigUpdateEvent()
    data class Depth3dStrengthUpdate(val strength: Int?) : RomConfigUpdateEvent()
    data class CustomVulkanDriverUpdate(val driverName: String?) : RomConfigUpdateEvent()
    data class ResetToDefaults(val preserveCustomName: Boolean = true) : RomConfigUpdateEvent()
}
