package com.stormsaturn.emulator.common.romprocessors

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.RomInfo
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.impl.SaturnRomCache
import java.io.File
import java.util.Locale

open class SaturnRomFileProcessor(
    protected val context: Context,
    protected val uriHandler: UriHandler,
    private val romCache: SaturnRomCache,
) : RomFileProcessor {

    override fun getRomFromUri(romUri: Uri, parentUri: Uri?): Rom? {
        val doc = uriHandler.getUriDocument(romUri)
        val rawFileName = doc?.name ?: romUri.lastPathSegment?.substringAfterLast('/') ?: return null
        val baseTitle = cleanDisplayTitle(rawFileName)
        val localFile = resolveLocalFilePath(romUri)
        val inspected = inspectLocalDisc(localFile)

        val title = inspected?.title?.ifBlank { baseTitle } ?: baseTitle
        val maker = inspected?.maker?.ifBlank { "Sega" } ?: "Sega"
        val raHash = inspected?.raHash.orEmpty()
        val format = inspected?.format?.ifBlank { rawFileName.substringAfterLast('.', "").uppercase(Locale.US) }
            ?: rawFileName.substringAfterLast('.', "").uppercase(Locale.US)
        val isRus = rawFileName.contains("[RUS]", ignoreCase = true) ||
            rawFileName.contains("(RUS)", ignoreCase = true) ||
            rawFileName.contains("M. RUS", ignoreCase = true) ||
            rawFileName.contains("M.RUS", ignoreCase = true) ||
            (rawFileName.contains("RUS", ignoreCase = true) && rawFileName.contains("[", ignoreCase = true))

        return Rom(
            name = title,
            developerName = maker,
            fileName = rawFileName,
            uri = romUri,
            parentTreeUri = parentUri,
            config = RomConfig.default(),
            retroAchievementsHash = raHash,
            productId = inspected?.productId.orEmpty(),
            regionCode = inspected?.regionCode.orEmpty(),
            region = inspected?.region ?: SaturnRegion.AUTO,
            format = format,
            discNumber = inspected?.discNum ?: 1,
            discCount = inspected?.discTotal ?: 1,
            recommendedCartridge = inspected?.recCart ?: SaturnCartridge.AUTO,
            supports3dPad = inspected?.supports3d ?: false,
            isTranslatedRus = isRus,
        )
    }

    override fun getRomIcon(rom: Rom): Bitmap? = null

    override fun getRomInfo(rom: Rom): RomInfo {
        val checksum = rom.retroAchievementsHash.take(8).toUIntOrNull(16)
            ?: rom.name.hashCode().toUInt()
        return RomInfo(
            gameCode = rom.productId.ifBlank { rom.retroAchievementsHash.take(10) },
            headerChecksum = checksum,
            gameTitle = rom.name,
            gameName = rom.config.customName?.ifBlank { null } ?: rom.name,
        )
    }

    override suspend fun getRealRomUri(rom: Rom): Uri? {
        val existingPath = resolveLocalFilePath(rom.uri)
        if (existingPath != null && File(existingPath).isFile) {
            return Uri.fromFile(File(existingPath))
        }
        // Fallback: stage image (and any CUE/M3U sibling tracks) into cache if SAF path could not be mapped directly
        val stageDir = romCache.getCacheDirForKey(rom.uri.toString())
        val stagedFile = File(stageDir, rom.fileName.ifBlank { "disc.iso" })
        if (!stagedFile.isFile || stagedFile.length() == 0L) {
            uriHandler.getUriInputStream(rom.uri)?.use { input ->
                stagedFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
        }
        stageReferencedDiscSiblings(rom, stagedFile, stageDir)
        return Uri.fromFile(stagedFile)
    }

    private fun stageReferencedDiscSiblings(rom: Rom, stagedFile: File, stageDir: File) {
        val treeUri = rom.parentTreeUri ?: return
        val ext = stagedFile.extension.lowercase(Locale.US)
        if (ext != "cue" && ext != "m3u") return
        val referencedNames = LinkedHashSet<String>()
        val text = runCatching { stagedFile.readText(Charsets.UTF_8) }.getOrNull() ?: return
        if (ext == "cue") {
            val fileRegex = Regex("""FILE\s+"([^"]+)"""", RegexOption.IGNORE_CASE)
            fileRegex.findAll(text).forEach { m ->
                m.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { referencedNames.add(it) }
            }
        } else {
            text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
                referencedNames.add(line)
            }
        }
        if (referencedNames.isEmpty()) return
        val parentDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull() ?: return
        val children by lazy { parentDoc.listFiles() }
        for (ref in referencedNames) {
            val cleanRef = ref.replace('\\', '/').substringAfterLast('/').trim()
            if (cleanRef.isEmpty()) continue
            val dest = File(stageDir, cleanRef)
            if (dest.isFile && dest.length() > 0L) continue
            val child = children.firstOrNull { it.name.equals(cleanRef, ignoreCase = true) } ?: continue
            runCatching {
                uriHandler.getUriInputStream(child.uri)?.use { inp ->
                    dest.outputStream().use { out -> inp.copyTo(out) }
                }
            }
        }
    }

    protected data class DiscInspection(
        val title: String,
        val productId: String,
        val regionCode: String,
        val region: SaturnRegion,
        val maker: String,
        val format: String,
        val discNum: Int,
        val discTotal: Int,
        val raHash: String,
        val recCart: SaturnCartridge,
        val supports3d: Boolean,
    )

    protected fun inspectLocalDisc(localPath: String?): DiscInspection? {
        if (localPath.isNullOrBlank() || !File(localPath).isFile) return null
        if (!NativeCoreLoader.load()) return null
        val fields = runCatching { NativeSaturnCore.nativeInspectDisc(localPath) }.getOrNull() ?: return null
        if (fields.size < 12) return null

        val rawRegion = fields[4].trim().uppercase(Locale.US)
        val region = when {
            rawRegion.contains("J") || rawRegion.contains("JPN") -> SaturnRegion.JAPAN
            rawRegion.contains("U") || rawRegion.contains("USA") -> SaturnRegion.NORTH_AMERICA
            rawRegion.contains("E") || rawRegion.contains("EUR") || rawRegion.contains("PAL") -> SaturnRegion.EUROPE
            rawRegion.contains("K") || rawRegion.contains("T") -> SaturnRegion.TAIWAN_KOREA
            else -> SaturnRegion.AUTO
        }
        val regionCode = when (region) {
            SaturnRegion.JAPAN -> "JPN"
            SaturnRegion.NORTH_AMERICA -> "USA"
            SaturnRegion.EUROPE -> "EUR"
            SaturnRegion.TAIWAN_KOREA -> "KOR"
            SaturnRegion.AUTO -> rawRegion.take(3)
        }
        val discNum = fields[7].toIntOrNull()?.coerceAtLeast(1) ?: 1
        val discTotal = fields[8].toIntOrNull()?.coerceAtLeast(discNum) ?: discNum
        val raHash = fields[9].trim().ifEmpty {
            runCatching { NativeSaturnCore.nativeComputeRaHash(localPath) }.getOrDefault("")
        }
        return DiscInspection(
            title = fields[0].trim(),
            productId = fields[1].trim(),
            regionCode = regionCode,
            region = region,
            maker = fields[5].trim(),
            format = fields[6].trim(),
            discNum = discNum,
            discTotal = discTotal,
            raHash = raHash,
            recCart = SaturnCartridge.fromStringCode(fields[10]),
            supports3d = fields[11].trim().let { it == "1" || it.equals("true", ignoreCase = true) },
        )
    }

    protected fun resolveLocalFilePath(uri: Uri): String? {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            return uri.path
        }
        if (!uri.scheme.equals("content", ignoreCase = true)) return null
        val docId = runCatching {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                DocumentsContract.getDocumentId(uri)
            } else {
                DocumentFile.fromSingleUri(context, uri)?.uri?.lastPathSegment
            }
        }.getOrNull() ?: return null

        val parts = docId.split(":", limit = 2)
        if (parts.size == 2) {
            val volume = parts[0]
            val relPath = parts[1]
            if (volume.equals("primary", ignoreCase = true)) {
                val candidate = File(Environment.getExternalStorageDirectory(), relPath)
                if (candidate.exists()) return candidate.absolutePath
            } else if (volume.isNotBlank()) {
                val candidate = File("/storage/$volume/$relPath")
                if (candidate.exists()) return candidate.absolutePath
            }
        }
        return null
    }

    protected fun cleanDisplayTitle(fileName: String): String {
        return fileName.substringBeforeLast('.')
            .replace(Regex("\\s*\\(Disc\\s*\\d+[^)]*\\)", RegexOption.IGNORE_CASE), "")
            .trim()
    }
}
