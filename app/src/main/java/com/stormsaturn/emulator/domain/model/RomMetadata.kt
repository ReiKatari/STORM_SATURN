package com.stormsaturn.emulator.domain.model

data class RomMetadata(
    val romTitle: String,
    val developerName: String,
    val retroAchievementsHash: String,
    val productId: String = "",
    val regionCode: String = "",
    val region: SaturnRegion = SaturnRegion.AUTO,
    val format: String = "",
    val discNumber: Int = 1,
    val discCount: Int = 1,
    val recommendedCartridge: SaturnCartridge = SaturnCartridge.AUTO,
    val supports3dPad: Boolean = false,
)
