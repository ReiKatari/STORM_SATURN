package com.stormsaturn.emulator.domain.services

import android.content.Context
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class EmulatorLaunchPreconditionChecker(
    private val context: Context,
    private val romFileProcessorFactory: RomFileProcessorFactory,
    private val settingsRepository: SettingsRepository,
) {
    suspend fun canLaunchRom(rom: Rom): Boolean = withContext(Dispatchers.IO) {
        val processor = romFileProcessorFactory.getRomFileProcessorForDocument(rom.uri)
            ?: return@withContext false
        processor.getRealRomUri(rom) != null
    }
}
