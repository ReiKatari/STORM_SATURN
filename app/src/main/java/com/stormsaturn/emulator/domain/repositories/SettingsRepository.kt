package com.stormsaturn.emulator.domain.repositories

import android.net.Uri
import com.stormsaturn.emulator.domain.model.*
import com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour
import com.stormsaturn.emulator.domain.model.retroachievements.RetroAchievementsOfflineBackend
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.ui.Theme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

interface SettingsRepository {
    suspend fun getEmulatorConfiguration(): EmulatorConfiguration
    suspend fun getEmulatorConfiguration(romConfig: RomConfig): EmulatorConfiguration

    fun getTheme(): Theme
    fun getThemeAccentColor(): String
    fun getRomCardStyle(): String
    fun observeTheme(): Flow<Theme>

    // Saturn System & Hardware
    fun getSaturnCoreEngine(): SaturnCoreEngine
    fun setSaturnCoreEngine(engine: SaturnCoreEngine)
    fun getConsoleModel(): String
    fun getStormCompilerMode(): String
    fun getStormJitCacheMb(): Int
    fun isThreadedScspEnabled(): Boolean
    fun isRbgComputeEnabled(): Boolean
    fun isFastCdEnabled(): Boolean
    fun getExecProfile(): String
    fun getSaturnRegion(): SaturnRegion
    fun setSaturnRegion(region: SaturnRegion)
    fun getSaturnCartridge(): SaturnCartridge
    fun setSaturnCartridge(cartridge: SaturnCartridge)
    fun getSaturnPadTypeP1(): SaturnPadType
    fun setSaturnPadTypeP1(padType: SaturnPadType)
    fun getSaturnPadTypeP2(): SaturnPadType
    fun setSaturnPadTypeP2(padType: SaturnPadType)
    fun isHleBiosFallbackEnabled(): Boolean
    fun setHleBiosFallbackEnabled(enabled: Boolean)
    fun isSh2CacheEnabled(): Boolean
    fun isThreadedVdpEnabled(): Boolean
    fun isStormCompilerEnabled(): Boolean
    fun getPerformanceMode(): Int
    fun getSh2OverclockPct(): Int
    fun getSaturnFrameSkip(): Int
    fun showBootScreen(): Boolean
    fun getBiosDirectory(): Uri?
    fun setBiosDirectory(directoryUri: Uri)
    fun clearBiosDirectory()

    // Speed & Rewind
    fun getFastForwardSpeedMultiplier(): Float
    fun setFastForwardSpeedMultiplier(multiplier: Float)
    fun getRewindSpeedMultiplier(): Float
    fun setRewindSpeedMultiplier(multiplier: Float)
    fun getFrameLimitSpeedMultiplier(): Float
    fun isMuteOnFastForwardEnabled(): Boolean
    fun isRewindEnabled(): Boolean
    fun getRewindPeriodSeconds(): Int
    fun getRewindWindowSeconds(): Int
    fun isSustainedPerformanceModeEnabled(): Boolean
    fun getSlowMotionSpeed(): Float
    fun setSlowMotionSpeed(speed: Float)

    // Diagnostics & System
    fun isAppLogFileEnabled(): Boolean
    fun observeAppLogFileEnabled(): Flow<Boolean>
    fun isTouchScreenSystemGestureExclusionEnabled(): Boolean
    fun observeTouchScreenSystemGestureExclusionEnabled(): Flow<Boolean>
    fun shouldIgnoreDisplayCutoutInLayouts(): Boolean

    // ROMs & Library
    fun getRomSearchDirectories(): Array<Uri>
    fun addRomSearchDirectory(directoryUri: Uri)
    fun clearRomSearchDirectories()
    fun observeRomSearchDirectories(): Flow<Array<Uri>>
    fun getRomIconFiltering(): RomIconFiltering
    fun observeRomIconFiltering(): Flow<RomIconFiltering>
    fun getRomCacheMaxSize(): SizeUnit
    fun getRomViewMode(): RomViewMode
    fun setRomViewMode(viewMode: RomViewMode)
    fun observeRomViewMode(): Flow<RomViewMode>
    fun getRomSortingMode(): SortingMode
    fun setRomSortingMode(sortingMode: SortingMode)
    fun getRomSortingOrder(): SortingOrder
    fun setRomSortingOrder(sortingOrder: SortingOrder)
    fun isBoxArtEnabled(): Boolean
    fun observeBoxArtEnabled(): Flow<Boolean>
    fun isRaCoverEnabled(): Boolean
    fun observeRaCoverEnabled(): Flow<Boolean>
    fun isRaBadgesEnabled(): Boolean
    fun observeRaBadgesEnabled(): Flow<Boolean>
    fun isSgwDirectPlayEnabled(): Boolean
    fun setSgwDirectPlayEnabled(enabled: Boolean)
    fun observeSgwDirectPlayEnabled(): Flow<Boolean>

