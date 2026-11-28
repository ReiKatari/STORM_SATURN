package com.stormsaturn.emulator.domain.model

data class Game(val id: Long?, val name: String, val gameCode: String, val gameChecksum: String, val cheats: List<CheatFolder>)