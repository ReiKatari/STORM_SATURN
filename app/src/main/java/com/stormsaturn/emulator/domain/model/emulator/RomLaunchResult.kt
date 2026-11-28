package com.stormsaturn.emulator.domain.model.emulator

import com.stormsaturn.emulator.SaturnEmulator

sealed class RomLaunchResult {
    data object LaunchFailedRomNotFound : RomLaunchResult()
    data object LaunchFailedRomNotSupported : RomLaunchResult()
    data class LaunchFailedSramProblem(val reason: Exception) : RomLaunchResult()
    data class LaunchFailed(val reason: SaturnEmulator.LoadResult) : RomLaunchResult()
    data class LaunchSuccessful(val isGbaLoadSuccessful: Boolean) : RomLaunchResult()
}