    // Video, Vulkan, GLES3, Shaders, FSR, 3D Depth & Skin
    fun getCurrentVideoRenderer(): VideoRenderer
    fun getEffectiveVideoRenderer(romConfig: RomConfig): VideoRenderer
    fun setCurrentVideoRenderer(renderer: VideoRenderer)
    fun getVideoRenderer(): Flow<VideoRenderer>
    fun getVideoInternalResolutionScaling(): Flow<Int>
    fun getCurrentInternalResolutionScaling(): Int
    fun getCurrentVideoFiltering(): VideoFiltering
    fun getEffectiveVideoFiltering(romConfig: RomConfig): VideoFiltering
    fun getVideoFiltering(): Flow<VideoFiltering>
    fun isDeinterlaceEnabled(): Boolean
    fun isTransparentMeshEnabled(): Boolean
    fun isWidescreen169Enabled(): Boolean
    fun getSaturnAspectRatio(): SaturnAspectRatio
    fun setSaturnAspectRatio(aspectRatio: SaturnAspectRatio)
    fun getOverscanCrop(): Int
    fun setOverscanCrop(lines: Int)
    fun getScreenZoomPercent(): Int
    fun setScreenZoomPercent(percent: Int)
    fun getScreenWidthPercent(): Int
    fun setScreenWidthPercent(percent: Int)
    fun getScreenHeightPercent(): Int
    fun setScreenHeightPercent(percent: Int)
    fun getScreenOffsetXPercent(): Int
    fun setScreenOffsetXPercent(percent: Int)
    fun getScreenOffsetYPercent(): Int
    fun setScreenOffsetYPercent(percent: Int)
    fun isFillFullscreenEnabled(): Boolean
    fun setFillFullscreenEnabled(enabled: Boolean)
    fun getSaturnShaderPreset(): String?
    fun setSaturnShaderPreset(preset: String?)
    fun getFsrMode(): Int
    fun setFsrMode(mode: Int)
    fun getFsrQualityMode(): SaturnFsrQuality
    fun setFsrQualityMode(quality: SaturnFsrQuality)
    fun getFsrSharpness(): Int
    fun setFsrSharpness(percent: Int)
    fun isFrameGenEnabled(): Boolean
    fun setFrameGenEnabled(enabled: Boolean)
    fun getDepth3dMode(): SaturnDepth3dMode
    fun setDepth3dMode(mode: SaturnDepth3dMode)
    fun getDepth3dStrength(): Int
    fun setDepth3dStrength(strength: Int)
    fun getDepth3dConvergence(): Float
    fun getDepth3dGyroSensitivity(): Float
    fun isDepth3dInvertGyroEnabled(): Boolean
    fun isAdrenoTurboEnabled(): Boolean
    fun setAdrenoTurboEnabled(enabled: Boolean)
    fun getSelectedSkinTheme(): String
    fun setSelectedSkinTheme(themeKey: String)
    fun getSkinBrightness(): Int
    fun setSkinBrightness(percent: Int)
    fun isAutoSkinBezelOrientationEnabled(): Boolean
    fun setAutoSkinBezelOrientationEnabled(enabled: Boolean)
    fun getFpsCounterPosition(): FpsCounterPosition

    // Vulkan Driver Manager
    fun getVulkanDriverConfiguration(nativeLibraryDir: String): VulkanDriverConfiguration
    fun getVulkanDriverConfigurationForRom(nativeLibraryDir: String, customDriverName: String?): VulkanDriverConfiguration
    fun getVulkanDriverMode(): VulkanDriverMode
    fun setVulkanDriverMode(mode: VulkanDriverMode)
    fun getInstalledVulkanDrivers(): List<VulkanDriverInfo>
    fun getSelectedVulkanDriverId(): String?
    fun setSelectedVulkanDriver(id: String)
    fun getCustomVulkanDriverDisplayName(): String?
    fun setCustomVulkanDriver(
        id: String,
        driverDir: String,
        driverName: String,
        displayName: String,
        author: String? = null,
        vendor: String? = null,
        driverVersion: String? = null,
        description: String? = null,
        minApi: Int? = null,
        sourceRepo: String? = null,
        assetFileName: String? = null,
        installedAtEpochMs: Long = System.currentTimeMillis(),
    )
    fun removeCustomVulkanDriver(id: String)
    fun clearCustomVulkanDrivers()

