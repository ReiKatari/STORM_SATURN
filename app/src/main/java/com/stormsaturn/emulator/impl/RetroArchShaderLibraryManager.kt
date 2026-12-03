package com.stormsaturn.emulator.impl

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.stormsaturn.emulator.common.retroarch.RetroArchShaderArchive
import com.stormsaturn.emulator.domain.model.DownloadProgress
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RetroArchShaderLibraryManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sharedPreferences: SharedPreferences,
) {

    companion object {
        private const val TAG = "RetroArchShaderLibrary"

        const val SHADER_PACKAGE_URL = "https://buildbot.libretro.com/assets/frontend/shaders_slang.zip"
        const val SHADER_GLSL_PACKAGE_URL = "https://buildbot.libretro.com/assets/frontend/shaders_glsl.zip"

        const val KEY_LIBRARY_VERSION = "video_retroarch_shader_library_version"
        private const val KEY_BUNDLED_SEED_VERSION = "bundled_shaders_seed_version"
        private const val CURRENT_BUNDLED_SEED_VERSION = 11500

        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val USER_AGENT = "STORM SATURN-shaders"

        private const val SPACE_HEADROOM_BYTES = 32L * 1024 * 1024

        private const val EXTRACTED_SIZE_FACTOR = 4L
    }

    class ShaderInstallException(val reason: Reason, val requiredBytes: Long = 0) : Exception(reason.name) {
        enum class Reason {
            NoNetwork,
            NotEnoughSpace,
            HttpError,
            Truncated,
            CorruptArchive,
        }
    }

    data class RemoteShaderPackage(
        val contentLength: Long,
        val lastModified: String?,
    )

    data class ShaderLibraryManifest(
        val sourceUrl: String,
        val remoteLastModified: String?,
        val remoteContentLength: Long,
        val installedAtMillis: Long,
        val installedBytes: Long,
        val fileCount: Int,
        val rootSubdirectory: String?,
    )

    sealed interface InstallProgress {
        data class Downloading(val update: DownloadProgress.DownloadUpdate) : InstallProgress
        data class Extracting(val entriesDone: Int, val entriesTotal: Int) : InstallProgress
        data object Finalizing : InstallProgress
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return@runCatching false
            if (!dir.isDirectory) return@runCatching false
            val probe = File(dir, ".write_probe_${UUID.randomUUID()}")
            val created = probe.createNewFile()
            if (created) probe.delete()
            created
        }.getOrDefault(false)
    }

    private val shaderRoot: File by lazy {
        val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
        val extDir = extRoot?.let { File(it, "STORM SATURN/shaders/retroarch-shaders") }
        if (extDir != null && isDirectoryWritable(extDir)) {
            extDir
        } else {
            File(context.filesDir, "retroarch-shaders")
        }
    }
    @Volatile
    private var bundledSeedAttempted: Boolean = false

    private val installedRoot: File get() = File(shaderRoot, "installed")
    private val manifestFile: File get() = File(shaderRoot, "installed.json")
    private val downloadFile: File get() = resolveDownloadFile("shaders_slang.zip.part")

    private fun resolveDownloadFile(fileName: String): File {
        val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
        val extCacheDir = extRoot?.let { File(it, "STORM SATURN/cache/retroarch-shaders") }
        val cacheDir = if (extCacheDir != null && isDirectoryWritable(extCacheDir)) {
            extCacheDir
        } else {
            File(context.cacheDir, "retroarch-shaders")
        }
        return File(cacheDir, fileName)
    }

    @Synchronized
    fun ensureBundledShadersExtracted(): Boolean {
        val supportedExts = setOf("slangp", "slang", "glslp", "glsl", "json")
        val seededVer = sharedPreferences.getInt(KEY_BUNDLED_SEED_VERSION, 0)
        val existingBundled = if (installedRoot.isDirectory && seededVer >= CURRENT_BUNDLED_SEED_VERSION) {
            installedRoot.walkTopDown().any { it.isFile && it.extension.lowercase() in supportedExts }
        } else {
            false
        }
        if (existingBundled) {
            bundledSeedAttempted = true
            return true
        }
        if (bundledSeedAttempted && seededVer >= CURRENT_BUNDLED_SEED_VERSION) return false
        bundledSeedAttempted = true
        return runCatching {
            val topEntries = context.assets.list("shaders").orEmpty()
            if (topEntries.isEmpty()) return@runCatching false

            val presetDir = File(installedRoot, "saturn-presets").apply { mkdirs() }
            if (!presetDir.isDirectory || !presetDir.canWrite()) return@runCatching false

            var copiedBytes = 0L
            var copiedCount = 0
            fun copyTree(assetRel: String, dstDir: File) {
                val items = context.assets.list(assetRel) ?: return
                for (name in items) {
                    val childRel = "$assetRel/$name"
                    val childDst = File(dstDir, name)
                    val sub = context.assets.list(childRel)
                    if (!sub.isNullOrEmpty()) {
                        childDst.mkdirs()
                        copyTree(childRel, childDst)
                    } else if (name.substringAfterLast('.', "").lowercase() in supportedExts) {
                        if (!childDst.isFile || childDst.length() == 0L || seededVer < CURRENT_BUNDLED_SEED_VERSION) {
                            childDst.parentFile?.mkdirs()
                            context.assets.open(childRel).use { input ->
                                FileOutputStream(childDst).use { output -> copiedBytes += input.copyTo(output) }
                            }
                        } else {
                            copiedBytes += childDst.length()
                        }
                        copiedCount++
                    }
                }
            }
            copyTree("shaders", presetDir)
            sharedPreferences.edit().putInt(KEY_BUNDLED_SEED_VERSION, CURRENT_BUNDLED_SEED_VERSION).apply()
            if (!manifestFile.isFile) {
                val json = JSONObject().apply {
                    put("sourceUrl", "bundled://assets/shaders")
                    put("remoteContentLength", copiedBytes)
                    put("installedAtMillis", System.currentTimeMillis())
                    put("installedBytes", copiedBytes)
                    put("fileCount", copiedCount)
                }
                manifestFile.parentFile?.mkdirs()
                manifestFile.writeText(json.toString())
            }
            bumpLibraryVersion()
            true
        }.getOrDefault(false)
    }

    val libraryRoot: File?
        get() {
            ensureBundledShadersExtracted()
            if (!installedRoot.isDirectory) {
                return null
            }
            val subdirectory = readManifest()?.rootSubdirectory
            val root = if (subdirectory.isNullOrBlank()) installedRoot else File(installedRoot, subdirectory)
            return root.takeIf { it.isDirectory }
        }

    fun isInstalled(): Boolean = libraryRoot != null

    fun readManifest(): ShaderLibraryManifest? {
        if (!manifestFile.isFile) {
            return null
        }

        return runCatching {
            val json = JSONObject(manifestFile.readText())
            fun optNullableString(name: String): String? {
                return if (json.isNull(name)) null else json.optString(name).takeIf { it.isNotBlank() }
            }

            ShaderLibraryManifest(
                sourceUrl = json.optString("sourceUrl", SHADER_PACKAGE_URL),
                remoteLastModified = optNullableString("remoteLastModified"),
                remoteContentLength = json.optLong("remoteContentLength"),
                installedAtMillis = json.optLong("installedAtMillis"),
                installedBytes = json.optLong("installedBytes"),
                fileCount = json.optInt("fileCount"),
                rootSubdirectory = optNullableString("rootSubdirectory"),
            )
        }.getOrNull()
    }

    fun fetchRemoteInfo(packageUrl: String = SHADER_PACKAGE_URL): RemoteShaderPackage {
        val connection = openConnection("HEAD", packageUrl)
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw ShaderInstallException(ShaderInstallException.Reason.HttpError)
            }
            return RemoteShaderPackage(
                contentLength = connection.contentLengthLong,
                lastModified = connection.getHeaderField("Last-Modified"),
            )
        } catch (e: ShaderInstallException) {
            throw e
        } catch (e: Exception) {
            throw ShaderInstallException(ShaderInstallException.Reason.NoNetwork)
        } finally {
            connection.disconnect()
        }
    }

    fun isUpdateAvailable(remote: RemoteShaderPackage): Boolean {
        val manifest = readManifest() ?: return true
        if (remote.lastModified != null && manifest.remoteLastModified != null) {
            return remote.lastModified != manifest.remoteLastModified
        }
        return remote.contentLength > 0 && remote.contentLength != manifest.remoteContentLength
    }

    suspend fun install(onProgress: (InstallProgress) -> Unit) {
        installPackFromUrl(SHADER_PACKAGE_URL, "slang-pack", "shaders_slang.zip.part", onProgress)
    }

    suspend fun installGlslPack(onProgress: (InstallProgress) -> Unit) {
        installPackFromUrl(SHADER_GLSL_PACKAGE_URL, "glsl-pack", "shaders_glsl.zip.part", onProgress)
    }

    private suspend fun installPackFromUrl(
        packageUrl: String,
        targetFolderName: String,
        archiveName: String,
        onProgress: (InstallProgress) -> Unit,
    ) {
        val remote = fetchRemoteInfo(packageUrl)
        ensureEnoughFreeSpace(remote.contentLength)

        val tempArchive = resolveDownloadFile(archiveName)
        val pendingRoot = File(shaderRoot, "pending-${UUID.randomUUID()}")
        try {
            downloadFromUrl(packageUrl, tempArchive, remote, onProgress)
            extractArchive(tempArchive, pendingRoot, onProgress)

            onProgress(InstallProgress.Finalizing)
            val rootSubdirectory = RetroArchShaderArchive.detectRootSubdirectory(pendingRoot)
            val sourceDir = if (rootSubdirectory.isNullOrBlank()) pendingRoot else File(pendingRoot, rootSubdirectory)
            val targetDir = File(installedRoot, targetFolderName)
            targetDir.deleteRecursively()
            targetDir.parentFile?.mkdirs()
            if (!sourceDir.renameTo(targetDir)) {
                targetDir.mkdirs()
                sourceDir.copyRecursively(targetDir, overwrite = true)
            }
            pendingRoot.deleteRecursively()

            writeManifest(remote, null, packageUrl)
            bumpLibraryVersion()
        } catch (e: Throwable) {
            pendingRoot.deleteRecursively()
            throw e
        } finally {
            tempArchive.delete()
        }
    }

    fun importCustomShaderUri(uri: android.net.Uri): Pair<Int, String?> {
        val resolver = context.contentResolver
        var fileName = "custom_shader.glsl"
        resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val col = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (col >= 0) {
                    cursor.getString(col)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                }
            }
        }
        val cleanName = fileName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .ifBlank { "custom_shader.glsl" }
        val customDir = File(installedRoot, "custom").apply { mkdirs() }
        val ext = cleanName.substringAfterLast('.', "").lowercase()
        val supportedExts = setOf("slangp", "slang", "glslp", "glsl", "json")

        if (ext == "zip") {
            val tmpZip = resolveDownloadFile("import_${UUID.randomUUID()}.zip").apply { parentFile?.mkdirs() }
            return try {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmpZip).use { output -> input.copyTo(output) }
                } ?: return 0 to null
                var imported = 0
                var firstRel: String? = null
                val destCanonical = customDir.canonicalFile
                java.util.zip.ZipFile(tmpZip).use { zf ->
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val outFile = File(destCanonical, entry.name).canonicalFile
                        if (!outFile.path.startsWith(destCanonical.path + File.separator)) continue
                        outFile.parentFile?.mkdirs()
                        zf.getInputStream(entry).use { input ->
                            FileOutputStream(outFile).use { output -> input.copyTo(output) }
                        }
                        val eExt = outFile.extension.lowercase()
                        if (eExt in supportedExts) {
                            imported++
                            if (firstRel == null || eExt == "slangp" || eExt == "glslp") {
                                firstRel = "custom/" + outFile.relativeTo(destCanonical).invariantSeparatorsPath
                            }
                        }
                    }
                }
                bumpLibraryVersion()
                imported to firstRel
            } finally {
                tmpZip.delete()
            }
        }

        if (ext !in supportedExts) return 0 to null
        val destFile = File(customDir, cleanName)
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output -> input.copyTo(output) }
        } ?: return 0 to null
        bumpLibraryVersion()
        return 1 to "custom/$cleanName"
    }

    fun importLocalDirectory(sourceDir: File): Int {
        if (!sourceDir.exists() || !sourceDir.isDirectory) {
            return 0
        }

        val pendingRoot = File(shaderRoot, "pending-${UUID.randomUUID()}")
        return try {
            pendingRoot.mkdirs()
            if (!sourceDir.copyRecursively(pendingRoot, overwrite = true)) {
                pendingRoot.deleteRecursively()
                return 0
            }

            val rootSubdirectory = RetroArchShaderArchive.detectRootSubdirectory(pendingRoot)
            installedRoot.deleteRecursively()
            installedRoot.parentFile?.mkdirs()
            if (!pendingRoot.renameTo(installedRoot)) {
                installedRoot.mkdirs()
                pendingRoot.copyRecursively(installedRoot, overwrite = true)
                pendingRoot.deleteRecursively()
            }

            val effectiveRoot = if (rootSubdirectory.isNullOrBlank()) {
                installedRoot
            } else {
                File(installedRoot, rootSubdirectory)
            }
            val presetCount = effectiveRoot.walkTopDown()
                .count { it.isFile && it.extension.equals("slangp", ignoreCase = true) }

            var installedBytes = 0L
            var fileCount = 0
            installedRoot.walkTopDown().forEach {
                if (it.isFile) {
                    installedBytes += it.length()
                    fileCount++
                }
            }

            val json = JSONObject().apply {
                put("sourceUrl", sourceDir.absolutePath)
                put("remoteContentLength", installedBytes)
                put("installedAtMillis", System.currentTimeMillis())
                put("installedBytes", installedBytes)
                put("fileCount", fileCount)
                rootSubdirectory?.let { put("rootSubdirectory", it) }
            }
            manifestFile.parentFile?.mkdirs()
            manifestFile.writeText(json.toString())
            bumpLibraryVersion()
            presetCount
        } catch (e: Throwable) {
            pendingRoot.deleteRecursively()
            throw e
        }
    }

    fun uninstall() {
        installedRoot.deleteRecursively()
        manifestFile.delete()
        File(shaderRoot, "current").deleteRecursively()
        downloadFile.delete()
        sharedPreferences.edit()
            .remove("saturn_shader_preset")
            .remove("saturn_shader_filter")
            .remove("saturn_shader_scale")
            .remove("retroarch_shader_params")
            .remove(KEY_BUNDLED_SEED_VERSION)
            .apply()
        bundledSeedAttempted = false
        bumpLibraryVersion()
    }

    fun installedSizeBytes(): Long {
        if (!installedRoot.isDirectory) {
            return 0
        }
        return readManifest()?.installedBytes?.takeIf { it > 0 }
            ?: installedRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun ensureEnoughFreeSpace(contentLength: Long) {
        if (contentLength <= 0) {
            return
        }

        val required = contentLength + contentLength * EXTRACTED_SIZE_FACTOR + SPACE_HEADROOM_BYTES
        shaderRoot.mkdirs()
        val spaceTarget = if (shaderRoot.exists()) shaderRoot else context.filesDir
        val usable = spaceTarget.usableSpace
        if (usable < required) {
            Log.w(TAG, "Not enough space for shader install: need $required, have $usable")
            throw ShaderInstallException(ShaderInstallException.Reason.NotEnoughSpace, required)
        }
    }

    private suspend fun downloadFromUrl(
        packageUrl: String,
        targetFile: File,
        remote: RemoteShaderPackage,
        onProgress: (InstallProgress) -> Unit,
    ) {
        targetFile.parentFile?.mkdirs()
        targetFile.delete()

        val connection = openConnection("GET", packageUrl)
        try {
            val responseCode = try {
                connection.responseCode
            } catch (e: Exception) {
                throw ShaderInstallException(ShaderInstallException.Reason.NoNetwork)
            }
            if (responseCode !in 200..299) {
                throw ShaderInstallException(ShaderInstallException.Reason.HttpError)
            }

            val totalSize = connection.contentLengthLong.takeIf { it > 0 } ?: remote.contentLength
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) {
                            break
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(InstallProgress.Downloading(DownloadProgress.DownloadUpdate(totalSize, downloaded)))
                    }
                }
            }

            if (totalSize > 0 && targetFile.length() != totalSize) {
                throw ShaderInstallException(ShaderInstallException.Reason.Truncated)
            }
        } catch (e: ShaderInstallException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw ShaderInstallException(ShaderInstallException.Reason.NoNetwork)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun extractArchive(archiveFile: File, pendingRoot: File, onProgress: (InstallProgress) -> Unit) {
        try {
            RetroArchShaderArchive.extract(archiveFile, pendingRoot) { done, total ->
                onProgress(InstallProgress.Extracting(done, total))
            }
        } catch (e: RetroArchShaderArchive.InvalidArchiveException) {
            throw ShaderInstallException(ShaderInstallException.Reason.CorruptArchive)
        }
    }

    private fun writeManifest(remote: RemoteShaderPackage, rootSubdirectory: String?, sourceUrl: String = SHADER_PACKAGE_URL) {
        var installedBytes = 0L
        var fileCount = 0
        installedRoot.walkTopDown().forEach {
            if (it.isFile) {
                installedBytes += it.length()
                fileCount++
            }
        }

        val json = JSONObject().apply {
            put("sourceUrl", sourceUrl)
            put("remoteContentLength", remote.contentLength)
            put("installedAtMillis", System.currentTimeMillis())
            put("installedBytes", installedBytes)
            put("fileCount", fileCount)
            remote.lastModified?.let { put("remoteLastModified", it) }
            rootSubdirectory?.let { put("rootSubdirectory", it) }
        }
        manifestFile.parentFile?.mkdirs()
        manifestFile.writeText(json.toString())
    }

    private fun bumpLibraryVersion() {
        sharedPreferences.edit()
            .putLong(KEY_LIBRARY_VERSION, System.currentTimeMillis())
            .apply()
    }

    private fun openConnection(method: String, packageUrl: String = SHADER_PACKAGE_URL): HttpURLConnection {
        return (URL(packageUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
        }
    }
}
