package com.stormsaturn.emulator.domain.repositories

import com.stormsaturn.emulator.domain.model.appupdate.AppUpdate

interface UpdatesRepository {
    suspend fun checkNewUpdate(ignorePreferences: Boolean = false): Result<AppUpdate?>
    suspend fun checkNewUpdateManually(): Result<AppUpdate?> = checkNewUpdate(ignorePreferences = true)
    fun skipUpdate(update: AppUpdate)
    fun clearSkippedVersion() {}
    fun notifyUpdateDownloaded(update: AppUpdate)
}
