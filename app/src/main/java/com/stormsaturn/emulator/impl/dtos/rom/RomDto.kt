package com.stormsaturn.emulator.impl.dtos.rom

import androidx.core.net.toUri
import com.google.gson.annotations.SerializedName
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import java.util.Date
import kotlin.time.Duration.Companion.milliseconds

data class RomDto(
    @SerializedName("name") val name: String,
    @SerializedName("developerName") val developerName: String,
    @SerializedName("fileName") val fileName: String,
    @SerializedName("uri") val uri: String,
    @SerializedName("parentTreeUri") val parentTreeUri: String?,
    @SerializedName("config") val config: RomConfigDto,
    @SerializedName("lastPlayed") val lastPlayed: Long?,
    @SerializedName("retroAchievementsHash") val retroAchievementsHash: String,
    @SerializedName("totalPlayTimeMs") val totalPlayTimeMs: Long = 0L,
    @SerializedName("isFavorite") val isFavorite: Boolean = false,
    @SerializedName("productId") val productId: String = "",
    @SerializedName("regionCode") val regionCode: String = "",
    @SerializedName("regionOrdinal") val regionOrdinal: Int = SaturnRegion.AUTO.ordinal,
    @SerializedName("format") val format: String = "",
    @SerializedName("discNumber") val discNumber: Int = 1,
    @SerializedName("discCount") val discCount: Int = 1,
    @SerializedName("recommendedCartridgeOrdinal") val recommendedCartridgeOrdinal: Int = SaturnCartridge.AUTO.ordinal,
    @SerializedName("supports3dPad") val supports3dPad: Boolean = false,
    @SerializedName("isTranslatedRus") val isTranslatedRus: Boolean = false,
) {
    fun toModel(): Rom = Rom(
        name = name,
        developerName = developerName,
        fileName = fileName,
        uri = uri.toUri(),
        parentTreeUri = parentTreeUri?.toUri(),
        config = config.toModel(),
        lastPlayed = lastPlayed?.let { Date(it) },
        retroAchievementsHash = retroAchievementsHash,
        totalPlayTime = totalPlayTimeMs.milliseconds,
        isFavorite = isFavorite,
        productId = productId,
        regionCode = regionCode,
        region = SaturnRegion.entries.getOrElse(regionOrdinal) { SaturnRegion.AUTO },
        format = format,
        discNumber = discNumber,
        discCount = discCount,
        recommendedCartridge = SaturnCartridge.entries.getOrElse(recommendedCartridgeOrdinal) { SaturnCartridge.AUTO },
        supports3dPad = supports3dPad,
        isTranslatedRus = isTranslatedRus,
    )

    companion object {
        fun fromModel(rom: Rom): RomDto = RomDto(
            name = rom.name,
            developerName = rom.developerName,
            fileName = rom.fileName,
            uri = rom.uri.toString(),
            parentTreeUri = rom.parentTreeUri?.toString(),
            config = RomConfigDto.fromModel(rom.config),
            lastPlayed = rom.lastPlayed?.time,
            retroAchievementsHash = rom.retroAchievementsHash,
            totalPlayTimeMs = rom.totalPlayTime.inWholeMilliseconds,
            isFavorite = rom.isFavorite,
            productId = rom.productId,
            regionCode = rom.regionCode,
            regionOrdinal = rom.region.ordinal,
            format = rom.format,
            discNumber = rom.discNumber,
            discCount = rom.discCount,
            recommendedCartridgeOrdinal = rom.recommendedCartridge.ordinal,
            supports3dPad = rom.supports3dPad,
            isTranslatedRus = rom.isTranslatedRus,
        )
    }
}
