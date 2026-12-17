package com.stormsaturn.emulator.ui.romdetails

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.domain.model.rom.config.RomInputMode
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.RomIconProvider
import com.stormsaturn.emulator.parcelables.RomParcelable
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUiState
import com.stormsaturn.emulator.ui.romdetails.model.RomConfigUpdateEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RomDetailsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val romDetailsUiMapper: RomDetailsUiMapper,
    private val romsRepository: RomsRepository,
    private val settingsRepository: SettingsRepository,
    private val romIconProvider: RomIconProvider,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _rom = MutableStateFlow(requireNotNull(savedStateHandle.get<RomParcelable>(RomDetailsActivity.KEY_ROM)).rom)
    val rom = _rom.asStateFlow()

    private val _romConfig = MutableStateFlow(_rom.value.config)
    private val _romConfigUiState = MutableStateFlow<RomConfigUiState>(RomConfigUiState.Loading)
    val romConfigUiState = _romConfigUiState.asStateFlow()

    init {
        viewModelScope.launch {
            romsRepository.getRomAtUri(_rom.value.uri)?.let { latest ->
                _rom.value = latest
                _romConfig.value = latest.config
            }
            _romConfig.collect { cfg ->
                _romConfigUiState.value = RomConfigUiState.Ready(
                    romDetailsUiMapper.mapRomConfigToUi(cfg, settingsRepository),
                )
            }
        }
    }

    fun onRomConfigUpdateEvent(event: RomConfigUpdateEvent) {
        val current = _romConfig.value
        val updated = when (event) {
            is RomConfigUpdateEvent.CustomNameUpdate -> current.copy(customName = event.customName)
            is RomConfigUpdateEvent.InputModeUpdate -> current.copy(
                inputMode = event.inputMode,
                customControllerConfiguration = if (event.inputMode == RomInputMode.CUSTOM && current.customControllerConfiguration == null) {
                    settingsRepository.getControllerConfiguration()
                } else {
                    current.customControllerConfiguration
                },
            )
            is RomConfigUpdateEvent.LayoutUpdate -> current.copy(layoutId = event.newLayoutId)
            is RomConfigUpdateEvent.CoreEngineUpdate -> current.copy(coreEngine = event.coreEngine)
            is RomConfigUpdateEvent.CartridgeUpdate -> current.copy(cartridge = event.cartridge)
            is RomConfigUpdateEvent.RegionUpdate -> current.copy(region = event.region)
            is RomConfigUpdateEvent.PadTypeUpdate -> current.copy(padTypeP1 = event.padType)
            is RomConfigUpdateEvent.HleBiosFallbackUpdate -> current.copy(hleBiosFallback = event.enabled)
            is RomConfigUpdateEvent.Sh2CacheUpdate -> current.copy(sh2Cache = event.enabled)
            is RomConfigUpdateEvent.ThreadedVdpUpdate -> current.copy(threadedVdp = event.enabled)
            is RomConfigUpdateEvent.VideoRendererUpdate -> current.copy(videoRenderer = event.videoRenderer)
            is RomConfigUpdateEvent.InternalResolutionScalingUpdate -> current.copy(internalResolutionScaling = event.internalResolutionScaling)
            is RomConfigUpdateEvent.VideoFilteringUpdate -> current.copy(videoFiltering = event.videoFiltering)
            is RomConfigUpdateEvent.DeinterlaceUpdate -> current.copy(deinterlace = event.enabled)
            is RomConfigUpdateEvent.TransparentMeshUpdate -> current.copy(transparentMesh = event.enabled)
            is RomConfigUpdateEvent.Widescreen169Update -> current.copy(widescreen169 = event.enabled)
            is RomConfigUpdateEvent.AspectRatioUpdate -> current.copy(aspectRatio = event.aspectRatio)
            is RomConfigUpdateEvent.OverscanCropUpdate -> current.copy(overscanCrop = event.lines)
            is RomConfigUpdateEvent.RetroArchShaderPresetPathUpdate -> current.copy(retroArchShaderPresetPath = event.presetPath)
            is RomConfigUpdateEvent.RetroAchievementsEnabledUpdate -> current.copy(retroAchievementsEnabled = event.enabled)
            is RomConfigUpdateEvent.Depth3dModeUpdate -> current.copy(depth3dMode = event.mode)
            is RomConfigUpdateEvent.Depth3dStrengthUpdate -> current.copy(depth3dStrength = event.strength)
            is RomConfigUpdateEvent.CustomVulkanDriverUpdate -> current.copy(customVulkanDriverName = event.driverName)
            is RomConfigUpdateEvent.ResetToDefaults -> RomConfig.default().copy(
                customName = if (event.preserveCustomName) current.customName else null,
            )
        }
        _romConfig.value = updated
        val nextRom = _rom.value.copy(config = updated)
        _rom.value = nextRom
        viewModelScope.launch {
            romsRepository.updateRomConfig(nextRom, updated)
        }
    }

    fun onCustomInputConfigEdited() {
        val current = _romConfig.value
        onRomConfigUpdateEvent(RomConfigUpdateEvent.InputModeUpdate(current.inputMode))
    }

    fun getRom(): Rom = _rom.value

    fun refreshRom() {
        viewModelScope.launch {
            romsRepository.getRomAtUri(_rom.value.uri)?.let { latest ->
                _rom.value = latest
            }
        }
    }
}
