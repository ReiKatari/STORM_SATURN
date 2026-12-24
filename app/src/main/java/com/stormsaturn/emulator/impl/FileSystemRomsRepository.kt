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
import com.stormsaturn.emulator.domain.model.SaturnRegion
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
        private val COMPANION_IMAGE_EXTENSIONS = setOf("iso", "bin", "img", "mdf")
        private val DISC_SHEET_EXTENSIONS = setOf("cue", "ccd", "mds", "gdi", "m3u")
        private val GENERIC_ROM_BASENAMES = setOf(
            "disc", "disk", "game", "rom", "image", "boot", "eboot", "title", "track01", "track1",
            "cd", "cd1", "cd2", "iso",
        )
        private val GENERIC_PARENT_FOLDERS = setOf(
            "saturn", "sega saturn", "st-v", "sega st-v", "stv", "vsaturn", "v-saturn", "hisaturn", "hi-saturn",
            "emulator_games", "roms", "games", "consoles", "arcades", "handhelds",
            "primary", "download", "downloads", "cue", "chd", "iso", "gdi", "ccd", "mds", "m3u",
        )

        fun isGenericRomTitle(raw: String?): Boolean {
            val t = raw?.trim().orEmpty()
            if (t.isEmpty()) return true
            val clean = t.substringAfterLast('/').substringAfterLast('\\')
                .lowercase()
                .replace(Regex("""\.(?:cue|chd|iso|bin|img|ccd|mds|mdf|m3u|gdi|zip|7z|rar|tmd)$"""), "")
                .replace('_', ' ')
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (clean.isEmpty() || clean in GENERIC_ROM_BASENAMES) return true
            return Regex("""^(?:disc|disk|track|cd)\s*0*\d+$""").matches(clean)
        }

        private fun isGenericParentFolder(folder: String?): Boolean {
            val rawLow = folder?.trim()?.lowercase().orEmpty()
            val clean = rawLow.replace('_', ' ').replace(Regex("""\s+"""), " ").trim()
            return clean.isEmpty() || clean in GENERIC_PARENT_FOLDERS || rawLow in GENERIC_PARENT_FOLDERS
        }

        private fun extractParentFolderFromUri(uri: Uri, fileName: String): String? {
            if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                return File(uri.path!!).parentFile?.name
            }
            val decoded = runCatching { Uri.decode(uri.lastPathSegment ?: uri.toString()) }.getOrNull().orEmpty()
            val normalized = decoded.substringAfterLast(':').replace('\\', '/')
            val parts = normalized.split('/').filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val last = parts.last()
                val candidate = if (last.equals(fileName, ignoreCase = true)) parts[parts.size - 2] else parts.last()
                return candidate.takeIf { it.isNotBlank() }
            }
            return null
        }

        fun resolveGenericRomTitle(
            uri: Uri,
            fileName: String,
            candidateTitle: String?,
            parentFolderHint: String? = null,
        ): String {
            val trimmedCandidate = candidateTitle?.trim().orEmpty()
            if (!isGenericRomTitle(trimmedCandidate)) {
                return trimmedCandidate
            }
            val fromHint = parentFolderHint?.trim()?.takeIf { !isGenericParentFolder(it) }
            if (fromHint != null) return fromHint
            val fromUri = extractParentFolderFromUri(uri, fileName)?.trim()?.takeIf { !isGenericParentFolder(it) }
            if (fromUri != null) return fromUri
            if (trimmedCandidate.isNotEmpty()) return trimmedCandidate
            return fileName.substringBeforeLast('.').replace('_', ' ').replace(Regex("""\s+"""), " ").trim().ifBlank { fileName }
        }
        val AUTO_DISCOVERY_PLATFORM_DIRS = listOf(
            "/storage/emulated/0/GAMES/CONSOLES/Sega Saturn",
            "/storage/emulated/0/GAMES/ARCADES/Sega ST-V",
        )

        fun resolveMergedDirectories(userDirs: Array<Uri>): Array<Uri> {
            val merged = ArrayList<Uri>(userDirs.size + AUTO_DISCOVERY_PLATFORM_DIRS.size)
            val seenKeys = HashSet<String>(userDirs.size + AUTO_DISCOVERY_PLATFORM_DIRS.size)
            for (uri in userDirs) {
                val key = canonicalStorageKey(uri.toString())
                if (key.isNotBlank() && seenKeys.add(key)) {
                    merged.add(uri)
                }
            }
            for (path in AUTO_DISCOVERY_PLATFORM_DIRS) {
                val dir = File(path)
                val readable = runCatching {
                    dir.isDirectory && dir.canRead() && dir.listFiles() != null
                }.getOrDefault(false)
                if (readable) {
                    val uri = Uri.fromFile(dir)
                    val key = canonicalStorageKey(uri.toString())
                    if (seenKeys.add(key)) {
                        merged.add(uri)
                    }
                }
            }
            return merged.toTypedArray()
        }

        /**
         * Maps SAF `content://...externalstorage.../document/<docId>` URIs and `file://` storage
         * paths onto a single normalized canonical key (`primary:relative/path` or `<vol>:relative/path`)
         * so equivalent URIs never produce duplicate ROM entries in the library.
         */
        fun canonicalStorageKey(uriString: String): String {
            val trimmed = uriString.trim()
            if (trimmed.isEmpty()) return ""
            val lower = trimmed.lowercase()
            if (lower.startsWith("file://")) {
                val rawPath = percentDecodeUtf8(trimmed.substring(7).substringBefore('?').substringBefore('#'))
                return normalizeFilesystemPathKey(rawPath)
            }
            if (lower.startsWith("/")) {
                return normalizeFilesystemPathKey(percentDecodeUtf8(trimmed.substringBefore('?').substringBefore('#')))
            }
            if (lower.contains("com.android.externalstorage.documents")) {
                val docIdx = lower.indexOf("/document/")
                val tail = if (docIdx >= 0) {
                    trimmed.substring(docIdx + "/document/".length).substringBefore('?').substringBefore('#')
                } else {
                    val treeIdx = lower.indexOf("/tree/")
                    if (treeIdx >= 0) trimmed.substring(treeIdx + "/tree/".length).substringBefore('?').substringBefore('#') else trimmed
                }
                val decoded = percentDecodeUtf8(tail).replace('\\', '/').trim().trimEnd('/')
                val colonIdx = decoded.indexOf(':')
                if (colonIdx > 0) {
                    val vol = decoded.substring(0, colonIdx).lowercase()
                    val rel = collapseSlashes(decoded.substring(colonIdx + 1)).trimStart('/').lowercase()
                    return "$vol:$rel"
                }
                return collapseSlashes(decoded).lowercase()
            }
            return percentDecodeUtf8(trimmed).lowercase()
        }

        /**
         * Collapses duplicate ROM entries sharing the same canonical storage key (or single-opened
         * duplicates whose filename matches a scanned directory ROM), preserving playback stats,
         * favorites, custom config, and RetroAchievements hashes.
         */
        fun deduplicateRoms(input: List<Rom>): List<Rom> {
            if (input.size <= 1) return input
            val byCanonical = LinkedHashMap<String, Rom>(input.size)
            for (rom in input) {
                val key = canonicalStorageKey(rom.uri.toString())
                val existing = byCanonical[key]
                byCanonical[key] = if (existing == null) rom else mergeDuplicateRoms(existing, rom)
            }

            val scannedByName = HashMap<String, String>()
            for ((key, rom) in byCanonical) {
                if (rom.parentTreeUri != null && rom.fileName.isNotBlank()) {
                    scannedByName.putIfAbsent(rom.fileName.trim().lowercase(), key)
                }
            }

            val keysToRemove = HashSet<String>()
            for ((key, rom) in byCanonical) {
                if (rom.parentTreeUri == null && rom.fileName.isNotBlank()) {
                    val matchingKey = scannedByName[rom.fileName.trim().lowercase()]
                    if (matchingKey != null && matchingKey != key) {
                        val target = byCanonical[matchingKey]
                        if (target != null && areSameRomIdentity(target, rom)) {
                            byCanonical[matchingKey] = mergeDuplicateRoms(target, rom)
                            keysToRemove.add(key)
                        }
                    }
                }
            }
            for (k in keysToRemove) {
                byCanonical.remove(k)
            }
            return byCanonical.values.toList()
        }

        private fun areSameRomIdentity(a: Rom, b: Rom): Boolean {
            if (a.retroAchievementsHash.isNotBlank() && b.retroAchievementsHash.isNotBlank()) {
                return a.retroAchievementsHash.equals(b.retroAchievementsHash, ignoreCase = true)
            }
            if (a.productId.isNotBlank() && b.productId.isNotBlank()) {
                return a.productId.equals(b.productId, ignoreCase = true)
            }
            return a.fileName.equals(b.fileName, ignoreCase = true)
        }

        private fun mergeDuplicateRoms(a: Rom, b: Rom): Rom {
            val winner = pickPreferredDuplicate(a, b)
            val other = if (winner === a) b else a
            val mergedLastPlayed = listOfNotNull(a.lastPlayed, b.lastPlayed).maxOrNull()
            val mergedPlayTime = if (a.totalPlayTime >= b.totalPlayTime) a.totalPlayTime else b.totalPlayTime
            val defaultCfg = RomConfig.default()
            val mergedConfig = if (winner.config != defaultCfg) winner.config else other.config
            return winner.copy(
                lastPlayed = mergedLastPlayed,
                totalPlayTime = mergedPlayTime,
                isFavorite = a.isFavorite || b.isFavorite,
                retroAchievementsHash = winner.retroAchievementsHash.ifBlank { other.retroAchievementsHash },
                productId = winner.productId.ifBlank { other.productId },
                regionCode = winner.regionCode.ifBlank { other.regionCode },
                region = if (winner.region != SaturnRegion.AUTO) winner.region else other.region,
                config = mergedConfig,
                isTranslatedRus = a.isTranslatedRus || b.isTranslatedRus,
            )
        }

        private fun pickPreferredDuplicate(a: Rom, b: Rom): Rom {
            val aScore = (if (a.parentTreeUri != null) 8 else 0) +
                (if (a.retroAchievementsHash.isNotBlank()) 4 else 0) +
                (if (a.productId.isNotBlank()) 2 else 0) +
                (if (a.uri.toString().startsWith("content://", ignoreCase = true)) 1 else 0)
            val bScore = (if (b.parentTreeUri != null) 8 else 0) +
                (if (b.retroAchievementsHash.isNotBlank()) 4 else 0) +
                (if (b.productId.isNotBlank()) 2 else 0) +
                (if (b.uri.toString().startsWith("content://", ignoreCase = true)) 1 else 0)
            return if (bScore > aScore) b else a
        }

        internal fun belongsToUnreachableFolder(rom: Rom, unreachableDirs: List<Uri>): Boolean {
            if (unreachableDirs.isEmpty()) return false
            val romParent = rom.parentTreeUri
            val romPath = if (rom.uri.scheme.equals("file", ignoreCase = true)) rom.uri.path else null
            for (dirUri in unreachableDirs) {
                if (romParent != null) {
                    if (romParent == dirUri) return true
                    val pKey = canonicalStorageKey(romParent.toString())
                    val dKey = canonicalStorageKey(dirUri.toString())
                    if (pKey.isNotBlank() && pKey == dKey) return true
                }
                if (dirUri.scheme.equals("file", ignoreCase = true) && !dirUri.path.isNullOrBlank() && !romPath.isNullOrBlank()) {
                    val normDir = dirUri.path!!.trimEnd('/') + "/"
                    if (romPath.startsWith(normDir, ignoreCase = true)) return true
                }
            }
            return false
        }

        private fun normalizeFilesystemPathKey(rawPath: String): String {
            val clean = collapseSlashes(rawPath.replace('\\', '/')).trimEnd('/')
            val lower = clean.lowercase()
            return when {
                lower.startsWith("/storage/emulated/0/") -> "primary:${lower.removePrefix("/storage/emulated/0/")}"
                lower == "/storage/emulated/0" -> "primary:"
                lower.startsWith("/sdcard/") -> "primary:${lower.removePrefix("/sdcard/")}"
                lower == "/sdcard" -> "primary:"
                lower.startsWith("/mnt/sdcard/") -> "primary:${lower.removePrefix("/mnt/sdcard/")}"
                lower.startsWith("/storage/") -> {
                    val rest = lower.removePrefix("/storage/")
                    val slash = rest.indexOf('/')
                    if (slash > 0) "${rest.substring(0, slash)}:${rest.substring(slash + 1)}" else "$rest:"
                }
                else -> lower
            }
        }

        private fun collapseSlashes(path: String): String {
            val sb = StringBuilder(path.length)
            var prevSlash = false
            for (ch in path) {
                if (ch == '/') {
                    if (!prevSlash) sb.append(ch)
                    prevSlash = true
                } else {
                    sb.append(ch)
                    prevSlash = false
                }
            }
            return sb.toString()
        }

        private fun percentDecodeUtf8(raw: String): String {
            if ('%' !in raw) return raw
            val bytes = ArrayList<Byte>(raw.length)
            var i = 0
            val out = StringBuilder(raw.length)
            while (i < raw.length) {
                val ch = raw[i]
                if (ch == '%' && i + 2 < raw.length) {
                    val hex = raw.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        bytes.add(hex.toByte())
                        i += 3
                        continue
                    }
                }
                if (bytes.isNotEmpty()) {
                    out.append(bytes.toByteArray().toString(Charsets.UTF_8))
                    bytes.clear()
                }
                out.append(ch)
                i++
            }
            if (bytes.isNotEmpty()) {
                out.append(bytes.toByteArray().toString(Charsets.UTF_8))
            }
            return out.toString()
        }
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
        val deduped = deduplicateRoms(loaded).map { rom ->
            if (isGenericRomTitle(rom.name)) {
                val resolved = resolveGenericRomTitle(rom.uri, rom.fileName, rom.name, null)
                if (resolved != rom.name) rom.copy(name = resolved) else rom
            } else {
                rom
            }
        }
        roms.clear()
        roms.addAll(deduped)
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
        val key = canonicalStorageKey(path)
        return roms.firstOrNull {
            it.uri.toString() == path || it.uri.path == path || canonicalStorageKey(it.uri.toString()) == key
        }
    }

    override suspend fun getRomAtUri(uri: Uri): Rom? {
        loadRomData()
        val key = canonicalStorageKey(uri.toString())
        return roms.firstOrNull { it.uri == uri || canonicalStorageKey(it.uri.toString()) == key }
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
        val targetKey = canonicalStorageKey(romUri.toString())
        roms.firstOrNull { it.uri == romUri || canonicalStorageKey(it.uri.toString()) == targetKey }
            ?.let { return@withContext it }
        val processor = romFileProcessorFactory.getRomFileProcessorForDocument(romUri) ?: return@withContext null
        val rawParsed = processor.getRomFromUri(romUri, null) ?: return@withContext null
        val resolvedTitle = resolveGenericRomTitle(romUri, rawParsed.fileName, rawParsed.name, null)
        val parsed = if (resolvedTitle != rawParsed.name) rawParsed.copy(name = resolvedTitle) else rawParsed
        val updated = deduplicateRoms(roms.toList() + parsed)
        roms.clear()
        roms.addAll(updated)
        romsState.value = roms.toList()
        saveRomData()
        updated.firstOrNull { canonicalStorageKey(it.uri.toString()) == targetKey } ?: parsed
    }

    override suspend fun invalidateCachedRom(romUri: Uri) = scanMutex.withLock {
        loadRomData()
        val targetKey = canonicalStorageKey(romUri.toString())
        val toRemove = roms.filter { it.uri == romUri || canonicalStorageKey(it.uri.toString()) == targetKey }
        if (toRemove.isNotEmpty()) {
            roms.removeAll(toRemove.toSet())
            romsState.value = roms.toList()
            saveRomData()
        }
    }

    private suspend fun scanDirectories(directories: Array<Uri>) = scanMutex.withLock {
        loadRomData()
        scanningStatus.value = RomScanningStatus.SCANNING
        try {
            val effectiveDirectories = resolveMergedDirectories(directories)
            val existingByUri = roms.associateBy { it.uri.toString() }
            val existingByCanonical = LinkedHashMap<String, Rom>()
            for (existing in roms) {
                val cKey = canonicalStorageKey(existing.uri.toString())
                existingByCanonical[cKey] = existingByCanonical[cKey]?.let { mergeDuplicateRoms(it, existing) } ?: existing
            }
            val seenCanonicalKeys = HashSet<String>()
            val discovered = mutableListOf<Rom>()
            val statuses = mutableListOf<RomDirectoryScanStatus>()
            val unreachableDirs = mutableListOf<Uri>()

            for (dirUri in effectiveDirectories) {
                val treeDoc = runCatching {
                    if (dirUri.scheme == "file") {
                        dirUri.path?.let { File(it) }?.takeIf { it.isDirectory }?.let { DocumentFile.fromFile(it) }
                    } else {
                        DocumentFile.fromTreeUri(context, dirUri)
                    }
                }.getOrNull()
                val readable = treeDoc != null && runCatching { treeDoc.exists() && treeDoc.canRead() }.getOrDefault(false)
                if (!readable || treeDoc == null) {
                    unreachableDirs.add(dirUri)
                    statuses.add(RomDirectoryScanStatus(dirUri, System.currentTimeMillis(), RomDirectoryScanStatus.ScanResult.NOT_SCANNED))
                    continue
                }
                statuses.add(RomDirectoryScanStatus(dirUri, System.currentTimeMillis(), RomDirectoryScanStatus.ScanResult.UPDATED))
                collectSaturnDiscs(treeDoc, dirUri, existingByUri, existingByCanonical, seenCanonicalKeys, discovered)
            }

            // Preserve any custom-opened single ROMs and ROMs from temporarily unplugged MicroSD / USB OTG folders
            val preservedRoms = roms.filter { rom ->
                val cKey = canonicalStorageKey(rom.uri.toString())
                if (cKey in seenCanonicalKeys) return@filter false
                if (belongsToUnreachableFolder(rom, unreachableDirs)) return@filter true
                if (rom.parentTreeUri != null) return@filter false
                if (rom.uri.scheme.equals("file", ignoreCase = true)) {
                    val path = rom.uri.path
                    if (path.isNullOrBlank() || !File(path).isFile) return@filter false
                }
                true
            }
            val finalRoms = deduplicateRoms(discovered + preservedRoms)
            roms.clear()
            roms.addAll(finalRoms)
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
        existingByCanonical: Map<String, Rom>,
        seenCanonicalKeys: MutableSet<String>,
        out: MutableList<Rom>,
    ) {
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        // Hide companion binary/iso/disc tracks referenced by .cue/.ccd/.mds/.gdi/.m3u sheets (content + same-stem).
        val sheetStems = HashSet<String>()
        val referencedTrackNames = HashSet<String>()
        val cueQuotedRe = Regex("\"([^\"]+)\"")
        val cueUnquotedRe = Regex("""^\s*FILE\s+([^\s"]\S*)""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
        for (item in children) {
            if (item.isDirectory) continue
            val iName = item.name ?: continue
            val iExt = iName.substringAfterLast('.', "").lowercase()
            if (iExt !in DISC_SHEET_EXTENSIONS) continue
            val iStem = iName.substringBeforeLast('.').lowercase()
            sheetStems.add(iStem)
            if (iExt == "ccd") {
                referencedTrackNames.add("$iStem.img")
                referencedTrackNames.add("$iStem.sub")
            } else if (iExt == "mds") {
                referencedTrackNames.add("$iStem.mdf")
            } else {
                runCatching {
                    val sheetText = uriHandler.getUriInputStream(item.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    if (!sheetText.isNullOrBlank()) {
                        when (iExt) {
                            "cue" -> {
                                sheetText.lineSequence().forEach { ln ->
                                    val t = ln.trim()
                                    if (!t.startsWith("FILE", ignoreCase = true)) return@forEach
                                    val q = cueQuotedRe.find(t)?.groupValues?.getOrNull(1)
                                    val u = cueUnquotedRe.find(t)?.groupValues?.getOrNull(1)
                                    val ref = (q ?: u)?.replace('\\', '/')?.substringAfterLast('/')?.trim()?.lowercase()
                                    if (!ref.isNullOrEmpty()) referencedTrackNames.add(ref)
                                }
                            }
                            "m3u" -> {
                                sheetText.lineSequence().forEach { ln ->
                                    val t = ln.trim()
                                    if (t.isEmpty() || t.startsWith("#")) return@forEach
                                    val ref = t.replace('\\', '/').substringAfterLast('/').trim().lowercase()
                                    if (ref.isNotEmpty()) referencedTrackNames.add(ref)
                                }
                            }
                            "gdi" -> {
                                sheetText.lineSequence().drop(1).forEach { ln ->
                                    val t = ln.trim()
                                    if (t.isEmpty()) return@forEach
                                    val ref = cueQuotedRe.find(t)?.groupValues?.getOrNull(1)
                                        ?: t.split(Regex("\\s+")).getOrNull(4)
                                    val clean = ref?.replace('\\', '/')?.substringAfterLast('/')?.trim()?.lowercase()
                                    if (!clean.isNullOrEmpty()) referencedTrackNames.add(clean)
                                }
                            }
                        }
                    }
                }
            }
        }

        for (child in children) {
            if (child.isDirectory) {
                collectSaturnDiscs(child, rootTreeUri, existingByUri, existingByCanonical, seenCanonicalKeys, out)
                continue
            }
            val name = child.name ?: continue
            if (name.equals("stvbios.zip", ignoreCase = true)) continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in SaturnDiscFormats.ALL_SUPPORTED_EXTENSIONS) continue
            if (name.lowercase() in referencedTrackNames) continue
            if (ext in COMPANION_IMAGE_EXTENSIONS && name.substringBeforeLast('.').lowercase() in sheetStems) continue

            val canonicalKey = canonicalStorageKey(child.uri.toString())
            if (!seenCanonicalKeys.add(canonicalKey)) continue

            val existing = existingByUri[child.uri.toString()] ?: existingByCanonical[canonicalKey]
            if (existing != null) {
                val baseExisting = if (existing.uri != child.uri || existing.parentTreeUri == null) {
                    existing.copy(uri = child.uri, parentTreeUri = rootTreeUri)
                } else {
                    existing
                }
                val resolvedExistingTitle = resolveGenericRomTitle(child.uri, name, baseExisting.name, dir.name)
                val needsGenericTitleRefresh = isGenericRomTitle(baseExisting.name) && resolvedExistingTitle != baseExisting.name
                val parsedDiscFromName = com.stormsaturn.emulator.common.romprocessors.SaturnRomFileProcessor.extractDiscInfoFromText(name)
                val needsDiscRefresh = parsedDiscFromName != null && (baseExisting.discCount <= 1 || baseExisting.discNumber != parsedDiscFromName.first)
                if (baseExisting.retroAchievementsHash.isBlank() || baseExisting.productId.isBlank() || baseExisting.regionCode.isBlank() || needsDiscRefresh || needsGenericTitleRefresh) {
                    val processor = romFileProcessorFactory.getRomFileProcessorForFileExtension(ext)
                    val refreshed = processor?.getRomFromUri(child.uri, rootTreeUri)
                    if (refreshed != null) {
                        val finalTitle = resolveGenericRomTitle(
                            child.uri,
                            name,
                            if (isGenericRomTitle(baseExisting.name)) refreshed.name else baseExisting.name,
                            dir.name,
                        )
                        out.add(
                            baseExisting.copy(
                                name = finalTitle,
                                retroAchievementsHash = baseExisting.retroAchievementsHash.ifBlank { refreshed.retroAchievementsHash },
                                productId = baseExisting.productId.ifBlank { refreshed.productId },
                                regionCode = baseExisting.regionCode.ifBlank { refreshed.regionCode },
                                region = if (baseExisting.region == SaturnRegion.AUTO) refreshed.region else baseExisting.region,
                                discNumber = if (baseExisting.discNumber <= 1 && refreshed.discNumber > 1) refreshed.discNumber else (parsedDiscFromName?.first ?: baseExisting.discNumber),
                                discCount = maxOf(baseExisting.discCount, refreshed.discCount, parsedDiscFromName?.second ?: 1),
                            )
                        )
                        continue
                    } else if (parsedDiscFromName != null || needsGenericTitleRefresh) {
                        out.add(
                            baseExisting.copy(
                                name = resolvedExistingTitle,
                                discNumber = if (baseExisting.discNumber <= 1) (parsedDiscFromName?.first ?: baseExisting.discNumber) else baseExisting.discNumber,
                                discCount = maxOf(baseExisting.discCount, parsedDiscFromName?.second ?: baseExisting.discCount),
                            )
                        )
                        continue
                    }
                }
                out.add(if (resolvedExistingTitle != baseExisting.name) baseExisting.copy(name = resolvedExistingTitle) else baseExisting)
                continue
            }
            val processor = romFileProcessorFactory.getRomFileProcessorForFileExtension(ext) ?: continue
            val parsed = processor.getRomFromUri(child.uri, rootTreeUri)
            if (parsed != null) {
                val resolvedTitle = resolveGenericRomTitle(child.uri, name, parsed.name, dir.name)
                out.add(if (resolvedTitle != parsed.name) parsed.copy(name = resolvedTitle) else parsed)
            }
        }
    }
}
