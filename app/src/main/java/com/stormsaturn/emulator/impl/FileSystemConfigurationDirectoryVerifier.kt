package com.stormsaturn.emulator.impl

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.ConfigurationDirResult
import com.stormsaturn.emulator.domain.model.ConsoleType
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.domain.services.ConfigurationDirectoryVerifier
import java.io.File

class FileSystemConfigurationDirectoryVerifier(
    private val context: Context,
    settingsRepository: SettingsRepository,
) : ConfigurationDirectoryVerifier(settingsRepository) {

    override fun checkSaturnConfigurationDirectory(directory: Uri?): ConfigurationDirResult {
        val files = linkedMapOf(
            "sega_101.bin" to ConfigurationDirResult.FileStatus.MISSING,
            "mpr-17933.bin" to ConfigurationDirResult.FileStatus.MISSING,
            "saturn_bios.bin" to ConfigurationDirResult.FileStatus.MISSING,
        )

        val candidateDirs = buildList {
            if (directory != null && directory.scheme == "file" && !directory.path.isNullOrBlank()) {
                directory.path?.let { add(File(it)) }
            }
            val root = StormSaturnApplication.resolveSaturnRootDir(context)
            add(File(root, "bios"))
            add(File(root, "system"))
        }.distinct()

        for (dir in candidateDirs) {
            if (!dir.isDirectory) continue
            if (NativeCoreLoader.load()) {
                runCatching { NativeSaturnCore.nativeSyncBiosAliases(dir.absolutePath) }
                val report = runCatching { NativeSaturnCore.nativeInspectBios(dir.absolutePath) }.getOrNull()
                if (report != null && report.size >= 5) {
                    if (report[0] == 1) {
                        files["sega_101.bin"] = if (report[1] == 1) ConfigurationDirResult.FileStatus.PRESENT else ConfigurationDirResult.FileStatus.INVALID
                    }
                    if (report[2] == 1) {
                        files["mpr-17933.bin"] = if (report[3] == 1) ConfigurationDirResult.FileStatus.PRESENT else ConfigurationDirResult.FileStatus.INVALID
                    }
                    if (report[4] == 1) {
                        files["saturn_bios.bin"] = ConfigurationDirResult.FileStatus.PRESENT
                    }
                }
            } else {
                for (name in files.keys.toList()) {
                    val f = File(dir, name)
                    if (f.isFile && f.length() == 524288L) {
                        files[name] = ConfigurationDirResult.FileStatus.PRESENT
                    } else if (f.isFile && f.length() > 0L) {
                        files[name] = ConfigurationDirResult.FileStatus.INVALID
                    }
                }
            }
        }

        // Also support SAF tree URI when directory is content://
        if (directory != null && directory.scheme == "content") {
            val tree = runCatching { DocumentFile.fromTreeUri(context, directory) }.getOrNull()
            tree?.listFiles()?.forEach { doc ->
                val docName = doc.name?.lowercase() ?: return@forEach
                if (docName in files.keys && doc.isFile) {
                    files[docName] = if (doc.length() == 524288L) {
                        ConfigurationDirResult.FileStatus.PRESENT
                    } else {
                        ConfigurationDirResult.FileStatus.INVALID
                    }
                }
            }
        }

        val hasAnyValidBios = files.values.any { it == ConfigurationDirResult.FileStatus.PRESENT }
        val status = when {
            hasAnyValidBios || settingsRepository.isHleBiosFallbackEnabled() -> ConfigurationDirResult.Status.VALID
            candidateDirs.none { it.isDirectory } && directory == null -> ConfigurationDirResult.Status.UNSET
            else -> ConfigurationDirResult.Status.INVALID
        }

        return ConfigurationDirResult(
            consoleType = ConsoleType.SATURN,
            status = status,
            requiredFiles = files.keys.toTypedArray(),
            fileResults = files.entries.map { it.key to it.value }.toTypedArray(),
        )
    }
}
