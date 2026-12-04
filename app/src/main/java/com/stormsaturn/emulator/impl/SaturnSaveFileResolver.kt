package com.stormsaturn.emulator.impl

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.utils.FileUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Resolves Sega Saturn internal Backup RAM (.srm/.bkr/.sav/.bcr) and cartridge Backup RAM
 * across RetroArch save trees (root and per-core subfolders), SAF user save directories,
 * ROM sibling directories, and STORM SATURN/saves.
 */
object SaturnSaveFileResolver {

    val RETROARCH_SATURN_SUBDIRS = listOf(
        "Beetle Saturn",
        "YabaSanshiro",
        "Ymir",
        "Yabause",
        "Kronos",
    )

    val INTERNAL_SAVE_EXTENSIONS = listOf("srm", "bkr", "sav", "bcr")

    const val MAX_INTERNAL_BCR_SIZE_BYTES = 65_536L
    private const val MIN_CART_BCR_SIZE_BYTES = 524_288L
    const val INTERNAL_BUP_PACKED_SIZE_BYTES = 32_768
    const val INTERNAL_BUP_INTERLEAVED_SIZE_BYTES = 65_536
    private val BUP_HEADER_ASCII = "BackUpRam Format".toByteArray(Charsets.US_ASCII)

    data class SaveSession(
        val nativeSaveDir: File,
        val nativeInternalSaveFile: File,
        val externalDirectFile: File?,
        val externalTreeUri: Uri?,
        val externalFileName: String?,
        val hasExistingSave: Boolean,
    )

    fun extractExactBaseName(romFileName: String, romName: String): String {
        val trimmedFile = romFileName.trim()
        val fromFile = if (trimmedFile.contains('.')) {
            trimmedFile.substringBeforeLast('.').trim()
        } else {
            trimmedFile
        }
        return fromFile.ifBlank { romName.trim() }.ifBlank { "saturn_game" }
    }

