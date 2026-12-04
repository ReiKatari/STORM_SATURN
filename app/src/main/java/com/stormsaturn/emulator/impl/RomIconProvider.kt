package com.stormsaturn.emulator.impl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import androidx.core.graphics.createBitmap
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.domain.model.rom.Rom
import java.io.File
import java.nio.ByteBuffer
import java.util.*
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Provider for ROM icons that supports caching. Both memory and disk caches are supported. If upon
 * request an icon is not found, it is generated and, if generated successfully, it's stored on both
 * caches.
 * Supports internal cache, shared /sdcard/STORM SATURN/icons/ directory, and dynamic ROM processor extraction.
 */
class RomIconProvider(private val context: Context, private val romFileProcessorFactory: RomFileProcessorFactory) {
    companion object {
        private const val ICON_CACHE_DIR = "rom_icons"
        private const val MAX_MEMORY_CACHE_BYTES = 32 * 1024 * 1024
    }

    private val memoryIconCache = object : android.util.LruCache<String, Bitmap>(MAX_MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }
    private val romIconLocks = Collections.synchronizedMap(mutableMapOf<String, ReentrantLock>())

    private val sharedIconDir: File by lazy {
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val externalDir = extRoot?.let { File(it, "STORM SATURN/icons") }
        if (externalDir != null && isDirectoryWritable(externalDir)) {
            externalDir
        } else {
            File(context.filesDir, ICON_CACHE_DIR).apply { mkdirs() }
        }
    }

    private fun isDirectoryWritable(dir: File): Boolean = runCatching {
        if (!dir.exists() && !dir.mkdirs()) return@runCatching false
        val probe = File(dir, ".write_probe_${System.nanoTime()}")
        probe.writeText("1")
        probe.delete()
        true
    }.getOrDefault(false)

    suspend fun getRomIcon(rom: Rom): Bitmap? = withContext(Dispatchers.IO) {
        val primaryKey = getPrimaryCacheKey(rom)
        getRomIconLock(primaryKey).withLock {
            loadIcon(rom)
        }
    }

    fun clearIconCache() {
        memoryIconCache.evictAll()
        runCatching {
            if (sharedIconDir.isDirectory) {
                sharedIconDir.deleteRecursively()
                sharedIconDir.mkdirs()
            }
        }
    }

    private fun getRomIconLock(lockKey: String): ReentrantLock {
        synchronized(romIconLocks) {
            return romIconLocks.getOrPut(lockKey) {
                ReentrantLock()
            }
        }
    }

    private fun getPrimaryCacheKey(rom: Rom): String {
        return runCatching {
            val md = java.security.MessageDigest.getInstance("MD5")
            val bytes = md.digest(rom.uri.toString().toByteArray(Charsets.UTF_8))
            bytes.joinToString("") { "%02x".format(it) }
        }.getOrElse {
            rom.uri.hashCode().toString()
        }
    }

    private fun resolveGameCode(rom: Rom): String {
        return rom.gameCode
    }

    private fun getCandidateKeys(rom: Rom): List<String> {
        val keys = mutableListOf<String>()
        keys.add(getPrimaryCacheKey(rom))

        val gameCode = resolveGameCode(rom)
        if (gameCode.isNotBlank()) {
            keys.add("code_${gameCode}_${rom.fileName.hashCode()}")
            keys.add("code_$gameCode")
            keys.add(gameCode)
            keys.add("code_${gameCode}_${rom.uri.hashCode()}")
        }

        if (rom.fileName.isNotBlank()) {
            keys.add(rom.fileName)
            val baseName = rom.fileName.substringBeforeLast('.')
            if (baseName.isNotBlank() && baseName != rom.fileName) {
                keys.add(baseName)
            }
            keys.add(rom.fileName.hashCode().toString())
            runCatching {
                val md = java.security.MessageDigest.getInstance("MD5")
                val bytes = md.digest(rom.fileName.toByteArray(Charsets.UTF_8))
                keys.add(bytes.joinToString("") { "%02x".format(it) })
            }
        }

        keys.add(rom.uri.hashCode().toString())
        return keys.distinct()
    }

    private fun loadIcon(rom: Rom): Bitmap? {
        val keys = getCandidateKeys(rom)
        for (k in keys) {
            val fromMem = memoryIconCache.get(k)
            if (fromMem != null) return fromMem
        }

        val bitmap = loadIconFromDisk(rom)
        if (bitmap != null) {
            for (k in keys) {
                memoryIconCache.put(k, bitmap)
            }
        }
        return bitmap
    }

    private fun loadIconFromDisk(rom: Rom): Bitmap? {
        val keys = getCandidateKeys(rom)
        val gameCode = resolveGameCode(rom)

        // 1. Search shared icon directory (/storage/emulated/0/STORM SATURN/icons)
        if (sharedIconDir.isDirectory) {
            for (k in keys) {
                val file = File(sharedIconDir, k)
                if (file.isFile && file.length() > 0) {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath)
                    if (bmp != null) {
                        return bmp
                    }
                }
            }

            // Suffix / prefix matching in shared directory
            val nameHashSuffix = "_${rom.fileName.hashCode()}"
            val matchedFile = sharedIconDir.listFiles()?.firstOrNull { file ->
                file.isFile && file.length() > 0 && (
                    file.name.endsWith(nameHashSuffix) ||
                    (gameCode.isNotBlank() && file.name.startsWith("code_${gameCode}_")) ||
                    (gameCode.isNotBlank() && file.name.equals(gameCode, ignoreCase = true)) ||
                    (rom.fileName.isNotBlank() && file.name.equals(rom.fileName, ignoreCase = true))
                )
            }
            if (matchedFile != null) {
                val bmp = BitmapFactory.decodeFile(matchedFile.absolutePath)
                if (bmp != null) {
                    return bmp
                }
            }
        }

        // 2. Extract icon from ROM binary via processor if supported
        val ext = rom.fileName.substringAfterLast('.', "")
        val romProcessor = (if (ext.isNotEmpty()) romFileProcessorFactory.getRomFileProcessorForFileExtension(ext) else null)
            ?: romFileProcessorFactory.getRomFileProcessorForDocument(rom.uri)
            ?: return null
        val bitmap = romProcessor.getRomIcon(rom)
        if (bitmap != null) {
            saveRomIcon(rom, bitmap)
        }
        return bitmap
    }

    private fun saveRomIcon(rom: Rom, icon: Bitmap) {
        val keys = getCandidateKeys(rom)
        val gameCode = resolveGameCode(rom)

        // Persist to shared directory (/storage/emulated/0/STORM SATURN/icons)
        if (sharedIconDir.isDirectory || sharedIconDir.mkdirs()) {
            val targets = mutableListOf<String>()
            targets.addAll(keys)
            if (rom.fileName.isNotBlank()) {
                targets.add(rom.fileName)
            }
            if (gameCode.isNotBlank()) {
                targets.add(gameCode)
                targets.add("code_$gameCode")
                targets.add("code_${gameCode}_${rom.fileName.hashCode()}")
            }
            targets.add(rom.fileName.hashCode().toString())

            for (targetName in targets.distinct()) {
                val targetFile = File(sharedIconDir, targetName)
                if (!targetFile.exists()) {
                    try {
                        targetFile.outputStream().use {
                            icon.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                    } catch (_: Exception) {}
                }
            }
        }
    }
}
