package com.stormsaturn.emulator.impl

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.domain.model.RomScanningStatus
import com.stormsaturn.emulator.domain.model.SaturnDiscFormats
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.RomDirectoryScanStatus
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.dtos.rom.RomConfigDto
import com.stormsaturn.emulator.impl.dtos.rom.RomDto
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.io.FileReader
import java.io.OutputStreamWriter
import java.util.Date
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration

class FileSystemRomsRepository(
    private val context: Context,
    private val gson: Gson,
    private val settingsRepository: SettingsRepository,
    private val romFileProcessorFactory: RomFileProcessorFactory,
    private val uriHandler: UriHandler,
    private val settingsBackupManager: SettingsBackupManager,
) : RomsRepository {

    companion object {
        private const val ROM_DATA_FILE = "rom_data.json"
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val romListType = object : TypeToken<List<RomDto>>() {}.type
    private val romsState = MutableStateFlow<List<Rom>>(emptyList())
    private val scanningStatus = MutableStateFlow(RomScanningStatus.NOT_SCANNING)
    private val directoryScanStatuses = MutableStateFlow<List<RomDirectoryScanStatus>>(emptyList())
    private val roms = CopyOnWriteArrayList<Rom>()
    private val areRomsLoaded = AtomicBoolean(false)
    private val scanMutex = Mutex()
    private val saveMutex = Mutex()

    init {
        scope.launch {
            loadRomData()
            settingsRepository.observeRomSearchDirectories().collectLatest { dirs ->
                scanDirectories(dirs)
            }
        }
    }

    private fun romDataFile(): File {
        val dir = File(StormSaturnApplication.resolveSaturnRootDir(context), "settings").apply { mkdirs() }
        return File(dir, ROM_DATA_FILE)
    }

    private fun loadRomData() {
        if (areRomsLoaded.getAndSet(true)) return
        val file = romDataFile()
        if (!file.isFile) return
        val loaded = runCatching {
            FileReader(file).use { reader -> gson.fromJson<List<RomDto>>(reader, romListType) }
                ?.map { it.toModel() }
                ?: emptyList()
        }.getOrDefault(emptyList())
        roms.clear()
        roms.addAll(loaded)
        romsState.value = roms.toList()
    }

    private suspend fun saveRomData() = saveMutex.withLock {
        val file = romDataFile()
        runCatching {
            val dtos = roms.map { RomDto.fromModel(it) }
            FileOutputStream(file).use { fos ->
                OutputStreamWriter(fos, Charsets.UTF_8).use { writer ->
                    gson.toJson(dtos, romListType, writer)
                }
            }
        }
    }

    override fun getRoms(): Flow<List<Rom>> = romsState.asStateFlow()

    override fun getRomScanningStatus(): StateFlow<RomScanningStatus> = scanningStatus.asStateFlow()

    override fun observeRomDirectoryScanStatuses(): Flow<List<RomDirectoryScanStatus>> = directoryScanStatuses.asStateFlow()

    override suspend fun getRomAtPath(path: String): Rom? {
        loadRomData()
        return roms.firstOrNull { it.uri.toString() == path || it.uri.path == path }
    }

    override suspend fun getRomAtUri(uri: Uri): Rom? {
        loadRomData()
        return roms.firstOrNull { it.uri == uri }
    }

    override fun invalidateRoms() {
        scope.launch {
            scanDirectories(settingsRepository.getRomSearchDirectories())
        }
    }

    override fun rescanRoms() {
        scope.launch {
            scanDirectories(settingsRepository.getRomSearchDirectories())
        }
    }

    override suspend fun updateRomConfig(rom: Rom, romConfig: RomConfig) {
        val idx = roms.indexOfFirst { it.uri == rom.uri }
        if (idx >= 0) {
            roms[idx] = roms[idx].copy(config = romConfig)
            romsState.value = roms.toList()
            saveRomData()
        }
    }

    override suspend fun setRomLastPlayed(rom: Rom, lastPlayed: Date) {
        val idx = roms.indexOfFirst { it.uri == rom.uri }
        if (idx >= 0) {
            roms[idx] = roms[idx].copy(lastPlayed = lastPlayed)
            romsState.value = roms.toList()
            saveRomData()
        }
    }

    override suspend fun addRomPlayTime(rom: Rom, playTime: Duration) {
        val idx = roms.indexOfFirst { it.uri == rom.uri }
        if (idx >= 0) {
            roms[idx] = roms[idx].copy(totalPlayTime = roms[idx].totalPlayTime + playTime)
            romsState.value = roms.toList()
            saveRomData()
        }
    }

    override suspend fun setRomFavorite(rom: Rom, isFavorite: Boolean) {
        val idx = roms.indexOfFirst { it.uri == rom.uri }
        if (idx >= 0) {
            roms[idx] = roms[idx].copy(isFavorite = isFavorite)
            romsState.value = roms.toList()
            saveRomData()
        }
    }

    override suspend fun addRomWithCustomPath(romUri: Uri): Rom? = withContext(Dispatchers.IO) {
        loadRomData()
        roms.firstOrNull { it.uri == romUri }?.let { return@withContext it }
        val processor = romFileProcessorFactory.getRomFileProcessorForDocument(romUri) ?: return@withContext null
        val parsed = processor.getRomFromUri(romUri, null) ?: return@withContext null
        roms.add(parsed)
        romsState.value = roms.toList()
        saveRomData()
        parsed
    }

    private suspend fun scanDirectories(directories: Array<Uri>) = scanMutex.withLock {
        loadRomData()
        scanningStatus.value = RomScanningStatus.SCANNING
        try {
            val existingByUri = roms.associateBy { it.uri.toString() }
            val discovered = mutableListOf<Rom>()
            val statuses = mutableListOf<RomDirectoryScanStatus>()

            for (dirUri in directories) {
                val treeDoc = if (dirUri.scheme == "file") {
                    dirUri.path?.let { File(it) }?.takeIf { it.isDirectory }?.let { DocumentFile.fromFile(it) }
                } else {
                    DocumentFile.fromTreeUri(context, dirUri)
                }
                if (treeDoc == null || !treeDoc.exists()) {
                    statuses.add(RomDirectoryScanStatus(dirUri, System.currentTimeMillis(), RomDirectoryScanStatus.ScanResult.NOT_SCANNED))
                    continue
                }
                statuses.add(RomDirectoryScanStatus(dirUri, System.currentTimeMillis(), RomDirectoryScanStatus.ScanResult.UPDATED))
                collectSaturnDiscs(treeDoc, dirUri, existingByUri, discovered)
            }

            // Preserve any custom-opened single ROMs that aren't in a scan dir
            val discoveredUris = discovered.map { it.uri.toString() }.toSet()
            val singleOpened = roms.filter { it.parentTreeUri == null && it.uri.toString() !in discoveredUris }
            roms.clear()
            roms.addAll(discovered + singleOpened)
            romsState.value = roms.toList()
            directoryScanStatuses.value = statuses
            saveRomData()
        } finally {
            scanningStatus.value = RomScanningStatus.NOT_SCANNING
        }
    }

    private fun collectSaturnDiscs(
        dir: DocumentFile,
        rootTreeUri: Uri,
        existingByUri: Map<String, Rom>,
        out: MutableList<Rom>,
    ) {
        val children = dir.listFiles()
        // If directory contains .m3u, track cues/chds referenced inside? Keep both .m3u and single-disc files cleanly;
        // .bin/.img/.raw/.wav files are tracks referenced by .cue/.ccd/.mds so never add them directly.
        val hasCueOrMdsInDir = children.any {
            val ext = it.name?.substringAfterLast('.', "")?.lowercase()
            ext in setOf("cue", "ccd", "mds")
        }

        for (child in children) {
            if (child.isDirectory) {
                collectSaturnDiscs(child, rootTreeUri, existingByUri, out)
                continue
            }
            val name = child.name ?: continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in SaturnDiscFormats.ALL_SUPPORTED_EXTENSIONS) continue
            // If an .iso is actually just paired with a .cue in the same folder, prefer the .cue
            if (ext == "iso" && hasCueOrMdsInDir) continue

            val existing = existingByUri[child.uri.toString()]
            if (existing != null) {
                out.add(existing)
                continue
            }
            val processor = romFileProcessorFactory.getRomFileProcessorForFileExtension(ext) ?: continue
            val parsed = processor.getRomFromUri(child.uri, rootTreeUri)
            if (parsed != null) {
                out.add(parsed)
            }
        }
    }
}
