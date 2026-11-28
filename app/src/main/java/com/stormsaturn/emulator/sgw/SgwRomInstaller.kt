package com.stormsaturn.emulator.sgw

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.github.junrar.Archive
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.quickresume.QuickResumeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object SgwRomInstaller {

    private val PLAYABLE_PRIORITY = listOf("m3u", "chd", "cue", "ccd", "mds", "iso")

    suspend fun installOrUpdate(
        context: Context,
        settingsRepository: SettingsRepository,
        romsRepository: RomsRepository,
        item: SgwStoreItem,
        choice: SgwDownloadSourceChoice,
        replacingRom: Rom?,
        targetTreeUri: Uri? = null,
        isCancelled: () -> Boolean,
        onProgress: (SgwDownloadProgress) -> Unit,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "sgw_downloads").apply { mkdirs() }
        var tempPartFile: File? = null
        var extractDir: File? = null

        try {
            val (candidateUrls, fallbackFileName) = resolveDownloadTarget(item, choice)
            val safeKeyName = item.key.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val partFile = File(workDir, "${safeKeyName}.part").also { tempPartFile = it }

            onProgress(
                SgwDownloadProgress(
                    itemKey = item.key,
                    title = item.title,
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    stageLabel = "Подключение к STORM GAMES WORLD",
                ),
            )

            val (suggestedName, downloadedBytes) = SgwApiClient.downloadFileWithFallback(
                candidateUrls = candidateUrls,
                destPartFile = partFile,
                isCancelled = isCancelled,
                onProgress = { cur, total ->
                    onProgress(
                        SgwDownloadProgress(
                            itemKey = item.key,
                            title = item.title,
                            bytesDownloaded = cur,
                            totalBytes = total,
                            stageLabel = "Загрузка",
                        ),
                    )
                },
            )

            val rawFileName = sanitizeFileName(suggestedName ?: fallbackFileName)
            if (partFile.length() <= 0L || downloadedBytes <= 0L) {
                throw IllegalStateException("Downloaded file is empty")
            }

            val ext = rawFileName.substringAfterLast('.', "").lowercase(Locale.US)
            val isArchive = ext in setOf("zip", "7z", "rar") || isZipHeader(partFile)
            val filesToInstall: List<File>
            val primaryFile: File

            if (isArchive) {
                onProgress(
                    SgwDownloadProgress(
                        itemKey = item.key,
                        title = item.title,
                        bytesDownloaded = downloadedBytes,
                        totalBytes = downloadedBytes,
                        stageLabel = "Распаковка архива",
                    ),
                )
                val outDir = File(workDir, "extract_$safeKeyName").apply {
                    deleteRecursively()
                    mkdirs()
                }.also { extractDir = it }

                when {
                    ext == "7z" -> extract7z(partFile, outDir)
                    ext == "rar" -> extractRar(partFile, outDir)
                    else -> extractZip(partFile, outDir)
                }

                val extractedFiles = outDir.walkTopDown().filter { it.isFile && it.length() > 0L }.toList()
                primaryFile = selectPrimaryPlayable(extractedFiles)
                    ?: throw IllegalStateException("No playable Saturn disc image found inside archive")
                filesToInstall = if (primaryFile.extension.lowercase(Locale.US) in setOf("cue", "ccd", "mds", "m3u")) {
                    extractedFiles
                } else {
                    listOf(primaryFile)
                }
            } else {
                primaryFile = partFile
                filesToInstall = listOf(partFile)
            }

            val expectedSize = primaryFile.length()
            if (expectedSize <= 0L) {
                throw IllegalStateException("Saturn disc image size is zero")
            }

            onProgress(
                SgwDownloadProgress(
                    itemKey = item.key,
                    title = item.title,
                    bytesDownloaded = expectedSize,
                    totalBytes = expectedSize,
                    stageLabel = "Установка в библиотеку",
                ),
            )

            val destParentUri = resolveDestinationDirectory(context, settingsRepository, replacingRom, targetTreeUri)
            val (newRomUri, finalWrittenName) = if (filesToInstall.size == 1) {
                val desiredName = ensurePlayableFileName(
                    if (isArchive) primaryFile.name else rawFileName,
                    item,
                    choice,
                )
                writeFileToTree(context, destParentUri, primaryFile, desiredName, replacingRom?.fileName)
            } else {
                val folderName = sanitizeFileName(item.title.ifBlank { primaryFile.nameWithoutExtension })
                writeMultiFileSetToTree(context, destParentUri, folderName, filesToInstall, primaryFile)
            }

            val writtenBytes = queryUriByteSize(context, newRomUri)
            if (writtenBytes > 0L && writtenBytes != expectedSize) {
                runCatching { deleteUri(context, newRomUri) }
                throw IllegalStateException("Verification mismatch ($writtenBytes != $expectedSize)")
            }

            if (replacingRom != null) {
                migrateSavesAndMetadata(context, settingsRepository, replacingRom, newRomUri, finalWrittenName)
                if (!deleteUri(context, replacingRom.uri)) {
                    SgwInstalledIndexStore.removeByUri(context, replacingRom.uri.toString())
                }
            }

            val installedBuild = choice.translationRelease?.internalBuild
                ?: SgwVersionComparator.extractBuildNumber(finalWrittenName)
            val installedVer = choice.version.ifBlank {
                SgwVersionComparator.cleanVersionString(item.effectiveVersion).ifBlank {
                    SgwVersionComparator.extractVersionFromFileName(finalWrittenName)
                }
            }
            SgwInstalledIndexStore.upsert(
                context = context,
                record = SgwInstalledRecord(
                    romUri = newRomUri.toString(),
                    fileName = finalWrittenName,
                    gameId = item.gameId,
                    translationReleaseId = choice.translationRelease?.id ?: 0,
                    installedVersion = installedVer,
                    installedTranslationBuild = installedBuild,
                    platformName = item.platformName,
                    isRussian = choice.translationRelease != null || item.hasRussian ||
                        SgwVersionComparator.hasRussianHint(finalWrittenName, item.title),
                    fileSizeBytes = expectedSize,
                    installedAtEpochMs = System.currentTimeMillis(),
                ),
                previousRomUri = replacingRom?.uri?.toString(),
            )

            runCatching { romsRepository.addRomWithCustomPath(newRomUri) }
            romsRepository.rescanRoms()
            Result.success(newRomUri)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { tempPartFile?.delete() }
            runCatching { extractDir?.deleteRecursively() }
        }
    }

    private suspend fun resolveDownloadTarget(
        item: SgwStoreItem,
        choice: SgwDownloadSourceChoice,
    ): Pair<List<String>, String> {
        val tr = choice.translationRelease
        val variants = if (item.gameId > 0) SgwApiClient.fetchDownloadVariants(item.gameId) else emptyList()
        val preferred = SgwApiClient.selectPreferredVariant(variants)
        val hasCatalogFile = item.catalogGame?.fileExists == true || item.catalogGame?.hasFile == true
        val fallbackExt = preferred?.format?.takeIf { it.isNotBlank() } ?: "chd"
        val fallbackName = when {
            tr != null && tr.fileName.isNotBlank() -> tr.fileName
            tr != null -> "${sanitizeFileName(item.title)} [RUS].$fallbackExt"
            preferred != null && preferred.fileName.isNotBlank() -> preferred.fileName
            else -> "${sanitizeFileName(item.title)}.$fallbackExt"
        }

        val urls = SgwApiClient.buildDownloadUrlList(
            gameId = item.gameId,
            translationRelease = tr,
            hasCatalogFile = hasCatalogFile,
            preferredFormat = preferred?.format,
        )
        return Pair(urls, fallbackName)
    }

    private fun selectPrimaryPlayable(files: List<File>): File? {
        for (ext in PLAYABLE_PRIORITY) {
            val match = files.firstOrNull { it.extension.equals(ext, ignoreCase = true) }
            if (match != null) return match
        }
        return null
    }

    private fun safeDest(destDir: File, name: String): File? {
        val out = File(destDir, name.replace('\\', '/'))
        if (!out.canonicalPath.startsWith(destDir.canonicalPath + File.separator)) return null
        return out
    }

    private fun extractZip(archiveFile: File, destDir: File) {
        ZipArchiveInputStream(BufferedInputStream(archiveFile.inputStream())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = safeDest(destDir, entry.name)
                    if (out != null) {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { zis.copyTo(it) }
                    }
                }
                entry = zis.nextEntry
            }
        }
    }

    private fun extract7z(archiveFile: File, destDir: File) {
        SevenZFile.builder().setFile(archiveFile).get().use { sz ->
            var entry = sz.nextEntry
            val buf = ByteArray(64 * 1024)
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = safeDest(destDir, entry.name)
                    if (out != null) {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { fos ->
                            while (true) {
                                val read = sz.read(buf)
                                if (read <= 0) break
                                fos.write(buf, 0, read)
                            }
                        }
                    }
                }
                entry = sz.nextEntry
            }
        }
    }

    private fun extractRar(archiveFile: File, destDir: File) {
        Archive(archiveFile).use { rar ->
            var fh = rar.nextFileHeader()
            while (fh != null) {
                if (!fh.isDirectory) {
                    val out = safeDest(destDir, fh.fileName)
                    if (out != null) {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { rar.extractFile(fh, it) }
                    }
                }
                fh = rar.nextFileHeader()
            }
        }
    }

    private fun isZipHeader(file: File): Boolean {
        return runCatching {
            file.inputStream().use { inp ->
                val hdr = ByteArray(4)
                inp.read(hdr) == 4 && hdr[0] == 0x50.toByte() && hdr[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    private fun resolveDestinationDirectory(
        context: Context,
        settingsRepository: SettingsRepository,
        replacingRom: Rom?,
        targetTreeUri: Uri?,
    ): Uri {
        targetTreeUri?.let { return it }
        replacingRom?.parentTreeUri?.let { return it }
        if (replacingRom != null && replacingRom.uri.scheme == "file") {
            replacingRom.uri.path?.let { path ->
                File(path).parentFile?.let { return Uri.fromFile(it) }
            }
        }
        settingsRepository.getRomSearchDirectories().firstOrNull()?.let { return it }
        val fallbackDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "roms").apply { mkdirs() }
        settingsRepository.addRomSearchDirectory(Uri.fromFile(fallbackDir))
        return Uri.fromFile(fallbackDir)
    }

    private fun writeFileToTree(
        context: Context,
        destParentUri: Uri,
        sourceFile: File,
        desiredFileName: String,
        avoidSameNameAs: String?,
    ): Pair<Uri, String> {
        val targetName = if (avoidSameNameAs != null && desiredFileName.equals(avoidSameNameAs, ignoreCase = true)) {
            val base = desiredFileName.substringBeforeLast('.')
            val ext = desiredFileName.substringAfterLast('.', "")
            if (ext.isNotEmpty()) "${base}_updated.$ext" else "${base}_updated"
        } else {
            desiredFileName
        }

        if (destParentUri.scheme == "file") {
            val dir = File(destParentUri.path ?: "").apply { mkdirs() }
            val out = File(dir, targetName)
            sourceFile.copyTo(out, overwrite = true)
            return Uri.fromFile(out) to out.name
        }

        val parentDoc = DocumentFile.fromTreeUri(context, destParentUri)
            ?: throw IllegalStateException("Unable to access target folder")
        parentDoc.findFile(targetName)?.delete()
        val created = parentDoc.createFile("application/octet-stream", targetName)
            ?: throw IllegalStateException("Failed creating file in ROM folder")
        context.contentResolver.openOutputStream(created.uri, "wt")?.use { out ->
            sourceFile.inputStream().use { inp -> inp.copyTo(out) }
        } ?: throw IllegalStateException("Failed opening output stream")
        return created.uri to (created.name ?: targetName)
    }

    private fun writeMultiFileSetToTree(
        context: Context,
        destParentUri: Uri,
        folderName: String,
        files: List<File>,
        primaryFile: File,
    ): Pair<Uri, String> {
        if (destParentUri.scheme == "file") {
            val gameDir = File(File(destParentUri.path ?: ""), folderName).apply { mkdirs() }
            var primaryUri: Uri? = null
            files.forEach { f ->
                val dst = File(gameDir, f.name)
                f.copyTo(dst, overwrite = true)
                if (f.absolutePath == primaryFile.absolutePath) {
                    primaryUri = Uri.fromFile(dst)
                }
            }
            return (primaryUri ?: Uri.fromFile(File(gameDir, primaryFile.name))) to primaryFile.name
        }

        val parentDoc = DocumentFile.fromTreeUri(context, destParentUri)
            ?: throw IllegalStateException("Unable to access target folder")
        val subDir = parentDoc.findFile(folderName)?.takeIf { it.isDirectory }
            ?: parentDoc.createDirectory(folderName)
            ?: throw IllegalStateException("Failed creating game folder")

        var primaryUri: Uri? = null
        for (f in files) {
            subDir.findFile(f.name)?.delete()
            val doc = subDir.createFile("application/octet-stream", f.name) ?: continue
            context.contentResolver.openOutputStream(doc.uri, "wt")?.use { out ->
                f.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (f.absolutePath == primaryFile.absolutePath) {
                primaryUri = doc.uri
            }
        }
        return (primaryUri ?: throw IllegalStateException("Primary disc file missing")) to primaryFile.name
    }

    private fun migrateSavesAndMetadata(
        context: Context,
        settingsRepository: SettingsRepository,
        oldRom: Rom,
        newRomUri: Uri,
        newFileName: String,
    ) {
        val oldBase = oldRom.fileName.substringBeforeLast('.')
        val newBase = newFileName.substringBeforeLast('.')
        if (oldBase.isNotBlank() && newBase.isNotBlank() && !oldBase.equals(newBase, ignoreCase = true)) {
            runCatching {
                val saveDirUri = settingsRepository.getSaveFileDirectory(oldRom)
                if (saveDirUri.scheme == "file") {
                    val dir = File(saveDirUri.path ?: "")
                    listOf("sav", "srm", "bup", "bkr").forEach { ext ->
                        val oldSave = File(dir, "$oldBase.$ext")
                        val newSave = File(dir, "$newBase.$ext")
                        if (oldSave.isFile && !newSave.exists()) {
                            runCatching { oldSave.copyTo(newSave, overwrite = false) }
                        }
                    }
                }
            }
        }
        runCatching { QuickResumeStore.record(context, newRomUri.toString(), oldRom.name) }
    }

    private fun queryUriByteSize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            return File(uri.path ?: return -1L).length()
        }
        DocumentFile.fromSingleUri(context, uri)?.let { doc ->
            val len = doc.length()
            if (len > 0L) return len
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun deleteUri(context: Context, uri: Uri): Boolean {
        return runCatching {
            if (uri.scheme == "file") File(uri.path ?: "").delete()
            else DocumentFile.fromSingleUri(context, uri)?.delete() == true
        }.getOrDefault(false)
    }

    private fun ensurePlayableFileName(rawName: String, item: SgwStoreItem, choice: SgwDownloadSourceChoice): String {
        val clean = sanitizeFileName(rawName)
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext in PLAYABLE_PRIORITY) return clean
        val base = clean.substringBeforeLast('.').ifBlank { sanitizeFileName(item.title) }
        val rusTag = if (choice.translationRelease != null && !base.contains("RUS", ignoreCase = true)) " [RUS]" else ""
        val verTag = choice.version.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        return "$base$rusTag$verTag.chd"
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]+"), "_").trim().ifBlank { "saturn_game" }
    }
}
