package com.stormsaturn.emulator.domain.services

import android.net.Uri
import com.stormsaturn.emulator.domain.model.ConfigurationDirResult
import com.stormsaturn.emulator.domain.model.ConsoleType
import com.stormsaturn.emulator.domain.repositories.SettingsRepository

abstract class ConfigurationDirectoryVerifier(val settingsRepository: SettingsRepository) {

    fun checkSaturnConfigurationDirectory(): ConfigurationDirResult {
        return checkSaturnConfigurationDirectory(settingsRepository.getBiosDirectory())
    }

    protected abstract fun checkSaturnConfigurationDirectory(directory: Uri?): ConfigurationDirResult

    fun checkConsoleConfigurationDirectory(consoleType: ConsoleType): ConfigurationDirResult {
        return when (consoleType) {
            ConsoleType.SATURN -> checkSaturnConfigurationDirectory()
        }
    }

    fun checkConsoleConfigurationDirectory(consoleType: ConsoleType, directory: Uri?): ConfigurationDirResult {
        return when (consoleType) {
            ConsoleType.SATURN -> checkSaturnConfigurationDirectory(directory)
        }
    }
}
