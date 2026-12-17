package com.stormsaturn.emulator.parcelables

import android.os.Parcel
import android.os.Parcelable
import androidx.core.net.toUri
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.extensions.parcelable
import java.util.Date
import kotlin.time.Duration.Companion.milliseconds

class RomParcelable : Parcelable {
    var rom: Rom
        private set

    constructor(rom: Rom) {
        this.rom = rom
    }

    private constructor(parcel: Parcel) {
        val name = parcel.readString().orEmpty()
        val developerName = parcel.readString().orEmpty()
        val fileName = parcel.readString().orEmpty()
        val uri = parcel.readString().orEmpty().toUri()
        val parentTreeUri = parcel.readString()?.toUri()
        val lastPlayed = parcel.readLong().let { if (it == -1L) null else Date(it) }
        val romConfig = requireNotNull(parcel.parcelable<RomConfigParcelable>()).romConfig
        val raHash = parcel.readString().orEmpty()
        val totalPlayTime = parcel.readLong().milliseconds
        val isFavorite = parcel.readInt() == 1
        val productId = parcel.readString() ?: ""
        val regionCode = parcel.readString() ?: ""
        val region = SaturnRegion.entries.getOrElse(parcel.readInt()) { SaturnRegion.AUTO }
        val format = parcel.readString() ?: ""
        val discNumber = parcel.readInt()
        val discCount = parcel.readInt()
        val recCart = SaturnCartridge.entries.getOrElse(parcel.readInt()) { SaturnCartridge.AUTO }
        val supports3d = parcel.readInt() == 1
        val isTranslatedRus = parcel.readInt() == 1
        val isCloudSgw = parcel.readInt() == 1
        val sgwGameId = parcel.readInt()
        val sgwPlatformId = parcel.readInt()
        val sgwDownloadUrl = parcel.readString().orEmpty()
        val sgwFallbackUrls = parcel.createStringArrayList().orEmpty()
        val sgwCoverUrl = parcel.readString()
        val sgwFileSizeBytes = parcel.readLong()
        val sgwFileName = parcel.readString().orEmpty()
        val sgwIsStormTeam = parcel.readInt() == 1
        val sgwTranslator = parcel.readString().orEmpty()
        val sgwVersion = parcel.readString().orEmpty()
        val sgwHasRetroAchievements = parcel.readInt() == 1

        rom = Rom(
            name = name,
            developerName = developerName,
            fileName = fileName,
            uri = uri,
            parentTreeUri = parentTreeUri,
            config = romConfig,
            lastPlayed = lastPlayed,
            retroAchievementsHash = raHash,
            totalPlayTime = totalPlayTime,
            isFavorite = isFavorite,
            productId = productId,
            regionCode = regionCode,
            region = region,
            format = format,
            discNumber = discNumber,
            discCount = discCount,
            recommendedCartridge = recCart,
            supports3dPad = supports3d,
            isTranslatedRus = isTranslatedRus,
            isCloudSgw = isCloudSgw,
            sgwGameId = sgwGameId,
            sgwPlatformId = sgwPlatformId,
            sgwDownloadUrl = sgwDownloadUrl,
            sgwFallbackUrls = sgwFallbackUrls,
            sgwCoverUrl = sgwCoverUrl,
            sgwFileSizeBytes = sgwFileSizeBytes,
            sgwFileName = sgwFileName,
            sgwIsStormTeam = sgwIsStormTeam,
            sgwTranslator = sgwTranslator,
            sgwVersion = sgwVersion,
            sgwHasRetroAchievements = sgwHasRetroAchievements,
        )
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeString(rom.name)
        dest.writeString(rom.developerName)
        dest.writeString(rom.fileName)
        dest.writeString(rom.uri.toString())
        dest.writeString(rom.parentTreeUri?.toString())
        dest.writeLong(rom.lastPlayed?.time ?: -1L)
        dest.writeParcelable(RomConfigParcelable(rom.config), 0)
        dest.writeString(rom.retroAchievementsHash)
        dest.writeLong(rom.totalPlayTime.inWholeMilliseconds)
        dest.writeInt(if (rom.isFavorite) 1 else 0)
        dest.writeString(rom.productId)
        dest.writeString(rom.regionCode)
        dest.writeInt(rom.region.ordinal)
        dest.writeString(rom.format)
        dest.writeInt(rom.discNumber)
        dest.writeInt(rom.discCount)
        dest.writeInt(rom.recommendedCartridge.ordinal)
        dest.writeInt(if (rom.supports3dPad) 1 else 0)
        dest.writeInt(if (rom.isTranslatedRus) 1 else 0)
        dest.writeInt(if (rom.isCloudSgw) 1 else 0)
        dest.writeInt(rom.sgwGameId)
        dest.writeInt(rom.sgwPlatformId)
        dest.writeString(rom.sgwDownloadUrl)
        dest.writeStringList(rom.sgwFallbackUrls)
        dest.writeString(rom.sgwCoverUrl)
        dest.writeLong(rom.sgwFileSizeBytes)
        dest.writeString(rom.sgwFileName)
        dest.writeInt(if (rom.sgwIsStormTeam) 1 else 0)
        dest.writeString(rom.sgwTranslator)
        dest.writeString(rom.sgwVersion)
        dest.writeInt(if (rom.sgwHasRetroAchievements) 1 else 0)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<RomParcelable> {
        override fun createFromParcel(parcel: Parcel): RomParcelable = RomParcelable(parcel)
        override fun newArray(size: Int): Array<RomParcelable?> = arrayOfNulls(size)
    }
}