    // RetroArch Shader Pack
    fun observeRetroArchShaderRootValid(): Flow<Boolean>
    fun observeRetroArchShaderPresetPath(): Flow<String?>
    fun observeRetroArchShaderParametersText(): Flow<String?>
    fun observeRenderConfiguration(): Flow<RendererConfiguration>
    fun observeRenderConfiguration(romConfig: RomConfig): Flow<RendererConfiguration>

    // Audio
    fun isSoundEnabled(): Boolean
    fun getAudioInterpolation(): AudioInterpolation
    fun getAudioVolume(): Int
    fun getAudioLatency(): AudioLatency
    fun getAudioStereoPanorama(): Int = 0

    // Saves
    fun saveNextToRomFile(): Boolean
    fun useSrmExtensionForSaveFiles(): Boolean
    fun isAutoSaveStateOnExitEnabled(): Boolean
    fun isAutoLoadStateOnLaunchEnabled(): Boolean
    fun getPeriodicAutoSaveIntervalMinutes(): Int
    fun getActiveQuickSlot(): Int
    fun setActiveQuickSlot(slot: Int)
    fun getSaveFileDirectory(): Uri?
    fun getSaveFileDirectory(rom: Rom): Uri
    fun getSaveStateLocation(rom: Rom): SaveStateLocation
    fun getSaveStateCustomDirectory(): Uri?
    fun getSaveStateDirectory(rom: Rom): Uri?

    // Input & Layouts
    fun getControllerConfiguration(): ControllerConfiguration
    fun observeControllerConfiguration(): StateFlow<ControllerConfiguration>
    fun setControllerConfiguration(controllerConfiguration: ControllerConfiguration)
    fun getControllerConfigurationP2(): ControllerConfiguration
    fun observeControllerConfigurationP2(): StateFlow<ControllerConfiguration>
    fun setControllerConfigurationP2(controllerConfiguration: ControllerConfiguration)
    fun isPlayerPortsSwapped(): Boolean
    fun setPlayerPortsSwapped(swapped: Boolean)
    fun swapPlayerConfigurations()
    fun getSelectedLayoutId(): UUID
    fun setSelectedLayoutId(layoutId: UUID)
    fun observeSelectedLayoutId(): Flow<UUID>
    fun getSoftInputBehaviour(): Flow<SoftInputBehaviour>
    fun isTouchHapticFeedbackEnabled(): Flow<Boolean>
    fun getTouchHapticFeedbackStrength(): Int
    fun getSoftInputOpacity(): Flow<Int>
    fun isSaturn3dAnalogOverlayEnabled(): Boolean
    fun setSaturn3dAnalogOverlayEnabled(enabled: Boolean)
    fun isRightStickEnabled(): Boolean
    fun setRightStickEnabled(enabled: Boolean)
    fun getRightStickMapping(): RightStickMapping
    fun isTurboMacrosEnabled(): Boolean
    fun isTranslatorFloatingButtonEnabled(): Boolean
    fun setTranslatorFloatingButtonEnabled(enabled: Boolean)
    fun isExtendedPauseMenuEnabled(): Boolean
    fun setExtendedPauseMenuEnabled(enabled: Boolean)

    // RetroAchievements
    fun isRetroAchievementsRichPresenceEnabled(): Boolean
    fun isRetroAchievementsEnabled(): Boolean
    fun observeRetroAchievementsEnabled(): Flow<Boolean>
    fun isRetroAchievementsHardcoreEnabled(): Boolean
    fun setRetroAchievementsHardcoreEnabled(enabled: Boolean)
    fun isRetroAchievementsOfflineSoftcoreEnabled(): Boolean
    fun getRetroAchievementsOfflineBackend(): RetroAchievementsOfflineBackend
    fun observeRetroAchievementsOfflineBackend(): Flow<RetroAchievementsOfflineBackend>
    fun areRetroAchievementsUnofficialAchievementsEnabled(): Boolean
    fun isRetroAchievementsEncoreModeEnabled(): Boolean
    fun isRaSpectatorModeEnabled(): Boolean
    fun observeRaSpectatorModeEnabled(): Flow<Boolean>
    fun areRetroAchievementsActiveChallengeIndicatorsEnabled(): Boolean
    fun areRetroAchievementsProgressIndicatorsEnabled(): Boolean
    fun areRetroAchievementsLeaderboardIndicatorsEnabled(): Boolean
    fun getRetroAchievementsNotificationPosition(): String
    fun observeRetroAchievementsNotificationPosition(): Flow<String>
    fun getRetroAchievementsNotificationStyle(): String
    fun observeRetroAchievementsNotificationStyle(): Flow<String>
    fun getRetroAchievementsNotificationSound(): String
    fun observeRetroAchievementsNotificationSound(): Flow<String>

    // Cheats
    fun areCheatsEnabled(): Boolean
    fun setCheatsEnabled(enabled: Boolean)
}
