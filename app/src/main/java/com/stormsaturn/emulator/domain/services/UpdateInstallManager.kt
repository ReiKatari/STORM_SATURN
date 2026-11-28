package com.stormsaturn.emulator.domain.services

import kotlinx.coroutines.flow.Flow
import com.stormsaturn.emulator.domain.model.DownloadProgress
import com.stormsaturn.emulator.domain.model.appupdate.AppUpdate

interface UpdateInstallManager {
    fun downloadAndInstallUpdate(update: AppUpdate): Flow<DownloadProgress>
}