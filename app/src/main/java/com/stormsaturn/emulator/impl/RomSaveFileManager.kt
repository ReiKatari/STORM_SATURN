package com.stormsaturn.emulator.impl

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.SettingsRepository

@Singleton
class RomSaveFileManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val uriHandler: UriHandler,
) {
    companion object {
        private const val MAX_PLAUSIBLE_SAVE_FILE_SIZE = 64L * 1024L * 1024L
    }

    data class SharedSaveFile(
        val uri: Uri,
        val fileName: String,
    )

    fun hasSaveFile(rom: Rom): Boolean {
        return runCatching {
            val candidateNames = SaturnSaveFileResolver.buildCandidateFileNames(rom.fileName, rom.name)
            val roots = buildList {
                val saveRootDir = runCatching { settingsRepository.getSaveFileDirectory(rom) }.getOrNull()
                if (saveRootDir != null) {
                    SaturnSaveFileResolver.resolveDirectDirectory(context, saveRootDir)?.let { add(it) }
                }
                val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
                if (extRoot != null) {
                    add(File(extRoot, "STORM SATURN/saves"))
                    add(File(extRoot, "RetroArch/saves"))
                }
            }.distinctBy { it.absolutePath }
            if (SaturnSaveFileResolver.findExistingDirectSave(roots, candidateNames) != null) {
                return true
            }
            findExistingSaveFile(rom) != null
        }.getOrDefault(false)
    }

    fun prepareShareFile(rom: Rom): SharedSaveFile? {
        val sourceDocument = findExistingSaveFile(rom) ?: return null
        val sourceUri = sourceDocument.uri
        val fileName = sourceDocument.name ?: resolveSaveFileName(rom)
        val shareDirectory = File(context.cacheDir, "shared_saves").apply {
            if (!isDirectory) {
                mkdirs()
            }
        }
        val shareFile = File(shareDirectory, fileName)

        openInputStream(sourceUri).use { input ->
            FileOutputStream(shareFile, false).use { output ->
                input.copyTo(output)
            }
        }

        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            shareFile,
        )

        return SharedSaveFile(shareUri, fileName)
    }

    fun importSaveFile(rom: Rom, sourceUri: Uri) {
        require(isPlausibleSaveFile(sourceUri)) {
            "Selected file is not a plausible Saturn save file"
        }

        val targetUri = getOrCreateSaveFile(rom).uri
        if (sourceUri == targetUri) {
            return
        }

        // Fix #209: Staged save import prevents zeroing/truncation if source stream fails or aborts
        val tempFile = java.io.File(context.cacheDir, "save_import_stage_${System.currentTimeMillis()}.tmp")
        try {
            tempFile.outputStream().use { tempOut ->
                openInputStream(sourceUri).use { input ->
                    input.copyTo(tempOut)
                }
            }

            require(tempFile.length() > 0) {
                "Imported save data is empty (0 bytes)"
            }

            // Write verified non-empty staging data to target destination
            tempFile.inputStream().use { stageIn ->
                openOutputStream(targetUri).use { output ->
                    stageIn.copyTo(output)
                    output.flush()
                }
            }
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    fun isPlausibleSaveFile(uri: Uri): Boolean {
        val knownLength = getKnownLength(uri)
        if (knownLength != null) {
            return knownLength in 1..MAX_PLAUSIBLE_SAVE_FILE_SIZE
        }

        var totalBytes = 0L
        openInputStream(uri).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) {
                    break
                }
                totalBytes += read
                if (totalBytes > MAX_PLAUSIBLE_SAVE_FILE_SIZE) {
                    return false
                }
            }
        }

        return totalBytes > 0
    }

    private fun findExistingSaveFile(rom: Rom): DocumentFile? {
        val rootDocument = getSaveRootDocument(rom)
        val candidateNames = SaturnSaveFileResolver.buildCandidateFileNames(rom.fileName, rom.name)
        val topChildren = rootDocument.listFiles()
        for (name in candidateNames) {
            topChildren.firstOrNull {
                val n = it.name.orEmpty()
                it.isFile && n.equals(name, ignoreCase = true) &&
                    SaturnSaveFileResolver.isPlausibleInternalSaveFile(n, it.length())
            }?.let { return it }
        }
        for (sub in SaturnSaveFileResolver.RETROARCH_SATURN_SUBDIRS) {
            val subDoc = topChildren.firstOrNull { it.isDirectory && it.name.equals(sub, ignoreCase = true) } ?: continue
            val subChildren = subDoc.listFiles()
            for (name in candidateNames) {
                subChildren.firstOrNull {
                    val n = it.name.orEmpty()
                    it.isFile && n.equals(name, ignoreCase = true) &&
                        SaturnSaveFileResolver.isPlausibleInternalSaveFile(n, it.length())
                }?.let { return it }
            }
        }
        val saveFileName = resolveSaveFileName(rom)
        return rootDocument.findFile(saveFileName) ?: rootDocument.findFile("$saveFileName.bin")
    }

    private fun getOrCreateSaveFile(rom: Rom): DocumentFile {
        val rootDocument = getSaveRootDocument(rom)
        val saveFileName = resolveSaveFileName(rom)
        rootDocument.findFile(saveFileName)?.let { return it }
        rootDocument.findFile("$saveFileName.bin")?.let { binDoc ->
            runCatching { binDoc.renameTo(saveFileName) }
            return rootDocument.findFile(saveFileName) ?: binDoc
        }

        val rootUri = rootDocument.uri
        val saveDirPath = rootUri.path
        if (rootUri.scheme == "file" && !saveDirPath.isNullOrBlank()) {
            val saveFile = File(File(saveDirPath).apply { mkdirs() }, saveFileName)
            runCatching { saveFile.createNewFile() }
            if (saveFile.exists()) {
                return DocumentFile.fromFile(saveFile)
            }
        }

        val createdFile = rootDocument.createFile("*/*", saveFileName)
        return createdFile
            ?: rootDocument.findFile(saveFileName)
            ?: rootDocument.findFile("$saveFileName.bin")
            ?: throw IllegalStateException("Could not create save file at ${rootDocument.uri}")
    }

    private fun getSaveRootDocument(rom: Rom): DocumentFile {
        val rootDirUri = settingsRepository.getSaveFileDirectory(rom)
        return uriHandler.getUriTreeDocument(rootDirUri)
            ?: throw IllegalStateException("Could not open save directory: $rootDirUri")
    }

    private fun resolveSaveFileName(rom: Rom): String {
        val romFileName = uriHandler.getUriDocument(rom.uri)?.name ?: rom.fileName
        val base = SaturnSaveFileResolver.extractExactBaseName(romFileName, rom.name)
        return "$base.srm"
    }

    private fun getKnownLength(uri: Uri): Long? {
        if (uri.scheme == "file") {
            return uri.path?.let(::File)?.length()
        }

        return context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            descriptor.length.takeIf { it >= 0 }
        }
    }

    private fun openInputStream(uri: Uri): InputStream = if (uri.scheme == "file") {
        FileInputStream(uri.path?.let(::File) ?: throw IllegalStateException("Invalid file URI: $uri"))
    } else {
        context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open input stream: $uri")
    }

    private fun openOutputStream(uri: Uri) = if (uri.scheme == "file") {
        FileOutputStream(uri.path?.let(::File) ?: throw IllegalStateException("Invalid file URI: $uri"), false)
    } else {
        context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IllegalStateException("Could not open output stream: $uri")
    }
}
