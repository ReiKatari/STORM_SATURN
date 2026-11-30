package com.stormsaturn.emulator.domain.model.appupdate

import android.net.Uri
import com.stormsaturn.emulator.domain.model.Version
import com.stormsaturn.emulator.github.UpdateDownloadSource
import kotlin.time.Instant

data class UpdateSourceOption(
    val source: UpdateDownloadSource,
    val label: String,
    val downloadUri: Uri,
    val releaseUrl: String,
    val binarySize: Long,
)

data class AppUpdate(
    val type: Type,
    val id: Long,
    val downloadUri: Uri,
    val newVersion: Version,
    val description: String,
    val binarySize: Long,
    val updateDate: Instant,
    val releaseTag: String,
    val sourceReleaseUrl: String,
    val availableSources: List<UpdateSourceOption> = emptyList(),
) {
    fun mirrorSourcesMap(): Map<UpdateDownloadSource, UpdateSourceOption> =
        availableSources.associateBy { it.source }

    fun withSelectedSource(source: UpdateDownloadSource): AppUpdate {
        val option = availableSources.firstOrNull { it.source == source } ?: return this
        return copy(
            downloadUri = option.downloadUri,
            binarySize = option.binarySize,
            sourceReleaseUrl = option.releaseUrl,
        )
    }

    enum class Type {
        PRODUCTION,
        NIGHTLY,
    }
}
