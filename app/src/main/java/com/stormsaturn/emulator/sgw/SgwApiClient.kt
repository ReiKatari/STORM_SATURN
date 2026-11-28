package com.stormsaturn.emulator.sgw

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.URLDecoder

object SgwApiClient {

    const val SATURN_PLATFORM_ID = 246

    val PRIMARY_HOSTS = listOf(
        "https://stormgamesworld.ru",
        "https://storm-games.world",
    )

    private const val USER_AGENT = "STORM-SATURN-Client/1.0.0"
    private const val CATALOG_CACHE_FILE = "sgw_saturn_catalog_cache.json"
    private const val TRANSLATIONS_CACHE_FILE = "sgw_saturn_translations_cache.json"
    private const val CACHE_TTL_MS = 10 * 60_000L

    private val httpClient: OkHttpClient by lazy { SgwSmartDns.createHttpClient(60L) }
    private val downloadClient: OkHttpClient by lazy { SgwSmartDns.createHttpClient(90L) }

    suspend fun fetchStoreCatalog(
        context: Context,
        forceRefresh: Boolean = false,
    ): List<SgwStoreItem> = withContext(Dispatchers.IO) {
        val gamesJson = fetchWithCache(
            cacheFile = File(context.cacheDir, CATALOG_CACHE_FILE),
            paths = listOf(
                "/api/games?platformId=$SATURN_PLATFORM_ID",
                "/api/games/index",
            ),
            forceRefresh = forceRefresh,
        )
        val translationsJson = runCatching {
            fetchWithCache(
                cacheFile = File(context.cacheDir, TRANSLATIONS_CACHE_FILE),
                paths = listOf(
                    "/api/translations?mode=games&platformId=$SATURN_PLATFORM_ID&onlyTranslated=true",
                    "/api/translations/releases?platformId=$SATURN_PLATFORM_ID",
                    "/api/translations/releases",
                ),
                forceRefresh = forceRefresh,
            )
        }.getOrNull()

        val catalogGames = parseCatalogGames(gamesJson)
        val translations = parseTranslations(translationsJson)
        buildMergedStoreItems(catalogGames, translations)
    }

    suspend fun fetchTranslationReleasesForGame(gameId: Int): List<SgwTranslationRelease> = withContext(Dispatchers.IO) {
        if (gameId <= 0) return@withContext emptyList()
        val body = requestFirstReachable(listOf("/api/translations/releases?gameId=$gameId")) ?: return@withContext emptyList()
        parseTranslations(body)
    }

