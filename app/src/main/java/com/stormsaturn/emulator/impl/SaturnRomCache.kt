package com.stormsaturn.emulator.impl

import android.content.Context
import android.net.Uri
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.domain.model.SizeUnit
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class SaturnRomCache(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    private val cacheRefreshCounter = MutableStateFlow(0L)

    private val cacheRoot: File
        get() = File(StormSaturnApplication.resolveSaturnRootDir(context), "cache/extracted_roms").apply { mkdirs() }

    fun getCacheDirForKey(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        cacheRefreshCounter.value += 1L
        return File(cacheRoot, hash).apply { mkdirs() }
    }

    companion object {
        private const val COMPLETE_MARKER = ".storm_extract_complete"
    }

    fun isExtractionComplete(dir: File): Boolean =
        File(dir, COMPLETE_MARKER).isFile && findPrimaryDiscInDir(dir) != null

    fun markExtractionComplete(dir: File) {
        runCatching { File(dir, COMPLETE_MARKER).writeText("ok") }
    }

    fun findPrimaryDiscInDir(dir: File): File? {
        if (!dir.isDirectory) return null
        val priority = listOf("m3u", "chd", "cue", "ccd", "mds", "iso", "bin", "img")
        val allFiles = dir.walkTopDown().filter { it.isFile && it.name != COMPLETE_MARKER }.toList()
        for (ext in priority) {
            val match = allFiles.firstOrNull { it.extension.equals(ext, ignoreCase = true) }
            if (match != null) return match
        }
        return null
    }

    fun getCacheSizeFlow(): Flow<SizeUnit> {
        return cacheRefreshCounter.map {
            withContext(Dispatchers.IO) {
                val totalBytes = runCatching {
                    cacheRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                }.getOrDefault(0L)
                SizeUnit.Bytes(totalBytes)
            }
        }
    }

    fun clearCache(): Boolean {
        val deleted = runCatching { cacheRoot.deleteRecursively() }.getOrDefault(false)
        cacheRoot.mkdirs()
        cacheRefreshCounter.value += 1L
        return deleted
    }

    fun getUriCacheKey(uri: Uri): String = uri.toString()
}
