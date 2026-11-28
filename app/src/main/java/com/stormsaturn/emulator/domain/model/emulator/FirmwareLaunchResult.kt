package com.stormsaturn.emulator.domain.model.emulator

import com.stormsaturn.emulator.SaturnEmulator

sealed class FirmwareLaunchResult {
    data class LaunchFailed(val reason: SaturnEmulator.FirmwareLoadResult) : FirmwareLaunchResult()
    object LaunchSuccessful : FirmwareLaunchResult()
}