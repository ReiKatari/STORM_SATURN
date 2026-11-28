package com.stormsaturn.emulator.domain.model

import androidx.annotation.Keep

@Keep
data class EmulatorConfiguration(
    val coreEngine: SaturnCoreEngine = SaturnCoreEngine.EMIR,
    val region: SaturnRegion = SaturnRegion.AUTO,
    val cartridge: SaturnCartridge = SaturnCartridge.AUTO,
    val padTypeP1: SaturnPadType = SaturnPadType.STANDARD_6BTN,
    val hleBiosFallback: Boolean = true,
    val sh2Cache: Boolean = true,
    val threadedVdp: Boolean = true,
    val showBootScreen: Boolean = true,
    val internalDirectory: String = "",
    val fastForwardSpeedMultiplier: Float = -1f,
    val frameLimitSpeedMultiplier: Float = 1f,
    val rewindEnabled: Boolean = true,
    val rewindPeriodSeconds: Int = 5,
    val rewindWindowSeconds: Int = 60,
    val soundEnabled: Boolean = true,
    val audioInterpolation: AudioInterpolation = AudioInterpolation.LINEAR,
    val volume: Int = 100,
    val deinterlace: Boolean = true,
    val transparentMesh: Boolean = true,
    val widescreen169: Boolean = false,
    val aspectRatio: SaturnAspectRatio = SaturnAspectRatio.RATIO_4_3,
    val overscanCrop: Int = 0,
    val fsrMode: Int = 0,
    val frameGenEnabled: Boolean = false,
    val depth3dMode: SaturnDepth3dMode = SaturnDepth3dMode.OFF,
    val depth3dStrength: Int = 35,
    val rendererConfiguration: RendererConfiguration,
)
