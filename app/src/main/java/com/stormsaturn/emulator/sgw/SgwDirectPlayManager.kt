package com.stormsaturn.emulator.sgw

import android.content.Context
import android.net.Uri
import androidx.annotation.DrawableRes
import com.github.junrar.Archive
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.romprocessors.SaturnRomFileProcessor
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object SgwDirectPlayManager {

    const val SGW_STREAM_CACHE_DIR = "sgw_stream_cache"
    const val MAX_STREAM_CACHE_BYTES = 2L * 1024L * 1024L * 1024L // 2 GB
    private const val COMPLETE_MARKER = ".storm_stream_complete"
    private const val PREF_CLOUD_FAVORITES = "sgw_cloud_favorites"
    private const val MIN_VALID_BYTES = 512L
    private val PLAYABLE_PRIORITY = listOf("m3u", "chd", "cue", "ccd", "mds", "iso", "bin", "img")

    @DrawableRes
    fun platformIconRes(tab: SgwStoreTab): Int? = when (tab) {
        SgwStoreTab.ALL -> R.drawable.ic_plat_all
        SgwStoreTab.SATURN -> R.drawable.ic_plat_saturn
        SgwStoreTab.VSATURN -> R.drawable.ic_plat_vsaturn
        SgwStoreTab.HISATURN -> R.drawable.ic_plat_hisaturn
        SgwStoreTab.STV -> R.drawable.ic_plat_stv
        SgwStoreTab.TRANSLATIONS, SgwStoreTab.UPDATES -> null
    }

    fun getStreamCacheRoot(context: Context): File =
        File(context.cacheDir, SGW_STREAM_CACHE_DIR).apply { mkdirs() }

    fun getGameStreamCacheDir(context: Context, rom: Rom): File {
        val releaseSegment = rom.uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: "0"
        val dirName = "${rom.sgwPlatformId}_${rom.sgwGameId}_${sanitizeSegment(releaseSegment)}"
        return File(getStreamCacheRoot(context), dirName)
    }

    fun findCachedPlayableFile(context: Context, rom: Rom): File? {
        val dir = getGameStreamCacheDir(context, rom)
        val marker = File(dir, COMPLETE_MARKER)
        if (!dir.isDirectory || !marker.isFile) return null
        val files = dir.walkTopDown().filter { it.isFile && it.name != COMPLETE_MARKER && it.length() > 0L }.toList()
        val match = selectPlayableFile(files, isStv = rom.sgwPlatformId == SgwPlatform.STV.platformId)
        if (match != null) {
            val now = System.currentTimeMillis()
            runCatching {
                marker.setLastModified(now)
                dir.setLastModified(now)
            }
        }
        return match
    }

    fun evictLruIfNeeded(
        cacheRoot: File,
        maxBytes: Long = MAX_STREAM_CACHE_BYTES,
        protectedDir: File? = null,
    ) {
        if (!cacheRoot.isDirectory) return
        val subDirs = cacheRoot.listFiles()?.filter { it.isDirectory }.orEmpty()
        if (subDirs.isEmpty()) return

        fun dirSize(dir: File): Long = runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)

        var totalBytes = subDirs.sumOf { dirSize(it) }
        if (totalBytes <= maxBytes) return

        val protectedPath = protectedDir?.let { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
        val sortedByOldest = subDirs.sortedBy { dir ->
            val marker = File(dir, COMPLETE_MARKER)
            if (marker.isFile) marker.lastModified() else dir.lastModified()
        }
        for (dir in sortedByOldest) {
            if (totalBytes <= maxBytes) break
            val dirPath = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (protectedPath != null && dirPath == protectedPath) continue
            val size = dirSize(dir)
            if (runCatching { dir.deleteRecursively() }.getOrDefault(false)) {
                totalBytes = (totalBytes - size).coerceAtLeast(0L)
            }
        }
    }

    fun mergeUnmatchedCloudRoms(
        context: Context,
        localRoms: List<Rom>,
        catalog: List<SgwStoreItem>,
        favoriteUris: Set<String> = getCloudFavorites(context),
    ): List<Rom> {
        if (catalog.isEmpty()) return emptyList()
        val matched = SgwGameUpdateChecker.matchLocalRomsToCatalog(context, localRoms, catalog)
        val matchedKeys = matched.installedRomByItemKey.keys + matched.updatesByItemKey.keys
        val seenIds = HashSet<String>()
        val result = ArrayList<Rom>(catalog.size)

        for (item in catalog) {
            if (!item.canDownload || item.gameId <= 0) continue
            if (item.key in matchedKeys) continue
            val dedupKey = "${item.platform.platformId}|${item.gameId}|${item.hasRussian}"
            if (!seenIds.add(dedupKey)) continue
            result += projectToCloudRom(item, favoriteUris)
        }
        return result
    }

    fun projectToCloudRom(
        item: SgwStoreItem,
        favoriteUris: Set<String> = emptySet(),
    ): Rom {
        val releaseId = item.latestTranslation?.id ?: 0
        val uri = Uri.parse("sgw://game/${item.platformSlug}/${item.gameId}/$releaseId")
        val virtualFileName = buildVirtualFileName(item)
        val regionCode = resolvePrimaryRegion(item)
        val region = regionFromCode(regionCode)
        val isStv = item.platform == SgwPlatform.STV
        val urls = SgwApiClient.buildDownloadUrlList(
            gameId = item.gameId,
            translationRelease = item.latestTranslation,
            hasCatalogFile = item.catalogGame?.fileExists == true || item.catalogGame?.hasFile == true,
        )
        val fallbackList = (item.downloadUrls + urls).distinct()
        return Rom(
            name = item.title,
            developerName = item.catalogGame?.developer?.takeIf { it.isNotBlank() }
                ?: if (isStv) "Sega ST-V" else "Sega",
            fileName = virtualFileName,
            uri = uri,
            parentTreeUri = null,
            config = RomConfig.default(),
            retroAchievementsHash = "",
            isFavorite = uri.toString() in favoriteUris,
            productId = item.serialId.ifBlank { item.codeName },
            regionCode = regionCode,
            region = region,
            format = if (isStv) "STV" else "SGW",
            discNumber = 1,
            discCount = 1,
            recommendedCartridge = SaturnCartridge.AUTO,
            supports3dPad = false,
            isTranslatedRus = item.hasRussian,
            isCloudSgw = true,
            sgwGameId = item.gameId,
            sgwPlatformId = item.platform.platformId,
            sgwDownloadUrl = fallbackList.firstOrNull().orEmpty(),
            sgwFallbackUrls = fallbackList,
            sgwCoverUrl = item.coverUrl,
            sgwFileSizeBytes = item.fileSizeBytes,
            sgwFileName = virtualFileName,
            sgwIsStormTeam = item.isStormTeam,
            sgwTranslator = item.effectiveTranslator,
            sgwVersion = item.effectiveVersion,
            sgwHasRetroAchievements = item.hasRetroAchievements,
        )
    }

    fun getCloudFavorites(context: Context): Set<String> {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        return prefs.getStringSet(PREF_CLOUD_FAVORITES, emptySet())?.toSet() ?: emptySet()
    }

    fun setCloudFavorite(context: Context, uriString: String, isFavorite: Boolean) {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        val next = getCloudFavorites(context).toMutableSet()
        if (isFavorite) next.add(uriString) else next.remove(uriString)
        prefs.edit().putStringSet(PREF_CLOUD_FAVORITES, next).apply()
    }

    suspend fun streamToCache(
        context: Context,
        rom: Rom,
        isCancelled: () -> Boolean,
        onProgress: (bytesRead: Long, totalBytes: Long, stageLabel: String) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            findCachedPlayableFile(context, rom)?.let { cached ->
                return@withContext Result.success(cached)
            }

            val cacheRoot = getStreamCacheRoot(context)
            val gameDir = getGameStreamCacheDir(context, rom)
            evictLruIfNeeded(cacheRoot, MAX_STREAM_CACHE_BYTES)

            runCatching { gameDir.deleteRecursively() }
            gameDir.mkdirs()

            onProgress(0L, rom.sgwFileSizeBytes.takeIf { it > 0L } ?: -1L, context.getString(R.string.sgw_stage_connecting))

            val variants = if (rom.sgwGameId > 0) SgwApiClient.fetchDownloadVariants(rom.sgwGameId) else emptyList()
            val preferred = SgwApiClient.selectPreferredVariant(variants)
            val candidateUrls = buildList {
                if (preferred != null && preferred.format.isNotBlank()) {
                    add("/api/games/${rom.sgwGameId}/download?format=${preferred.format}")
                }
                addAll(rom.sgwFallbackUrls)
                if (rom.sgwDownloadUrl.isNotBlank()) add(rom.sgwDownloadUrl)
            }.distinct()

            val partFile = File(gameDir, "stream_download.part")
            val (suggestedName, downloadedBytes) = SgwApiClient.downloadFileWithFallback(
                candidateUrls = candidateUrls,
                destPartFile = partFile,
                isCancelled = isCancelled,
                onProgress = { cur, total ->
                    onProgress(cur, total, context.getString(R.string.sgw_stage_downloading))
                },
            )

            if (!partFile.isFile || partFile.length() < MIN_VALID_BYTES || downloadedBytes < MIN_VALID_BYTES) {
                runCatching { gameDir.deleteRecursively() }
                return@withContext Result.failure(IllegalStateException("Streamed file is empty or incomplete"))
            }

            val rawName = sanitizeSegment(suggestedName ?: preferred?.fileName ?: rom.sgwFileName.ifBlank { "${rom.name}.chd" })
            val ext = rawName.substringAfterLast('.', "").lowercase(Locale.US)
            val isStv = rom.sgwPlatformId == SgwPlatform.STV.platformId
            val isArchive = (ext in setOf("zip", "7z", "rar") || isZipHeader(partFile) || isSevenZHeader(partFile) || isRarHeader(partFile)) &&
                !(isStv && (ext == "zip" || isZipHeader(partFile)))

            val playable: File = if (isArchive) {
                onProgress(downloadedBytes, downloadedBytes, context.getString(R.string.sgw_stage_extracting))
                when {
                    ext == "7z" || isSevenZHeader(partFile) -> extract7z(partFile, gameDir)
                    ext == "rar" || isRarHeader(partFile) -> extractRar(partFile, gameDir)
                    else -> extractZip(partFile, gameDir)
                }
                partFile.delete()
                val extracted = gameDir.walkTopDown().filter { it.isFile && it.length() > 0L }.toList()
                selectPlayableFile(extracted, isStv)
                    ?: throw IllegalStateException("No playable Saturn disc image found inside stream archive")
            } else {
                val finalName = if (isStv && isZipHeader(partFile) && !rawName.endsWith(".zip", true)) {
                    "${rawName.substringBeforeLast('.')}.zip"
                } else {
                    rawName
                }
                val finalFile = File(gameDir, finalName)
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                finalFile
            }

            File(gameDir, COMPLETE_MARKER).writeText("ok", Charsets.UTF_8)
            evictLruIfNeeded(cacheRoot, MAX_STREAM_CACHE_BYTES, protectedDir = gameDir)
            Result.success(playable)
        } catch (e: Throwable) {
            runCatching { getGameStreamCacheDir(context, rom).deleteRecursively() }
            Result.failure(e)
        }
    }

    private fun selectPlayableFile(files: List<File>, isStv: Boolean): File? {
        if (isStv) {
            files.firstOrNull { it.extension.equals("zip", ignoreCase = true) }?.let { return it }
        }
        for (ext in PLAYABLE_PRIORITY) {
            files.firstOrNull { it.extension.equals(ext, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    private fun buildVirtualFileName(item: SgwStoreItem): String {
        val base = sanitizeSegment(item.title)
        val regionSuffix = resolvePrimaryRegion(item).takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        val rusTag = when {
            item.isStormTeam && item.hasRussian -> " [MOD - M. RUS]"
            item.hasRussian -> " [RUS]"
            else -> ""
        }
        val verTag = item.effectiveVersion.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        val platHint = if (item.platform == SgwPlatform.STV) " [ST-V]" else ""
        val ext = if (item.platform == SgwPlatform.STV) "zip" else "chd"
        return "$base$regionSuffix$platHint$rusTag$verTag.$ext"
    }

    private fun resolvePrimaryRegion(item: SgwStoreItem): String {
        val first = item.regions.firstOrNull()?.trim().orEmpty()
        if (first.isNotBlank()) return first.uppercase(Locale.US)
        val (_, parsedRegion) = SaturnRomFileProcessor.extractRegionFromText(item.rawTitle)
        return when (parsedRegion) {
            SaturnRegion.JAPAN -> "JPN"
            SaturnRegion.NORTH_AMERICA -> "USA"
            SaturnRegion.EUROPE -> "EUR"
            SaturnRegion.TAIWAN_KOREA -> "KOR"
            SaturnRegion.AUTO -> "WW"
        }
    }

    private fun regionFromCode(code: String): SaturnRegion = when (code.uppercase(Locale.US)) {
        "JPN", "JP" -> SaturnRegion.JAPAN
        "USA", "US" -> SaturnRegion.NORTH_AMERICA
        "EUR", "EU" -> SaturnRegion.EUROPE
        "KOR", "KR", "TW", "TWN" -> SaturnRegion.TAIWAN_KOREA
        else -> SaturnRegion.AUTO
    }

    private fun sanitizeSegment(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]+"), "_").trim().ifBlank { "saturn_game" }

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
                    safeDest(destDir, entry.name)?.let { out ->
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
                    safeDest(destDir, entry.name)?.let { out ->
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
                    safeDest(destDir, fh.fileName)?.let { out ->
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
}
