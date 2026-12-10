package com.stormsaturn.emulator.ui.romlist.boxart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.sgw.SgwApiClient
import com.stormsaturn.emulator.sgw.SgwSmartDns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.text.Normalizer
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BoxArtRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    companion object {
        private const val TAG = "BoxArtRepository"
        private const val BASE_URL_JSDELIVR_BOXARTS =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/Sega_-_Saturn@master/Named_Boxarts/"
        private const val BASE_URL_FASTLY_BOXARTS =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/Sega_-_Saturn@master/Named_Boxarts/"
        private const val BASE_URL_SATURN_BOXARTS =
            "https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Boxarts/"
        private const val BASE_URL_SATURN_GITHUB_BOXARTS =
            "https://raw.githubusercontent.com/libretro-thumbnails/Sega_-_Saturn/master/Named_Boxarts/"

        private const val BASE_URL_JSDELIVR_TITLES =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/Sega_-_Saturn@master/Named_Titles/"
        private const val BASE_URL_FASTLY_TITLES =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/Sega_-_Saturn@master/Named_Titles/"
        private const val BASE_URL_SATURN_TITLES =
            "https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Titles/"
        private const val BASE_URL_SATURN_GITHUB_TITLES =
            "https://raw.githubusercontent.com/libretro-thumbnails/Sega_-_Saturn/master/Named_Titles/"

        private const val BASE_URL_JSDELIVR_SNAPS =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/Sega_-_Saturn@master/Named_Snaps/"
        private const val BASE_URL_FASTLY_SNAPS =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/Sega_-_Saturn@master/Named_Snaps/"
        private const val BASE_URL_SATURN_SNAPS =
            "https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Snaps/"
        private const val BASE_URL_SATURN_GITHUB_SNAPS =
            "https://raw.githubusercontent.com/libretro-thumbnails/Sega_-_Saturn/master/Named_Snaps/"

        private const val BASE_URL_MAME_JSDELIVR_BOXARTS =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/MAME@master/Named_Boxarts/"
        private const val BASE_URL_MAME_FASTLY_BOXARTS =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/MAME@master/Named_Boxarts/"
        private const val BASE_URL_MAME_BOXARTS =
            "https://thumbnails.libretro.com/MAME/Named_Boxarts/"
        private const val BASE_URL_MAME_GITHUB_BOXARTS =
            "https://raw.githubusercontent.com/libretro-thumbnails/MAME/master/Named_Boxarts/"

        private const val BASE_URL_MAME_JSDELIVR_TITLES =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/MAME@master/Named_Titles/"
        private const val BASE_URL_MAME_FASTLY_TITLES =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/MAME@master/Named_Titles/"
        private const val BASE_URL_MAME_TITLES =
            "https://thumbnails.libretro.com/MAME/Named_Titles/"
        private const val BASE_URL_MAME_GITHUB_TITLES =
            "https://raw.githubusercontent.com/libretro-thumbnails/MAME/master/Named_Titles/"

        private const val BASE_URL_MAME_JSDELIVR_SNAPS =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/MAME@master/Named_Snaps/"
        private const val BASE_URL_MAME_FASTLY_SNAPS =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/MAME@master/Named_Snaps/"
        private const val BASE_URL_MAME_SNAPS =
            "https://thumbnails.libretro.com/MAME/Named_Snaps/"
        private const val BASE_URL_MAME_GITHUB_SNAPS =
            "https://raw.githubusercontent.com/libretro-thumbnails/MAME/master/Named_Snaps/"

        private const val BASE_URL_FBNEO_JSDELIVR_BOXARTS =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/FBNeo_-_Arcade_Games@master/Named_Boxarts/"
        private const val BASE_URL_FBNEO_FASTLY_BOXARTS =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/FBNeo_-_Arcade_Games@master/Named_Boxarts/"
        private const val BASE_URL_FBNEO_BOXARTS =
            "https://thumbnails.libretro.com/FBNeo%20-%20Arcade%20Games/Named_Boxarts/"
        private const val BASE_URL_FBNEO_GITHUB_BOXARTS =
            "https://raw.githubusercontent.com/libretro-thumbnails/FBNeo_-_Arcade_Games/master/Named_Boxarts/"

        private const val BASE_URL_FBNEO_JSDELIVR_TITLES =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/FBNeo_-_Arcade_Games@master/Named_Titles/"
        private const val BASE_URL_FBNEO_FASTLY_TITLES =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/FBNeo_-_Arcade_Games@master/Named_Titles/"
        private const val BASE_URL_FBNEO_TITLES =
            "https://thumbnails.libretro.com/FBNeo%20-%20Arcade%20Games/Named_Titles/"
        private const val BASE_URL_FBNEO_GITHUB_TITLES =
            "https://raw.githubusercontent.com/libretro-thumbnails/FBNeo_-_Arcade_Games/master/Named_Titles/"

        private const val BASE_URL_FBNEO_JSDELIVR_SNAPS =
            "https://cdn.jsdelivr.net/gh/libretro-thumbnails/FBNeo_-_Arcade_Games@master/Named_Snaps/"
        private const val BASE_URL_FBNEO_FASTLY_SNAPS =
            "https://fastly.jsdelivr.net/gh/libretro-thumbnails/FBNeo_-_Arcade_Games@master/Named_Snaps/"
        private const val BASE_URL_FBNEO_SNAPS =
            "https://thumbnails.libretro.com/FBNeo%20-%20Arcade%20Games/Named_Snaps/"
        private const val BASE_URL_FBNEO_GITHUB_SNAPS =
            "https://raw.githubusercontent.com/libretro-thumbnails/FBNeo_-_Arcade_Games/master/Named_Snaps/"

        private const val GITHUB_TREE_URL_SATURN =
            "https://api.github.com/repos/libretro-thumbnails/Sega_-_Saturn/git/trees/master?recursive=1"
        private const val GITHUB_TREE_URL_MAME =
            "https://api.github.com/repos/libretro-thumbnails/MAME/git/trees/master?recursive=1"
        private const val GITHUB_TREE_URL_FBNEO =
            "https://api.github.com/repos/libretro-thumbnails/FBNeo_-_Arcade_Games/git/trees/master?recursive=1"
        private const val INDEX_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
        private const val NO_MATCH = "-"
        private const val INDEX_RETRY_BACKOFF_MS = 10L * 60 * 1000
        private const val COVER_USER_AGENT = "STORM_SATURN/2.1.1"

        private val STV_SHORTNAME_ALIASES = mapOf(
            "colmns97" to "Columns '97",
            "puyosun" to "Puyo Puyo Sun",
            "diehard" to "Die Hard Arcade",
            "dnmtdeka" to "Dynamite Deka",
            "shienryu" to "Shienryu",
            "cotton2" to "Cotton 2",
            "cottonbm" to "Cotton Boomerang",
            "bakubaku" to "Baku Baku Animal",
            "vfremix" to "Virtua Fighter Remix",
            "vfkids" to "Virtua Fighter Kids",
            "gaxeduel" to "Golden Axe - The Duel",
            "suikoenb" to "Suiko Enbu",
            "soukyug" to "Soukyugurentai",
            "smleague" to "Super Major League",
            "winterht" to "Winter Heat",
            "hanagumi" to "Hanagumi Taisen Columns",
            "maruchan" to "Maru-Chan de Goo!",
            "groovef" to "Groove on Fight",
            "grdforce" to "Guardian Force",
            "astrass" to "Astra Superstars",
            "sandor" to "Puzzle & Action: Sand-R",
            "znpwfv" to "Zen Nippon Pro Wrestling Featuring Virtua",
            "shanhigw" to "Shanghai: The Great Wall",
            "pblbeach" to "Pebble Beach - The Great Shot",
            "decathlt" to "Decathlete",
            "othellos" to "Othello Shiyouyo",
            "rsgun" to "Radiant Silvergun",
        )

        private val PAREN_OR_BRACKET_REGEX = Regex("""[\(\[]([^\)\]]+)[\)\]]""")
        private val SERIAL_REGEX = Regex(
            """\b((?:MK|GS|T|HSS|610|810|G|P)-[A-Z0-9]{2,6}(?:-[A-Z0-9]{1,3})?)\b""",
            RegexOption.IGNORE_CASE,
        )
        private val CRC8_REGEX = Regex("""\b([0-9A-Fa-f]{8})\b""")
        private val LIBRETRO_UNSAFE_CHARS_REGEX = Regex("""[&*/:?<>|\\"]""")

        /** Replaces Libretro thumbnail forbidden filename characters with '_' before URL encoding. */
        fun sanitizeLibretroThumbnailName(raw: String): String {
            return LIBRETRO_UNSAFE_CHARS_REGEX.replace(raw.trim(), "_")
        }

        /** Sanitizes a Libretro thumbnail title and percent-encodes it for CDN/thumbnails.libretro.com paths. */
        fun encodeLibretroThumbnailTitle(raw: String): String {
            val san = sanitizeLibretroThumbnailName(raw)
            if (san.isEmpty()) return ""
            return Uri.encode(san).replace("+", "%20")
        }

        /** Builds direct Libretro thumbnail URLs (MAME + FBNeo for Sega ST-V, Sega - Saturn fallback) with sanitized titles. */
        fun buildDirectLibretroThumbnailUrls(
            titleCandidates: List<String>,
            isStv: Boolean = false,
            preferredRegions: Set<String> = emptySet(),
        ): List<String> {
            val expandedNames = buildList {
                for (cand in titleCandidates) {
                    val trimmed = cand.trim()
                    if (trimmed.isBlank()) continue
                    STV_SHORTNAME_ALIASES[trimmed.lowercase(Locale.ROOT)]?.let { add(it) }
                    add(trimmed)
                }
            }.distinct()
            if (expandedNames.isEmpty()) return emptyList()

            val regionOrder = when {
                "US" in preferredRegions -> listOf("(USA)", "(USA, Europe)", "(World)", "(Europe)", "(Japan)")
                "EU" in preferredRegions -> listOf("(Europe)", "(USA, Europe)", "(World)", "(USA)", "(Japan)")
                "JP" in preferredRegions -> listOf("(Japan)", "(Japan, USA)", "(World)", "(USA)", "(Europe)")
                else -> listOf("(USA)", "(Europe)", "(World)", "(Japan)")
            }

            val out = LinkedHashSet<String>()
            if (isStv) {
                val arcadeBases = listOf(
                    BASE_URL_MAME_JSDELIVR_BOXARTS,
                    BASE_URL_MAME_BOXARTS,
                    BASE_URL_FBNEO_JSDELIVR_BOXARTS,
                    BASE_URL_FBNEO_BOXARTS,
                    BASE_URL_MAME_JSDELIVR_TITLES,
                    BASE_URL_MAME_TITLES,
                    BASE_URL_FBNEO_JSDELIVR_TITLES,
                    BASE_URL_FBNEO_TITLES,
                    BASE_URL_MAME_JSDELIVR_SNAPS,
                    BASE_URL_MAME_SNAPS,
                    BASE_URL_FBNEO_JSDELIVR_SNAPS,
                    BASE_URL_FBNEO_SNAPS,
                )
                for (name in expandedNames) {
                    val clean = name.replace(PAREN_OR_BRACKET_REGEX, " ").replace(Regex("""\s+"""), " ").trim()
                    val encRaw = encodeLibretroThumbnailTitle(name)
                    val encClean = encodeLibretroThumbnailTitle(clean)
                    for (base in arcadeBases) {
                        if (encRaw.isNotEmpty()) out.add("$base$encRaw.png")
                        if (encClean.isNotEmpty()) {
                            out.add("$base$encClean.png")
                            for (reg in regionOrder.take(2)) {
                                out.add("$base${encodeLibretroThumbnailTitle("$clean $reg")}.png")
                            }
                        }
                    }
                }
            }

            for (name in expandedNames) {
                val clean = name.replace(PAREN_OR_BRACKET_REGEX, " ").replace(Regex("""\s+"""), " ").trim()
                val encRaw = encodeLibretroThumbnailTitle(name)
                if (encRaw.isNotEmpty()) {
                    out.add("${BASE_URL_JSDELIVR_BOXARTS}$encRaw.png")
                    out.add("${BASE_URL_SATURN_BOXARTS}$encRaw.png")
                }
                if (clean.isNotEmpty()) {
                    for (reg in regionOrder) {
                        val encReg = encodeLibretroThumbnailTitle("$clean $reg")
                        out.add("${BASE_URL_JSDELIVR_BOXARTS}$encReg.png")
                        out.add("${BASE_URL_SATURN_BOXARTS}$encReg.png")
                    }
                    val primaryReg = encodeLibretroThumbnailTitle("$clean ${regionOrder.first()}")
                    out.add("${BASE_URL_JSDELIVR_SNAPS}$primaryReg.png")
                    out.add("${BASE_URL_SATURN_SNAPS}$primaryReg.png")
                }
            }
            return out.toList()
        }

        /** Normalizes titles for cover matching across Libretro thumbnails and SGW catalog entries. */
        fun normalizeTitle(raw: String): String {
            val noDiacritics = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            return noDiacritics
                .lowercase(Locale.ROOT)
                .replace("&", " and ")
                .replace(Regex("""['’`.,:;!?/_-]+"""), " ")
                .replace(Regex("""[^a-z0-9\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        /** Extracts ordered lookup title candidates from custom name, filename, and internal ROM title. */
        fun extractTitleCandidates(customName: String?, fileName: String, romName: String): List<String> {
            return buildList {
                fun addCleanedVariants(raw: String?) {
                    if (raw.isNullOrBlank()) return
                    add(raw)
                    val noBrackets = raw.replace(PAREN_OR_BRACKET_REGEX, " ")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                    if (noBrackets.isNotBlank()) add(noBrackets)
                    val beforeDash = noBrackets
                        .replace(Regex("""\s+(?:v|ver|version)?\s*\d+(?:\.\d+)*.*$""", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("""\s+(?:disc|cd)\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("""\s*[-\u2013\u2014]\s*(?:rus|eng|jap|jp|us|eu|mod|hack|rev|trans).*$""", RegexOption.IGNORE_CASE), "")
                        .trim()
                    if (beforeDash.length >= 2) add(beforeDash)
                }
                addCleanedVariants(customName)
                val stem = fileName.substringBeforeLast('.')
                STV_SHORTNAME_ALIASES[stem.lowercase(Locale.ROOT)]?.let { addCleanedVariants(it) }
                addCleanedVariants(stem)
                STV_SHORTNAME_ALIASES[romName.trim().lowercase(Locale.ROOT)]?.let { addCleanedVariants(it) }
                addCleanedVariants(romName)
            }.distinct()
        }

        /** Extracts compact Saturn serial code (e.g. T1507G) and 8-hex CRC from metadata/filenames. */
        fun extractSaturnSerialAndCrc(vararg texts: String): Pair<String, String> {
            var serial = ""
            var crc = ""
            for (text in texts) {
                if (text.isBlank()) continue
                if (serial.isEmpty()) {
                    val m = SERIAL_REGEX.find(text)
                    if (m != null) {
                        serial = m.groupValues[1].replace("-", "").replace(" ", "").uppercase(Locale.ROOT)
                    }
                }
                if (crc.isEmpty()) {
                    for (m in CRC8_REGEX.findAll(text)) {
                        val candidate = m.groupValues[1].uppercase(Locale.ROOT)
                        if (candidate != "00000000") {
                            crc = candidate
                            if (candidate.any { it in 'A'..'F' }) break
                        }
                    }
                }
                if (serial.isNotEmpty() && crc.isNotEmpty()) break
            }
            return serial to crc
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheDir: File
        get() = File(context.filesDir, "covers/boxart").apply { mkdirs() }
    private val indexFile: File
        get() = File(cacheDir, "saturn_boxarts_index_v4.txt")
    private val matchesFile: File
        get() = File(cacheDir, "saturn_matches_v3.json")
    private val sgwWinnersFile: File
        get() {
            val internal = File(cacheDir, "sgw_cover_winners_v1.json")
            if (!internal.isFile) {
                runCatching {
                    val legacy = File(StormSaturnApplication.resolveSaturnRootDir(context), "covers/boxart/sgw_cover_winners_v1.json")
                    if (legacy.isFile && legacy.length() > 0L) {
                        legacy.copyTo(internal, overwrite = true)
                    }
                }
            }
            return internal
        }

    private val mutex = Mutex()
    private val memoryCache = ConcurrentHashMap<String, String>()
    private val sgwWinners = ConcurrentHashMap<String, String>()
    private val sgwWinnersLock = Any()
    private val sgwCatalogLoaded = AtomicBoolean(false)
    private val sgwCatalogFetchAttempted = AtomicBoolean(false)
    private val sgwCatalogBySerial = ConcurrentHashMap<String, String>()
    private val sgwCatalogByCrc = ConcurrentHashMap<String, String>()
    private val sgwCatalogByTitle = ConcurrentHashMap<String, String>()
    private val failedCoverUrls = Collections.synchronizedSet(HashSet<String>())
    private val indexLock = Any()
    @Volatile private var indexEntries: List<IndexEntry>? = null
    private val exactIndexMap = HashMap<String, MutableList<IndexEntry>>()
    private val indexDownloadInFlight = AtomicBoolean(false)
    @Volatile private var lastIndexDownloadFailure = 0L
    private var isMatchesLoaded = false
    @Volatile private var isDirty = false
    private val dirtyVersion = AtomicLong(0L)
    private val persistQueued = AtomicBoolean(false)
    private val _indexReady = MutableStateFlow(false)
    val indexReady: StateFlow<Boolean> = _indexReady.asStateFlow()
    private val coverFetchSemaphore = Semaphore(6)
    private val httpClient by lazy {
        SgwSmartDns.createFastHttpClient(
            connectTimeoutSec = 10L,
            readTimeoutSec = 45L,
            writeTimeoutSec = 15L,
            callTimeoutSec = 60L,
            maxRequestsPerHost = 6,
        )
    }

    private fun executeWithRetry(request: Request, maxAttempts: Int = 3): Response? {
        for (attempt in 1..maxAttempts) {
            try {
                val resp = httpClient.newCall(request).execute()
                val code = resp.code
                if (resp.isSuccessful) {
                    return resp
                }
                val transient = code == 429 || code == 500 || code == 502 || code == 503 || code == 504
                resp.close()
                if (!transient || attempt == maxAttempts) {
                    return null
                }
            } catch (_: IOException) {
                if (attempt == maxAttempts) return null
            }
            runCatching { Thread.sleep(150L * attempt) }
        }
        return null
    }

    sealed class BoxArtLookupResult {
        data class Found(val url: String) : BoxArtLookupResult()
        object IndexPending : BoxArtLookupResult()
        object NotFound : BoxArtLookupResult()
    }

    private val _coverUpdates = MutableSharedFlow<Pair<String, String?>>(extraBufferCapacity = 32)
    val coverUpdates: SharedFlow<Pair<String, String?>> = _coverUpdates.asSharedFlow()

    private data class IndexEntry(
        val fullUrl: String,
        val alternateUrl: String?,
        val normalized: String,
        val tokens: Set<String>,
        val regionTags: Set<String>,
        val isBoxArt: Boolean,
        val isMame: Boolean = false,
    )

    init {
        scope.launch {
            loadMatches()
            loadSgwWinners()
            ensureSgwCatalogCoversLoaded()
            loadIndex()
        }
    }

    fun getSanitizedCoverKey(rom: Rom): String {
        val base = rom.fileName.substringBeforeLast('.').ifBlank { rom.name }.ifBlank { "game" }
        return base.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    }

    private fun isDirectoryWritable(dir: File): Boolean = runCatching {
        if (!dir.exists() && !dir.mkdirs()) return@runCatching false
        val probe = File(dir, ".write_probe_${System.nanoTime()}")
        probe.writeText("1")
        probe.delete()
        true
    }.getOrDefault(false)

    private fun resolveWritableCoversDir(): File {
        val primaryDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "covers")
        if (isDirectoryWritable(primaryDir)) return primaryDir
        return File(context.filesDir, "custom_covers").apply { mkdirs() }
    }

    fun getCustomCoverFile(rom: Rom): File? {
        val key = getSanitizedCoverKey(rom)
        val primaryDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "covers")
        val fallbackDir = File(context.filesDir, "custom_covers")
        val extensions = listOf("png", "jpg", "jpeg", "webp")
        for (ext in extensions) {
            val f = File(primaryDir, "$key.$ext")
            if (f.isFile && f.length() > 0) return f
        }
        for (ext in extensions) {
            val f = File(fallbackDir, "$key.$ext")
            if (f.isFile && f.length() > 0) return f
        }
        return null
    }

    fun hasCustomCover(rom: Rom): Boolean = getCustomCoverFile(rom) != null

    suspend fun saveCustomCover(context: Context, rom: Rom, sourceUri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@withContext false
            if (options.outWidth <= 0 || options.outHeight <= 0) return@withContext false

            var inSampleSize = 1
            val maxDimension = 1024
            while (options.outWidth / inSampleSize > maxDimension * 2 || options.outHeight / inSampleSize > maxDimension * 2) {
                inSampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = context.contentResolver.openInputStream(sourceUri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOptions)
            } ?: return@withContext false

            val scaledBitmap = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
                val ratio = minOf(maxDimension.toFloat() / bitmap.width, maxDimension.toFloat() / bitmap.height)
                val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, targetW, targetH, true).also {
                    if (it != bitmap) bitmap.recycle()
                }
            } else {
                bitmap
            }

            val key = getSanitizedCoverKey(rom)
            val targetDir = resolveWritableCoversDir()
            val targetFile = File(targetDir, "$key.png")
            FileOutputStream(targetFile).use { out ->
                scaledBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            scaledBitmap.recycle()

            loadMatches()
            val cacheBustUrl = "file://${targetFile.absolutePath}?t=${targetFile.lastModified()}"
            val romKey = rom.uri.toString()
            memoryCache[romKey] = cacheBustUrl
            schedulePersistMatches()
            _coverUpdates.emit(romKey to cacheBustUrl)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to save custom cover for ${rom.name}", e)
            false
        }
    }

    suspend fun clearCustomCover(context: Context, rom: Rom): Boolean = withContext(Dispatchers.IO) {
        try {
            val key = getSanitizedCoverKey(rom)
            val primaryDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "covers")
            val fallbackDir = File(context.filesDir, "custom_covers")
            listOf("png", "jpg", "jpeg", "webp").forEach { ext ->
                File(primaryDir, "$key.$ext").takeIf { it.exists() }?.delete()
                File(fallbackDir, "$key.$ext").takeIf { it.exists() }?.delete()
            }
            loadMatches()
            val romKey = rom.uri.toString()
            memoryCache.remove(romKey)
            schedulePersistMatches()
            val fallbackUrl = getBoxArtUrl(rom)
            _coverUpdates.emit(romKey to fallbackUrl)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to clear custom cover for ${rom.name}", e)
            false
        }
    }

    suspend fun migrateCover(oldRom: Rom, newUri: Uri, newFileName: String) = withContext(Dispatchers.IO) {
        runCatching {
            val oldCustom = getCustomCoverFile(oldRom)
            if (oldCustom != null && oldCustom.isFile) {
                val newKey = newFileName.substringBeforeLast('.').ifBlank { oldRom.name }
                    .replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
                val ext = oldCustom.extension.ifBlank { "png" }
                val targetFile = File(oldCustom.parentFile, "$newKey.$ext")
                if (targetFile.absolutePath != oldCustom.absolutePath) {
                    oldCustom.copyTo(targetFile, overwrite = true)
                }
                val cacheBust = "file://${targetFile.absolutePath}?t=${targetFile.lastModified()}"
                memoryCache[newUri.toString()] = cacheBust
                schedulePersistMatches()
                _coverUpdates.emit(newUri.toString() to cacheBust)
                return@runCatching
            }
            loadMatches()
            val oldCached = memoryCache[oldRom.uri.toString()]
            if (!oldCached.isNullOrBlank() && oldCached != NO_MATCH) {
                memoryCache[newUri.toString()] = oldCached
                schedulePersistMatches()
                _coverUpdates.emit(newUri.toString() to oldCached)
            }
        }
    }

    suspend fun getBoxArtUrl(rom: Rom): String? = when (val result = lookupBoxArt(rom)) {
        is BoxArtLookupResult.Found -> result.url
        BoxArtLookupResult.IndexPending, BoxArtLookupResult.NotFound -> null
    }

    suspend fun lookupBoxArt(rom: Rom): BoxArtLookupResult = withContext(Dispatchers.IO) {
        val key = rom.uri.toString()
        val customCover = getCustomCoverFile(rom)
        if (customCover != null && customCover.exists() && customCover.length() > 0) {
            val customUrl = "file://${customCover.absolutePath}?t=${customCover.lastModified()}"
            memoryCache[key] = customUrl
            return@withContext BoxArtLookupResult.Found(customUrl)
        }

        val sgwFallback = findSgwWinnerForRom(rom) ?: findSgwCatalogCoverForRom(rom)
        val sgwReady = sgwCatalogLoaded.get()
        val cached = memoryCache[key]
        if (cached != null) {
            if (cached == NO_MATCH) {
                if (sgwFallback != null) {
                    memoryCache[key] = sgwFallback
                    schedulePersistMatches()
                    return@withContext BoxArtLookupResult.Found(sgwFallback)
                }
                if (!sgwReady) {
                    memoryCache.remove(key, NO_MATCH)
                } else {
                    return@withContext BoxArtLookupResult.NotFound
                }
            } else {
                return@withContext BoxArtLookupResult.Found(encodeUrlSpaces(cached))
            }
        }

        if (!isMatchesLoaded) {
            loadMatches()
            memoryCache[key]?.let {
                if (it == NO_MATCH) {
                    if (sgwFallback != null) {
                        memoryCache[key] = sgwFallback
                        schedulePersistMatches()
                        return@withContext BoxArtLookupResult.Found(sgwFallback)
                    }
                    if (!sgwReady) {
                        memoryCache.remove(key, NO_MATCH)
                    } else {
                        return@withContext BoxArtLookupResult.NotFound
                    }
                } else {
                    return@withContext BoxArtLookupResult.Found(encodeUrlSpaces(it))
                }
            }
        }

        val entries = indexEntries ?: loadIndex()
        if (entries == null) {
            return@withContext sgwFallback?.let(BoxArtLookupResult::Found) ?: BoxArtLookupResult.IndexPending
        }

        val candidates = extractTitleCandidates(rom.config.customName, rom.fileName, rom.name)
        val preferArcade = isStvRom(rom)
        val preferredRegions = extractRomPreferredRegions(rom)
        val match = findBestMatch(candidates, preferredRegions, entries, preferMame = preferArcade)
        val directFallback = if (match == null && sgwFallback == null) {
            buildDirectLibretroThumbnailUrls(candidates, isStv = preferArcade, preferredRegions = preferredRegions)
                .firstOrNull { !isCoverUrlFailed(it) }
        } else {
            null
        }
        val resolvedUrl = match?.fullUrl?.let(::encodeUrlSpaces) ?: sgwFallback ?: directFallback
        if (entries.size < 200 || (resolvedUrl == null && !sgwCatalogLoaded.get())) {
            return@withContext resolvedUrl?.let(BoxArtLookupResult::Found) ?: BoxArtLookupResult.IndexPending
        }
        val matchValue = resolvedUrl ?: NO_MATCH
        memoryCache[key] = matchValue
        schedulePersistMatches()
        if (matchValue == NO_MATCH) BoxArtLookupResult.NotFound else BoxArtLookupResult.Found(matchValue)
    }

    private fun isStvRom(rom: Rom): Boolean {
        if (rom.config.consoleModel == SaturnConsoleSystem.SEGA_STV) return true
        if (rom.format.equals("STV", ignoreCase = true) || rom.format.equals("ST-V", ignoreCase = true)) return true
        if (rom.developerName.contains("ST-V", ignoreCase = true) || rom.developerName.contains("TITAN", ignoreCase = true)) return true
        if (rom.productId.startsWith("STV", ignoreCase = true)) return true
        val stem = rom.fileName.substringBeforeLast('.').trim().lowercase(Locale.ROOT)
        if (STV_SHORTNAME_ALIASES.containsKey(stem) || STV_SHORTNAME_ALIASES.containsKey(rom.name.trim().lowercase(Locale.ROOT))) {
            return true
        }
        val uriHint = runCatching { Uri.decode(rom.uri.toString()) }.getOrDefault("")
        val combined = "${rom.fileName} ${rom.name} $uriHint"
        return combined.contains("ST-V", ignoreCase = true) || combined.contains("STV", ignoreCase = true)
    }

    fun findSgwFallbackCover(rom: Rom): String? {
        return findSgwWinnerForRom(rom) ?: findSgwCatalogCoverForRom(rom)
    }

    fun getAlternateCoverUrls(url: String, rom: Rom? = null): List<String> {
        val base = getAlternateCoverUrlsCore(url)
        if (rom == null) return base
        val out = LinkedHashSet<String>(base)
        findSgwFallbackCover(rom)?.let { sgwUrl ->
            if (!sgwUrl.equals(url, ignoreCase = true)) {
                out.add(sgwUrl)
                out.addAll(getAlternateCoverUrlsCore(sgwUrl))
            }
        }
        return out.toList()
    }

    private fun getAlternateCoverUrlsCore(url: String): List<String> {
        val trimmed = encodeUrlSpaces(url)
        if (trimmed.isBlank() || trimmed.startsWith("file://", ignoreCase = true)) return emptyList()

        // SGW explicit cover host mirrors (stormgamesworld.ru <-> storm-games.world)
        for (host in SgwApiClient.PRIMARY_HOSTS) {
            val hostNoProto = host.removePrefix("https://").removePrefix("http://")
            if (trimmed.contains(hostNoProto, ignoreCase = true)) {
                return SgwApiClient.PRIMARY_HOSTS
                    .mapNotNull { mirror ->
                        if (mirror.equals(host, ignoreCase = true)) null
                        else trimmed.replace(host, mirror, ignoreCase = true)
                    }
                    .distinct()
            }
        }

        // Libretro CDN fallback chain: cdn.jsdelivr.net -> fastly.jsdelivr.net -> thumbnails.libretro.com -> raw.githubusercontent.com
        val boxPrefixes = listOf(
            BASE_URL_SATURN_GITHUB_BOXARTS,
            BASE_URL_SATURN_BOXARTS,
            BASE_URL_JSDELIVR_BOXARTS,
            BASE_URL_FASTLY_BOXARTS,
        )
        val titlePrefixes = listOf(
            BASE_URL_SATURN_GITHUB_TITLES,
            BASE_URL_SATURN_TITLES,
            BASE_URL_JSDELIVR_TITLES,
            BASE_URL_FASTLY_TITLES,
        )
        val snapPrefixes = listOf(
            BASE_URL_SATURN_GITHUB_SNAPS,
            BASE_URL_SATURN_SNAPS,
            BASE_URL_JSDELIVR_SNAPS,
            BASE_URL_FASTLY_SNAPS,
        )

        val mameBoxPrefixes = listOf(
            BASE_URL_MAME_GITHUB_BOXARTS,
            BASE_URL_MAME_BOXARTS,
            BASE_URL_MAME_JSDELIVR_BOXARTS,
            BASE_URL_MAME_FASTLY_BOXARTS,
        )
        val mameTitlePrefixes = listOf(
            BASE_URL_MAME_GITHUB_TITLES,
            BASE_URL_MAME_TITLES,
            BASE_URL_MAME_JSDELIVR_TITLES,
            BASE_URL_MAME_FASTLY_TITLES,
        )
        val mameSnapPrefixes = listOf(
            BASE_URL_MAME_GITHUB_SNAPS,
            BASE_URL_MAME_SNAPS,
            BASE_URL_MAME_JSDELIVR_SNAPS,
            BASE_URL_MAME_FASTLY_SNAPS,
        )

        val fbneoBoxPrefixes = listOf(
            BASE_URL_FBNEO_GITHUB_BOXARTS,
            BASE_URL_FBNEO_BOXARTS,
            BASE_URL_FBNEO_JSDELIVR_BOXARTS,
            BASE_URL_FBNEO_FASTLY_BOXARTS,
        )
        val fbneoTitlePrefixes = listOf(
            BASE_URL_FBNEO_GITHUB_TITLES,
            BASE_URL_FBNEO_TITLES,
            BASE_URL_FBNEO_JSDELIVR_TITLES,
            BASE_URL_FBNEO_FASTLY_TITLES,
        )
        val fbneoSnapPrefixes = listOf(
            BASE_URL_FBNEO_GITHUB_SNAPS,
            BASE_URL_FBNEO_SNAPS,
            BASE_URL_FBNEO_JSDELIVR_SNAPS,
            BASE_URL_FBNEO_FASTLY_SNAPS,
        )

        val matchedBox = boxPrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedTitle = titlePrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedSnap = snapPrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedMameBox = mameBoxPrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedMameTitle = mameTitlePrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedMameSnap = mameSnapPrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedFbneoBox = fbneoBoxPrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedFbneoTitle = fbneoTitlePrefixes.firstOrNull { trimmed.startsWith(it) }
        val matchedFbneoSnap = fbneoSnapPrefixes.firstOrNull { trimmed.startsWith(it) }
        val (kindList, filePart) = when {
            matchedBox != null -> listOf(boxPrefixes, titlePrefixes, snapPrefixes) to trimmed.removePrefix(matchedBox)
            matchedTitle != null -> listOf(titlePrefixes, snapPrefixes, boxPrefixes) to trimmed.removePrefix(matchedTitle)
            matchedSnap != null -> listOf(snapPrefixes, titlePrefixes, boxPrefixes) to trimmed.removePrefix(matchedSnap)
            matchedMameBox != null -> listOf(mameBoxPrefixes, fbneoBoxPrefixes, mameTitlePrefixes, fbneoTitlePrefixes, mameSnapPrefixes, fbneoSnapPrefixes) to trimmed.removePrefix(matchedMameBox)
            matchedMameTitle != null -> listOf(mameTitlePrefixes, fbneoTitlePrefixes, mameSnapPrefixes, fbneoSnapPrefixes, mameBoxPrefixes, fbneoBoxPrefixes) to trimmed.removePrefix(matchedMameTitle)
            matchedMameSnap != null -> listOf(mameSnapPrefixes, fbneoSnapPrefixes, mameTitlePrefixes, fbneoTitlePrefixes, mameBoxPrefixes, fbneoBoxPrefixes) to trimmed.removePrefix(matchedMameSnap)
            matchedFbneoBox != null -> listOf(fbneoBoxPrefixes, mameBoxPrefixes, fbneoTitlePrefixes, mameTitlePrefixes, fbneoSnapPrefixes, mameSnapPrefixes) to trimmed.removePrefix(matchedFbneoBox)
            matchedFbneoTitle != null -> listOf(fbneoTitlePrefixes, mameTitlePrefixes, fbneoSnapPrefixes, mameSnapPrefixes, fbneoBoxPrefixes, mameBoxPrefixes) to trimmed.removePrefix(matchedFbneoTitle)
            matchedFbneoSnap != null -> listOf(fbneoSnapPrefixes, mameSnapPrefixes, fbneoTitlePrefixes, mameTitlePrefixes, fbneoBoxPrefixes, mameBoxPrefixes) to trimmed.removePrefix(matchedFbneoSnap)
            else -> return emptyList()
        }

        val out = LinkedHashSet<String>()
        for (group in kindList) {
            for (prefix in group) {
                val candidate = prefix + filePart
                if (candidate != trimmed) out.add(candidate)
            }
        }
        return out.toList()
    }

    fun getAlternateCoverUrl(url: String): String? = getAlternateCoverUrls(url).firstOrNull()

    suspend fun resolveCoverForStoreEntry(
        title: String,
        rawTitle: String,
        regions: List<String>,
        isStv: Boolean = false,
        codeName: String = "",
    ): String? = resolveCoverCandidatesForStoreEntry(title, rawTitle, regions, isStv, codeName).firstOrNull()

    suspend fun resolveCoverCandidatesForStoreEntry(
        title: String,
        rawTitle: String,
        regions: List<String>,
        isStv: Boolean = false,
        codeName: String = "",
    ): List<String> = withContext(Dispatchers.IO) {
        val entries = indexEntries ?: loadIndex()
        val rawCandidates = buildList {
            if (codeName.isNotBlank()) {
                STV_SHORTNAME_ALIASES[codeName.trim().lowercase(Locale.ROOT)]?.let { add(it) }
                add(codeName.trim())
            }
            if (title.isNotBlank()) add(title)
            if (rawTitle.isNotBlank() && rawTitle != title) add(rawTitle)
            listOf(title, rawTitle).forEach { raw ->
                if (raw.isBlank()) return@forEach
                val stripped = raw
                    .replace(PAREN_OR_BRACKET_REGEX, "")
                    .replace(Regex("""\s+(?:v|ver|version)?\s*\d+(?:\.\d+)+\s*$""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (stripped.length >= 2) add(stripped)
            }
        }.distinct()
        if (rawCandidates.isEmpty()) return@withContext emptyList()
        val preferredRegions = extractRegionsFromTags(regions, "$title $rawTitle")
        val match = entries?.let { findBestMatch(rawCandidates, preferredRegions, it, preferMame = isStv) }
        buildList {
            if (match != null) {
                add(match.fullUrl)
                addAll(getAlternateCoverUrls(match.fullUrl))
                match.alternateUrl?.let { add(it) }
            }
            addAll(buildDirectLibretroThumbnailUrls(rawCandidates, isStv = isStv, preferredRegions = preferredRegions))
        }
            .distinct()
            .filterNot(::isCoverUrlFailed)
    }

    fun ensureIndexLoaded() {
        if (!_indexReady.value && indexEntries == null) {
            scope.launch {
                loadIndex()
            }
        }
    }

    private fun encodeUrlSpaces(url: String): String {
        val trimmed = url.trim()
        if (trimmed.startsWith("file://", ignoreCase = true)) {
            return trimmed
        }
        return trimmed.replace(" ", "%20").replace("#", "%23")
    }

    private fun findSgwWinnerForRom(rom: Rom): String? {
        if (sgwWinners.isEmpty()) return null
        val normTitle = normalize(rom.name.substringBefore(" (").substringBefore(" [").ifBlank { rom.name })
        val normFile = normalize(rom.fileName.substringBeforeLast('.').substringBefore(" (").substringBefore(" ["))
        for ((k, rawUrl) in sgwWinners) {
            val url = encodeUrlSpaces(rawUrl)
            if (isCoverUrlFailed(url)) continue
            val normKey = normalize(k.substringBefore(" (").substringBefore(" ["))
            if (normKey.isNotBlank() && (normKey == normTitle || normKey == normFile)) {
                return url
            }
            val urlFileStem = runCatching {
                URLDecoder.decode(url.substringAfterLast('/'), "UTF-8").substringBeforeLast('.')
            }.getOrDefault("")
            val normUrl = normalize(urlFileStem)
            if (normUrl.isNotBlank() && (normUrl == normTitle || normUrl == normFile)) {
                return url
            }
        }
        return null
    }

    suspend fun saveCoverFromUrl(romUri: Uri, fileName: String, coverUrl: String): Boolean = withContext(Dispatchers.IO) {
        if (coverUrl.isBlank()) return@withContext false
        runCatching {
            val sanKey = fileName.substringBeforeLast('.').ifBlank { fileName }
                .replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "game" }
            val primaryDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "covers")
            val fallbackDir = File(context.filesDir, "custom_covers")
            val existing = listOf("png", "jpg", "jpeg", "webp")
                .flatMap { ext -> listOf(File(primaryDir, "$sanKey.$ext"), File(fallbackDir, "$sanKey.$ext")) }
                .firstOrNull { it.isFile && it.length() > 0 }
            if (existing != null) {
                val cacheBust = "file://${existing.absolutePath}?t=${existing.lastModified()}"
                loadMatches()
                val romKey = romUri.toString()
                if (memoryCache[romKey] != cacheBust) {
                    memoryCache[romKey] = cacheBust
                    schedulePersistMatches()
                    _coverUpdates.emit(romKey to cacheBust)
                }
                return@withContext true
            }

            val candidateDownloads = (listOf(encodeUrlSpaces(coverUrl)) + getAlternateCoverUrls(coverUrl)).distinct()
            coverFetchSemaphore.withPermit {
                for (targetUrl in candidateDownloads) {
                    val ext = targetUrl.substringBefore('?').substringAfterLast('.', "webp")
                        .lowercase(Locale.ROOT)
                        .takeIf { it in setOf("png", "jpg", "jpeg", "webp") } ?: "webp"
                    val req = Request.Builder().url(targetUrl).header("User-Agent", COVER_USER_AGENT).build()
                    val saved = executeWithRetry(req, maxAttempts = 2)?.use { resp ->
                        val bytes = resp.body?.bytes() ?: return@use false
                        if (bytes.size < 256) return@use false
                        val writableDir = resolveWritableCoversDir()
                        val targetFile = File(writableDir, "$sanKey.$ext")
                        FileOutputStream(targetFile).use { it.write(bytes) }
                        val cacheBust = "file://${targetFile.absolutePath}?t=${targetFile.lastModified()}"
                        loadMatches()
                        val romKey = romUri.toString()
                        memoryCache[romKey] = cacheBust
                        schedulePersistMatches()
                        _coverUpdates.emit(romKey to cacheBust)
                        true
                    } ?: false
                    if (saved) return@withPermit true
                }
                false
            }
        }.getOrDefault(false)
    }

    private fun findSgwCatalogCoverForRom(rom: Rom): String? {
        ensureSgwCatalogCoversLoaded()
        val (serialFromText, crcFromText) = extractSaturnSerialAndCrc(
            rom.productId,
            rom.fileName,
            rom.name,
            rom.retroAchievementsHash,
        )
        val serial = rom.productId.replace("-", "").replace(" ", "").uppercase(Locale.ROOT).ifBlank { serialFromText }
        if (serial.isNotEmpty()) {
            sgwCatalogBySerial[serial]?.takeUnless(::isCoverUrlFailed)?.let { return it }
        }
        if (crcFromText.isNotEmpty()) {
            sgwCatalogByCrc[crcFromText]?.takeUnless(::isCoverUrlFailed)?.let { return it }
        }
        val candidates = extractTitleCandidates(rom.config.customName, rom.fileName, rom.name)
        for (candidate in candidates) {
            val norm = normalize(candidate.substringBefore(" (").substringBefore(" [").ifBlank { candidate })
            if (norm.isNotEmpty()) {
                sgwCatalogByTitle[norm]?.takeUnless(::isCoverUrlFailed)?.let { return it }
            }
        }
        return null
    }

    private fun ensureSgwCatalogCoversLoaded() {
        if (sgwCatalogLoaded.get()) return
        synchronized(sgwWinnersLock) {
            if (sgwCatalogLoaded.get()) return
            val cacheFiles = context.cacheDir.listFiles { _, name ->
                name.startsWith("sgw_saturn_") && name.endsWith(".json")
            }?.toList().orEmpty()
            for (file in cacheFiles) {
                runCatching { indexSgwCatalogJson(file.readText()) }
            }
            if (cacheFiles.isNotEmpty()) {
                sgwCatalogLoaded.set(true)
            } else if (sgwCatalogFetchAttempted.compareAndSet(false, true)) {
                scope.launch {
                    runCatching { SgwApiClient.fetchStoreCatalog(context, forceRefresh = false) }
                        .onSuccess {
                            val freshFiles = context.cacheDir.listFiles { _, name ->
                                name.startsWith("sgw_saturn_") && name.endsWith(".json")
                            }?.toList().orEmpty()
                            synchronized(sgwWinnersLock) {
                                for (file in freshFiles) {
                                    runCatching { indexSgwCatalogJson(file.readText()) }
                                }
                                sgwCatalogLoaded.set(true)
                            }
                            if (memoryCache.entries.removeIf { it.value == NO_MATCH }) {
                                schedulePersistMatches()
                            }
                            _coverUpdates.emit("" to null)
                        }
                        .onFailure {
                            sgwCatalogFetchAttempted.set(false)
                        }
                }
            }
        }
    }

    private fun indexSgwCatalogJson(raw: String) {
        val trimmed = raw.trim()
        val arr = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val root = JSONObject(trimmed)
                root.optJSONArray("games")
                    ?: root.optJSONArray("translations")
                    ?: root.optJSONArray("translatedGames")
                    ?: root.optJSONArray("data")
                    ?: return
            }
            else -> return
        }
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            indexSingleSgwObject(obj)
            obj.optJSONObject("game")?.let { indexSingleSgwObject(it) }
        }
    }

    private fun indexSingleSgwObject(obj: JSONObject) {
        val rawCover = obj.optString("cover", "").trim()
            .ifEmpty { obj.optString("coverUrl", "").trim() }
        if (rawCover.isEmpty() || rawCover.equals("null", ignoreCase = true)) return
        val resolved = encodeUrlSpaces(SgwApiClient.resolveAbsoluteUrl(rawCover))
        val serial = obj.optString("serialId", "").replace("-", "").replace(" ", "").uppercase(Locale.ROOT)
        if (serial.isNotEmpty() && serial != "-") {
            sgwCatalogBySerial.putIfAbsent(serial, resolved)
        }
        val crc = obj.optString("crc", "").trim().uppercase(Locale.ROOT)
        if (crc.length >= 6 && crc != "-") {
            sgwCatalogByCrc.putIfAbsent(crc, resolved)
        }
        val titleFields = listOf(
            obj.optString("title", ""),
            obj.optString("correctTitle", ""),
            obj.optString("correctTitle2", ""),
            obj.optString("finalTitle", ""),
        )
        for (t in titleFields) {
            if (t.isBlank() || t.equals("null", ignoreCase = true)) continue
            val clean = normalize(t.substringBefore(" (").substringBefore(" [").ifBlank { t })
            if (clean.isNotEmpty()) {
                sgwCatalogByTitle.putIfAbsent(clean, resolved)
            }
            val (tSerial, tCrc) = extractSaturnSerialAndCrc(t)
            if (tSerial.isNotEmpty()) sgwCatalogBySerial.putIfAbsent(tSerial, resolved)
            if (tCrc.isNotEmpty()) sgwCatalogByCrc.putIfAbsent(tCrc, resolved)
        }
    }

    fun getCachedSgwCoverWinner(entryKey: String): String? {
        val url = sgwWinners[entryKey]?.let(::encodeUrlSpaces) ?: return null
        return if (isCoverUrlFailed(url)) null else url
    }

    fun recordSgwCoverWinner(entryKey: String, url: String) {
        if (url.isBlank()) return
        val normalizedUrl = encodeUrlSpaces(url)
        failedCoverUrls.remove(normalizedUrl)
        val previous = sgwWinners.put(entryKey, normalizedUrl)
        if (previous != normalizedUrl) {
            scope.launch {
                saveSgwWinners()
            }
        }
    }

    fun recordFailedCoverUrl(url: String, isPermanent: Boolean = false) {
        if (url.isBlank() || !isPermanent) return
        val isExplicitSgw = url.contains("stormgamesworld.ru", ignoreCase = true) ||
            url.contains("storm-games.world", ignoreCase = true)
        if (isExplicitSgw) return
        failedCoverUrls.add(url)
        sgwWinners.entries.removeIf { it.value == url }
    }

    fun isCoverUrlFailed(url: String): Boolean = failedCoverUrls.contains(url)

    private fun loadSgwWinners() {
        synchronized(sgwWinnersLock) {
            runCatching {
                if (sgwWinnersFile.isFile) {
                    val json = JSONObject(sgwWinnersFile.readText())
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = json.optString(k, "")
                        if (v.isNotBlank()) {
                            sgwWinners[k] = encodeUrlSpaces(v)
                        }
                    }
                }
            }
        }
    }

    private fun saveSgwWinners() {
        synchronized(sgwWinnersLock) {
            runCatching {
                sgwWinnersFile.parentFile?.mkdirs()
                val json = JSONObject()
                sgwWinners.forEach { (k, v) -> json.put(k, v) }
                val tmp = File(sgwWinnersFile.parentFile, "${sgwWinnersFile.name}.tmp")
                tmp.writeText(json.toString())
                if (!tmp.renameTo(sgwWinnersFile)) {
                    tmp.copyTo(sgwWinnersFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    suspend fun getCachedMatchForUri(uri: String): String? = withContext(Dispatchers.IO) {
        if (!isMatchesLoaded) loadMatches()
        val value = memoryCache[uri] ?: return@withContext null
        if (value == NO_MATCH) return@withContext null
        if (value.startsWith("file://", ignoreCase = true)) {
            val path = value.removePrefix("file://").substringBefore('?')
            return@withContext if (File(path).let { it.isFile && it.length() > 0 }) value else null
        }
        value
    }

    suspend fun getAllCachedMatches(): Map<String, String> = withContext(Dispatchers.IO) {
        if (!isMatchesLoaded) loadMatches()
        memoryCache.filterValues { value ->
            if (value == NO_MATCH) return@filterValues false
            if (value.startsWith("file://", ignoreCase = true)) {
                val path = value.removePrefix("file://").substringBefore('?')
                File(path).let { it.isFile && it.length() > 0 }
            } else {
                true
            }
        }
    }

    private suspend fun loadMatches() {
        if (isMatchesLoaded) return
        mutex.withLock {
            if (isMatchesLoaded) return
            runCatching {
                if (matchesFile.isFile) {
                    val json = JSONObject(matchesFile.readText())
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        memoryCache[k] = json.optString(k, NO_MATCH)
                    }
                }
            }
            isMatchesLoaded = true
        }
    }

    private fun schedulePersistMatches() {
        isDirty = true
        dirtyVersion.incrementAndGet()
        if (!persistQueued.compareAndSet(false, true)) return
        scope.launch {
            var lastWriteSucceeded = true
            try {
                while (isDirty) {
                    delay(750L)
                    val targetVersion = dirtyVersion.get()
                    val wrote = mutex.withLock {
                        runCatching {
                            matchesFile.parentFile?.mkdirs()
                            val json = JSONObject()
                            memoryCache.forEach { (k, v) -> json.put(k, v) }
                            val tmpFile = File(matchesFile.parentFile, "${matchesFile.name}.tmp")
                            tmpFile.writeText(json.toString())
                            if (!tmpFile.renameTo(matchesFile)) {
                                tmpFile.copyTo(matchesFile, overwrite = true)
                                tmpFile.delete()
                            }
                        }.isSuccess
                    }
                    if (wrote) {
                        if (dirtyVersion.get() == targetVersion) isDirty = false
                    } else {
                        lastWriteSucceeded = false
                        break
                    }
                }
            } finally {
                persistQueued.set(false)
                if (lastWriteSucceeded && isDirty) schedulePersistMatches()
            }
        }
    }

    private fun loadIndex(): List<IndexEntry>? {
        indexEntries?.let { return it }
        if (indexFile.isFile) {
            val raw = runCatching { indexFile.readText() }.getOrNull()
            if (raw != null) {
                val entries = parseIndex(raw)
                indexEntries = entries
                if (System.currentTimeMillis() - indexFile.lastModified() >= INDEX_MAX_AGE_MS) {
                    scheduleIndexDownload()
                }
                return entries
            }
        }
        scheduleIndexDownload()
        return null
    }

    fun forceRetryIndexDownload() {
        lastIndexDownloadFailure = 0L
        memoryCache.entries.removeIf { it.value == NO_MATCH }
        schedulePersistMatches()
        if (indexEntries == null || (indexEntries?.size ?: 0) < 100) {
            scheduleIndexDownload(force = true)
        } else {
            scope.launch { _coverUpdates.emit("" to null) }
        }
    }

    private fun scheduleIndexDownload(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastIndexDownloadFailure < INDEX_RETRY_BACKOFF_MS) return
        if (!indexDownloadInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                val content = downloadIndex()
                if (content != null) {
                    runCatching {
                        val tmpIndex = File(indexFile.parentFile, "${indexFile.name}.tmp")
                        tmpIndex.writeText(content)
                        if (!tmpIndex.renameTo(indexFile)) {
                            tmpIndex.copyTo(indexFile, overwrite = true)
                            tmpIndex.delete()
                        }
                        indexEntries = parseIndex(content)
                        memoryCache.entries.removeIf { it.value == NO_MATCH }
                        _coverUpdates.emit("" to null)
                    }
                } else {
                    lastIndexDownloadFailure = System.currentTimeMillis()
                }
            } finally {
                indexDownloadInFlight.set(false)
            }
        }
    }

    private fun parseIndex(raw: String): List<IndexEntry> {
        val newExactMap = HashMap<String, MutableList<IndexEntry>>()
        val entries = raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val separatorIndex = line.indexOf('|')
                val (prefix, encoded) = if (separatorIndex > 0) {
                    line.substring(0, separatorIndex) to line.substring(separatorIndex + 1)
                } else {
                    "BOX" to line
                }
                val isBox = prefix == "GHBOX" || prefix == "BOX" ||
                    prefix == "MAME_GHBOX" || prefix == "MAME_BOX" ||
                    prefix == "FBNEO_GHBOX" || prefix == "FBNEO_BOX"
                val isMame = prefix.startsWith("MAME_") || prefix.startsWith("FBNEO_")
                val (baseUrl, altBaseUrl) = when (prefix) {
                    "TITLE" -> BASE_URL_JSDELIVR_TITLES to BASE_URL_SATURN_TITLES
                    "SNAP" -> BASE_URL_JSDELIVR_SNAPS to BASE_URL_SATURN_SNAPS
                    "GHBOX" -> BASE_URL_JSDELIVR_BOXARTS to BASE_URL_SATURN_GITHUB_BOXARTS
                    "MAME_TITLE" -> BASE_URL_MAME_JSDELIVR_TITLES to BASE_URL_MAME_TITLES
                    "MAME_SNAP" -> BASE_URL_MAME_JSDELIVR_SNAPS to BASE_URL_MAME_SNAPS
                    "MAME_GHBOX" -> BASE_URL_MAME_JSDELIVR_BOXARTS to BASE_URL_MAME_GITHUB_BOXARTS
                    "MAME_BOX" -> BASE_URL_MAME_JSDELIVR_BOXARTS to BASE_URL_MAME_BOXARTS
                    "FBNEO_TITLE" -> BASE_URL_FBNEO_JSDELIVR_TITLES to BASE_URL_FBNEO_TITLES
                    "FBNEO_SNAP" -> BASE_URL_FBNEO_JSDELIVR_SNAPS to BASE_URL_FBNEO_SNAPS
                    "FBNEO_GHBOX" -> BASE_URL_FBNEO_JSDELIVR_BOXARTS to BASE_URL_FBNEO_GITHUB_BOXARTS
                    "FBNEO_BOX" -> BASE_URL_FBNEO_JSDELIVR_BOXARTS to BASE_URL_FBNEO_BOXARTS
                    else -> BASE_URL_JSDELIVR_BOXARTS to BASE_URL_SATURN_BOXARTS
                }
                val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
                val withoutExt = decoded.removeSuffix(".png")
                val cleanName = withoutExt.substringBefore(" (")
                val normalized = normalize(cleanName)
                if (normalized.isNotBlank()) {
                    val regionTags = extractRegionsFromText(withoutExt)
                    val entry = IndexEntry(
                        fullUrl = baseUrl + encoded,
                        alternateUrl = altBaseUrl + encoded,
                        normalized = normalized,
                        tokens = normalized.split(' ').filter { it.isNotEmpty() }.toSet(),
                        regionTags = regionTags,
                        isBoxArt = isBox,
                        isMame = isMame,
                    )
                    newExactMap.getOrPut(normalized) { ArrayList(2) }.add(entry)
                    entry
                } else {
                    null
                }
            }
            .toList()
        synchronized(indexLock) {
            exactIndexMap.clear()
            exactIndexMap.putAll(newExactMap)
            indexEntries = entries
            _indexReady.value = entries.size >= 100
        }
        return entries
    }

    private fun downloadIndex(): String? {
        return runCatching {
            val boxLines = downloadRepoIndex(BASE_URL_SATURN_BOXARTS, "BOX")
            val titleLines = downloadRepoIndex(BASE_URL_SATURN_TITLES, "TITLE")
            val snapLines = downloadRepoIndex(BASE_URL_SATURN_SNAPS, "SNAP")
            val mameBoxLines = downloadRepoIndex(BASE_URL_MAME_BOXARTS, "MAME_BOX")
            val mameTitleLines = downloadRepoIndex(BASE_URL_MAME_TITLES, "MAME_TITLE")
            val mameSnapLines = downloadRepoIndex(BASE_URL_MAME_SNAPS, "MAME_SNAP")
            val fbneoBoxLines = downloadRepoIndex(BASE_URL_FBNEO_BOXARTS, "FBNEO_BOX")
            val fbneoTitleLines = downloadRepoIndex(BASE_URL_FBNEO_TITLES, "FBNEO_TITLE")
            val fbneoSnapLines = downloadRepoIndex(BASE_URL_FBNEO_SNAPS, "FBNEO_SNAP")
            val baseCombined = boxLines + titleLines + snapLines + mameBoxLines + mameTitleLines + mameSnapLines + fbneoBoxLines + fbneoTitleLines + fbneoSnapLines
            val saturnGh = if (boxLines.size < 100) downloadGitHubTreeIndex(GITHUB_TREE_URL_SATURN) else emptyList()
            val mameGh = if (mameBoxLines.size < 100) downloadGitHubTreeIndex(GITHUB_TREE_URL_MAME, prefixBase = "MAME_") else emptyList()
            val fbneoGh = if (fbneoBoxLines.size < 100) downloadGitHubTreeIndex(GITHUB_TREE_URL_FBNEO, prefixBase = "FBNEO_") else emptyList()
            val combined = (baseCombined + saturnGh + mameGh + fbneoGh).distinct()
            if (combined.size < 50) return@runCatching null
            combined.joinToString("\n")
        }.getOrNull()
    }

    private fun downloadGitHubTreeIndex(treeApiUrl: String, prefixBase: String = ""): List<String> {
        return runCatching {
            val request = Request.Builder()
                .url(treeApiUrl)
                .header("User-Agent", COVER_USER_AGENT)
                .header("Accept", "application/vnd.github+json")
                .build()
            executeWithRetry(request, maxAttempts = 2)?.use { response ->
                val body = response.body ?: return@use emptyList()
                val json = JSONObject(body.string())
                val tree = json.optJSONArray("tree") ?: return@use emptyList()
                val out = ArrayList<String>(tree.length())
                for (i in 0 until tree.length()) {
                    val obj = tree.optJSONObject(i) ?: continue
                    val path = obj.optString("path", "")
                    if (!path.endsWith(".png", ignoreCase = true)) continue
                    val (prefix, folder) = when {
                        path.startsWith("Named_Boxarts/") -> "${prefixBase}GHBOX" to "Named_Boxarts/"
                        path.startsWith("Named_Titles/") -> "${prefixBase}TITLE" to "Named_Titles/"
                        path.startsWith("Named_Snaps/") -> "${prefixBase}SNAP" to "Named_Snaps/"
                        else -> continue
                    }
                    val fileName = path.removePrefix(folder)
                    if (fileName.isBlank() || fileName.contains('/')) continue
                    val encoded = android.net.Uri.encode(fileName)
                    out.add("$prefix|$encoded")
                }
                out
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun downloadRepoIndex(baseUrl: String, prefix: String): List<String> {
        return runCatching {
            val request = Request.Builder()
                .url(baseUrl)
                .header("User-Agent", COVER_USER_AGENT)
                .build()
            executeWithRetry(request, maxAttempts = 2)?.use { response ->
                val html = response.body?.string() ?: return@use emptyList()
                val regex = Regex("""href="([^"]+\.png)"""")
                regex.findAll(html).map { "$prefix|${it.groupValues[1]}" }.toList()
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun findBestMatch(
        candidates: List<String>,
        preferredRegions: Set<String>,
        entries: List<IndexEntry>,
        preferMame: Boolean = false,
    ): IndexEntry? {
        // Pass 1: Exact normalized title lookup with strict region & platform scoring
        for (candidate in candidates) {
            val fullNormalized = normalize(candidate.substringBefore(" (").substringBefore(" [").ifBlank { candidate })
            if (fullNormalized.isBlank()) continue
            val exactBucket = synchronized(indexLock) { exactIndexMap[fullNormalized]?.toList() }
            if (!exactBucket.isNullOrEmpty()) {
                return pickBestRegionalEntry(exactBucket, preferredRegions, preferMame)
            }
            val linearMatches = entries.filter { it.normalized == fullNormalized }
            if (linearMatches.isNotEmpty()) {
                return pickBestRegionalEntry(linearMatches, preferredRegions, preferMame)
            }
        }

        // Pass 2: Token similarity + regional preference
        var best: IndexEntry? = null
        var bestScore = 0.0
        for (candidate in candidates) {
            val cleaned = normalize(candidate.substringBefore(" (").substringBefore(" [").ifBlank { candidate })
            if (cleaned.isBlank()) continue
            val candTokens = cleaned.split(' ').filter { it.isNotEmpty() }.toSet()
            if (candTokens.isEmpty()) continue
            for (entry in entries) {
                val overlap = candTokens.intersect(entry.tokens).size
                if (overlap == 0) continue
                val union = candTokens.size + entry.tokens.size - overlap
                val jaccard = overlap.toDouble() / union.toDouble()
                val containment = overlap.toDouble() / candTokens.size.toDouble()
                val titleScore = jaccard * 0.65 + containment * 0.35
                if (titleScore < 0.65) continue
                val regionBonus = regionMatchBonus(entry.regionTags, preferredRegions) * 0.18
                val boxBonus = if (entry.isBoxArt) 0.02 else 0.0
                val platformBonus = if (entry.isMame == preferMame) 0.04 else 0.0
                val totalScore = titleScore + regionBonus + boxBonus + platformBonus
                if (totalScore > bestScore) {
                    bestScore = totalScore
                    best = entry
                }
            }
        }
        return best
    }

    private fun pickBestRegionalEntry(
        candidates: List<IndexEntry>,
        preferredRegions: Set<String>,
        preferMame: Boolean = false,
    ): IndexEntry {
        if (candidates.size == 1) return candidates[0]
        return candidates.maxWithOrNull { a, b ->
            val scoreA = computeRegionRank(a, preferredRegions, preferMame)
            val scoreB = computeRegionRank(b, preferredRegions, preferMame)
            scoreA.compareTo(scoreB)
        } ?: candidates[0]
    }

    private fun computeRegionRank(
        entry: IndexEntry,
        preferredRegions: Set<String>,
        preferMame: Boolean = false,
    ): Int {
        var score = (if (entry.isBoxArt) 20 else 0) + (if (entry.isMame == preferMame) 30 else 0)
        val effectivePreferred = if ("RU" in preferredRegions || "WW" in preferredRegions) {
            preferredRegions + setOf("US", "EU", "WW")
        } else {
            preferredRegions
        }
        if (effectivePreferred.isNotEmpty()) {
            val directHit = entry.regionTags.any { it in effectivePreferred }
            val worldHit = "WW" in entry.regionTags
            score += when {
                directHit && entry.regionTags.size == 1 -> 120
                directHit && ("US" in entry.regionTags || "EU" in entry.regionTags) -> 110
                directHit -> 100
                worldHit -> 60
                "US" in entry.regionTags -> 40
                "EU" in entry.regionTags -> 35
                else -> 0
            }
        } else {
            // Neutral default priority when ROM has no explicit region: USA > Europe > World > Japan
            score += when {
                "US" in entry.regionTags -> 40
                "EU" in entry.regionTags -> 35
                "WW" in entry.regionTags -> 30
                "JP" in entry.regionTags -> 20
                else -> 10
            }
        }
        return score
    }

    private fun regionMatchBonus(entryRegions: Set<String>, preferredRegions: Set<String>): Double {
        if (preferredRegions.isEmpty() || entryRegions.isEmpty()) return 0.0
        if (entryRegions.any { it in preferredRegions }) return 1.0
        if (("RU" in preferredRegions || "WW" in preferredRegions) &&
            entryRegions.any { it == "US" || it == "EU" || it == "WW" }
        ) {
            return 0.85
        }
        if ("WW" in entryRegions) return 0.5
        return 0.0
    }

    private fun extractRomPreferredRegions(rom: Rom): Set<String> {
        val result = LinkedHashSet<String>()
        // Filename region tags take precedence for multi-region/translated ROMs
        result.addAll(extractRegionsFromText(rom.fileName))
        result.addAll(extractRegionsFromText(rom.name))

        // Saturn header area code (J, T, U, B, K, A, E, L)
        val rc = rom.regionCode.trim().uppercase(Locale.ROOT)
        if (rc.isNotEmpty()) {
            when {
                rc == "USA" || rc == "US" -> result.add("US")
                rc == "EUR" || rc == "EU" || rc == "PAL" -> result.add("EU")
                rc == "JPN" || rc == "JP" -> result.add("JP")
                rc == "KOR" || rc == "KR" -> result.add("KR")
                rc == "BRA" || rc == "BR" -> result.add("BR")
                else -> {
                    for (ch in rc) {
                        when (ch) {
                            'U' -> result.add("US")
                            'E', 'L' -> result.add("EU")
                            'J' -> result.add("JP")
                            'K' -> result.add("KR")
                            'T', 'A' -> result.add("AS")
                            'B' -> result.add("BR")
                        }
                    }
                }
            }
        }

        // Fallback to Rom.region enum
        if (result.isEmpty()) {
            when (rom.region) {
                SaturnRegion.NORTH_AMERICA -> result.add("US")
                SaturnRegion.EUROPE -> result.add("EU")
                SaturnRegion.JAPAN -> result.add("JP")
                SaturnRegion.TAIWAN_KOREA -> {
                    result.add("KR")
                    result.add("AS")
                }
                SaturnRegion.AUTO -> Unit
            }
        }
        return result
    }

    private fun extractRegionsFromTags(regions: List<String>, fallbackText: String): Set<String> {
        val result = LinkedHashSet<String>()
        for (raw in regions) {
            for (part in raw.split(',', '/', ';', '+')) {
                canonicalRegionToken(part)?.let { result.add(it) }
            }
        }
        if (result.isEmpty()) {
            result.addAll(extractRegionsFromText(fallbackText))
        }
        return result
    }

    private fun extractRegionsFromText(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val result = LinkedHashSet<String>()
        for (match in PAREN_OR_BRACKET_REGEX.findAll(text)) {
            val content = match.groupValues[1]
            for (part in content.split(',', '/', ';', '+', '-')) {
                canonicalRegionToken(part)?.let { result.add(it) }
            }
        }
        return result
    }

    private fun canonicalRegionToken(raw: String): String? {
        val tok = raw.trim().uppercase(Locale.ROOT)
        if (tok.isEmpty()) return null
        return when (tok) {
            "USA", "US", "U", "NORTH AMERICA", "NTSC-U", "CANADA" -> "US"
            "EUROPE", "EUR", "EU", "E", "PAL", "UK", "UNITED KINGDOM", "AUSTRALIA", "AU" -> "EU"
            "JAPAN", "JPN", "JP", "J", "NTSC-J" -> "JP"
            "WORLD", "WW", "WLD", "GLOBAL" -> "WW"
            "RUSSIA", "RUS", "RU" -> "RU"
            "FRANCE", "FR" -> "FR"
            "GERMANY", "DE", "GER" -> "DE"
            "SPAIN", "ES", "SPA" -> "ES"
            "ITALY", "IT", "ITA" -> "IT"
            "BRAZIL", "BR", "BRA" -> "BR"
            "KOREA", "KR", "KOR" -> "KR"
            "ASIA", "AS", "TAIWAN", "TW" -> "AS"
            else -> null
        }
    }

    private fun normalize(raw: String): String = normalizeTitle(raw)
}
