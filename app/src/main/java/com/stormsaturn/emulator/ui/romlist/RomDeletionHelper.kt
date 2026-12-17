package com.stormsaturn.emulator.ui.romlist

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.impl.SaturnRomCache
import com.stormsaturn.emulator.sgw.SgwGameUpdateChecker
import com.stormsaturn.emulator.sgw.SgwInstalledIndexStore
import com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository
import com.stormsaturn.emulator.utils.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class RomDeleteResult(
    val success: Boolean,
    val needsWritePermission: Boolean = false,
    val errorMessage: String? = null,
)

object RomDeletionHelper {

    private val CUE_QUOTED_FILE_REGEX = Regex("""FILE\s+"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val CUE_UNQUOTED_FILE_REGEX = Regex("""^\s*FILE\s+([^\s"]\S*)""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val COMPANION_TRACK_EXTS = setOf("bin", "img", "mdf", "sub", "iso")

    suspend fun deleteLocalRom(
        context: Context,
        rom: Rom,
        romsRepository: RomsRepository,
        romCache: SaturnRomCache,
        boxArtRepository: BoxArtRepository? = null,
    ): RomDeleteResult = withContext(Dispatchers.IO) {
        if (rom.isCloudSgw || rom.uri.scheme.equals("sgw", ignoreCase = true)) {
            return@withContext RomDeleteResult(
                success = false,
                errorMessage = "Cloud SGW item cannot be deleted from disk",
            )
        }

        val deletedPhysical = when {
            rom.uri.scheme.equals("file", ignoreCase = true) -> deleteLocalFileWithCompanions(rom.uri)
            rom.uri.scheme.equals("content", ignoreCase = true) -> {
                val res = deleteSafDocument(context, rom)
                if (!res.success) return@withContext res
                true
            }
            else -> return@withContext RomDeleteResult(success = false, errorMessage = "Unsupported URI scheme")
        }

        if (!deletedPhysical) {
            return@withContext RomDeleteResult(success = false, errorMessage = "Failed to delete file")
        }

        runCatching { romCache.getCacheDirForKey(rom.uri.toString()).deleteRecursively() }
        runCatching { SgwInstalledIndexStore.removeByUri(context, rom.uri.toString()) }
        runCatching { SgwGameUpdateChecker.invalidateCachedSize(rom.uri.toString()) }
        runCatching { boxArtRepository?.clearCustomCover(context, rom) }
        romsRepository.invalidateCachedRom(rom.uri)
        RomDeleteResult(success = true)
    }

    internal fun deleteLocalFileWithCompanions(uri: Uri): Boolean {
        val path = uri.path ?: return false
        val target = File(path)
        if (!target.exists()) return true

        val companionRefs = if (target.extension.equals("cue", ignoreCase = true)) {
            extractUnsharedLocalCueTracks(target)
        } else {
            emptyList()
        }

        val primaryDeleted = runCatching { target.delete() }.getOrDefault(false)
        if (!primaryDeleted && target.exists()) return false

        for (companion in companionRefs) {
            runCatching {
                if (companion.isFile) companion.delete()
            }
        }
        return true
    }

    internal fun extractUnsharedLocalCueTracks(cueFile: File): List<File> {
        val parent = cueFile.parentFile ?: return emptyList()
        val cueText = runCatching { cueFile.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        val ownRefs = parseCueReferencedFileNames(cueText)
        if (ownRefs.isEmpty()) return emptyList()

        val siblingSheets = parent.listFiles()
            ?.filter {
                it.isFile &&
                    !it.absolutePath.equals(cueFile.absolutePath, ignoreCase = true) &&
                    it.extension.lowercase(Locale.US) in setOf("cue", "m3u")
            }.orEmpty()
        val sharedNames = HashSet<String>()
        for (sheet in siblingSheets) {
            val text = runCatching { sheet.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            sharedNames += parseCueReferencedFileNames(text).map { it.lowercase(Locale.US) }
        }

        return ownRefs
            .filter { it.lowercase(Locale.US) !in sharedNames }
            .map { File(parent, it) }
            .filter { it.isFile && it.extension.lowercase(Locale.US) in COMPANION_TRACK_EXTS }
    }

    internal fun parseCueReferencedFileNames(cueText: String): Set<String> {
        val names = LinkedHashSet<String>()
        for (m in CUE_QUOTED_FILE_REGEX.findAll(cueText)) {
            val clean = m.groupValues[1].trim().replace('\\', '/').substringAfterLast('/').trim()
            if (clean.isNotEmpty()) names.add(clean)
        }
        for (m in CUE_UNQUOTED_FILE_REGEX.findAll(cueText)) {
            val clean = m.groupValues[1].trim().replace('\\', '/').substringAfterLast('/').trim()
            if (clean.isNotEmpty()) names.add(clean)
        }
        return names
    }

    private fun deleteSafDocument(context: Context, rom: Rom): RomDeleteResult {
        val resolver = context.contentResolver
        val hasWriteGrant = hasPersistedWritePermission(context, rom)

        // 1. Direct DocumentsContract deletion
        val directDeleted = runCatching {
            DocumentsContract.deleteDocument(resolver, rom.uri)
        }.getOrDefault(false)
        if (directDeleted) return RomDeleteResult(success = true)

        // 2. DocumentFile.fromSingleUri fallback
        val singleDoc = runCatching { DocumentFile.fromSingleUri(context, rom.uri) }.getOrNull()
        if (singleDoc != null && singleDoc.exists() && runCatching { singleDoc.delete() }.getOrDefault(false)) {
            return RomDeleteResult(success = true)
        }

        // 3. Tree search fallback when parentTreeUri is present
        val treeUri = rom.parentTreeUri
        if (treeUri != null) {
            val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
            val targetDoc = rootDoc?.let { findDocumentInTree(it, rom.uri, rom.fileName) }
            if (targetDoc != null && runCatching { targetDoc.delete() }.getOrDefault(false)) {
                return RomDeleteResult(success = true)
            }
        }

        // 4. Direct external storage file fallback when All Files Access is granted
        val directFile = FileUtils.resolveDirectFileFromExternalStorageUri(rom.uri)
        if (directFile != null && directFile.exists() && deleteLocalFileWithCompanions(Uri.fromFile(directFile))) {
            return RomDeleteResult(success = true)
        }

        if (singleDoc != null && !singleDoc.exists() && directFile?.exists() != true) {
            return RomDeleteResult(success = true)
        }

        return RomDeleteResult(
            success = false,
            needsWritePermission = !hasWriteGrant,
            errorMessage = if (!hasWriteGrant) "Write permission required" else "Could not delete document",
        )
    }

    private fun hasPersistedWritePermission(context: Context, rom: Rom): Boolean {
        val persisted = runCatching { context.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
        val parentStr = rom.parentTreeUri?.toString()
        val romStr = rom.uri.toString()
        return persisted.any { perm ->
            perm.isWritePermission && (
                perm.uri.toString() == romStr ||
                    (parentStr != null && perm.uri.toString() == parentStr)
                )
        }
    }

    private fun findDocumentInTree(root: DocumentFile, targetUri: Uri, targetName: String): DocumentFile? {
        val queue = ArrayDeque<DocumentFile>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 4000) {
            val cur = queue.removeFirst()
            visited++
            val children = runCatching { cur.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (child.uri == targetUri) return child
                if (child.isDirectory) {
                    queue.add(child)
                } else if (child.name.equals(targetName, ignoreCase = true) && child.uri.lastPathSegment == targetUri.lastPathSegment) {
                    return child
                }
            }
        }
        return null
    }
}
