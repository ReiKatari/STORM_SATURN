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
        val resolvedProductId = inspected?.productId?.ifBlank { extractProductIdFromText(rawFileName) }
            ?: extractProductIdFromText(rawFileName)
        val fallbackRegion = extractRegionFromText(rawFileName)
        val resolvedRegionCode = inspected?.regionCode?.ifBlank { fallbackRegion.first } ?: fallbackRegion.first
        val resolvedRegion = inspected?.region?.takeIf { it != SaturnRegion.AUTO } ?: fallbackRegion.second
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
            productId = resolvedProductId,
            regionCode = resolvedRegionCode,
            region = resolvedRegion,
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
        // Fallback: stage image (and any CUE/M3U/CCD/MDS sibling tracks) into cache if SAF path could not be mapped directly
        val stageDir = romCache.getCacheDirForKey(rom.uri.toString())
        val stagedFile = File(stageDir, rom.fileName.ifBlank { "disc.iso" })
        if (!stagedFile.isFile || stagedFile.length() == 0L) {
            uriHandler.getUriInputStream(rom.uri)?.use { input ->
                stagedFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
        }
        val visited = HashSet<String>()
        stageReferencedDiscSiblings(rom, stagedFile, stageDir, visited)
        return Uri.fromFile(stagedFile)
    }

    private fun resolveParentDocumentDir(rom: Rom): DocumentFile? {
        val treeUri = rom.parentTreeUri ?: return null
        val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull() ?: return null
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return rootDoc
        val romDocId = runCatching {
            if (DocumentsContract.isDocumentUri(context, rom.uri)) DocumentsContract.getDocumentId(rom.uri) else null
        }.getOrNull() ?: return rootDoc

        if (romDocId == treeDocId || !romDocId.startsWith(treeDocId)) return rootDoc
        val relTail = romDocId.removePrefix(treeDocId).trimStart('/')
        val dirSegments = relTail.split('/').dropLast(1).filter { it.isNotBlank() }
        var cur: DocumentFile? = rootDoc
        for (seg in dirSegments) {
            cur = cur?.findFile(seg) ?: return rootDoc
        }
        return cur ?: rootDoc
    }

    private fun stageReferencedDiscSiblings(
        rom: Rom,
        stagedFile: File,
        stageDir: File,
        visitedSheets: MutableSet<String>,
    ) {
        val ext = stagedFile.extension.lowercase(Locale.US)
        if (ext !in setOf("cue", "m3u", "ccd", "mds")) return
        val canonicalKey = runCatching { stagedFile.canonicalPath }.getOrDefault(stagedFile.absolutePath)
        if (!visitedSheets.add(canonicalKey)) return

        val referencedNames = LinkedHashSet<String>()
        when (ext) {
            "cue" -> {
                val originalText = runCatching { stagedFile.readText(Charsets.UTF_8) }.getOrNull() ?: return
                val quotedRegex = Regex("""(FILE\s+")([^"]+)("(?:\s+\S+)?)""", RegexOption.IGNORE_CASE)
                var rewritten = quotedRegex.replace(originalText) { m ->
                    val rawRef = m.groupValues[2].trim()
                    val clean = rawRef.replace('\\', '/').substringAfterLast('/').trim()
                    if (clean.isNotEmpty()) referencedNames.add(clean)
                    "${m.groupValues[1]}$clean${m.groupValues[3]}"
                }
                val unquotedRegex = Regex("""^(\s*FILE\s+)([^\s"]\S*)((?:\s+\S+)?)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
                rewritten = unquotedRegex.replace(rewritten) { m ->
                    val rawRef = m.groupValues[2].trim()
                    val clean = rawRef.replace('\\', '/').substringAfterLast('/').trim()
                    if (clean.isNotEmpty()) referencedNames.add(clean)
                    "${m.groupValues[1]}$clean${m.groupValues[3]}"
                }
                if (rewritten != originalText) {
                    runCatching { stagedFile.writeText(rewritten, Charsets.UTF_8) }
                }
            }
            "m3u" -> {
                val originalText = runCatching { stagedFile.readText(Charsets.UTF_8) }.getOrNull() ?: return
                val rewrittenLines = originalText.lines().map { line ->
                    val trimmed = line.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        line
                    } else {
                        val clean = trimmed.replace('\\', '/').substringAfterLast('/').trim()
                        if (clean.isNotEmpty()) referencedNames.add(clean)
                        clean.ifEmpty { trimmed }
                    }
                }
                val rewritten = rewrittenLines.joinToString("\n")
                if (rewritten != originalText) {
                    runCatching { stagedFile.writeText(rewritten, Charsets.UTF_8) }
                }
            }
            "ccd" -> {
                val base = stagedFile.nameWithoutExtension
                referencedNames.add("$base.img")
                referencedNames.add("$base.sub")
            }
            "mds" -> {
                val base = stagedFile.nameWithoutExtension
                referencedNames.add("$base.mdf")
            }
        }
        if (referencedNames.isEmpty()) return
        val parentDoc = resolveParentDocumentDir(rom) ?: return
        val children by lazy { parentDoc.listFiles() }
        for (ref in referencedNames) {
            val cleanRef = ref.replace('\\', '/').substringAfterLast('/').trim()
            if (cleanRef.isEmpty()) continue
            val dest = File(stageDir, cleanRef)
            if (!dest.isFile || dest.length() == 0L) {
                val child = children.firstOrNull { it.name.equals(cleanRef, ignoreCase = true) }
                if (child != null) {
                    runCatching {
                        uriHandler.getUriInputStream(child.uri)?.use { inp ->
                            dest.outputStream().use { out -> inp.copyTo(out) }
                        }
                    }
                }
            }
            if (dest.isFile && dest.length() > 0L) {
                val refExt = dest.extension.lowercase(Locale.US)
                if (refExt in setOf("cue", "m3u", "ccd", "mds")) {
                    stageReferencedDiscSiblings(rom, dest, stageDir, visitedSheets)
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
            val candidate = if (volume.equals("primary", ignoreCase = true)) {
                File(Environment.getExternalStorageDirectory(), relPath)
            } else if (volume.isNotBlank()) {
                File("/storage/$volume/$relPath")
            } else {
                null
            }
            if (candidate != null && candidate.isFile && candidate.canRead()) {
                val readable = runCatching {
                    candidate.inputStream().use { it.read() }
                    true
                }.getOrDefault(false)
                if (readable) return candidate.absolutePath
            }
        }
        return null
    }

    protected fun cleanDisplayTitle(fileName: String): String {
        return fileName.substringBeforeLast('.')
            .replace(Regex("\\s*\\(Disc\\s*\\d+[^)]*\\)", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    companion object {
        private val SATURN_PRODUCT_ID_REGEX = Regex(
            """\b((?:MK|GS|T|HSS|610|810|G|P)-[A-Z0-9]{2,6}(?:-[A-Z0-9]{1,3})?)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val TAG_CONTENT_REGEX = Regex("""[\(\[]([^\)\]]+)[\)\]]""")

        /** Extracts Sega Saturn serial/product code (e.g. T-1507G, MK-81305) from a filename or title. */
        fun extractProductIdFromText(text: String): String {
            return SATURN_PRODUCT_ID_REGEX.find(text)?.groupValues?.getOrNull(1)?.uppercase(Locale.US).orEmpty()
        }

        /** Extracts normalized region badge code and [SaturnRegion] from bracket/paren tags in a filename. */
        fun extractRegionFromText(text: String): Pair<String, SaturnRegion> {
            for (match in TAG_CONTENT_REGEX.findAll(text)) {
                val content = match.groupValues[1]
                for (rawPart in content.split(',', '/', ';', '+', '-', ' ')) {
                    when (rawPart.trim().uppercase(Locale.US)) {
                        "JP", "JPN", "JAPAN" -> return "JPN" to SaturnRegion.JAPAN
                        "US", "USA", "AMERICA" -> return "USA" to SaturnRegion.NORTH_AMERICA
                        "EU", "EUR", "EUROPE", "PAL", "UK" -> return "EUR" to SaturnRegion.EUROPE
                        "KR", "KOR", "KOREA", "TW", "TAIWAN" -> return "KOR" to SaturnRegion.TAIWAN_KOREA
                    }
                }
            }
            return "" to SaturnRegion.AUTO
        }
    }
}
