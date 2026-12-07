package com.stormsaturn.emulator.domain.repositories

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.domain.model.rom.RomDirectoryScanStatus
import com.stormsaturn.emulator.domain.model.RomScanningStatus
import java.util.*
import kotlin.time.Duration

interface RomsRepository {
    fun getRoms(): Flow<List<Rom>>
    fun getRomScanningStatus(): StateFlow<RomScanningStatus>
    fun observeRomDirectoryScanStatuses(): Flow<List<RomDirectoryScanStatus>>
    suspend fun getRomAtPath(path: String): Rom?
    suspend fun getRomAtUri(uri: Uri): Rom?
    suspend fun addRomWithCustomPath(romUri: Uri): Rom?
    suspend fun invalidateCachedRom(romUri: Uri)

    suspend fun updateRomConfig(rom: Rom, romConfig: RomConfig)
    suspend fun setRomLastPlayed(rom: Rom, lastPlayed: Date)
    suspend fun addRomPlayTime(rom: Rom, playTime: Duration)
    suspend fun setRomFavorite(rom: Rom, favorite: Boolean)
    fun rescanRoms()
    fun invalidateRoms()
}
