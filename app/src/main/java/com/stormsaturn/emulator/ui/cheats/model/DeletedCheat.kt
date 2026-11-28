package com.stormsaturn.emulator.ui.cheats.model

import com.stormsaturn.emulator.domain.model.Cheat
import com.stormsaturn.emulator.domain.model.CheatFolder

data class DeletedCheat(val cheat: Cheat, val folder: CheatFolder)