    fun sanitizeLegacyBaseName(baseName: String): String {
        return baseName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "saturn_game" }
    }

    /**
     * Exact RetroArch filenames (spaces & parentheses preserved) take priority over legacy
     * STORM SATURN underscored names so existing RetroArch saves load automatically.
     */
    fun buildCandidateFileNames(romFileName: String, romName: String): List<String> {
        val exactBase = extractExactBaseName(romFileName, romName)
        val sanitizedBase = sanitizeLegacyBaseName(exactBase)
        return buildList {
            for (ext in INTERNAL_SAVE_EXTENSIONS) {
                add("$exactBase.$ext")
            }
            if (sanitizedBase != exactBase) {
                for (ext in INTERNAL_SAVE_EXTENSIONS) {
                    add("$sanitizedBase.$ext")
                }
            }
        }.distinct()
    }

    fun buildDirectoryCandidates(rootDir: File): List<File> {
        return buildList {
            add(rootDir)
            for (sub in RETROARCH_SATURN_SUBDIRS) {
                add(File(rootDir, sub))
            }
        }
    }

    fun isPlausibleInternalSaveFile(fileName: String, sizeBytes: Long): Boolean {
        if (sizeBytes <= 0L) return false
        val lower = fileName.lowercase()
        // Exclude 512 KB / 4 MB Cartridge Backup RAM .bcr files from internal 32 KB Backup RAM lookup
        if (lower.endsWith(".bcr") && sizeBytes > MAX_INTERNAL_BCR_SIZE_BYTES) {
            return false
        }
        return sizeBytes <= 256L * 1024L
    }

    fun findExistingDirectSave(rootDirs: List<File>, candidateNames: List<String>): File? {
        for (root in rootDirs) {
            for (dir in buildDirectoryCandidates(root)) {
                if (!dir.isDirectory) continue
                val dirFiles = runCatching { dir.listFiles().orEmpty() }.getOrDefault(emptyArray())
                for (name in candidateNames) {
                    val exact = File(dir, name)
                    if (exact.isFile && isPlausibleInternalSaveFile(exact.name, exact.length())) {
                        return exact
                    }
                    val ciMatch = dirFiles.firstOrNull {
                        it.isFile &&
                            it.name.equals(name, ignoreCase = true) &&
                            isPlausibleInternalSaveFile(it.name, it.length())
                    }
                    if (ciMatch != null) {
                        return ciMatch
                    }
                }
            }
        }
        return null
    }

    fun prepareSession(
        context: Context,
        settingsRepository: SettingsRepository,
        rom: Rom,
        localDiscPath: String?,
    ): SaveSession {
        val defaultSavesDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "saves").apply { mkdirs() }
        val workSavesDir = File(context.filesDir, "saves_work").apply { mkdirs() }
        val candidateNames = buildCandidateFileNames(rom.fileName, rom.name)
        val exactBase = extractExactBaseName(rom.fileName, rom.name)
        val legacyFileName = "${sanitizeLegacyBaseName(exactBase)}.bcr"

        val customSaveUri = settingsRepository.getSaveFileDirectory()
        val customDirectDir = customSaveUri?.let { resolveDirectDirectory(context, it) }
        val romSiblingDir = if (settingsRepository.saveNextToRomFile() && !localDiscPath.isNullOrBlank()) {
            File(localDiscPath).parentFile?.takeIf { it.isDirectory }
        } else {
            null
        }

        val writablePrimaryDir = when {
            romSiblingDir != null && isDirectoryWritable(romSiblingDir) -> romSiblingDir
            customDirectDir != null && isDirectoryWritable(customDirectDir) -> customDirectDir
            else -> null
        }

        val retroArchSavesRoot = runCatching {
            File(Environment.getExternalStorageDirectory(), "RetroArch/saves")
        }.getOrNull()?.takeIf { it.isDirectory }

        val directSearchRoots = buildList {
            if (romSiblingDir != null) add(romSiblingDir)
            if (customDirectDir != null) add(customDirectDir)
            add(defaultSavesDir)
            if (retroArchSavesRoot != null) add(retroArchSavesRoot)
        }.distinctBy { it.absolutePath }

        // 1. Check direct filesystem roots (configured dir, STORM SATURN/saves, RetroArch/saves)
        val existingDirect = findExistingDirectSave(directSearchRoots, candidateNames)
        if (existingDirect != null && isFileReadable(existingDirect)) {
            val nativeDir = when {
                writablePrimaryDir != null -> writablePrimaryDir
                isDirectoryWritable(defaultSavesDir) -> defaultSavesDir
                else -> workSavesDir
            }
            mirrorDirectCartridgeSaves(directSearchRoots, exactBase, rom.fileName, nativeDir)

            if (isFileWritable(existingDirect)) {
                return SaveSession(
                    nativeSaveDir = existingDirect.parentFile ?: nativeDir,
                    nativeInternalSaveFile = existingDirect,
                    externalDirectFile = null,
                    externalTreeUri = null,
                    externalFileName = null,
                    hasExistingSave = true,
                )
            }

            // Read-only source (e.g. RetroArch/saves without direct write): copy into writable STORM save file
            val mirrorTarget = File(writablePrimaryDir ?: defaultSavesDir, "${exactBase}.srm")
            copyFile(existingDirect, mirrorTarget)
            val extWriteBack = if (customDirectDir == null && customSaveUri != null) customSaveUri else null
            return SaveSession(
                nativeSaveDir = mirrorTarget.parentFile ?: nativeDir,
                nativeInternalSaveFile = mirrorTarget,
                externalDirectFile = null,
                externalTreeUri = extWriteBack,
                externalFileName = if (extWriteBack != null) "${exactBase}.srm" else null,
                hasExistingSave = true,
            )
        }

        // 2. Check SAF custom directory via DocumentFile if direct File access was unavailable or blocked
        if (customSaveUri != null && "content".equals(customSaveUri.scheme, ignoreCase = true)) {
            val safMatch = findExistingSafSave(context, customSaveUri, candidateNames, exactBase, workSavesDir)
            if (safMatch != null) {
                val (localCopy, safDocName) = safMatch
                return SaveSession(
                    nativeSaveDir = workSavesDir,
                    nativeInternalSaveFile = localCopy,
                    externalDirectFile = File(defaultSavesDir, safDocName),
                    externalTreeUri = customSaveUri,
                    externalFileName = safDocName,
                    hasExistingSave = true,
                )
            }
        }

        // 3. No pre-existing save: create new RetroArch-compatible .srm save in the active folder
        val targetFileName = "$exactBase.srm"
        if (customSaveUri != null && "content".equals(customSaveUri.scheme, ignoreCase = true) && writablePrimaryDir == null) {
            val workFile = File(workSavesDir, targetFileName)
            return SaveSession(
                nativeSaveDir = workSavesDir,
                nativeInternalSaveFile = workFile,
                externalDirectFile = File(defaultSavesDir, targetFileName),
                externalTreeUri = customSaveUri,
                externalFileName = targetFileName,
                hasExistingSave = false,
            )
        }

        val activeDir = writablePrimaryDir ?: defaultSavesDir
        mirrorDirectCartridgeSaves(directSearchRoots, exactBase, rom.fileName, activeDir)
        val targetFile = File(activeDir, targetFileName)
        // Preserve legacy underscored path alias if it exists without breaking the new file
        val legacyFile = File(defaultSavesDir, legacyFileName)
        val chosenFile = if (legacyFile.isFile && legacyFile.length() > 0L) legacyFile else targetFile
        return SaveSession(
            nativeSaveDir = chosenFile.parentFile ?: activeDir,
            nativeInternalSaveFile = chosenFile,
            externalDirectFile = null,
            externalTreeUri = null,
            externalFileName = null,
            hasExistingSave = chosenFile.isFile,
        )
    }

    fun isPackedInternalBackupRam(bytes: ByteArray): Boolean {
        if (bytes.size != INTERNAL_BUP_PACKED_SIZE_BYTES) return false
        for (i in BUP_HEADER_ASCII.indices) {
            if (bytes[i] != BUP_HEADER_ASCII[i]) return false
        }
        return true
    }

    fun isInterleavedInternalBackupRam(bytes: ByteArray): Boolean {
        if (bytes.size < INTERNAL_BUP_INTERLEAVED_SIZE_BYTES) return false
        for (i in BUP_HEADER_ASCII.indices) {
            if (bytes[i * 2 + 1] != BUP_HEADER_ASCII[i]) return false
        }
        return true
    }

    fun toYabaSanshiroBackupRam64k(rawBytes: ByteArray): ByteArray? {
        if (isPackedInternalBackupRam(rawBytes)) {
            val out = ByteArray(INTERNAL_BUP_INTERLEAVED_SIZE_BYTES)
            for (i in 0 until INTERNAL_BUP_PACKED_SIZE_BYTES) {
                out[i * 2] = 0xFF.toByte()
                out[i * 2 + 1] = rawBytes[i]
            }
            return out
        }
        if (isInterleavedInternalBackupRam(rawBytes)) {
            return rawBytes.copyOfRange(0, INTERNAL_BUP_INTERLEAVED_SIZE_BYTES)
        }
        return null
    }

    fun fromYabaSanshiroBackupRamToPacked32k(rawBytes: ByteArray): ByteArray? {
        if (!isInterleavedInternalBackupRam(rawBytes)) return null
        val out = ByteArray(INTERNAL_BUP_PACKED_SIZE_BYTES)
        for (i in 0 until INTERNAL_BUP_PACKED_SIZE_BYTES) {
            out[i] = rawBytes[i * 2 + 1]
        }
        return out
    }

    fun stageYabaSanshiroBackupRam(session: SaveSession): File {
        val yabaDir = File(session.nativeSaveDir, "yabasanshiro").apply { mkdirs() }
        val target = File(yabaDir, "backup.bin")
        val internalFile = session.nativeInternalSaveFile
        if (internalFile.isFile && internalFile.length() in 1L..262_144L) {
            val rawBytes = internalFile.readBytes()
            val staged64k = toYabaSanshiroBackupRam64k(rawBytes)
            if (staged64k != null) {
                val tmp = File(yabaDir, ".backup.bin.tmp")
                FileOutputStream(tmp, false).use { out ->
                    out.write(staged64k)
                    out.flush()
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    FileOutputStream(target, false).use { out ->
                        out.write(staged64k)
                        out.flush()
                    }
                    tmp.delete()
                }
                return target
            }
        }
        if (target.exists()) {
            target.delete()
        }
        return target
    }

    fun persistSession(context: Context, session: SaveSession) {
        val src = session.nativeInternalSaveFile
        if (!src.isFile || src.length() <= 0L) return

        session.externalDirectFile?.let { directDst ->
            if (directDst.absolutePath != src.absolutePath) {
                runCatching { copyFile(src, directDst) }
            }
        }

        val treeUri = session.externalTreeUri ?: return
        val fileName = session.externalFileName ?: return
        runCatching {
            val treeDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching
            val existing = findDocumentInTreeOrSubdirs(treeDoc, fileName)
                ?: treeDoc.createFile("application/octet-stream", fileName)
                ?: return@runCatching
            context.contentResolver.openOutputStream(existing.uri, "wt")?.use { out ->
                FileInputStream(src).use { inp -> inp.copyTo(out) }
                out.flush()
            }
        }
    }

    private fun mirrorDirectCartridgeSaves(
        searchRoots: List<File>,
        exactBase: String,
        romFileName: String,
        targetDir: File,
    ) {
        val discBase = extractExactBaseName(romFileName, exactBase)
        val cartNames = listOf("$discBase.bcr", "$discBase.4mb.bcr", "$exactBase.bcr", "$exactBase.4mb.bcr").distinct()
        for (root in searchRoots) {
            for (dir in buildDirectoryCandidates(root)) {
                if (!dir.isDirectory || dir.absolutePath == targetDir.absolutePath) continue
                for (name in cartNames) {
                    val src = File(dir, name)
                    if (src.isFile && src.length() >= MIN_CART_BCR_SIZE_BYTES) {
                        val dst = File(targetDir, name)
                        if (!dst.isFile || dst.length() < src.length()) {
                            runCatching { copyFile(src, dst) }
                        }
                    }
                }
            }
        }
    }

    private fun findExistingSafSave(
        context: Context,
        treeUri: Uri,
        candidateNames: List<String>,
        exactBase: String,
        workSavesDir: File,
    ): Pair<File, String>? {
        return runCatching {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return null
            if (!rootDoc.isDirectory) return null

            val candidateDirs = mutableListOf<DocumentFile>()
            candidateDirs.add(rootDoc)
            val topChildren = rootDoc.listFiles()
            for (sub in RETROARCH_SATURN_SUBDIRS) {
                topChildren.firstOrNull { it.isDirectory && it.name.equals(sub, ignoreCase = true) }
                    ?.let { candidateDirs.add(it) }
            }

            // Mirror RetroArch 512KB / 4MB cartridge saves if present
            for (dir in candidateDirs) {
                for (cartName in listOf("$exactBase.bcr", "$exactBase.4mb.bcr")) {
                    val cartDoc = dir.listFiles().firstOrNull {
                        it.isFile && it.name.equals(cartName, ignoreCase = true) && it.length() >= MIN_CART_BCR_SIZE_BYTES
                    }
                    if (cartDoc != null) {
                        val cartOut = File(workSavesDir, cartDoc.name ?: cartName)
                        context.contentResolver.openInputStream(cartDoc.uri)?.use { inp ->
                            FileOutputStream(cartOut).use { out -> inp.copyTo(out) }
                        }
                    }
                }
            }

            for (dir in candidateDirs) {
                val files = dir.listFiles()
                for (name in candidateNames) {
                    val doc = files.firstOrNull {
                        val docName = it.name.orEmpty()
                        it.isFile &&
                            docName.equals(name, ignoreCase = true) &&
                            isPlausibleInternalSaveFile(docName, it.length())
                    } ?: continue

                    val docName = doc.name ?: name
                    val outFile = File(workSavesDir, docName)
                    context.contentResolver.openInputStream(doc.uri)?.use { inp ->
                        FileOutputStream(outFile).use { out -> inp.copyTo(out) }
                    }
                    if (outFile.isFile && outFile.length() > 0L) {
                        return outFile to docName
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun findDocumentInTreeOrSubdirs(rootDoc: DocumentFile, fileName: String): DocumentFile? {
        rootDoc.listFiles().firstOrNull { it.isFile && it.name.equals(fileName, ignoreCase = true) }?.let {
            return it
        }
        val topChildren = rootDoc.listFiles()
        for (sub in RETROARCH_SATURN_SUBDIRS) {
            val subDoc = topChildren.firstOrNull { it.isDirectory && it.name.equals(sub, ignoreCase = true) } ?: continue
            subDoc.listFiles().firstOrNull { it.isFile && it.name.equals(fileName, ignoreCase = true) }?.let {
                return it
            }
        }
        return null
    }

    fun resolveDirectDirectory(context: Context, uri: Uri): File? {
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            return uri.path?.let(::File)?.takeIf { it.isDirectory }
        }
        FileUtils.resolveDirectFileFromExternalStorageUri(uri)?.takeIf { it.isDirectory }?.let { return it }
        val absPath = runCatching { FileUtils.getAbsolutePathFromSAFUri(context, uri) }.getOrNull()
        if (!absPath.isNullOrBlank()) {
            val f = File(absPath)
            if (f.isDirectory) return f
        }
        return null
    }

    private fun isFileReadable(file: File): Boolean = runCatching {
        file.isFile && file.length() > 0L && FileInputStream(file).use { it.read() != -1 }
    }.getOrDefault(false)

    private fun isFileWritable(file: File): Boolean = runCatching {
        if (!file.exists()) return@runCatching file.parentFile?.let(::isDirectoryWritable) == true
        file.canWrite() && FileOutputStream(file, true).use { true }
    }.getOrDefault(false)

    private fun isDirectoryWritable(dir: File): Boolean = runCatching {
        if (!dir.exists() && !dir.mkdirs()) return@runCatching false
        if (!dir.isDirectory || !dir.canWrite()) return@runCatching false
        val probe = File.createTempFile(".storm_save_probe_", null, dir)
        probe.delete()
        true
    }.getOrDefault(false)

    private fun copyFile(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        val tmp = File(dst.parentFile, ".${dst.name}.tmp")
        FileInputStream(src).use { inp ->
            FileOutputStream(tmp, false).use { out ->
                inp.copyTo(out)
                out.flush()
            }
        }
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            FileInputStream(tmp).use { inp ->
                FileOutputStream(dst, false).use { out -> inp.copyTo(out) }
            }
            tmp.delete()
        }
    }
}
