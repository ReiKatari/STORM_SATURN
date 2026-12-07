package com.stormsaturn.emulator.bios

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.utils.FileUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Resolves a native-readable BIOS directory and per-game Backup RAM (.bcr) file
 * across custom SAF URIs, shared STORM SATURN storage, and app-internal fallback.
 */
object SaturnBiosDirectoryResolver {
    private val BUNDLED_BIOS_FILES = listOf(
        "saturn_bios.bin",
        "sega_101.bin",
        "mpr-17933.bin",
        "hisaturn.bin",
        "vsaturn.bin",
        "stvbios.zip",
    )

    fun extractBundledBiosIfNeeded(context: Context, targetDir: File) {
        runCatching {
            targetDir.mkdirs()
            val assets = context.assets
            for (fileName in BUNDLED_BIOS_FILES) {
                val dst = File(targetDir, fileName)
                if (!dst.isFile || dst.length() == 0L) {
                    runCatching {
                        assets.open("bios/$fileName").use { inp ->
                            FileOutputStream(dst).use { out -> inp.copyTo(out) }
                        }
                    }
                }
            }
            val vsaturnSrc = File(targetDir, "vsaturn.bin")
            val vsaturnCanonical = File(targetDir, "vsaturn_bios.bin")
            if (vsaturnSrc.isFile && vsaturnSrc.length() >= 512L * 1024L && (!vsaturnCanonical.isFile || vsaturnCanonical.length() == 0L)) {
                runCatching {
                    FileInputStream(vsaturnSrc).use { inp ->
                        FileOutputStream(vsaturnCanonical).use { out -> inp.copyTo(out) }
                    }
                }
            }
        }
    }

    fun resolveReadableBiosDir(context: Context, settingsRepository: SettingsRepository): File {
        val rootDir = StormSaturnApplication.resolveSaturnRootDir(context)
        val defaultExtDir = File(rootDir, "bios").apply { mkdirs() }
        val internalBiosDir = File(context.filesDir, "bios").apply { mkdirs() }
        extractBundledBiosIfNeeded(context, defaultExtDir)
        extractBundledBiosIfNeeded(context, internalBiosDir)

        val customUri = settingsRepository.getBiosDirectory()
        val resolvedCustomFile = customUri?.let { uri ->
            resolveUriDirectory(context, uri)
        }

        val candidates = listOfNotNull(resolvedCustomFile, defaultExtDir)
        for (dir in candidates) {
            if (isDirectoryReadableForNativeBios(dir)) {
                ensureStvBiosInDir(context, dir)
                val finalDir = if (hasStvBios(dir)) {
                    dir
                } else {
                    mirrorLocalDirIfReadable(dir, internalBiosDir)
                    ensureStvBiosInDir(context, internalBiosDir)
                    internalBiosDir
                }
                runCatching {
                    if (NativeCoreLoader.load()) NativeSaturnCore.nativeSyncBiosAliases(finalDir.absolutePath)
                }
                return finalDir
            }
        }

        // If custom SAF URI cannot be accessed by POSIX fopen, mirror valid BIOS/cart files into internalBiosDir
        if (customUri != null) {
            mirrorDocumentTreeToDir(context, customUri, internalBiosDir)
        }
        for (dir in candidates) {
            mirrorLocalDirIfReadable(dir, internalBiosDir)
        }

        val chosen = when {
            StormSaturnToolsDownloader.hasMainSaturnBios(internalBiosDir) -> internalBiosDir
            resolvedCustomFile != null && resolvedCustomFile.isDirectory -> resolvedCustomFile
            else -> defaultExtDir
        }
        runCatching {
            if (NativeCoreLoader.load()) NativeSaturnCore.nativeSyncBiosAliases(chosen.absolutePath)
        }
        return chosen
    }

    fun resolveBackupRamFile(context: Context, rom: Rom): File {
        val rootDir = StormSaturnApplication.resolveSaturnRootDir(context)
        val saveDir = File(rootDir, "saves").apply { mkdirs() }
        val key = rom.fileName.substringBeforeLast('.')
            .ifBlank { rom.name }
            .ifBlank { "saturn_game" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(saveDir, "$key.bcr")
    }

    private fun resolveUriDirectory(context: Context, uri: Uri): File? {
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            return uri.path?.let(::File)?.takeIf { it.isDirectory }
        }
        val absPath = runCatching { FileUtils.getAbsolutePathFromSAFUri(context, uri) }.getOrNull()
        if (!absPath.isNullOrBlank()) {
            val f = File(absPath)
            if (f.isDirectory) return f
        }
        return null
    }

    fun hasStvBios(dir: File): Boolean {
        val f = File(dir, "stvbios.zip")
        return f.isFile && f.length() > 0L
    }

    private fun ensureStvBiosInDir(context: Context, targetDir: File) {
        if (hasStvBios(targetDir)) return
        runCatching {
            targetDir.mkdirs()
            val dst = File(targetDir, "stvbios.zip")
            context.assets.open("bios/stvbios.zip").use { inp ->
                FileOutputStream(dst).use { out -> inp.copyTo(out) }
            }
        }
    }

    private fun isDirectoryReadableForNativeBios(dir: File): Boolean {
        if (!dir.isDirectory || !StormSaturnToolsDownloader.hasMainSaturnBios(dir)) return false
        val files = dir.listFiles().orEmpty()
        return files.any { f ->
            f.isFile && f.length() > 0L && runCatching {
                FileInputStream(f).use { it.read() != -1 }
            }.getOrDefault(false)
        }
    }

    private fun mirrorLocalDirIfReadable(srcDir: File, dstDir: File) {
        if (!srcDir.isDirectory) return
        srcDir.listFiles().orEmpty().forEach { src ->
            if (src.isFile && src.length() in 1L..(32L * 1024L * 1024L)) {
                val dst = File(dstDir, src.name)
                if (!dst.isFile || dst.length() != src.length()) {
                    runCatching {
                        FileInputStream(src).use { inp ->
                            FileOutputStream(dst).use { out -> inp.copyTo(out) }
                        }
                    }
                }
            }
        }
    }

    private fun mirrorDocumentTreeToDir(context: Context, treeUri: Uri, dstDir: File) {
        runCatching {
            val docDir = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching
            if (!docDir.isDirectory) return@runCatching
            docDir.listFiles().forEach { doc ->
                val name = doc.name ?: return@forEach
                val size = doc.length()
                if (doc.isFile && size in 1L..(32L * 1024L * 1024L)) {
                    val dst = File(dstDir, name)
                    if (!dst.isFile || dst.length() != size) {
                        context.contentResolver.openInputStream(doc.uri)?.use { inp ->
                            FileOutputStream(dst).use { out -> inp.copyTo(out) }
                        }
                    }
                }
            }
        }
    }
}
