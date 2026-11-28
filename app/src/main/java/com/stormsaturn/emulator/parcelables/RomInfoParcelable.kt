package com.stormsaturn.emulator.parcelables

import android.os.Parcelable
import com.stormsaturn.emulator.domain.model.RomInfo
import kotlinx.parcelize.Parcelize

@Parcelize
data class RomInfoParcelable(
    val gameCode: String,
    val headerChecksum: Int,
    val gameTitle: String,
    val gameName: String,
) : Parcelable {
    companion object {
        fun fromRomInfo(romInfo: RomInfo): RomInfoParcelable {
            return RomInfoParcelable(
                gameCode = romInfo.gameCode,
                headerChecksum = romInfo.headerChecksum.toInt(),
                gameTitle = romInfo.gameTitle,
                gameName = romInfo.gameName,
            )
        }
    }

    fun toRomInfo(): RomInfo = RomInfo(
        gameCode = gameCode,
        headerChecksum = headerChecksum.toUInt(),
        gameTitle = gameTitle,
        gameName = gameName,
    )
}
