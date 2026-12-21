package com.stormsaturn.emulator.sgw

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.github.junrar.Archive
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.quickresume.QuickResumeStore
import com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository
import com.stormsaturn.emulator.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.time.Duration

data class SgwInstallSuccess(
    val newRomUri: Uri,
    val finalFileName: String,
    val migratedSavesCount: Int,
    val migratedStatesCount: Int,
)

object SgwRomInstaller {

    private val PLAYABLE_PRIORITY = listOf("m3u", "chd", "cue", "ccd", "mds", "iso")
    private const val MIN_VALID_IMAGE_BYTES = 512L
    private const val RESCAN_MATCH_TIMEOUT_MS = 4_000L

    suspend fun installOrUpdate(
        context: Context,
        settingsRepository: SettingsRepository,
        romsRepository: RomsRepository,
        boxArtRepository: BoxArtRepository? = null,
        item: SgwStoreItem,
        choice: SgwDownloadSourceChoice,
        replacingRom: Rom?,
        targetTreeUri: Uri? = null,
        isCancelled: () -> Boolean,
        onProgress: (SgwDownloadProgress) -> Unit,
    ): Result<SgwInstallSuccess> = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "sgw_downloads").apply { mkdirs() }
        var tempPartFile: File? = null
        var tempMetaFile: File? = null
        var extractDir: File? = null

        try {
            val (candidateUrls, fallbackFileName, expectedDownloadBytes) = resolveDownloadTarget(item, choice)
            val safeKeyName = item.key.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val partFile = File(workDir, "${safeKeyName}.part").also { tempPartFile = it }
            val metaFile = File(workDir, "${safeKeyName}.part.meta").also { tempMetaFile = it }
            val expectedMeta = "${choice.translationRelease?.id ?: 0}|${choice.version}|${item.gameId}"
            val currentMeta = if (metaFile.isFile) runCatching { metaFile.readText(Charsets.UTF_8) }.getOrNull() else null
            if (partFile.exists() && currentMeta != expectedMeta) {
                runCatching { partFile.delete() }
            }
            runCatching { metaFile.writeText(expectedMeta, Charsets.UTF_8) }

            onProgress(
                SgwDownloadProgress(
                    itemKey = item.key,
                    title = item.title,
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    stageLabel = context.getString(R.string.sgw_stage_connecting),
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
                            stageLabel = context.getString(R.string.sgw_stage_downloading),
                        ),
                    )
                },
            )

            val rawFileName = sanitizeFileName(suggestedName ?: fallbackFileName)
            if (partFile.length() < MIN_VALID_IMAGE_BYTES || downloadedBytes < MIN_VALID_IMAGE_BYTES) {
                throw IllegalStateException("Downloaded file is empty or incomplete")
            }
            if (expectedDownloadBytes > 0L && downloadedBytes != expectedDownloadBytes) {
                throw IllegalStateException("Downloaded size mismatch ($downloadedBytes != $expectedDownloadBytes)")
            }

            val ext = rawFileName.substringAfterLast('.', "").lowercase(Locale.US)
            val isArchive = ext in setOf("zip", "7z", "rar") || isZipHeader(partFile) || isSevenZHeader(partFile) || isRarHeader(partFile)
            val filesToInstall: List<File>
            val primaryFile: File

            if (isArchive) {
                onProgress(
                    SgwDownloadProgress(
                        itemKey = item.key,
                        title = item.title,
                        bytesDownloaded = downloadedBytes,
                        totalBytes = downloadedBytes,
                        stageLabel = context.getString(R.string.sgw_stage_extracting),
                    ),
                )
                val outDir = File(workDir, "extract_$safeKeyName").apply {
                    deleteRecursively()
                    mkdirs()
                }.also { extractDir = it }

                when {
                    ext == "7z" || isSevenZHeader(partFile) -> extract7z(partFile, outDir)
                    ext == "rar" || isRarHeader(partFile) -> extractRar(partFile, outDir)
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

            verifyPayloadValid(primaryFile)
            val expectedSize = primaryFile.length()

            onProgress(
                SgwDownloadProgress(
                    itemKey = item.key,
                    title = item.title,
                    bytesDownloaded = expectedSize,
                    totalBytes = expectedSize,
                    stageLabel = if (replacingRom != null) context.getString(R.string.sgw_stage_updating_saves) else context.getString(R.string.sgw_stage_installing),
                ),
            )

            val destParentUri = resolveDestinationDirectory(context, settingsRepository, replacingRom, targetTreeUri)
            var migratedSaves = 0
            var migratedStates = 0

            val (newRomUri, finalWrittenName) = if (filesToInstall.size == 1) {
                val desiredName = ensurePlayableFileName(
                    if (isArchive) primaryFile.name else rawFileName,
                    item,
                    choice,
                )
                installSingleFileWithoutRename(
                    context = context,
                    settingsRepository = settingsRepository,
                    destParentUri = destParentUri,
                    sourceFile = primaryFile,
                    desiredFileName = desiredName,
                    expectedSize = expectedSize,
                    replacingRom = replacingRom,
                    onMigrated = { saves, states ->
                        migratedSaves = saves
                        migratedStates = states
                    },
                )
            } else {
                val folderName = sanitizeFileName(item.title.ifBlank { primaryFile.nameWithoutExtension })
                val written = writeMultiFileSetToTree(context, destParentUri, folderName, filesToInstall, primaryFile)
                val writtenBytes = queryUriByteSize(context, written.first)
                if (writtenBytes > 0L && writtenBytes != expectedSize) {
                    runCatching { deleteUri(context, written.first) }
                    throw IllegalStateException("Verification mismatch ($writtenBytes != $expectedSize)")
                }
                if (replacingRom != null) {
                    val (s, st) = migrateSavesAndStates(context, settingsRepository, replacingRom, written.second)
                    migratedSaves = s
                    migratedStates = st
                    if (replacingRom.uri != written.first) {
                        deleteUri(context, replacingRom.uri)
                    }
                }
                written
            }

            if (replacingRom != null) {
                runCatching { QuickResumeStore.record(context, newRomUri.toString(), item.title.ifBlank { replacingRom.name }) }
                runCatching { boxArtRepository?.migrateCover(replacingRom, newRomUri, finalWrittenName) }
            }
            val sgwCover = item.coverUrl?.takeIf { it.isNotBlank() }
                ?: boxArtRepository?.resolveCoverForStoreEntry(
                    title = item.title,
                    rawTitle = item.rawTitle,
                    regions = item.regions,
                    isStv = item.platform == SgwPlatform.STV,
                    codeName = item.codeName,
                )
            if (boxArtRepository != null && !sgwCover.isNullOrBlank()) {
                boxArtRepository.recordSgwCoverWinner(item.key, sgwCover)
                boxArtRepository.recordSgwCoverWinner(item.title, sgwCover)
                runCatching { boxArtRepository.saveCoverFromUrl(newRomUri, finalWrittenName, sgwCover) }
            }

            val installedBuild = choice.translationRelease?.internalBuild
                ?: SgwVersionComparator.extractBuildNumber(finalWrittenName)
            val installedVer = choice.version.ifBlank {
                SgwVersionComparator.cleanVersionString(item.effectiveVersion).ifBlank {
                    SgwVersionComparator.extractVersionFromFileName(finalWrittenName)
                }
            }
            val installedIsRussian = choice.translationRelease != null || item.hasRussian ||
                SgwVersionComparator.hasRussianHint(finalWrittenName, item.title)
            val installedTranslator = choice.translationRelease?.author?.takeIf { it.isNotBlank() }
                ?: item.effectiveTranslator
            val installedIsStormTeam = installedIsRussian && (
                item.isStormTeam ||
                    SgwVersionComparator.hasStormTeamHint(installedTranslator, finalWrittenName, item.title)
                )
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
                    isRussian = installedIsRussian,
                    isStormTeam = installedIsStormTeam,
                    translator = installedTranslator,
                    fileSizeBytes = expectedSize,
                    installedAtEpochMs = System.currentTimeMillis(),
                ),
                previousRomUri = replacingRom?.uri?.toString(),
            )
            SgwGameUpdateChecker.invalidateCachedSize(newRomUri.toString())
            replacingRom?.uri?.toString()?.let { SgwGameUpdateChecker.invalidateCachedSize(it) }

            runCatching { romsRepository.invalidateCachedRom(newRomUri) }
            replacingRom?.uri?.let { oldUri -> runCatching { romsRepository.invalidateCachedRom(oldUri) } }
            runCatching { romsRepository.addRomWithCustomPath(newRomUri) }
            romsRepository.rescanRoms()

            // Restore favorite, play time, lastPlayed and per-ROM config onto rescanned entry
            if (replacingRom != null) {
                runCatching {
                    val rescannedRom = withTimeoutOrNull(RESCAN_MATCH_TIMEOUT_MS) {
                        romsRepository.getRoms()
                            .mapNotNull { list ->
                                list.firstOrNull { it.uri == newRomUri }
                                    ?: list.firstOrNull { it.fileName.equals(finalWrittenName, ignoreCase = true) }
                            }
                            .first()
                    }
                    val targetRom = rescannedRom ?: replacingRom.copy(
                        fileName = finalWrittenName,
                        uri = newRomUri,
                    )
                    romsRepository.updateRomConfig(targetRom, replacingRom.config)
                    if (replacingRom.isFavorite && !targetRom.isFavorite) {
                        romsRepository.setRomFavorite(targetRom, true)
                    }
                    val oldLastPlayed = replacingRom.lastPlayed
                    if (oldLastPlayed != null && (targetRom.lastPlayed == null || oldLastPlayed.after(targetRom.lastPlayed))) {
                        romsRepository.setRomLastPlayed(targetRom, oldLastPlayed)
                    }
                    if (replacingRom.totalPlayTime > targetRom.totalPlayTime && targetRom.totalPlayTime == Duration.ZERO) {
                        val delta = replacingRom.totalPlayTime - targetRom.totalPlayTime
                        if (delta > Duration.ZERO) {
                            romsRepository.addRomPlayTime(targetRom, delta)
                        }
                    }
                }
            }

            Result.success(
                SgwInstallSuccess(
                    newRomUri = newRomUri,
                    finalFileName = finalWrittenName,
                    migratedSavesCount = migratedSaves,
                    migratedStatesCount = migratedStates,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { tempPartFile?.delete() }
            runCatching { tempMetaFile?.delete() }
            runCatching { extractDir?.deleteRecursively() }
        }
    }

    /**
     * Installs a verified single ROM file under its exact clean [desiredFileName] (NEVER appending `_updated`),
     * and deletes [replacingRom] without renaming it.
     */
    private fun installSingleFileWithoutRename(
        context: Context,
        settingsRepository: SettingsRepository,
        destParentUri: Uri,
        sourceFile: File,
        desiredFileName: String,
        expectedSize: Long,
        replacingRom: Rom?,
        onMigrated: (saves: Int, states: Int) -> Unit,
    ): Pair<Uri, String> {
        val directDir = resolveDirectWritableDirectory(destParentUri)
        if (directDir != null) {
            directDir.mkdirs()
            val stagingFile = File(directDir, ".sgw_tmp_${System.nanoTime()}.tmp")
            try {
                sourceFile.inputStream().use { inp ->
                    FileOutputStream(stagingFile, false).use { out ->
                        inp.copyTo(out)
                        out.flush()
                    }
                }
                if (stagingFile.length() != expectedSize) {
                    throw IllegalStateException("Verification mismatch (${stagingFile.length()} != $expectedSize)")
                }

                if (replacingRom != null) {
                    val (s, st) = migrateSavesAndStates(context, settingsRepository, replacingRom, desiredFileName)
                    onMigrated(s, st)
                    deleteUri(context, replacingRom.uri)
                }

                val finalFile = File(directDir, desiredFileName)
                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!stagingFile.renameTo(finalFile)) {
                    stagingFile.copyTo(finalFile, overwrite = true)
                    stagingFile.delete()
                }
                if (!finalFile.isFile || finalFile.length() != expectedSize) {
                    throw IllegalStateException("Final file verification failed for $desiredFileName")
                }
                return Uri.fromFile(finalFile) to finalFile.name
            } finally {
                if (stagingFile.exists()) runCatching { stagingFile.delete() }
            }
        }

        // SAF DocumentFile path: sourceFile is already 100% verified in cacheDir
        val parentDoc = resolveDirectoryDocument(context, destParentUri)
            ?: throw IllegalStateException("Unable to access target ROM folder")

        val isSameFileName = replacingRom != null && replacingRom.fileName.equals(desiredFileName, ignoreCase = true)
        if (replacingRom != null && isSameFileName) {
            // Delete old file FIRST (without renaming it) so SAF creates exact clean desiredFileName without " (1)"
            deleteUri(context, replacingRom.uri)
            parentDoc.findFile(desiredFileName)?.delete()
        } else {
            // Remove any stale exact-name conflict before creating clean target
            parentDoc.findFile(desiredFileName)?.delete()
        }

        val created = parentDoc.createFile("application/octet-stream", desiredFileName)
            ?: throw IllegalStateException("Failed creating file in ROM folder")
        val outStream = runCatching { context.contentResolver.openOutputStream(created.uri, "wt") }.getOrNull()
            ?: runCatching { context.contentResolver.openOutputStream(created.uri, "rwt") }.getOrNull()
            ?: runCatching { context.contentResolver.openOutputStream(created.uri, "w") }.getOrNull()
            ?: throw IllegalStateException("Failed opening output stream")

        outStream.use { out ->
            sourceFile.inputStream().use { inp ->
                inp.copyTo(out)
                out.flush()
            }
        }

        val writtenBytes = queryUriByteSize(context, created.uri)
        if (writtenBytes > 0L && writtenBytes != expectedSize) {
            runCatching { created.delete() }
            throw IllegalStateException("Verification mismatch ($writtenBytes != $expectedSize)")
        }

        val resolvedName = created.name ?: desiredFileName
        if (replacingRom != null && !isSameFileName) {
            val (s, st) = migrateSavesAndStates(context, settingsRepository, replacingRom, resolvedName)
            onMigrated(s, st)
            // Delete old file AFTER verified creation and save migration (never rename old)
            deleteUri(context, replacingRom.uri)
        }

        return created.uri to resolvedName
    }

    private fun resolveDirectWritableDirectory(uri: Uri): File? {
        if (uri.scheme == "file" || uri.scheme == null) {
            val dir = uri.path?.let(::File)
            if (dir != null && (dir.isDirectory || dir.mkdirs()) && dir.canWrite()) return dir
        }
        val resolved = runCatching { FileUtils.resolveDirectFileFromExternalStorageUri(uri) }.getOrNull()
        if (resolved != null && resolved.isDirectory && resolved.canWrite()) return resolved
        return null
    }

    private fun resolveDirectoryDocument(context: Context, uri: Uri): DocumentFile? {
        if (uri.scheme == "file" || uri.scheme == null) {
            return uri.path?.let(::File)?.let { DocumentFile.fromFile(it) }
        }
        val treeRoot = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull() ?: return null
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        val docId = if (DocumentsContract.isDocumentUri(context, uri)) {
            runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        } else {
            null
        }
        if (treeDocId != null && docId != null && docId != treeDocId && docId.startsWith(treeDocId)) {
            val rel = docId.removePrefix(treeDocId).trimStart('/', ':')
            var current: DocumentFile? = treeRoot
            for (segment in rel.split('/').filter { it.isNotEmpty() }) {
                current = current?.findFile(segment)?.takeIf { it.isDirectory }
                if (current == null) break
            }
            if (current != null && current.exists()) return current
        }
        return treeRoot
    }

    private fun verifyPayloadValid(payload: File) {
        if (!payload.isFile || payload.length() < MIN_VALID_IMAGE_BYTES) {
            throw IllegalStateException("Saturn image payload is missing or smaller than $MIN_VALID_IMAGE_BYTES bytes")
        }
        val head = ByteArray(64)
        val read = FileInputStream(payload).use { it.read(head) }
        if (read > 0) {
            val headText = String(head, 0, read, Charsets.UTF_8).trimStart().lowercase(Locale.US)
            if (headText.startsWith("<html") || headText.startsWith("<!doc") ||
                headText.startsWith("<?xml") || headText.startsWith("<head") ||
                headText.startsWith("<body") || headText.startsWith("<script")
            ) {
                throw IllegalStateException("Downloaded payload is HTML/XML instead of a Saturn disc image")
            }
        }
    }

    private suspend fun resolveDownloadTarget(
        item: SgwStoreItem,
        choice: SgwDownloadSourceChoice,
    ): Triple<List<String>, String, Long> {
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

        val urls = (
            SgwApiClient.buildDownloadUrlList(
                gameId = item.gameId,
                translationRelease = tr,
                hasCatalogFile = hasCatalogFile,
                preferredFormat = preferred?.format,
                preferredVariantUrl = preferred?.downloadUrl,
                variants = variants,
            ) + item.downloadUrls
            ).distinct()
        val expectedBytes = tr?.fileSizeBytes?.takeIf { it > 0L }
            ?: preferred?.sizeBytes?.takeIf { it > 0L }
            ?: item.fileSizeBytes.takeIf { it > 0L }
            ?: 0L
        return Triple(urls, fallbackName, expectedBytes)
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

    private fun isZipHeader(file: File): Boolean = runCatching {
        file.inputStream().use { inp ->
            val hdr = ByteArray(4)
            inp.read(hdr) == 4 && hdr[0] == 0x50.toByte() && hdr[1] == 0x4B.toByte()
        }
    }.getOrDefault(false)

    private fun isSevenZHeader(file: File): Boolean = runCatching {
        file.inputStream().use { inp ->
            val hdr = ByteArray(6)
            inp.read(hdr) == 6 &&
                hdr[0] == 0x37.toByte() && hdr[1] == 0x7A.toByte() &&
                hdr[2] == 0xBC.toByte() && hdr[3] == 0xAF.toByte() &&
                hdr[4] == 0x27.toByte() && hdr[5] == 0x1C.toByte()
        }
    }.getOrDefault(false)

    private fun isRarHeader(file: File): Boolean = runCatching {
        file.inputStream().use { inp ->
            val hdr = ByteArray(4)
            inp.read(hdr) == 4 &&
                hdr[0] == 0x52.toByte() && hdr[1] == 0x61.toByte() &&
                hdr[2] == 0x72.toByte() && hdr[3] == 0x21.toByte()
        }
    }.getOrDefault(false)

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

    private fun writeMultiFileSetToTree(
        context: Context,
        destParentUri: Uri,
        folderName: String,
        files: List<File>,
        primaryFile: File,
    ): Pair<Uri, String> {
        val directDir = resolveDirectWritableDirectory(destParentUri)
        if (directDir != null) {
            val gameDir = File(directDir, folderName).apply { mkdirs() }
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

        val parentDoc = resolveDirectoryDocument(context, destParentUri)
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

    private fun migrateSavesAndStates(
        context: Context,
        settingsRepository: SettingsRepository,
        oldRom: Rom,
        newFileName: String,
    ): Pair<Int, Int> {
        val oldBase = oldRom.fileName.substringBeforeLast('.')
        val newBase = newFileName.substringBeforeLast('.')
        if (oldBase.isBlank() || newBase.isBlank() || oldBase.equals(newBase, ignoreCase = true)) {
            return 0 to 0
        }
        var savesCount = 0
        var statesCount = 0
        runCatching {
            val saveDirUri = settingsRepository.getSaveFileDirectory(oldRom)
            val saveDir = resolveDirectWritableDirectory(saveDirUri)
                ?: File(StormSaturnApplication.resolveSaturnRootDir(context), "saves").takeIf { it.isDirectory }
            if (saveDir != null && saveDir.isDirectory) {
                listOf("sav", "srm", "bup", "bkr", "bcr", "smpc").forEach { ext ->
                    val oldSave = File(saveDir, "$oldBase.$ext")
                    val newSave = File(saveDir, "$newBase.$ext")
                    if (oldSave.isFile && oldSave.length() > 0L) {
                        runCatching {
                            oldSave.copyTo(newSave, overwrite = true)
                            savesCount++
                        }
                    }
                }
            }
        }
        runCatching {
            val statesDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "states")
            if (statesDir.isDirectory) {
                statesDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.name.startsWith("$oldBase.", ignoreCase = true)) {
                        val suffix = file.name.substring(oldBase.length)
                        val dst = File(statesDir, "$newBase$suffix")
                        runCatching {
                            file.copyTo(dst, overwrite = true)
                            statesCount++
                        }
                    }
                }
            }
        }
        return savesCount to statesCount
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
            if (uri.scheme == "file") {
                val f = File(uri.path ?: "")
                return !f.exists() || f.delete()
            }
            val directFile = FileUtils.resolveDirectFileFromExternalStorageUri(uri)
            if (directFile != null && directFile.exists() && directFile.delete()) {
                return true
            }
            DocumentFile.fromSingleUri(context, uri)?.delete() == true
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
