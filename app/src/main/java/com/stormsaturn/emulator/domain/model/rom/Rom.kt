package com.stormsaturn.emulator.domain.model.rom

import android.net.Uri
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import java.util.Date
import kotlin.time.Duration

data class Rom(
    val name: String,
    val developerName: String,
    val fileName: String,
    val uri: Uri,
    val parentTreeUri: Uri?,
    var config: RomConfig,
    var lastPlayed: Date? = null,
    val retroAchievementsHash: String,
    val totalPlayTime: Duration = Duration.ZERO,
    val isFavorite: Boolean = false,
    val productId: String = "",
    val regionCode: String = "",
    val region: SaturnRegion = SaturnRegion.AUTO,
    val format: String = "",
    val discNumber: Int = 1,
    val discCount: Int = 1,
    val recommendedCartridge: SaturnCartridge = SaturnCartridge.AUTO,
    val supports3dPad: Boolean = false,
    val isTranslatedRus: Boolean = false,
    val isCloudSgw: Boolean = false,
    val sgwGameId: Int = 0,
    val sgwPlatformId: Int = 246,
    val sgwDownloadUrl: String = "",
    val sgwFallbackUrls: List<String> = emptyList(),
    val sgwCoverUrl: String? = null,
    val sgwFileSizeBytes: Long = 0L,
    val sgwFileName: String = "",
    val sgwIsStormTeam: Boolean = false,
    val sgwTranslator: String = "",
    val sgwVersion: String = "",
    val sgwHasRetroAchievements: Boolean = false,
) {
    val isMultiDisc: Boolean
        get() = discCount > 1

    val gameCode: String
        get() = productId.ifBlank { retroAchievementsHash.take(8) }

    fun hasSameFileAsRom(other: Rom): Boolean = uri == other.uri
}
