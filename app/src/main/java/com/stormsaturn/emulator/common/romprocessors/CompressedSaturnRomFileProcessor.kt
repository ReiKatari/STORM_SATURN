package com.stormsaturn.emulator.common.romprocessors

import android.content.Context
import android.net.Uri
import com.github.junrar.Archive
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.impl.SaturnRomCache
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale

enum class ArchiveKind { ZIP, SEVEN_Z, RAR }

class CompressedSaturnRomFileProcessor(
    context: Context,
    uriHandler: UriHandler,
    private val romCache: SaturnRomCache,
    private val kind: ArchiveKind,
) : SaturnRomFileProcessor(context, uriHandler, romCache) {

    override fun getRomFromUri(romUri: Uri, parentUri: Uri?): Rom? {
        val doc = uriHandler.getUriDocument(romUri)
        val rawFileName = doc?.name ?: romUri.lastPathSegment?.substringAfterLast('/') ?: return null
        val baseTitle = cleanDisplayTitle(rawFileName)
        val localFilePath = resolveLocalFilePath(romUri)
        val cacheDir = romCache.getCacheDirForKey(romUri.toString())
        val existingDisc = romCache.findPrimaryDiscInDir(cacheDir)
        val inspected = inspectLocalDisc(existingDisc?.absolutePath)

        val decodedPaths = listOfNotNull(
            Uri.decode(romUri.toString()),
            parentUri?.let { Uri.decode(it.toString()) },
        ).joinToString(" ").lowercase(Locale.US)
        val isStv = kind == ArchiveKind.ZIP && (
            decodedPaths.contains("st-v") ||
                decodedPaths.contains("sega stv") ||
                isStvZipUri(romUri, localFilePath)
            )
        val resolvedFormat = if (isStv) "STV" else kind.name
        val resolvedDeveloper = inspected?.maker?.ifBlank { if (isStv) "Sega ST-V" else "Sega" }
            ?: if (isStv) "Sega ST-V" else "Sega"

        val isRus = rawFileName.contains("[RUS]", ignoreCase = true) ||
            rawFileName.contains("(RUS)", ignoreCase = true) ||
            rawFileName.contains("M. RUS", ignoreCase = true) ||
            rawFileName.contains("M.RUS", ignoreCase = true) ||
            (rawFileName.contains("RUS", ignoreCase = true) && rawFileName.contains("[", ignoreCase = true))
        val resolvedProductId = inspected?.productId?.ifBlank { extractProductIdFromText(rawFileName) }
            ?: extractProductIdFromText(rawFileName)
        val fallbackRegion = extractRegionFromText(rawFileName)
        val resolvedRegionCode = inspected?.regionCode?.ifBlank { fallbackRegion.first } ?: fallbackRegion.first
        val resolvedRegion = inspected?.region?.takeIf { it != SaturnRegion.AUTO } ?: fallbackRegion.second

        return Rom(
            name = com.stormsaturn.emulator.impl.FileSystemRomsRepository.resolveGenericRomTitle(romUri, rawFileName, inspected?.title?.ifBlank { baseTitle } ?: baseTitle, null),
            developerName = resolvedDeveloper,
            fileName = rawFileName,
            uri = romUri,
            parentTreeUri = parentUri,
            config = RomConfig.default(),
            retroAchievementsHash = inspected?.raHash.orEmpty(),
            productId = resolvedProductId,
            regionCode = resolvedRegionCode,
            region = resolvedRegion,
            format = resolvedFormat,
            discNumber = resolveDiscNumber(inspected?.discNum, rawFileName),
            discCount = resolveDiscCount(inspected?.discTotal, inspected?.discNum, rawFileName),
            recommendedCartridge = inspected?.recCart ?: SaturnCartridge.AUTO,
            supports3dPad = inspected?.supports3d ?: false,
            isTranslatedRus = isRus,
        )
    }

    override suspend fun getRealRomUri(rom: Rom): Uri? {
        if (rom.isCloudSgw || rom.uri.scheme.equals("sgw", ignoreCase = true)) {
            return com.stormsaturn.emulator.sgw.SgwDirectPlayManager
                .findCachedPlayableFile(context, rom)
                ?.let { Uri.fromFile(it) }
        }
        if (kind == ArchiveKind.ZIP) {
            val localPath = resolveLocalFilePath(rom.uri)
            if (!localPath.isNullOrBlank()) {
                val localZip = File(localPath)
                if (localZip.isFile && isStvZipArchive(localZip)) {
                    return Uri.fromFile(localZip)
                }
            }
        }
        val cacheDir = romCache.getCacheDirForKey(rom.uri.toString())
        if (romCache.isExtractionComplete(cacheDir)) {
            romCache.findPrimaryDiscInDir(cacheDir)?.let { return Uri.fromFile(it) }
            findCachedStvZip(cacheDir, rom.fileName)?.let { return Uri.fromFile(it) }
        } else {
            // Remove incomplete partial extraction leftovers before re-extracting
            cacheDir.listFiles()?.forEach { child ->
                runCatching { child.deleteRecursively() }
            }
        }

        val tempArchive = File(cacheDir, "source_archive.${kind.name.lowercase(Locale.US)}")
        try {
            uriHandler.getUriInputStream(rom.uri)?.use { input ->
                FileOutputStream(tempArchive).use { out -> input.copyTo(out) }
            } ?: return null

            if (kind == ArchiveKind.ZIP && isStvZipArchive(tempArchive)) {
                val safeName = rom.fileName.substringAfterLast('/').substringAfterLast('\\')
                    .ifBlank { "stv_rom.zip" }
                val targetZip = File(cacheDir, safeName)
                if (tempArchive.renameTo(targetZip) || tempArchive.copyTo(targetZip, overwrite = true).exists()) {
                    tempArchive.delete()
                    romCache.markExtractionComplete(cacheDir)
                    return Uri.fromFile(targetZip)
                }
            }

            when (kind) {
                ArchiveKind.ZIP -> extractZip(tempArchive, cacheDir)
                ArchiveKind.SEVEN_Z -> extract7z(tempArchive, cacheDir)
                ArchiveKind.RAR -> extractRar(tempArchive, cacheDir)
            }
        } finally {
            tempArchive.delete()
        }

        val disc = romCache.findPrimaryDiscInDir(cacheDir) ?: return null
        romCache.markExtractionComplete(cacheDir)
        return Uri.fromFile(disc)
    }

    private fun findCachedStvZip(cacheDir: File, fileName: String): File? {
        val preferred = File(cacheDir, fileName.substringAfterLast('/').substringAfterLast('\\'))
        if (preferred.isFile && preferred.extension.equals("zip", ignoreCase = true)) return preferred
        return cacheDir.listFiles()?.firstOrNull { it.isFile && it.extension.equals("zip", ignoreCase = true) }
    }

    private fun isStvZipUri(romUri: Uri, localFilePath: String?): Boolean {
        if (localFilePath != null) {
            val f = File(localFilePath)
            if (f.isFile) return isStvZipArchive(f)
        }
        runCatching {
            context.contentResolver.openFileDescriptor(romUri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    val entryNames = readZipCentralDirectoryEntryNames(fis.channel)
                    if (entryNames != null) {
                        return hasStvSignatureInEntryNames(entryNames)
                    }
                }
            }
        }
        return runCatching {
            uriHandler.getUriInputStream(romUri)?.use { stream ->
                isStvZipStream(stream)
            } ?: false
        }.getOrDefault(false)
    }

    private fun readZipCentralDirectoryEntryNames(channel: FileChannel): List<String>? {
        val fileSize = channel.size()
        if (fileSize < 22L) return null
        val tailSize = minOf(fileSize, 65558L).toInt()
        val tailOffset = fileSize - tailSize
        val tailBuf = ByteBuffer.allocate(tailSize).order(ByteOrder.LITTLE_ENDIAN)
        channel.position(tailOffset)
        while (tailBuf.hasRemaining()) {
            if (channel.read(tailBuf) <= 0) break
        }
        tailBuf.flip()
        val bytes = ByteArray(tailBuf.remaining())
        tailBuf.get(bytes)

        var eocdPos = -1
        for (i in bytes.size - 22 downTo 0) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()
            ) {
                val commentLen = (bytes[i + 20].toInt() and 0xFF) or ((bytes[i + 21].toInt() and 0xFF) shl 8)
                if (i + 22 + commentLen == bytes.size) {
                    eocdPos = i
                    break
                }
            }
        }
        if (eocdPos < 0) return null

        val bb = ByteBuffer.wrap(bytes, eocdPos, 22).order(ByteOrder.LITTLE_ENDIAN)
        val totalEntries = bb.getShort(10).toInt() and 0xFFFF
        val cdSize = bb.getInt(12).toLong() and 0xFFFFFFFFL
        val cdOffset = bb.getInt(16).toLong() and 0xFFFFFFFFL
        if (cdOffset + cdSize > fileSize || cdSize <= 0L || cdSize > 8L * 1024L * 1024L) return null

        val cdBuf = ByteBuffer.allocate(cdSize.toInt()).order(ByteOrder.LITTLE_ENDIAN)
        channel.position(cdOffset)
        while (cdBuf.hasRemaining()) {
            if (channel.read(cdBuf) <= 0) break
        }
        cdBuf.flip()
        val cdBytes = ByteArray(cdBuf.remaining())
        cdBuf.get(cdBytes)

        val names = ArrayList<String>(totalEntries.coerceAtMost(512))
        var pos = 0
        val cdWrap = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (idx in 0 until totalEntries) {
            if (pos + 46 > cdBytes.size) break
            if (cdWrap.getInt(pos) != 0x02014B50) break
            val nameLen = cdWrap.getShort(pos + 28).toInt() and 0xFFFF
            val extraLen = cdWrap.getShort(pos + 30).toInt() and 0xFFFF
            val commentLen = cdWrap.getShort(pos + 32).toInt() and 0xFFFF
            if (pos + 46 + nameLen > cdBytes.size) break
            val name = String(cdBytes, pos + 46, nameLen, Charsets.UTF_8)
            if (!name.endsWith("/") && !name.endsWith("\\")) {
                names.add(name)
            }
            pos += 46 + nameLen + extraLen + commentLen
        }
        return if (names.isEmpty()) null else names
    }

    private fun hasStvSignatureInEntryNames(names: List<String>): Boolean {
        val discExts = setOf("chd", "cue", "iso", "mds", "ccd", "m3u")
        var hasStvChip = false
        for (entryName in names) {
            val base = entryName.substringAfterLast('/').substringAfterLast('\\').lowercase(Locale.US)
            val ext = base.substringAfterLast('.', "")
            if (ext in discExts) return false
            if (base.endsWith(".12") || base.endsWith(".13") || base.endsWith(".ic13") ||
                base.contains(".ic") ||
                base.startsWith("epr") || base.startsWith("mpr") ||
                base.startsWith("fpr") || base.startsWith("opr") || base.startsWith("stv") ||
                base.endsWith(".14") || base.endsWith(".15")) {
                hasStvChip = true
            }
        }
        return hasStvChip
    }

    private fun isStvZipArchive(archiveFile: File): Boolean {
        return runCatching {
            archiveFile.inputStream().use { isStvZipStream(it) }
        }.getOrDefault(false)
    }

    private fun isStvZipStream(stream: InputStream): Boolean {
        val discExts = setOf("chd", "cue", "iso", "mds", "ccd", "m3u")
        var hasStvChip = false
        runCatching {
            ZipArchiveInputStream(BufferedInputStream(stream)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val base = entry.name.substringAfterLast('/').substringAfterLast('\\').lowercase(Locale.US)
                        val ext = base.substringAfterLast('.', "")
                        if (ext in discExts) return false
                        if (entry.size > 64L * 1024L * 1024L) return false
                        if (base.endsWith(".12") || base.endsWith(".13") || base.endsWith(".ic13") ||
                            base.contains(".ic") ||
                            base.startsWith("epr") || base.startsWith("mpr") ||
                            base.startsWith("fpr") || base.startsWith("opr") || base.startsWith("stv") ||
                            base.endsWith(".14") || base.endsWith(".15")) {
                            hasStvChip = true
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        }
        return hasStvChip
    }

    private fun safeDestination(destDir: File, entryName: String): File? {
        val outFile = File(destDir, entryName.replace('\\', '/'))
        val canonicalDir = destDir.canonicalPath
        val canonicalFile = outFile.canonicalPath
        if (!canonicalFile.startsWith(canonicalDir + File.separator)) return null
        return outFile
    }

    private fun extractZip(archiveFile: File, destDir: File) {
        ZipArchiveInputStream(BufferedInputStream(archiveFile.inputStream())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = safeDestination(destDir, entry.name)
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
                    val out = safeDestination(destDir, entry.name)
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
                    val out = safeDestination(destDir, fh.fileName)
                    if (out != null) {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { rar.extractFile(fh, it) }
                    }
                }
                fh = rar.nextFileHeader()
            }
        }
    }
}