    suspend fun fetchDownloadVariants(gameId: Int): List<SgwDownloadVariant> = withContext(Dispatchers.IO) {
        if (gameId <= 0) return@withContext emptyList()
        val body = requestFirstReachable(listOf("/api/games/$gameId/download?variants=1")) ?: return@withContext emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext emptyList()
        val arr = root.optJSONArray("variants") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    SgwDownloadVariant(
                        format = obj.optString("format").trim(),
                        fileName = obj.optString("fileName").trim(),
                        sizeBytes = obj.optLong("sizeBytes", 0L),
                    ),
                )
            }
        }
    }

    fun selectPreferredVariant(variants: List<SgwDownloadVariant>): SgwDownloadVariant? {
        if (variants.isEmpty()) return null
        val priority = listOf("chd", "zip", "7z", "rar", "cue", "iso", "mds", "ccd", "m3u")
        for (ext in priority) {
            val found = variants.firstOrNull {
                it.format.equals(ext, ignoreCase = true) ||
                    it.fileName.endsWith(".$ext", ignoreCase = true)
            }
            if (found != null) return found
        }
        return variants.firstOrNull()
    }

    fun resolveAbsoluteUrl(urlOrPath: String, host: String = PRIMARY_HOSTS.first()): String {
        val trimmed = urlOrPath.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed
        }
        val cleanHost = host.trimEnd('/')
        val cleanPath = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return "$cleanHost$cleanPath"
    }

    fun resolveCoverUrl(cover: String?): String? {
        val trimmed = cover?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return null
        return resolveAbsoluteUrl(trimmed)
    }

    suspend fun downloadFileWithResume(
        relativeOrAbsoluteUrl: String,
        destPartFile: File,
        isCancelled: () -> Boolean,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
    ): Pair<String?, Long> = withContext(Dispatchers.IO) {
        destPartFile.parentFile?.mkdirs()
        val candidateUrls = if (relativeOrAbsoluteUrl.startsWith("http://") || relativeOrAbsoluteUrl.startsWith("https://")) {
            listOf(relativeOrAbsoluteUrl)
        } else {
            PRIMARY_HOSTS.map { host -> resolveAbsoluteUrl(relativeOrAbsoluteUrl, host) }
        }

        var lastError: Throwable? = null
        for (url in candidateUrls) {
            val existingLen = if (destPartFile.isFile) destPartFile.length() else 0L
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
            if (existingLen > 0L) {
                reqBuilder.header("Range", "bytes=$existingLen-")
            }
            try {
                downloadClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful && response.code != 206) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty body")
                    val isResuming = response.code == 206 && existingLen > 0L
                    if (!isResuming && destPartFile.exists()) {
                        destPartFile.delete()
                    }

                    val startOffset = if (isResuming) existingLen else 0L
                    val contentLength = body.contentLength()
                    val totalBytes = when {
                        isResuming -> parseTotalBytesFromContentRange(response.header("Content-Range"))
                            ?: if (contentLength > 0L) startOffset + contentLength else -1L
                        contentLength > 0L -> contentLength
                        else -> -1L
                    }
                    val suggestedName = parseContentDispositionFileName(response.header("Content-Disposition"))
                    var currentBytes = startOffset
                    onProgress(currentBytes, totalBytes)

                    val buffer = ByteArray(64 * 1024)
                    RandomAccessFile(destPartFile, "rw").use { raf ->
                        raf.seek(startOffset)
                        body.byteStream().use { input ->
                            while (true) {
                                if (isCancelled()) {
                                    throw kotlinx.coroutines.CancellationException("Download cancelled")
                                }
                                val read = input.read(buffer)
                                if (read < 0) break
                                raf.write(buffer, 0, read)
                                currentBytes += read
                                onProgress(currentBytes, totalBytes)
                            }
                        }
                    }

                    if (totalBytes > 0L && currentBytes < totalBytes) {
                        throw IllegalStateException("Incomplete download ($currentBytes / $totalBytes bytes)")
                    }
                    return@withContext Pair(suggestedName, currentBytes)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("Download failed")
    }

    private fun fetchWithCache(cacheFile: File, paths: List<String>, forceRefresh: Boolean): String {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cacheFile.isFile && cacheFile.length() > 16L) {
            val ageMs = now - cacheFile.lastModified()
            if (ageMs in 0..CACHE_TTL_MS) {
                val cached = runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull()
                if (!cached.isNullOrBlank()) return cached
            }
        }

        val live = requestFirstReachable(paths)
        if (!live.isNullOrBlank()) {
            runCatching { cacheFile.writeText(live, Charsets.UTF_8) }
            return live
        }

        val fallback = if (cacheFile.isFile) runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull() else null
        if (!fallback.isNullOrBlank()) return fallback
        throw IllegalStateException("STORM GAMES WORLD unavailable for ${paths.firstOrNull()}")
    }

    private fun requestFirstReachable(paths: List<String>): String? {
        for (path in paths) {
            for (host in PRIMARY_HOSTS) {
                val url = resolveAbsoluteUrl(path, host)
                val result = runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "application/json")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        resp.body?.string()
                    }
                }.getOrNull()
                if (!result.isNullOrBlank()) return result
            }
        }
        return null
    }

    private fun isSaturnMatch(platformId: Int, platformName: String): Boolean {
        return platformId == SATURN_PLATFORM_ID ||
            platformName.contains("Saturn", ignoreCase = true)
    }

    private fun parseCatalogGames(jsonText: String): List<SgwCatalogGame> {
        val trimmed = jsonText.trim()
        val arr = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONObject(trimmed).let { obj ->
                obj.optJSONArray("games") ?: obj.optJSONArray("items") ?: obj.optJSONArray("data")
            }
        }.getOrNull() ?: return emptyList()

        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val platformId = obj.optInt("platformId", 0)
                val platformName = obj.optString("platformName").trim()
                    .ifEmpty { obj.optJSONObject("platform")?.optString("name")?.trim().orEmpty() }
                if (!isSaturnMatch(platformId, platformName)) continue

                val modsArr = obj.optJSONArray("mods")
                val modNames = buildList {
                    if (modsArr != null) {
                        for (m in 0 until modsArr.length()) {
                            val modName = modsArr.optJSONObject(m)?.optString("name")?.trim().orEmpty()
                            if (modName.isNotEmpty()) add(modName)
                        }
                    }
                }
                add(
                    SgwCatalogGame(
                        id = obj.optInt("id", 0),
                        title = obj.optString("title").trim(),
                        correctTitle = obj.optNullableString("correctTitle"),
                        correctTitle2 = obj.optNullableString("correctTitle2"),
                        finalTitle = obj.optNullableString("finalTitle"),
                        version = obj.optNullableString("version"),
                        cover = obj.optNullableString("cover"),
                        size = obj.optNullableString("size"),
                        downloads = obj.optInt("downloads", 0),
                        isRecommended = obj.optBoolean("isRecommended", false),
                        platformId = platformId,
                        platformName = platformName.ifBlank { "Sega Saturn" },
                        developer = obj.optNullableString("developer"),
                        publisher = obj.optNullableString("publisher"),
                        regions = obj.optStringList("regions"),
                        textLangs = obj.optStringList("textLangs"),
                        voiceLangs = obj.optStringList("voiceLangs"),
                        retroachievements = obj.optBoolean("retroachievements", false),
                        serialId = obj.optNullableString("serialId"),
                        fileExists = obj.optBoolean("fileExists", false),
                        hasFile = obj.optBoolean("hasFile", false),
                        modNames = modNames,
                    ),
                )
            }
        }
    }

    private fun parseTranslations(jsonText: String?): List<SgwTranslationRelease> {
        if (jsonText.isNullOrBlank()) return emptyList()
        val trimmed = jsonText.trim()
        val root = runCatching { JSONObject(trimmed) }.getOrNull()
        val arr = root?.let {
            it.optJSONArray("releases") ?: it.optJSONArray("games") ?: it.optJSONArray("items")
        } ?: runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()

        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (!obj.optBoolean("isCurrent", true) || obj.optBoolean("isDeleted", false)) continue

                val relId = obj.optInt("id", 0)
                val rawFileUrl = obj.optString("fileUrl").trim()
                val fileUrl = if (rawFileUrl.isNotEmpty() && !rawFileUrl.equals("null", ignoreCase = true)) {
                    rawFileUrl
                } else if (relId > 0) {
                    "/dl/$relId"
                } else {
                    continue
                }

                val gameObj = obj.optJSONObject("game")
                val platformId = gameObj?.optInt("platformId", obj.optInt("platformId", 0)) ?: obj.optInt("platformId", 0)
                val platformName = gameObj?.optJSONObject("platform")?.optString("name")?.trim()
                    ?: gameObj?.optString("platformName")?.trim()
                    ?: obj.optString("platformName").trim()
                if (!isSaturnMatch(platformId, platformName)) continue

                val gameRef = gameObj?.let { g ->
                    SgwTranslationGameRef(
                        id = g.optInt("id", obj.optInt("gameId", 0)),
                        title = g.optString("title").trim(),
                        correctTitle = g.optNullableString("correctTitle"),
                        correctTitle2 = g.optNullableString("correctTitle2"),
                        finalTitle = g.optNullableString("finalTitle"),
                        serialId = g.optNullableString("serialId"),
                        cover = g.optNullableString("cover"),
                        platformId = g.optInt("platformId", platformId),
                        platformName = platformName,
                    )
                }

                add(
                    SgwTranslationRelease(
                        id = relId,
                        gameId = obj.optInt("gameId", gameRef?.id ?: 0),
                        platformId = platformId,
                        platformName = platformName.ifBlank { "Sega Saturn" },
                        version = obj.optString("version").trim(),
                        internalBuild = obj.optInt("internalBuild", 0),
                        gameVersion = obj.optString("gameVersion").trim(),
                        translationType = obj.optString("translationType").trim(),
                        progress = obj.optString("progress").trim(),
                        author = obj.optString("author").trim(),
                        title = obj.optString("title").trim(),
                        changelog = obj.optString("changelog").trim(),
                        fileUrl = fileUrl,
                        fileName = obj.optString("fileName").trim(),
                        fileSize = obj.optString("fileSize").trim(),
                        fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                        downloads = obj.optInt("downloads", 0),
                        isCurrent = true,
                        isDeleted = false,
                        updatedAt = obj.optString("updatedAt").trim(),
                        game = gameRef,
                    ),
                )
            }
        }
    }

    private fun buildMergedStoreItems(
        catalogGames: List<SgwCatalogGame>,
        translations: List<SgwTranslationRelease>,
    ): List<SgwStoreItem> {
        val translationsByGameId = translations.groupBy { it.gameId }
        val consumedGameIds = mutableSetOf<Int>()
        val items = mutableListOf<SgwStoreItem>()

        for (game in catalogGames) {
            val matchedTranslations = translationsByGameId[game.id].orEmpty()
            if (matchedTranslations.isNotEmpty()) consumedGameIds.add(game.id)
            val displayTitle = (game.correctTitle?.takeIf { it.isNotBlank() } ?: game.title).trim()
            val hasCatalogDownload = game.fileExists || game.hasFile
            if (!hasCatalogDownload && matchedTranslations.isEmpty()) continue

            val hasRus = game.textLangs.any { it.equals("RUS", ignoreCase = true) } ||
                matchedTranslations.isNotEmpty() ||
                game.modNames.any { it.contains("RUS", ignoreCase = true) }

            val detectedDiscs = detectDiscCount(
                title = displayTitle,
                rawTitle = game.finalTitle?.takeIf { it.isNotBlank() } ?: game.title,
                modNames = game.modNames,
            )
            val detectedRamBadge = detectRamBadge(
                title = displayTitle,
                rawTitle = game.finalTitle?.takeIf { it.isNotBlank() } ?: game.title,
                modNames = game.modNames,
            )

            items.add(
                SgwStoreItem(
                    key = "game_${game.id}",
                    gameId = game.id,
                    title = displayTitle,
                    rawTitle = game.finalTitle?.takeIf { it.isNotBlank() } ?: game.title,
                    platformName = game.platformName.ifBlank { "Sega Saturn" },
                    isMultiDisc = detectedDiscs > 1,
                    discCount = detectedDiscs,
                    ramBadge = detectedRamBadge,
                    version = SgwVersionComparator.cleanVersionString(game.version).ifEmpty {
                        matchedTranslations.firstOrNull()?.gameVersion.orEmpty()
                    },
                    sizeLabel = game.size?.takeIf { it.isNotBlank() }
                        ?: matchedTranslations.firstOrNull()?.fileSize.orEmpty(),
                    coverUrl = resolveCoverUrl(game.cover),
                    regions = game.regions,
                    textLangs = game.textLangs,
                    hasRetroAchievements = game.retroachievements,
                    serialId = game.serialId.orEmpty(),
                    downloads = game.downloads + matchedTranslations.sumOf { it.downloads },
                    isRecommended = game.isRecommended,
                    catalogGame = game,
                    translations = matchedTranslations,
                    isStandaloneTranslation = !hasCatalogDownload && matchedTranslations.isNotEmpty(),
                    isTranslationRus = hasRus,
                ),
            )
        }

        val unconsumedByGameId = translations
            .filter { it.gameId !in consumedGameIds }
            .groupBy { if (it.gameId > 0) it.gameId else -it.id }

        for ((groupId, relList) in unconsumedByGameId) {
            val best = relList.maxByOrNull { it.internalBuild } ?: continue
            val gameRef = best.game
            val title = gameRef?.correctTitle?.takeIf { it.isNotBlank() }
                ?: gameRef?.title?.takeIf { it.isNotBlank() }
                ?: best.title.takeIf { it.isNotBlank() }
                ?: "Sega Saturn Game"
            val rawTitle = gameRef?.finalTitle?.takeIf { it.isNotBlank() } ?: title
            val platform = best.platformName.ifBlank { gameRef?.platformName?.takeIf { it.isNotBlank() } ?: "Sega Saturn" }
            val detectedDiscs = detectDiscCount(title = title, rawTitle = rawTitle, modNames = emptyList())
            val detectedRamBadge = detectRamBadge(title = title, rawTitle = rawTitle, modNames = emptyList())
            items.add(
                SgwStoreItem(
                    key = "tr_$groupId",
                    gameId = best.gameId,
                    title = title,
                    rawTitle = rawTitle,
                    platformName = platform,
                    isMultiDisc = detectedDiscs > 1,
                    discCount = detectedDiscs,
                    ramBadge = detectedRamBadge,
                    version = SgwVersionComparator.cleanVersionString(best.version.ifBlank { best.gameVersion }),
                    sizeLabel = best.fileSize,
                    coverUrl = resolveCoverUrl(gameRef?.cover),
                    regions = emptyList(),
                    textLangs = listOf("RUS"),
                    hasRetroAchievements = false,
                    serialId = gameRef?.serialId.orEmpty(),
                    downloads = relList.sumOf { it.downloads },
                    isRecommended = false,
                    catalogGame = null,
                    translations = relList,
                    isStandaloneTranslation = true,
                    isTranslationRus = true,
                ),
            )
        }

        return items.sortedWith(
            compareByDescending<SgwStoreItem> { it.isRecommended }
                .thenByDescending { it.hasRussian }
                .thenByDescending { it.downloads }
                .thenBy { it.title.lowercase() },
        )
    }

    private fun detectDiscCount(title: String, rawTitle: String, modNames: List<String>): Int {
        val combined = listOf(title, rawTitle, modNames.joinToString(" ")).joinToString(" ")
        val multiMatch = Regex("""(\d)\s*(?:discs?|cds?)\b""", RegexOption.IGNORE_CASE).find(combined)
            ?: Regex("""\[(\d)\s*D\]|\b([2-4])D\b""", RegexOption.IGNORE_CASE).find(combined)
        val count = multiMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.toIntOrNull()
        if (count != null && count in 2..8) return count
        if (combined.contains("multi-disc", ignoreCase = true) || combined.contains("multidisc", ignoreCase = true)) {
            return 2
        }
        return 1
    }

    private fun detectRamBadge(title: String, rawTitle: String, modNames: List<String>): String {
        val combined = listOf(title, rawTitle, modNames.joinToString(" ")).joinToString(" ").uppercase()
        return when {
            Regex("""\b4\s*MB\b|RAM\s*4\s*MB|4MB\s*RAM""").containsMatchIn(combined) -> "RAM 4MB"
            Regex("""\b1\s*MB\b|RAM\s*1\s*MB|1MB\s*RAM""").containsMatchIn(combined) -> "RAM 1MB"
            else -> ""
        }
    }

    private fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val utf8Match = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(header)
        if (utf8Match != null) {
            return runCatching { URLDecoder.decode(utf8Match.groupValues[1], "UTF-8") }.getOrNull()
        }
        val plainMatch = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(header)
        return plainMatch?.groupValues?.getOrNull(1)?.trim()
    }

    private fun parseTotalBytesFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slashIdx = header.lastIndexOf('/')
        if (slashIdx < 0) return null
        return header.substring(slashIdx + 1).trim().toLongOrNull()
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (isNull(key)) return null
        val value = optString(key).trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun JSONObject.optStringList(key: String): List<String> {
        val arr = optJSONArray(key) ?: return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }
}
