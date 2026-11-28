package com.stormsaturn.emulator.ui.common.rom

import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.emulator.validation.RomLaunchPreconditionCheckResult

sealed class RomValidationResult {
    data class Success(val rom: Rom) : RomValidationResult()
    data class PreconditionsCheckFailed(val preconditionsCheckResult: RomLaunchPreconditionCheckResult) : RomValidationResult()
}