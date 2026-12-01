package com.stormsaturn.emulator.bios

import android.content.Context
import android.util.Log
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.common.network.SharedOkHttpClient
import com.stormsaturn.emulator.core.NativeSaturnCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

object StormSaturnToolsDownloader {
    private const val TAG = "StormSaturnToolsDl"
    private const val RELEASES_LATEST_API =
        "https://api.github.com/repos/ReiKatari/STORM_SATURN_TOOLS/releases/latest"
    private const val RELEASES_LIST_API =
        "https://api.github.com/repos/ReiKatari/STORM_SATURN_TOOLS/releases?per_page=5"
    private const val FALLBACK_TAG_URL =
        "https://github.com/ReiKatari/STORM_SATURN_TOOLS/releases/download/0.0.1/STORM_SATURN_TOOLS_0.0.1.zip"
    private const val MIN_VALID_BIOS_BYTES = 512L * 1024L

    data class Result(
        val success: Boolean,
        val extractedFiles: List<String> = emptyList(),
        val releaseTag: String = "",
        val errorMessage: String? = null,
    )

    data class Progress(
        val stage: Stage,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = -1L,
    ) {
        enum class Stage { FETCHING_META, DOWNLOADING, EXTRACTING }
    }

    fun hasMainSaturnBios(biosDir: File): Boolean {
        if (!biosDir.isDirectory) return false
        val candidates = listOf("sega_101.bin", "mpr-17933.bin", "saturn_bios.bin")
        return candidates.any { name ->
            val f = File(biosDir, name)
            f.isFile && f.length() >= MIN_VALID_BIOS_BYTES
        }
    }

    fun hasVSaturnBios(biosDir: File): Boolean {
        if (!biosDir.isDirectory) return false
        val candidates = listOf("vsaturn_bios.bin", "vsaturn.bin", "mpr-17940.bin", "jvc_vsaturn.bin")
        return candidates.any { name ->
            val f = File(biosDir, name)
            f.isFile && f.length() >= MIN_VALID_BIOS_BYTES
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        biosDir: File,
        onProgress: (Progress) -> Unit = {},
    ): Result = withContext(Dispatchers.IO) {
        biosDir.mkdirs()
        val tempZip = File(biosDir, ".storm_saturn_tools_${System.currentTimeMillis()}.zip")
        try {
            onProgress(Progress(Progress.Stage.FETCHING_META))
            val (tag, assetUrl) = resolveLatestZipAsset()

            val client = SharedOkHttpClient.instance.newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

            val req = Request.Builder()
                .url(assetUrl)
                .header("User-Agent", "STORM-SATURN-Android")
                .header("Accept", "application/octet-stream, */*")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result(
                        success = false,
                        releaseTag = tag,
                        errorMessage = "HTTP ${resp.code}",
                    )
                }
                val body = resp.body ?: return@withContext Result(
                    success = false,
                    releaseTag = tag,
                    errorMessage = "Empty archive body",
                )
                val totalBytes = body.contentLength()
                var copied = 0L
                onProgress(Progress(Progress.Stage.DOWNLOADING, 0L, totalBytes))
                body.byteStream().use { inp ->
                    FileOutputStream(tempZip).use { out ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val read = inp.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            copied += read
                            onProgress(Progress(Progress.Stage.DOWNLOADING, copied, totalBytes))
                        }
                    }
                }
            }

            onProgress(Progress(Progress.Stage.EXTRACTING))
            val extracted = extractZipAndDeleteArchive(tempZip, biosDir)

            if (NativeCoreLoader.load()) {
                runCatching { NativeSaturnCore.nativeSyncBiosAliases(biosDir.absolutePath) }
            }

            if (extracted.isEmpty() || !hasMainSaturnBios(biosDir)) {
                return@withContext Result(
                    success = false,
                    extractedFiles = extracted,
                    releaseTag = tag,
                    errorMessage = "BIOS files missing after extraction",
                )
            }

