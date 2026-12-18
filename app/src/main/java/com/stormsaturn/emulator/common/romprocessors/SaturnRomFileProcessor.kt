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

        val rawTitle = inspected?.title?.ifBlank { baseTitle } ?: baseTitle
        val title = com.stormsaturn.emulator.impl.FileSystemRomsRepository.resolveGenericRomTitle(romUri, rawFileName, rawTitle, null)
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
            discNumber = resolveDiscNumber(inspected?.discNum, rawFileName),
            discCount = resolveDiscCount(inspected?.discTotal, inspected?.discNum, rawFileName),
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
        if (rom.isCloudSgw || rom.uri.scheme.equals("sgw", ignoreCase = true)) {
            return com.stormsaturn.emulator.sgw.SgwDirectPlayManager
                .findCachedPlayableFile(context, rom)
                ?.let { Uri.fromFile(it) }
        }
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
        val candidateTreeUris = buildList {
            rom.parentTreeUri?.let { add(it) }
            val persisted = runCatching { context.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
            val romAuth = rom.uri.authority
            for (perm in persisted) {
                if (!perm.isReadPermission) continue
                if (perm.uri != rom.parentTreeUri && (romAuth == null || perm.uri.authority == romAuth)) {
                    add(perm.uri)
                }
            }
        }
        if (candidateTreeUris.isEmpty()) return null

        val romDocId = runCatching {
            if (DocumentsContract.isDocumentUri(context, rom.uri)) DocumentsContract.getDocumentId(rom.uri) else null
        }.getOrNull()

        for (treeUri in candidateTreeUris) {
            val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull() ?: continue
            if (runCatching { rootDoc.exists() }.getOrDefault(false).not()) continue
            val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()

            if (treeDocId != null && romDocId != null) {
                if (romDocId == treeDocId) return rootDoc
                if (romDocId.startsWith(treeDocId)) {
                    val relTail = romDocId.removePrefix(treeDocId).trimStart('/', ':')
                    val dirSegments = relTail.split('/').dropLast(1).filter { it.isNotBlank() }
                    var cur: DocumentFile? = rootDoc
                    var resolved = true
                    for (seg in dirSegments) {
                        cur = runCatching { cur?.findFile(seg) }.getOrNull()
                        if (cur == null) {
                            resolved = false
                            break
                        }
                    }
                    if (resolved && cur != null) return cur
                }
            }

            // Fallback for opaque or non-path USB OTG document IDs / missing parentTreeUri
            val foundParent = findParentInSafTree(rootDoc, rom.uri, romDocId)
            if (foundParent != null) return foundParent
            if (treeUri == rom.parentTreeUri) return rootDoc
        }
        return null
    }

    private fun findParentInSafTree(rootDoc: DocumentFile, targetUri: Uri, targetDocId: String?): DocumentFile? {
        val queue = ArrayDeque<DocumentFile>()
        queue.add(rootDoc)
        var visited = 0
        while (queue.isNotEmpty() && visited < 1500) {
            val cur = queue.removeFirst()
            visited++
            val children = runCatching { cur.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (child.uri == targetUri) return cur
                if (targetDocId != null) {
                    val childDocId = runCatching { DocumentsContract.getDocumentId(child.uri) }.getOrNull()
                    if (childDocId == targetDocId) return cur
                }
                if (child.isDirectory) {
                    queue.add(child)
                }
            }
        }
        return null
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
        val children by lazy { runCatching { parentDoc.listFiles() }.getOrDefault(emptyArray()) }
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
        val hasJ = rawRegion.contains("J") || rawRegion.contains("JPN")
        val hasU = rawRegion.contains("U") || rawRegion.contains("USA")
        val hasE = rawRegion.contains("E") || rawRegion.contains("EUR") || rawRegion.contains("PAL")
        val hasK = rawRegion.contains("K") || rawRegion.contains("T")
        val regionCount = listOf(hasJ, hasU, hasE).count { it }
        val isWorldHeader = rawRegion == "WW" || rawRegion == "W" || rawRegion.contains("WORLD") || regionCount >= 2
        val region = when {
            isWorldHeader -> SaturnRegion.AUTO
            hasJ -> SaturnRegion.JAPAN
            hasU -> SaturnRegion.NORTH_AMERICA
            hasE -> SaturnRegion.EUROPE
            hasK -> SaturnRegion.TAIWAN_KOREA
            else -> SaturnRegion.AUTO
        }
        val regionCode = when {
            isWorldHeader -> "WW"
            region == SaturnRegion.JAPAN -> "JPN"
            region == SaturnRegion.NORTH_AMERICA -> "USA"
            region == SaturnRegion.EUROPE -> "EUR"
            region == SaturnRegion.TAIWAN_KOREA -> "KOR"
            else -> rawRegion.take(3)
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
        private val DISC_INFO_REGEX = Regex(
            """(?i)(?:\(|\[|\b)(?:disc|disk|cd|part|диск)\s*([0-9]{1,2})(?:\s*(?:of|/)\s*([0-9]{1,2}))?(?:\)|\]|\b)|(?:\(|\[|\b)side\s*([a-d])(?:\)|\]|\b)""",
        )

        fun extractDiscInfoFromText(text: String): Pair<Int, Int>? {
            val m = DISC_INFO_REGEX.find(text) ?: return null
            val num = m.groupValues.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1)
            val total = m.groupValues.getOrNull(2)?.toIntOrNull()?.coerceAtLeast(num ?: 1)
            if (num != null) {
                return num to (total ?: maxOf(num, 2))
            }
            val side = m.groupValues.getOrNull(3)?.trim()?.uppercase(Locale.US)?.firstOrNull()
            if (side != null && side in 'A'..'D') {
                val sideNum = (side - 'A') + 1
                return sideNum to maxOf(sideNum, 2)
            }
            return null
        }

        fun resolveDiscNumber(inspectedNum: Int?, fileName: String): Int {
            val parsed = extractDiscInfoFromText(fileName)
            if (inspectedNum != null && inspectedNum > 1) return inspectedNum
            return parsed?.first ?: (inspectedNum ?: 1)
        }

        fun resolveDiscCount(inspectedTotal: Int?, inspectedNum: Int?, fileName: String): Int {
            val parsed = extractDiscInfoFromText(fileName)
            return maxOf(inspectedTotal ?: 1, inspectedNum ?: 1, parsed?.second ?: 1, parsed?.first ?: 1)
        }

        fun extractRegionFromText(text: String): Pair<String, SaturnRegion> {
            for (match in TAG_CONTENT_REGEX.findAll(text)) {
                val content = match.groupValues[1]
                for (rawPart in content.split(',', '/', ';', '+', '-', ' ')) {
                    when (rawPart.trim().uppercase(Locale.US)) {
                        "JP", "JPN", "JAPAN" -> return "JPN" to SaturnRegion.JAPAN
                        "US", "USA", "AMERICA" -> return "USA" to SaturnRegion.NORTH_AMERICA
                        "EU", "EUR", "EUROPE", "PAL", "UK" -> return "EUR" to SaturnRegion.EUROPE
                        "KR", "KOR", "KOREA", "TW", "TAIWAN" -> return "KOR" to SaturnRegion.TAIWAN_KOREA
                        "WW", "WLD", "WORLD", "GLOBAL", "W" -> return "WW" to SaturnRegion.AUTO
                    }
                }
            }
            return "" to SaturnRegion.AUTO
        }
    }
}
