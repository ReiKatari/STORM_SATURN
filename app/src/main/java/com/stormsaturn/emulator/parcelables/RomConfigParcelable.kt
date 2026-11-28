package com.stormsaturn.emulator.parcelables

import android.os.Parcel
import android.os.Parcelable
import com.stormsaturn.emulator.domain.model.SaturnAspectRatio
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.domain.model.SaturnPadType
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.VideoFiltering
import com.stormsaturn.emulator.domain.model.VideoRenderer
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.domain.model.rom.config.RomInputMode
import com.stormsaturn.emulator.extensions.parcelable
import java.util.UUID

class RomConfigParcelable : Parcelable {
    var romConfig: RomConfig
        private set

    constructor(romConfig: RomConfig) {
        this.romConfig = romConfig
    }

    private constructor(parcel: Parcel) {
        val layoutId = parcel.readString()?.let { UUID.fromString(it) }
        val customName = parcel.readString()
        val inputMode = RomInputMode.entries[parcel.readInt().coerceIn(0, RomInputMode.entries.lastIndex)]
        val customController = parcel.parcelable<ControllerConfigurationParcelable>()?.controllerConfiguration
        val coreEngine = parcel.readInt().let { if (it >= 0) SaturnCoreEngine.entries.getOrNull(it) else null }
        val cartridge = parcel.readInt().let { if (it >= 0) SaturnCartridge.entries.getOrNull(it) else null }
        val region = parcel.readInt().let { if (it >= 0) SaturnRegion.entries.getOrNull(it) else null }
        val padType = parcel.readInt().let { if (it >= 0) SaturnPadType.entries.getOrNull(it) else null }
        val hleBios = readNullableBool(parcel)
        val sh2Cache = readNullableBool(parcel)
        val threadedVdp = readNullableBool(parcel)
        val videoRenderer = parcel.readInt().let { if (it >= 0) VideoRenderer.entries.getOrNull(it) else null }
        val resScale = parcel.readInt().takeIf { it > 0 }
        val videoFiltering = parcel.readInt().let { if (it >= 0) VideoFiltering.entries.getOrNull(it) else null }
        val deinterlace = readNullableBool(parcel)
        val transparentMesh = readNullableBool(parcel)
        val widescreen169 = readNullableBool(parcel)
        val aspectRatio = parcel.readInt().let { if (it >= 0) SaturnAspectRatio.entries.getOrNull(it) else null }
        val overscanCrop = parcel.readInt().takeIf { it >= 0 }
        val shaderPreset = parcel.readString()
        val shaderParams = parcel.readString()
        val raEnabled = readNullableBool(parcel)
        val depthMode = parcel.readInt().let { if (it >= 0) SaturnDepth3dMode.entries.getOrNull(it) else null }
        val depthStrength = parcel.readInt().takeIf { it >= 0 }
        val translatorLang = parcel.readString()
        val ffMult = parcel.readFloat().takeIf { it > 0f }
        val customDriver = parcel.readString()

        romConfig = RomConfig(
            layoutId = layoutId,
            customName = customName,
            inputMode = inputMode,
            customControllerConfiguration = customController,
            coreEngine = coreEngine,
            cartridge = cartridge,
            region = region,
            padTypeP1 = padType,
            hleBiosFallback = hleBios,
            sh2Cache = sh2Cache,
            threadedVdp = threadedVdp,
            videoRenderer = videoRenderer,
            internalResolutionScaling = resScale,
            videoFiltering = videoFiltering,
            deinterlace = deinterlace,
            transparentMesh = transparentMesh,
            widescreen169 = widescreen169,
            aspectRatio = aspectRatio,
            overscanCrop = overscanCrop,
            retroArchShaderPresetPath = shaderPreset,
            retroArchShaderParameters = shaderParams,
            retroAchievementsEnabled = raEnabled,
            depth3dMode = depthMode,
            depth3dStrength = depthStrength,
            translatorSourceLang = translatorLang,
            fastForwardSpeedMultiplier = ffMult,
            customVulkanDriverName = customDriver,
        )
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeString(romConfig.layoutId?.toString())
        dest.writeString(romConfig.customName)
        dest.writeInt(romConfig.inputMode.ordinal)
        dest.writeParcelable(romConfig.customControllerConfiguration?.let { ControllerConfigurationParcelable(it) }, 0)
        dest.writeInt(romConfig.coreEngine?.ordinal ?: -1)
        dest.writeInt(romConfig.cartridge?.ordinal ?: -1)
        dest.writeInt(romConfig.region?.ordinal ?: -1)
        dest.writeInt(romConfig.padTypeP1?.ordinal ?: -1)
        writeNullableBool(dest, romConfig.hleBiosFallback)
        writeNullableBool(dest, romConfig.sh2Cache)
        writeNullableBool(dest, romConfig.threadedVdp)
        dest.writeInt(romConfig.videoRenderer?.ordinal ?: -1)
        dest.writeInt(romConfig.internalResolutionScaling ?: -1)
        dest.writeInt(romConfig.videoFiltering?.ordinal ?: -1)
        writeNullableBool(dest, romConfig.deinterlace)
        writeNullableBool(dest, romConfig.transparentMesh)
        writeNullableBool(dest, romConfig.widescreen169)
        dest.writeInt(romConfig.aspectRatio?.ordinal ?: -1)
        dest.writeInt(romConfig.overscanCrop ?: -1)
        dest.writeString(romConfig.retroArchShaderPresetPath)
        dest.writeString(romConfig.retroArchShaderParameters)
        writeNullableBool(dest, romConfig.retroAchievementsEnabled)
        dest.writeInt(romConfig.depth3dMode?.ordinal ?: -1)
        dest.writeInt(romConfig.depth3dStrength ?: -1)
        dest.writeString(romConfig.translatorSourceLang)
        dest.writeFloat(romConfig.fastForwardSpeedMultiplier ?: -1f)
        dest.writeString(romConfig.customVulkanDriverName)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<RomConfigParcelable> {
        private fun writeNullableBool(dest: Parcel, value: Boolean?) {
            dest.writeInt(when (value) {
                true -> 1
                false -> 0
                null -> -1
            })
        }

        private fun readNullableBool(parcel: Parcel): Boolean? = when (parcel.readInt()) {
            1 -> true
            0 -> false
            else -> null
        }

        override fun createFromParcel(parcel: Parcel): RomConfigParcelable = RomConfigParcelable(parcel)
        override fun newArray(size: Int): Array<RomConfigParcelable?> = arrayOfNulls(size)
    }
}
