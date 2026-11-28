package com.stormsaturn.emulator.domain.model

data class CheatGameSearchResult(
    val gameId: Long,
    val gameName: String,
    val gameCode: String,
    val cheatCount: Int,
)
