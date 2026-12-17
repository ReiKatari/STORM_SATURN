package com.stormsaturn.emulator.ui.romlist.composables

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import kotlin.math.absoluteValue
import kotlin.time.Duration

import com.stormsaturn.emulator.ui.romlist.RomDisplayNameManager

val SaturnBoxArtAspectRatio: Float = 512f / 458f

fun romDisplayName(rom: Rom): String {
    rom.config.customName?.takeIf { it.isNotBlank() }?.let { return it }
    ArcadeTitleResolver.resolveOrNull(rom.fileName)?.let { return it }
    if (RomDisplayNameManager.currentMode == "internal_name" && rom.name.isNotBlank()) {
        return rom.name
    }
    val fileBase = rom.fileName.substringBeforeLast('.').replace('_', ' ').replace(Regex("""\s+"""), " ").trim()
    if (fileBase.isNotBlank()) {
        return fileBase
    }
    return rom.name
}

fun romInitials(title: String): String {
    val stripped = title.replace(Regex("""[\(\[][^\)\]]*[\)\]]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    val source = stripped.ifBlank { title }
    val words = source.split(' ', '-', ':', '_')
        .map { it.trimStart { ch -> !ch.isLetterOrDigit() } }
        .filter { it.isNotEmpty() && it.first().isLetterOrDigit() }
    return when {
        words.isEmpty() -> title.trimStart { !it.isLetterOrDigit() }.take(1).uppercase()
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

fun romGradient(title: String): Brush {
    val hash = title.hashCode()
    val h1 = (hash.absoluteValue % 360).toFloat()
    val h2 = ((hash / 360).absoluteValue % 360).toFloat()
    val start = Color.hsl(h1, 0.68f, 0.47f)
    val end = Color.hsl(h2, 0.60f, 0.26f)
    return Brush.linearGradient(colors = listOf(start, end))
}

fun resolveRomConsoleSystem(prefs: android.content.SharedPreferences, rom: Rom): SaturnConsoleSystem {
    val consoleOverride = rom.config.consoleModel
        ?: prefs.getString("rom_console_model_${rom.retroAchievementsHash.ifBlank { rom.fileName }}", null)
            ?.let { SaturnConsoleSystem.fromPreference(it) }
    val pathHint = listOfNotNull(
        android.net.Uri.decode(rom.uri.toString()),
        rom.parentTreeUri?.let { android.net.Uri.decode(it.toString()) },
    ).joinToString(" ")
    return SaturnConsoleSystem.detectForMetadata(
        fileName = rom.fileName,
        romName = rom.name,
        developerName = rom.developerName,
        productId = rom.productId,
        format = rom.format,
        overrideModel = consoleOverride,
        pathHint = pathHint,
    )
}

fun resolveRomConsoleSystem(context: Context, rom: Rom): SaturnConsoleSystem {
    val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
    return resolveRomConsoleSystem(prefs, rom)
}

fun saturnPlatformColor(consoleSystem: SaturnConsoleSystem): Color = when (consoleSystem) {
    SaturnConsoleSystem.SEGA_STV -> Color(0xD9D97706)
    else -> Color(0xD90284C7)
}

fun romPlatformLabel(rom: Rom, context: Context? = null): String {
    val system = if (context != null) {
        resolveRomConsoleSystem(context, rom)
    } else {
        val pathHint = listOfNotNull(
            android.net.Uri.decode(rom.uri.toString()),
            rom.parentTreeUri?.let { android.net.Uri.decode(it.toString()) },
        ).joinToString(" ")
        SaturnConsoleSystem.detectForMetadata(
            fileName = rom.fileName,
            romName = rom.name,
            developerName = rom.developerName,
            productId = rom.productId,
            format = rom.format,
            overrideModel = rom.config.consoleModel,
            pathHint = pathHint,
        )
    }
    return system.badgeLabel
}

fun resolveRomRegionBadge(rom: Rom): Pair<String, String>? {
    val lastSeg = runCatching { rom.uri.lastPathSegment }.getOrNull().orEmpty()
    return resolveRegionBadgeFromMetadata(
        regionCode = rom.regionCode,
        candidates = listOf(rom.fileName, rom.name, lastSeg),
    )
}

internal fun resolveRegionBadgeFromMetadata(
    regionCode: String,
    candidates: List<String>,
): Pair<String, String>? {
    when (regionCode.trim().uppercase()) {
        "JPN", "JP", "JAPAN" -> return "🇯🇵" to "JPN"
        "USA", "US", "AMERICA" -> return "🇺🇸" to "USA"
        "EUR", "EU", "EUROPE", "PAL" -> return "🇪🇺" to "EUR"
        "KOR", "KR", "KOREA" -> return "🇰🇷" to "KOR"
        "TWN", "TW", "TAIWAN" -> return "🇹🇼" to "TWN"
        "RUS", "RU", "RUSSIA" -> return "🇷🇺" to "RUS"
        "CHN", "CN", "CHINA" -> return "🇨🇳" to "CHN"
        "GER", "DE", "GERMANY" -> return "🇩🇪" to "GER"
        "FRA", "FR", "FRANCE" -> return "🇫🇷" to "FRA"
        "ITA", "IT", "ITALY" -> return "🇮🇹" to "ITA"
        "SPA", "ES", "SPAIN" -> return "🇪🇸" to "SPA"
        "AUS", "AU", "AUSTRALIA" -> return "🇦🇺" to "AUS"
        "WW", "WORLD", "WLD", "GLOBAL", "W" -> return "🌐" to "World"
    }
    for (raw in candidates) {
        val s = raw.uppercase()
        if (s.containsAny("(USA", "[USA", " (U)", " [U]", "(US)", "[US]", " USA.", " USA ", "_USA_", "-USA-", "(USA,", "[USA,", "(EN,JA,FR,DE,ES,IT)", "(EN,ES)", "(EN,FR)")) {
            return "🇺🇸" to "USA"
        }
        if (s.containsAny("(EUROPE", "[EUROPE", "(EUR", "[EUR", " (E)", " [E]", "(EU)", "[EU]", " EUR.", " EUR ", "_EUR_", "-EUR-", "(EN)", "[EN]", "(EN,", "[EN,", "EUROPEAN", "PAL")) {
            return "🇪🇺" to "EUR"
        }
        if (s.containsAny("(JAPAN", "[JAPAN", "(JAP", "[JAP", "(JPN", "[JPN", " (J)", " [J]", "(JP)", "[JP]", " JPN.", " JPN ", "_JPN_", "-JPN-", "NTSC-J")) {
            return "🇯🇵" to "JPN"
        }
        if (s.containsAny("(KOREA", "[KOREA", "(KOR", "[KOR", " (K)", " [K]", "(KO)", "[KO]", " KOR.", " KOR ")) {
            return "🇰🇷" to "KOR"
        }
        if (s.containsAny("(CHINA", "[CHINA", "(CHN", "[CHN", " (C)", " [C]", "(ZH)", "[ZH]", " CHN.", " CHN ")) {
            return "🇨🇳" to "CHN"
        }
        if (s.containsAny("(GERMANY", "[GERMANY", "(GER", "[GER", " (DE)", " [DE]", "(DE,", "[DE,")) {
            return "🇩🇪" to "GER"
        }
        if (s.containsAny("(FRANCE", "[FRANCE", "(FRA", "[FRA", " (FR)", " [FR]", "(FR,", "[FR,")) {
            return "🇫🇷" to "FRA"
        }
        if (s.containsAny("(ITALY", "[ITALY", "(ITA", "[ITA", " (IT)", " [IT]", "(IT,", "[IT,")) {
            return "🇮🇹" to "ITA"
        }
        if (s.containsAny("(SPAIN", "[SPAIN", "(SPA", "[SPA", " (ES)", " [ES]", "(ES,", "[ES,")) {
            return "🇪🇸" to "SPA"
        }
        if (s.containsAny("(RUSSIA", "[RUSSIA", "(RUS", "[RUS", " (RU)", " [RU]", "(RU,", "[RU,")) {
            return "🇷🇺" to "RUS"
        }
        if (s.containsAny("(AUSTRALIA", "[AUSTRALIA", "(AUS", "[AUS", " (AU)", " [AU]")) {
            return "🇦🇺" to "AUS"
        }
        if (s.containsAny("(WORLD", "[WORLD", "(GLOBAL", "[GLOBAL", "(WLD", "[WLD", " (W)", " [W]", "(WW", "[WW", " WW.", " WW ")) {
            return "🌐" to "World"
        }
    }
    return "🌐" to "World"
}

private val DiscBadgeRegex = Regex(
    """(?i)(?:\(|\[|\b)(?:disc|disk|cd|part|диск)\s*([0-9]{1,2})(?:\s*(?:of|/)\s*[0-9]{1,2})?(?:\)|\]|\b)|(?:\(|\[|\b)side\s*([a-dA-D0-9])(?:\)|\]|\b)""",
)

fun resolveRomDiscBadge(rom: Rom): String? {
    val candidates = listOfNotNull(
        rom.fileName,
        rom.name,
        rom.config.customName,
        runCatching { rom.uri.lastPathSegment }.getOrNull(),
    )
    return resolveDiscBadgeFromMetadata(
        discNumber = rom.discNumber,
        isMultiDisc = rom.isMultiDisc,
        candidates = candidates,
    )
}

internal fun resolveDiscBadgeFromMetadata(
    discNumber: Int,
    isMultiDisc: Boolean,
    candidates: List<String>,
): String? {
    for (raw in candidates) {
        val m = DiscBadgeRegex.find(raw) ?: continue
        val num = m.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { it >= 1 }
        if (num != null) return "Disc $num"
        val side = m.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }?.uppercase()
        if (side != null) return "Side $side"
    }
    if (isMultiDisc || discNumber > 1) {
        return "Disc ${discNumber.coerceAtLeast(1)}"
    }
    return null
}

private fun String.containsAny(vararg terms: String): Boolean {
    return terms.any { this.contains(it) }
}

fun resolveRomRegionFlag(rom: Rom): String {
    return resolveRomRegionBadge(rom)?.first ?: ""
}

@Composable
fun RegionBadge(
    flag: String,
    code: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.40f))
            .padding(horizontal = 4.5.dp, vertical = 2.dp),
    ) {
        Text(
            text = flag,
            fontSize = 10.5.sp,
            lineHeight = 11.sp,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = code,
            color = Color(0xFFE2E8F0),
            fontFamily = WatermelonMono,
            fontSize = 8.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

fun formatHoursLabel(context: Context, duration: Duration): String {
    if (duration == Duration.ZERO) return ""
    val hours = duration.inWholeHours
    val minutes = duration.inWholeMinutes % 60
    return if (hours > 0) {
        context.getString(R.string.play_time_hours_minutes_short, hours, minutes)
    } else {
        context.getString(R.string.play_time_minutes_short, minutes)
    }
}

@Composable
fun formatHoursLabel(duration: Duration): String {
    return formatHoursLabel(LocalContext.current, duration)
}

fun romIconRequest(context: Context, rom: Rom): ImageRequest {
    return ImageRequest.Builder(context)
        .data(rom)
        .memoryCacheKey("rom-icon:${rom.uri}")
        .diskCacheKey("rom-icon:${rom.uri}")
        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
        .crossfade(false)
        .build()
}

@Composable
fun PlatformBadge(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 8.sp,
) {
    val (bgColor, fgColor) = when (text.uppercase()) {
        "SATURN" -> Color(0xFF0A2A66).copy(alpha = 0.85f) to Color(0xFF93C5FD)
        "ST-V" -> Color(0xFF78350F).copy(alpha = 0.88f) to Color(0xFFFDE68A)
        else -> Color.Black.copy(alpha = 0.55f) to Color.White
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(bgColor)
            .padding(horizontal = 4.dp, vertical = 1.5.dp),
    ) {
        Text(
            text = text,
            fontFamily = WatermelonMono,
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private const val MAX_FAILED_COVER_URLS = 1000
private val failedCoverUrls = LinkedHashSet<String>()

private fun isFailedCoverUrl(url: String?): Boolean {
    if (url == null) return false
    return synchronized(failedCoverUrls) {
        failedCoverUrls.contains(url)
    }
}

internal fun clearFailedCoverUrls() {
    synchronized(failedCoverUrls) {
        failedCoverUrls.clear()
    }
}

private fun markFailedCoverUrl(url: String) {
    synchronized(failedCoverUrls) {
        if (failedCoverUrls.contains(url)) return
        while (failedCoverUrls.size >= MAX_FAILED_COVER_URLS) {
            val iterator = failedCoverUrls.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            } else {
                break
            }
        }
        failedCoverUrls.add(url)
    }
}

internal data class CoverPrefsSnapshot(
    val isLibretroEnabled: Boolean = true,
    val isRaCoversEnabled: Boolean = true,
)

internal object CoverPrefsObserver {
    private val initialized = java.util.concurrent.atomic.AtomicBoolean(false)
    private val state = kotlinx.coroutines.flow.MutableStateFlow(CoverPrefsSnapshot())
    private var sharedListener: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun flow(context: Context): kotlinx.coroutines.flow.StateFlow<CoverPrefsSnapshot> {
        if (initialized.compareAndSet(false, true)) {
            val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            fun readSnapshot(sp: android.content.SharedPreferences) = CoverPrefsSnapshot(
                isLibretroEnabled = sp.getBoolean("rom_libretro_covers_enabled", true),
                isRaCoversEnabled = sp.getBoolean("rom_ra_covers_enabled", true),
            )
            state.value = readSnapshot(prefs)
            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                if (key == "rom_libretro_covers_enabled" || key == "rom_ra_covers_enabled") {
                    state.value = readSnapshot(sp)
                }
            }
            sharedListener = listener
            prefs.registerOnSharedPreferenceChangeListener(listener)
        }
        return state
    }
}

@Composable
fun WatermelonRomArt(
    rom: Rom,
    boxArtUrl: String?,
    raCoverUrl: String?,
    modifier: Modifier = Modifier,
    initialsFontSize: TextUnit = 44.sp,
    contentScale: ContentScale = ContentScale.Crop,
    boxArtLoading: Boolean = false,
    onArtLoadedChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val boxArtRepository = remember(context) {
        runCatching { com.stormsaturn.emulator.di.entrypoint.BoxArtEntryPoint.resolve(context).boxArtRepository() }.getOrNull()
    }
    var coverUpdateVersion by remember(rom.uri) { mutableIntStateOf(0) }
    val customCover by produceState<java.io.File?>(initialValue = null, rom.uri, rom.fileName, coverUpdateVersion) {
        value = withContext(Dispatchers.IO) {
            boxArtRepository?.getCustomCoverFile(rom)
        }
    }

    LaunchedEffect(boxArtRepository, rom.uri) {
        val targetUri = rom.uri.toString()
        boxArtRepository?.coverUpdates?.collect { (uri, _) ->
            if (uri == targetUri || uri.isEmpty()) {
                coverUpdateVersion++
            }
        }
    }

    val coverPrefs by CoverPrefsObserver.flow(context).collectAsState()
    val isLibretroEnabled = coverPrefs.isLibretroEnabled
    val isRaCoversEnabled = coverPrefs.isRaCoversEnabled

    val localCachedBoxArtPath by produceState<String?>(
        initialValue = null,
        rom.uri,
        boxArtUrl,
        isLibretroEnabled,
        coverUpdateVersion,
    ) {
        if (boxArtUrl.isNullOrBlank()) {
            value = withContext(Dispatchers.IO) {
                boxArtRepository?.getCachedMatchForUri(rom.uri.toString())
                    ?.takeIf { isLibretroEnabled || it.startsWith("file://", ignoreCase = true) }
            }
        } else {
            value = null
        }
    }

    val effectiveBoxArtUrl = boxArtUrl?.takeIf { it.isNotBlank() }
        ?: localCachedBoxArtPath?.takeIf { it.isNotBlank() }
        ?: rom.sgwCoverUrl?.takeIf { rom.isCloudSgw && it.isNotBlank() }
    val alternateUrls = remember(effectiveBoxArtUrl, boxArtRepository, rom.uri) {
        if (effectiveBoxArtUrl != null) {
            boxArtRepository?.getAlternateCoverUrls(effectiveBoxArtUrl, rom).orEmpty()
        } else {
            emptyList()
        }
    }
    var altAttemptIndex by remember(rom.uri, effectiveBoxArtUrl, coverUpdateVersion) { mutableIntStateOf(-1) }
    val resolvedBoxArtUrl = remember(effectiveBoxArtUrl, altAttemptIndex, alternateUrls) {
        if (effectiveBoxArtUrl == null) {
            null
        } else if (altAttemptIndex < 0) {
            effectiveBoxArtUrl
        } else {
            alternateUrls.getOrNull(altAttemptIndex) ?: effectiveBoxArtUrl
        }
    }
    var boxArtFailed by remember(rom.uri, effectiveBoxArtUrl, coverUpdateVersion) { mutableStateOf(effectiveBoxArtUrl == null) }
    var raFailed by remember(rom.uri, raCoverUrl) { mutableStateOf(raCoverUrl == null || isFailedCoverUrl(raCoverUrl)) }
    var artLoaded by remember(rom.uri, resolvedBoxArtUrl, raCoverUrl, customCover, coverUpdateVersion) { mutableStateOf(false) }
    val isLocalFileBoxArt = effectiveBoxArtUrl?.startsWith("file://", ignoreCase = true) == true
    val isRaPlaceholder = raCoverUrl.isNullOrBlank() ||
        raCoverUrl.endsWith("/000000.png") ||
        raCoverUrl.endsWith("/0000000.png")
    val activeModel: Any? = when {
        customCover != null -> customCover
        isLocalFileBoxArt && effectiveBoxArtUrl != null && !boxArtFailed -> effectiveBoxArtUrl
        isLibretroEnabled && resolvedBoxArtUrl != null && !boxArtFailed && !isFailedCoverUrl(resolvedBoxArtUrl) -> resolvedBoxArtUrl
        isRaCoversEnabled && raCoverUrl != null && !isRaPlaceholder && !raFailed && !isFailedCoverUrl(raCoverUrl) -> raCoverUrl
        else -> null
    }

    LaunchedEffect(activeModel) {
        if (activeModel == null) {
            artLoaded = false
            onArtLoadedChanged(false)
        }
    }

    val title = romDisplayName(rom)
    Box(modifier = modifier.background(romGradient(title))) {
        if (!artLoaded) {
            Text(
                text = romInitials(title),
                color = Color.White.copy(alpha = 0.18f),
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = initialsFontSize,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Instant baseline cartridge icon layer (loaded from persistent cache so tiles are never blank)
        AsyncImage(
            model = romIconRequest(context, rom),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            filterQuality = FilterQuality.None,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxSize(),
        )

        if (activeModel != null) {
            val imageRequest = remember(context, rom.uri, activeModel) {
                ImageRequest.Builder(context)
                    .data(activeModel)
                    .allowRgb565(true)
                    .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                    .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                    .networkCachePolicy(coil.request.CachePolicy.ENABLED)
                    .listener(
                        onSuccess = { _, _ ->
                            artLoaded = true
                            onArtLoadedChanged(true)
                        },
                        onError = { _, errorResult ->
                            val httpCode = (errorResult.throwable as? coil.network.HttpException)?.response?.code
                            android.util.Log.w(
                                "WatermelonRomArt",
                                "Cover load failed for ${rom.name}: url=$activeModel code=$httpCode err=${errorResult.throwable}",
                            )
                            if (activeModel is String && httpCode == 404) {
                                markFailedCoverUrl(activeModel)
                            }
                            if (activeModel == resolvedBoxArtUrl) {
                                var nextIdx = altAttemptIndex + 1
                                while (nextIdx < alternateUrls.size &&
                                    (alternateUrls[nextIdx] == activeModel || isFailedCoverUrl(alternateUrls[nextIdx]))
                                ) {
                                    nextIdx++
                                }
                                if (nextIdx < alternateUrls.size) {
                                    altAttemptIndex = nextIdx
                                    return@listener
                                }
                                boxArtFailed = true
                            } else if (activeModel == raCoverUrl) {
                                raFailed = true
                            }
                            artLoaded = false
                            onArtLoadedChanged(false)
                        },
                    )
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = title,
                contentScale = contentScale,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
        }
        ScanlinesOverlay()
    }
}

@Composable
fun RomMiniIcon(
    rom: Rom,
    raCoverUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
) {
    val title = romDisplayName(rom)
    val context = LocalContext.current
    val shape = CircleShape

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(romGradient(title)),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = romIconRequest(context, rom),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.None,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private val ScanlinesBrush = Brush.verticalGradient(
    listOf(
        Color.Transparent,
        Color.Black.copy(alpha = 0.12f),
    )
)

@Composable
fun ScanlinesOverlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ScanlinesBrush)
    )
}
