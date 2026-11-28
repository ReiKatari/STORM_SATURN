package com.stormsaturn.emulator.domain.model

data class RomInfo(
    val gameCode: String,
    val headerChecksum: UInt,
    val gameTitle: String,
    val gameName: String,
) {
    val cheatGameCode: String
        get() = gameCode.ifBlank { headerChecksumString() }

    fun headerChecksumString(): String {
        return headerChecksum.toString(16).padStart(8, '0').uppercase()
    }
}
