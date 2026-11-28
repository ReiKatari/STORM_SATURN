package com.stormsaturn.emulator.common.cheats

import com.stormsaturn.emulator.domain.model.CheatDatabase
import com.stormsaturn.emulator.domain.model.Game

interface CheatDatabaseParserListener {
    fun onDatabaseParseStart(databaseName: String): CheatDatabase
    fun onGameParseStart(gameName: String)
    fun onGameParsed(game: Game)
    fun onParseComplete()
}