            Result(
                success = true,
                extractedFiles = extracted,
                releaseTag = tag,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to install STORM_SATURN_TOOLS BIOS pack", t)
            Result(
                success = false,
                errorMessage = t.message ?: t.javaClass.simpleName,
            )
        } finally {
            runCatching {
                if (tempZip.exists()) tempZip.delete()
            }
        }
    }

    private val relaxedJson = Json { ignoreUnknownKeys = true }

    internal fun parseReleaseZipAssetFromJson(jsonText: String): Pair<String, String>? {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return null
        val element = runCatching { relaxedJson.parseToJsonElement(trimmed) }.getOrNull() ?: return null
        return when (element) {
            is JsonArray -> {
                for (item in element) {
                    val obj = item as? JsonObject ?: continue
                    val isDraft = obj["draft"]?.jsonPrimitive?.booleanOrNull ?: false
                    if (isDraft) continue
                    parseSingleReleaseAsset(obj)?.let { return it }
                }
                null
            }
            is JsonObject -> parseSingleReleaseAsset(element)
            else -> null
        }
    }

    private fun parseSingleReleaseAsset(releaseObj: JsonObject): Pair<String, String>? {
        val tag = (releaseObj["tag_name"]?.jsonPrimitive?.contentOrNull ?: "")
            .trim().removePrefix("v").removePrefix("V")
        val assets = releaseObj["assets"] as? JsonArray ?: return null
        var fallbackZipUrl: String? = null
        for (item in assets) {
            val asset = item as? JsonObject ?: continue
            val name = (asset["name"]?.jsonPrimitive?.contentOrNull ?: "").trim()
            val dlUrl = (asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: "").trim()
            if (!name.endsWith(".zip", ignoreCase = true) || dlUrl.isBlank()) continue
            if (name.contains("STORM_SATURN_TOOLS", ignoreCase = true)) {
                return tag to dlUrl
            }
            if (fallbackZipUrl == null) {
                fallbackZipUrl = dlUrl
            }
        }
        return fallbackZipUrl?.let { tag to it }
    }

    private fun resolveLatestZipAsset(): Pair<String, String> {
        val client = SharedOkHttpClient.instance.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()

        for (apiUrl in listOf(RELEASES_LATEST_API, RELEASES_LIST_API)) {
            val parsed = runCatching {
                val req = Request.Builder()
                    .url(apiUrl)
                    .header("User-Agent", "STORM-SATURN-Android")
                    .header("Accept", "application/vnd.github+json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    parseReleaseZipAssetFromJson(body)
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return "0.0.1" to FALLBACK_TAG_URL
    }

    /**
     * Safely extracts [zipFile] into [targetDir] guarding against zip-slip traversal, and
     * unconditionally deletes [zipFile] afterward even if extraction fails.
     */
    internal fun extractZipAndDeleteArchive(zipFile: File, targetDir: File): List<String> {
        targetDir.mkdirs()
        val canonicalRoot = targetDir.canonicalFile
        val extracted = mutableListOf<String>()
        try {
            ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val cleanName = entry.name.replace('\\', '/').trimStart('/')
                    if (cleanName.isBlank()) {
                        zis.closeEntry()
                        continue
                    }
                    val destFile = File(canonicalRoot, cleanName)
                    val canonicalDest = destFile.canonicalFile
                    val rootPrefix = canonicalRoot.path + File.separator
                    if (!canonicalDest.path.startsWith(rootPrefix) && canonicalDest != canonicalRoot) {
                        throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        canonicalDest.mkdirs()
                    } else {
                        canonicalDest.parentFile?.mkdirs()
                        FileOutputStream(canonicalDest).use { out ->
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                        }
                        extracted.add(cleanName)
                    }
                    zis.closeEntry()
                }
            }
        } finally {
            runCatching {
                if (zipFile.exists()) zipFile.delete()
            }
        }
        return extracted
    }
}
