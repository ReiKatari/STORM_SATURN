package com.stormsaturn.emulator.sgw

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.stormsaturn.emulator.R
import okhttp3.OkHttpClient
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.common.StormColorPill
import com.stormsaturn.emulator.ui.common.StormCoverPlatformPill
import com.stormsaturn.emulator.ui.common.StormDropdownOption
import com.stormsaturn.emulator.ui.common.StormPillPalette
import com.stormsaturn.emulator.ui.common.StormPlatformDropdown
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.WatermelonRowSeparator
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.common.rememberStormPillPalette
import com.stormsaturn.emulator.ui.romlist.composables.SaturnBoxArtAspectRatio
import com.stormsaturn.emulator.ui.theme.Manrope
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlinx.coroutines.delay
import java.util.Locale
import com.stormsaturn.emulator.ui.common.StormModalDialog

private enum class SgwEntryInstallStatus {
    NOT_INSTALLED,
    INSTALLED,
    UPDATE_AVAILABLE,
}

private enum class SgwSortMode(val labelRes: Int) {
    TITLE_ASC(R.string.sgw_sort_title_asc),
    TITLE_DESC(R.string.sgw_sort_title_desc),
    TRANSLATIONS_FIRST(R.string.sgw_sort_translations_first),
    INSTALLED_FIRST(R.string.sgw_sort_installed_first),
    SIZE_DESC(R.string.sgw_sort_size_desc),
    SIZE_ASC(R.string.sgw_sort_size_asc),
}

private sealed interface SgwSelectedItem {
    val key: String
    val entry: SgwStoreItem
    val updateInfo: SgwGameUpdateInfo?
    val installStatus: SgwEntryInstallStatus

    data class Catalog(
        override val key: String,
        override val entry: SgwStoreItem,
        override val installStatus: SgwEntryInstallStatus,
        override val updateInfo: SgwGameUpdateInfo?,
    ) : SgwSelectedItem

    data class Update(
        override val key: String,
        val update: SgwGameUpdateInfo,
    ) : SgwSelectedItem {
        override val entry: SgwStoreItem get() = update.storeItem
        override val updateInfo: SgwGameUpdateInfo get() = update
        override val installStatus: SgwEntryInstallStatus get() = SgwEntryInstallStatus.UPDATE_AVAILABLE
    }
}

@Composable
fun SgwStoreScreen(
    state: SgwStoreUiState,
    highlightedRomUri: String? = null,
    boxArtIndexReady: Boolean = false,
    imageHttpClient: OkHttpClient? = null,
    resolveCoverCandidates: suspend (SgwStoreItem) -> List<String> = { entry ->
        listOfNotNull(entry.coverUrl?.takeIf { it.isNotBlank() })
    },
    onCoverLoadSuccess: (SgwStoreItem, String) -> Unit = { _, _ -> },
    onCoverLoadError: (SgwStoreItem, String) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onFilterChanged: (SgwStoreTab) -> Unit,
    onInstallOrUpdate: (SgwStoreItem, SgwDownloadSourceChoice, Rom?) -> Unit,
    onCancelDownload: () -> Unit,
    onDismissStatus: () -> Unit,
) {
    val colors = watermelon
    val pills = rememberStormPillPalette()
    val context = LocalContext.current

    val sgwImageLoader = remember(context, imageHttpClient) {
        Coil.imageLoader(context).newBuilder()
            .apply {
                val client = imageHttpClient ?: SgwApiClient.imageClient
                okHttpClient(client)
            }
            .allowRgb565(true)
            .crossfade(120)
            .build()
    }

    var statusFilter by remember { mutableStateOf<SgwSourceFilter>(SgwSourceFilter.All) }
    var regionFilter by remember { mutableStateOf(SgwRegionFilter.ALL) }
    var sortMode by remember { mutableStateOf(SgwSortMode.TITLE_ASC) }
    var showSortDialog by remember { mutableStateOf(false) }
    var selectedItemKey by remember { mutableStateOf<String?>(null) }
    var pendingChoicesDialog by remember { mutableStateOf<Triple<SgwStoreItem, List<SgwDownloadSourceChoice>, Rom?>?>(null) }

    val q = state.searchQuery.trim().lowercase(Locale.ROOT)
    val hasActiveFilter = statusFilter != SgwSourceFilter.All ||
        regionFilter != SgwRegionFilter.ALL ||
        q.isNotBlank()

    val isBusy = state.activeDownload != null

    val triggerDownloadOrUpdate: (SgwStoreItem, SgwGameUpdateInfo?) -> Unit = { item, upd ->
        val replacingRom = upd?.let { state.localRomByUri[it.romUri] }
        val choices = upd?.downloadChoices?.takeIf { it.isNotEmpty() }
            ?: SgwGameUpdateChecker.buildDownloadChoices(item)
        if (upd != null) {
            val preferred = if (upd.updateKind == SgwUpdateKind.TRANSLATION_UPDATE) {
                choices.firstOrNull { it.translationRelease != null } ?: choices.firstOrNull()
            } else {
                choices.firstOrNull { it.isCatalogDownload } ?: choices.firstOrNull()
            }
            if (preferred != null) {
                onInstallOrUpdate(item, preferred, replacingRom)
            }
        } else if (choices.size == 1) {
            onInstallOrUpdate(item, choices.first(), null)
        } else if (choices.size > 1) {
            pendingChoicesDialog = Triple(item, choices, null)
        }
    }

    // Filter + evaluate status + sort for catalog tabs
    val evaluatedCatalogItems = remember(
        state.allCatalogItems,
        state.filter,
        q,
        statusFilter,
        regionFilter,
        sortMode,
        state.matchedLocalRomByItemKey,
        state.updatesByItemKey,
    ) {
        if (state.filter == SgwStoreTab.UPDATES) {
            emptyList()
        } else {
            val raw = when (state.filter) {
                SgwStoreTab.ALL -> state.allCatalogItems
                SgwStoreTab.SATURN -> state.allCatalogItems.filter { it.platform.matchesFilter(SgwPlatform.SATURN) }
                SgwStoreTab.VSATURN -> state.allCatalogItems.filter { it.platform.matchesFilter(SgwPlatform.V_SATURN) }
                SgwStoreTab.HISATURN -> state.allCatalogItems.filter { it.platform.matchesFilter(SgwPlatform.HI_SATURN) }
                SgwStoreTab.STV -> state.allCatalogItems.filter { it.platform.matchesFilter(SgwPlatform.STV) }
                SgwStoreTab.TRANSLATIONS -> state.allCatalogItems.filter { it.hasRussian }
                SgwStoreTab.UPDATES -> emptyList()
            }
            val mapped = raw.mapNotNull { entry ->
                if (q.isNotBlank() && !entry.matchesQuery(q)) return@mapNotNull null
                if (!entry.matchesRegionFilter(regionFilter)) return@mapNotNull null
                val upd = state.updatesByItemKey[entry.key]
                val installed = state.matchedLocalRomByItemKey.containsKey(entry.key)
                val status = when {
                    upd != null -> SgwEntryInstallStatus.UPDATE_AVAILABLE
                    installed -> SgwEntryInstallStatus.INSTALLED
                    else -> SgwEntryInstallStatus.NOT_INSTALLED
                }
                val statusOk = when (val sf = statusFilter) {
                    SgwSourceFilter.All -> true
                    SgwSourceFilter.StormTeam -> entry.isStormTeam
                    SgwSourceFilter.Translations -> entry.hasRussian
                    SgwSourceFilter.Installed ->
                        status == SgwEntryInstallStatus.INSTALLED ||
                            status == SgwEntryInstallStatus.UPDATE_AVAILABLE
                    is SgwSourceFilter.Team -> SgwFilterIcons.itemMatchesTeam(entry, sf.teamName)
                }
                if (!statusOk) return@mapNotNull null
                SgwSelectedItem.Catalog(
                    key = entry.key,
                    entry = entry,
                    installStatus = status,
                    updateInfo = upd,
                )
            }
            when (sortMode) {
                SgwSortMode.TITLE_ASC -> mapped.sortedBy { it.entry.title.lowercase(Locale.ROOT) }
                SgwSortMode.TITLE_DESC -> mapped.sortedByDescending { it.entry.title.lowercase(Locale.ROOT) }
                SgwSortMode.TRANSLATIONS_FIRST -> mapped.sortedWith(
                    compareByDescending<SgwSelectedItem.Catalog> { it.entry.isStormTeam }
                        .thenByDescending { it.entry.hasRussian }
                        .thenBy { it.entry.title.lowercase(Locale.ROOT) },
                )
                SgwSortMode.INSTALLED_FIRST -> mapped.sortedWith(
                    compareBy<SgwSelectedItem.Catalog> {
                        when (it.installStatus) {
                            SgwEntryInstallStatus.UPDATE_AVAILABLE -> 0
                            SgwEntryInstallStatus.INSTALLED -> 1
                            SgwEntryInstallStatus.NOT_INSTALLED -> 2
                        }
                    }.thenBy { it.entry.title.lowercase(Locale.ROOT) },
                )
                SgwSortMode.SIZE_DESC -> mapped.sortedWith(
                    compareByDescending<SgwSelectedItem.Catalog> { it.entry.fileSizeBytes }
                        .thenBy { it.entry.title.lowercase(Locale.ROOT) },
                )
                SgwSortMode.SIZE_ASC -> mapped.sortedWith(
                    compareBy<SgwSelectedItem.Catalog> {
                        if (it.entry.fileSizeBytes > 0L) it.entry.fileSizeBytes else Long.MAX_VALUE
                    }.thenBy { it.entry.title.lowercase(Locale.ROOT) },
                )
            }
        }
    }

    val filteredUpdates = remember(state.allUpdateItems, q, statusFilter, regionFilter, sortMode) {
        val list = state.allUpdateItems.filter { upd ->
            val queryOk = q.isBlank() ||
                upd.romName.lowercase(Locale.ROOT).contains(q) ||
                upd.storeItem.matchesQuery(q)
            if (!queryOk) return@filter false
            if (!upd.storeItem.matchesRegionFilter(regionFilter)) return@filter false
            when (val sf = statusFilter) {
                SgwSourceFilter.All, SgwSourceFilter.Installed -> true
                SgwSourceFilter.StormTeam -> upd.storeItem.isStormTeam
                SgwSourceFilter.Translations -> upd.storeItem.hasRussian
                is SgwSourceFilter.Team -> SgwFilterIcons.itemMatchesTeam(upd.storeItem, sf.teamName)
            }
        }.map { upd ->
            SgwSelectedItem.Update(
                key = "upd_${upd.romUri}",
                update = upd,
            )
        }
        when (sortMode) {
            SgwSortMode.TITLE_DESC -> list.sortedByDescending { it.entry.title.lowercase(Locale.ROOT) }
            SgwSortMode.SIZE_DESC -> list.sortedByDescending { it.entry.fileSizeBytes }
            SgwSortMode.SIZE_ASC -> list.sortedBy {
                if (it.entry.fileSizeBytes > 0L) it.entry.fileSizeBytes else Long.MAX_VALUE
            }
            SgwSortMode.TRANSLATIONS_FIRST -> list.sortedWith(
                compareByDescending<SgwSelectedItem.Update> { it.entry.isStormTeam }
                    .thenBy { it.entry.title.lowercase(Locale.ROOT) },
            )
            else -> list.sortedBy { it.entry.title.lowercase(Locale.ROOT) }
        }
    }

    val rawTotalForTab = when (state.filter) {
        SgwStoreTab.ALL -> state.allCount
        SgwStoreTab.SATURN,
        SgwStoreTab.VSATURN,
        SgwStoreTab.HISATURN -> state.saturnCount
        SgwStoreTab.STV -> state.stvCount
        SgwStoreTab.TRANSLATIONS -> state.translationsCount
        SgwStoreTab.UPDATES -> state.updatesCount
    }
    val visibleCount = if (state.filter == SgwStoreTab.UPDATES) {
        filteredUpdates.size
    } else {
        evaluatedCatalogItems.size
    }

    val selectedItem: SgwSelectedItem? = remember(
        selectedItemKey,
        state.filter,
        evaluatedCatalogItems,
        filteredUpdates,
    ) {
        if (selectedItemKey == null) {
            null
        } else if (state.filter == SgwStoreTab.UPDATES) {
            filteredUpdates.firstOrNull { it.key == selectedItemKey }
        } else {
            evaluatedCatalogItems.firstOrNull { it.key == selectedItemKey }
        }
    }

    LaunchedEffect(highlightedRomUri, filteredUpdates) {
        val targetUri = highlightedRomUri ?: return@LaunchedEffect
        val match = filteredUpdates.firstOrNull { it.update.romUri == targetUri }
        if (match != null) {
            selectedItemKey = match.key
        }
    }

    LaunchedEffect(evaluatedCatalogItems, boxArtIndexReady) {
        for (item in evaluatedCatalogItems.take(24)) {
            val topUrl = resolveCoverCandidates(item.entry).firstOrNull() ?: continue
            sgwImageLoader.enqueue(
                ImageRequest.Builder(context)
                    .data(topUrl)
                    .size(256, 256)
                    .precision(Precision.INEXACT)
                    .allowRgb565(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build(),
            )
        }
    }

    val refreshRotation by if (state.isLoading) {
        rememberInfiniteTransition(label = "sgw_refresh").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sgw_refresh_deg",
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg),
        ) {
        // 1. Top Header Bar (exact STORM DS parity)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudDownload,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sgw_store_title),
                        color = colors.text,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val activeDl = state.activeDownload
                    val subtitleText = when {
                        activeDl != null -> {
                            val pct = activeDl.percent.takeIf { it >= 0 }
                            if (pct != null) {
                                "${activeDl.stageLabel}: $pct% (${activeDl.title})"
                            } else {
                                "${activeDl.stageLabel}: ${activeDl.title}"
                            }
                        }
                        state.totalCatalogCount > 0 -> stringResource(
                            R.string.sgw_catalog_count_summary,
                            state.totalCatalogCount,
                            state.saturnCount,
                            state.translationsCount,
                        )
                        else -> stringResource(R.string.sgw_store_subtitle)
                    }
                    Text(
                        text = subtitleText,
                        color = if (activeDl != null) colors.green else colors.text2,
                        fontFamily = Manrope,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .bouncingClickable(enabled = !state.isLoading, onClick = onRefresh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.retry),
                        tint = if (state.isLoading) colors.green else colors.text,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = refreshRotation },
                    )
                }
            }
            WatermelonRowSeparator()
        }

        // 2. Main Interactive Area
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            // Search Box (STORM DS parity)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = colors.green,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.sgw_search_hint),
                            color = colors.text3,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChanged,
                        singleLine = true,
                        textStyle = TextStyle(color = colors.text, fontSize = 13.sp),
                        cursorBrush = SolidColor(colors.green),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        tint = colors.text3,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onSearchQueryChanged("") },
                    )
                }
            }

            // Platform & Section Dropdown + Status & Region Filter Dropdowns (Zero Horizontal Scroll Strips)
            val platformDropdownOptions = listOf(
                StormDropdownOption(
                    value = SgwStoreTab.ALL,
                    label = stringResource(R.string.sgw_tab_all_platforms),
                    iconRes = R.drawable.ic_plat_all,
                    count = state.allCount,
                ),
                StormDropdownOption(
                    value = SgwStoreTab.SATURN,
                    label = SgwPlatform.SATURN.displayName,
                    iconRes = R.drawable.ic_plat_saturn,
                    count = state.saturnCount,
                ),
                StormDropdownOption(
                    value = SgwStoreTab.VSATURN,
                    label = SgwPlatform.V_SATURN.displayName,
                    iconRes = R.drawable.ic_plat_vsaturn,
                    count = state.saturnCount,
                ),
                StormDropdownOption(
                    value = SgwStoreTab.HISATURN,
                    label = SgwPlatform.HI_SATURN.displayName,
                    iconRes = R.drawable.ic_plat_hisaturn,
                    count = state.saturnCount,
                ),
                StormDropdownOption(
                    value = SgwStoreTab.STV,
                    label = SgwPlatform.STV.displayName,
                    iconRes = R.drawable.ic_plat_stv,
                    count = state.stvCount,
                ),
                StormDropdownOption(
                    value = SgwStoreTab.TRANSLATIONS,
                    label = stringResource(R.string.sgw_tab_translations),
                    iconRes = R.drawable.ic_cat_translations,
                    count = state.translationsCount,
                ),
                StormDropdownOption(
                    value = SgwStoreTab.UPDATES,
                    label = stringResource(R.string.sgw_tab_updates, state.updatesCount),
                    vectorIcon = Icons.Filled.SystemUpdateAlt,
                    count = state.updatesCount,
                ),
            )
            StormPlatformDropdown(
                selectedValue = state.filter,
                options = platformDropdownOptions,
                onSelected = { tab ->
                    selectedItemKey = null
                    onFilterChanged(tab)
                },
                isActive = state.filter != SgwStoreTab.ALL,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
            )

            val otherTeams = remember(state.allCatalogItems) {
                SgwFilterIcons.extractOtherTranslationTeams(state.allCatalogItems)
            }
            val statusDropdownOptions = buildList {
                add(
                    StormDropdownOption<SgwSourceFilter>(
                        value = SgwSourceFilter.All,
                        label = stringResource(R.string.sgw_filter_all),
                        iconRes = SgwFilterIcons.sourceIconRes(SgwSourceFilter.All),
                    ),
                )
                add(
                    StormDropdownOption<SgwSourceFilter>(
                        value = SgwSourceFilter.StormTeam,
                        label = "STORM TEAM",
                        iconRes = SgwFilterIcons.sourceIconRes(SgwSourceFilter.StormTeam),
                    ),
                )
                add(
                    StormDropdownOption<SgwSourceFilter>(
                        value = SgwSourceFilter.Translations,
                        label = stringResource(R.string.sgw_filter_translations),
                        iconRes = SgwFilterIcons.sourceIconRes(SgwSourceFilter.Translations),
                    ),
                )
                add(
                    StormDropdownOption<SgwSourceFilter>(
                        value = SgwSourceFilter.Installed,
                        label = stringResource(R.string.sgw_filter_installed),
                        iconRes = SgwFilterIcons.sourceIconRes(SgwSourceFilter.Installed),
                    ),
                )
                for (team in otherTeams) {
                    val f = SgwSourceFilter.Team(team)
                    add(
                        StormDropdownOption<SgwSourceFilter>(
                            value = f,
                            label = team,
                            iconRes = SgwFilterIcons.sourceIconRes(f),
                        ),
                    )
                }
            }
            val regionDropdownOptions = SgwRegionFilter.entries.map { reg ->
                val label = when (reg) {
                    SgwRegionFilter.ALL -> stringResource(R.string.sgw_filter_all_regions)
                    SgwRegionFilter.USA -> "USA"
                    SgwRegionFilter.EUR -> "EUR"
                    SgwRegionFilter.JPN -> "JPN"
                    SgwRegionFilter.WW -> "WW"
                    SgwRegionFilter.BRA -> "BRA"
                    SgwRegionFilter.KOR -> "KOR"
                }
                StormDropdownOption(
                    value = reg,
                    label = label,
                    iconRes = SgwFilterIcons.regionIconRes(reg),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StormPlatformDropdown(
                    selectedValue = statusFilter,
                    options = statusDropdownOptions,
                    onSelected = { statusFilter = it },
                    isActive = statusFilter != SgwSourceFilter.All,
                    modifier = Modifier.weight(1f),
                )
                StormPlatformDropdown(
                    selectedValue = regionFilter,
                    options = regionDropdownOptions,
                    onSelected = { regionFilter = it },
                    isActive = regionFilter != SgwRegionFilter.ALL,
                    modifier = Modifier.weight(1f),
                )
            }

            // Active Download Strip when details panel is closed or showing another game
            val activeDownload = state.activeDownload
            if (activeDownload != null && selectedItem?.entry?.key != activeDownload.itemKey) {
                SgwGlobalDownloadBar(
                    downloadProgress = activeDownload,
                    onCancelDownload = onCancelDownload,
                )
            }

            // Operation Result Feedback Banner
            if (!state.lastStatusMessage.isNullOrBlank()) {
                val bgColor = if (!state.lastStatusIsError) colors.greenDim else colors.surface2
                val borderColor = if (!state.lastStatusIsError) colors.green else colors.red
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.lastStatusMessage,
                        color = colors.text,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        tint = colors.text2,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onDismissStatus() },
                    )
                }
            }

            // Responsive Split Container (Portrait: collapsible details card above list; Landscape: 2-pane split)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val isSplitLandscape = maxWidth >= 680.dp

                val listPane: @Composable (Modifier) -> Unit = { listMod ->
                    SgwListPane(
                        modifier = listMod,
                        state = state,
                        q = q,
                        hasActiveFilter = hasActiveFilter,
                        catalogItems = evaluatedCatalogItems,
                        updateItems = filteredUpdates,
                        selectedKey = selectedItem?.key,
                        highlightedRomUri = highlightedRomUri,
                        pills = pills,
                        imageLoader = sgwImageLoader,
                        boxArtIndexReady = boxArtIndexReady,
                        resolveCoverCandidates = resolveCoverCandidates,
                        onCoverLoadSuccess = onCoverLoadSuccess,
                        onCoverLoadError = onCoverLoadError,
                        onSelectItem = { key ->
                            selectedItemKey = if (selectedItemKey == key && !isSplitLandscape) null else key
                        },
                        onActionClick = triggerDownloadOrUpdate,
                        onRefresh = onRefresh,
                        onResetFilters = {
                            statusFilter = SgwSourceFilter.All
                            regionFilter = SgwRegionFilter.ALL
                            onSearchQueryChanged("")
                        },
                    )
                }

                if (isSplitLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listPane(Modifier.weight(0.56f).fillMaxHeight())
                        Box(modifier = Modifier.weight(0.44f).fillMaxHeight()) {
                            if (selectedItem != null) {
                                SgwSelectedDetailsCard(
                                    item = selectedItem,
                                    isBusy = isBusy,
                                    downloadProgress = state.activeDownload,
                                    fallbackCoverUrl = state.fallbackCoverByItemKey[selectedItem.entry.key],
                                    pills = pills,
                                    imageLoader = sgwImageLoader,
                                    boxArtIndexReady = boxArtIndexReady,
                                    resolveCoverCandidates = resolveCoverCandidates,
                                    onCoverLoadSuccess = onCoverLoadSuccess,
                                    onCoverLoadError = onCoverLoadError,
                                    showCloseButton = false,
                                    onClose = { selectedItemKey = null },
                                    onActionClick = { triggerDownloadOrUpdate(selectedItem.entry, selectedItem.updateInfo) },
                                    onCancelDownload = onCancelDownload,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                SgwDetailsPlaceholderCard(modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AnimatedVisibility(visible = selectedItem != null) {
                            selectedItem?.let { item ->
                                SgwSelectedDetailsCard(
                                    item = item,
                                    isBusy = isBusy,
                                    downloadProgress = state.activeDownload,
                                    fallbackCoverUrl = state.fallbackCoverByItemKey[item.entry.key],
                                    pills = pills,
                                    imageLoader = sgwImageLoader,
                                    boxArtIndexReady = boxArtIndexReady,
                                    resolveCoverCandidates = resolveCoverCandidates,
                                    onCoverLoadSuccess = onCoverLoadSuccess,
                                    onCoverLoadError = onCoverLoadError,
                                    showCloseButton = true,
                                    onClose = { selectedItemKey = null },
                                    onActionClick = { triggerDownloadOrUpdate(item.entry, item.updateInfo) },
                                    onCancelDownload = onCancelDownload,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .heightIn(max = 290.dp),
                                )
                            }
                        }
                        listPane(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }

        // 3. Bottom Sort & Count Bar + UnifiedBackButton Bar (STORM DS parity)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WatermelonRowSeparator()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                        .clickable { showSortDialog = true }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FilterList,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(sortMode.labelRes),
                        color = colors.green,
                        fontFamily = Manrope,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }

                if (hasActiveFilter) {
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                            .clickable {
                                statusFilter = SgwSourceFilter.All
                                regionFilter = SgwRegionFilter.ALL
                                onSearchQueryChanged("")
                            }
                            .padding(horizontal = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_filter_reset),
                            color = colors.text2,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Text(
                    text = stringResource(R.string.sgw_shown_count_fmt, visibleCount, rawTotalForTab),
                    color = colors.text2,
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            WatermelonRowSeparator()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bg)
                    .padding(vertical = if (androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }) 4.dp else 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                UnifiedBackButton(onClick = onBack)
            }
        }
        }

        if (showSortDialog) {
            StormModalDialog(
                onDismissRequest = { showSortDialog = false },
                backgroundColor = colors.surface,
                contentColor = colors.text,
                title = {
                    Text(
                        text = stringResource(R.string.sgw_sort_dialog_title),
                        color = colors.text,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SgwSortMode.entries.forEach { mode ->
                            val selected = mode == sortMode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colors.greenDim else Color.Transparent)
                                    .clickable {
                                        sortMode = mode
                                        showSortDialog = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(mode.labelRes),
                                    color = if (selected) colors.green else colors.text,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.5.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = colors.green,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp, bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface2)
                            .clickable { showSortDialog = false }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                        )
                    }
                },
            )
        }

        pendingChoicesDialog?.let { (item, choices, replacingRom) ->
            StormModalDialog(
                onDismissRequest = { pendingChoicesDialog = null },
                backgroundColor = colors.surface,
                contentColor = colors.text,
                title = {
                    Text(
                        text = item.title,
                        color = colors.text,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        choices.forEach { choice ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                                    .clickable {
                                        pendingChoicesDialog = null
                                        onInstallOrUpdate(item, choice, replacingRom)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = choice.label,
                                        color = colors.text,
                                        fontFamily = Manrope,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp,
                                        softWrap = true,
                                    )
                                    if (choice.sizeLabel.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = choice.sizeLabel,
                                            color = colors.text3,
                                            fontFamily = WatermelonMono,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp, bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface2)
                            .clickable { pendingChoicesDialog = null }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun SgwListPane(
    modifier: Modifier,
    state: SgwStoreUiState,
    q: String,
    hasActiveFilter: Boolean,
    catalogItems: List<SgwSelectedItem.Catalog>,
    updateItems: List<SgwSelectedItem.Update>,
    selectedKey: String?,
    highlightedRomUri: String?,
    pills: StormPillPalette,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwStoreItem) -> List<String>,
    onCoverLoadSuccess: (SgwStoreItem, String) -> Unit,
    onCoverLoadError: (SgwStoreItem, String) -> Unit,
    onSelectItem: (String) -> Unit,
    onActionClick: (SgwStoreItem, SgwGameUpdateInfo?) -> Unit,
    onRefresh: () -> Unit,
    onResetFilters: () -> Unit,
) {
    val colors = watermelon
    val initialEmpty = state.isLoading && state.allCatalogItems.isEmpty()

    when {
        initialEmpty -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.green)
            }
        }
        state.filter == SgwStoreTab.UPDATES -> {
            if (updateItems.isEmpty()) {
                val hasCatalogError = state.allUpdateItems.isEmpty() && state.errorMessage != null
                val message = when {
                    hasActiveFilter -> stringResource(R.string.no_roms_found)
                    hasCatalogError -> state.errorMessage.orEmpty()
                    else -> stringResource(R.string.sgw_no_updates_found)
                }
                SgwEmptyState(
                    modifier = modifier,
                    message = message,
                    actionLabel = when {
                        hasActiveFilter -> stringResource(R.string.sgw_filter_reset)
                        hasCatalogError -> stringResource(R.string.retry)
                        else -> null
                    },
                    isLoading = state.isLoading,
                    onAction = {
                        if (hasActiveFilter) onResetFilters() else onRefresh()
                    },
                )
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(highlightedRomUri, updateItems) {
                    val targetUri = highlightedRomUri ?: return@LaunchedEffect
                    val idx = updateItems.indexOfFirst { it.update.romUri == targetUri }
                    if (idx >= 0) {
                        listState.animateScrollToItem(idx)
                    }
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = modifier,
                ) {
                    items(updateItems, key = { it.key }) { item ->
                        SgwGameCard(
                            entry = item.update.storeItem,
                            installStatus = SgwEntryInstallStatus.UPDATE_AVAILABLE,
                            updateInfo = item.update,
                            isSelected = selectedKey == item.key,
                            highlighted = highlightedRomUri != null && item.update.romUri == highlightedRomUri,
                            downloadingThis = state.activeDownload?.itemKey == item.update.storeItem.key,
                            busy = state.activeDownload != null,
                            fallbackCoverUrl = state.fallbackCoverByItemKey[item.update.storeItem.key],
                            pills = pills,
                            imageLoader = imageLoader,
                            boxArtIndexReady = boxArtIndexReady,
                            resolveCoverCandidates = resolveCoverCandidates,
                            onCoverLoadSuccess = onCoverLoadSuccess,
                            onCoverLoadError = onCoverLoadError,
                            onSelect = { onSelectItem(item.key) },
                            onActionClick = { onActionClick(item.update.storeItem, item.update) },
                        )
                    }
                }
            }
        }
        else -> {
            if (catalogItems.isEmpty()) {
                val rawListEmpty = when (state.filter) {
                    SgwStoreTab.ALL -> state.allCatalogItems.isEmpty()
                    SgwStoreTab.SATURN,
                    SgwStoreTab.VSATURN,
                    SgwStoreTab.HISATURN -> state.saturnCount == 0
                    SgwStoreTab.STV -> state.stvCount == 0
                    SgwStoreTab.TRANSLATIONS -> state.translationsCount == 0
                    SgwStoreTab.UPDATES -> true
                }
                val hasCatalogError = rawListEmpty && state.errorMessage != null
                val message = when {
                    hasActiveFilter || q.isNotBlank() -> stringResource(R.string.no_roms_found)
                    hasCatalogError -> state.errorMessage.orEmpty()
                    else -> stringResource(R.string.sgw_empty_catalog)
                }
                SgwEmptyState(
                    modifier = modifier,
                    message = message,
                    actionLabel = when {
                        hasActiveFilter -> stringResource(R.string.sgw_filter_reset)
                        rawListEmpty -> stringResource(R.string.retry)
                        else -> null
                    },
                    isLoading = state.isLoading,
                    onAction = {
                        if (hasActiveFilter) onResetFilters() else onRefresh()
                    },
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = modifier,
                ) {
                    items(catalogItems, key = { it.key }) { item ->
                        SgwGameCard(
                            entry = item.entry,
                            installStatus = item.installStatus,
                            updateInfo = item.updateInfo,
                            isSelected = selectedKey == item.key,
                            highlighted = false,
                            downloadingThis = state.activeDownload?.itemKey == item.entry.key,
                            busy = state.activeDownload != null,
                            fallbackCoverUrl = state.fallbackCoverByItemKey[item.entry.key],
                            pills = pills,
                            imageLoader = imageLoader,
                            boxArtIndexReady = boxArtIndexReady,
                            resolveCoverCandidates = resolveCoverCandidates,
                            onCoverLoadSuccess = onCoverLoadSuccess,
                            onCoverLoadError = onCoverLoadError,
                            onSelect = { onSelectItem(item.key) },
                            onActionClick = {
                                if (item.installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE) {
                                    onActionClick(item.entry, item.updateInfo)
                                } else if (item.installStatus == SgwEntryInstallStatus.NOT_INSTALLED && item.entry.canDownload) {
                                    onActionClick(item.entry, null)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SgwGameCard(
    entry: SgwStoreItem,
    installStatus: SgwEntryInstallStatus,
    updateInfo: SgwGameUpdateInfo?,
    isSelected: Boolean,
    highlighted: Boolean,
    downloadingThis: Boolean,
    busy: Boolean,
    fallbackCoverUrl: String?,
    pills: StormPillPalette,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwStoreItem) -> List<String>,
    onCoverLoadSuccess: (SgwStoreItem, String) -> Unit,
    onCoverLoadError: (SgwStoreItem, String) -> Unit,
    onSelect: () -> Unit,
    onActionClick: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current

    val cleanVersion = SgwVersionComparator.cleanVersionString(entry.version).ifBlank { "1.0" }
    val cleanTransVer = SgwVersionComparator.cleanVersionString(entry.effectiveTranslationVersion)
    val localVerClean = updateInfo?.currentVersion?.let(SgwVersionComparator::cleanVersionString)?.ifBlank { null }
    val remoteVerClean = updateInfo?.latestVersion?.let(SgwVersionComparator::cleanVersionString)?.ifBlank { null }
        ?: SgwVersionComparator.cleanVersionString(entry.effectiveVersion).ifBlank { "1.0" }
    val sizeText = when {
        entry.fileSizeBytes > 0L -> Formatter.formatShortFileSize(context, entry.fileSizeBytes)
        entry.sizeLabel.isNotBlank() -> entry.sizeLabel
        else -> ""
    }

    val borderWidth = if (isSelected || highlighted) 1.7.dp else 1.dp
    val borderColor = when {
        isSelected || highlighted -> colors.green
        installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE -> colors.green.copy(alpha = 0.65f)
        else -> colors.line
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlighted) colors.greenDim else colors.surface)
            .border(borderWidth, borderColor, RoundedCornerShape(10.dp))
            .clickable { onSelect() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Box Art Cover + Saturn corner pill (STORM DS layout with Saturn covers)
        Box(
            modifier = Modifier
                .width(64.dp)
                .aspectRatio(SaturnBoxArtAspectRatio),
        ) {
            SgwEntryCoverBox(
                entry = entry,
                fallbackCoverUrl = fallbackCoverUrl,
                imageLoader = imageLoader,
                boxArtIndexReady = boxArtIndexReady,
                resolveCoverCandidates = resolveCoverCandidates,
                onCoverLoadSuccess = onCoverLoadSuccess,
                onCoverLoadError = onCoverLoadError,
                isUpdate = installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.width(11.dp))

        // Middle: Title + Row 1 Color Pills + Row 2 Color Pills + Update reason + Monospace Serial/Code
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = entry.title,
                color = colors.text,
                fontFamily = Manrope,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                lineHeight = 16.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Row 1: Version, Translation Version / CodeName, Size
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val versionBadgeText = if (updateInfo != null && !localVerClean.isNullOrBlank()) {
                    "$localVerClean -> $remoteVerClean"
                } else {
                    cleanVersion
                }
                StormColorPill(
                    text = versionBadgeText,
                    bg = pills.cyanBg,
                    textColor = pills.cyanText,
                    fontSize = 9.5.sp,
                    mono = true,
                )

                if (cleanTransVer.isNotBlank()) {
                    StormColorPill(
                        text = stringResource(R.string.sgw_translation_ver_short, cleanTransVer),
                        bg = pills.purpleBg,
                        textColor = pills.purpleText,
                        fontSize = 9.5.sp,
                    )
                } else if (entry.codeName.isNotBlank()) {
                    StormColorPill(
                        text = entry.codeName,
                        bg = pills.purpleBg,
                        textColor = pills.purpleText,
                        fontSize = 9.5.sp,
                        mono = true,
                    )
                }

                if (sizeText.isNotBlank()) {
                    StormColorPill(
                        text = sizeText,
                        bg = pills.amberBg,
                        textColor = pills.amberText,
                        fontSize = 9.5.sp,
                    )
                }
            }

            // Row 2: Region, Translator, Translation Type & Progress
            val hasRow2 = entry.regions.isNotEmpty() ||
                entry.effectiveTranslator.isNotBlank() ||
                entry.translationType.isNotBlank() ||
                entry.translationProgress.isNotBlank()

            if (hasRow2) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val canonicalRegions = SgwVersionComparator.extractCanonicalRegions(entry.regions, "${entry.title} ${entry.rawTitle}")
                    if (canonicalRegions.isNotEmpty()) {
                        StormColorPill(
                            text = canonicalRegions.joinToString(", "),
                            bg = pills.blueBg,
                            textColor = pills.blueText,
                            fontSize = 9.5.sp,
                        )
                    }
                    if (entry.effectiveTranslator.isNotBlank()) {
                        StormColorPill(
                            text = entry.effectiveTranslator,
                            bg = pills.emeraldBg,
                            textColor = if (entry.isStormTeam) pills.stormTeamText else pills.emeraldText,
                            fontSize = 9.5.sp,
                        )
                    }
                    val typePart = entry.translationType.takeIf { it.isNotBlank() }?.let { formatTranslationType(it) }
                    val progPart = entry.translationProgress.takeIf { it.isNotBlank() }?.let {
                        if (it.endsWith("%")) it else "$it%"
                    }
                    val typeProgText = listOfNotNull(typePart, progPart).joinToString(" ")
                    if (typeProgText.isNotBlank()) {
                        StormColorPill(
                            text = typeProgText,
                            bg = pills.purpleBg,
                            textColor = pills.purpleText,
                            fontSize = 9.5.sp,
                        )
                    }
                }
            }

            if (updateInfo != null) {
                val reasonText = when (updateInfo.updateKind) {
                    SgwUpdateKind.TRANSLATION_UPDATE -> stringResource(R.string.sgw_reason_trans_update)
                    SgwUpdateKind.CATALOG_VERSION -> stringResource(R.string.sgw_reason_new_version)
                    SgwUpdateKind.TRANSLATION_AVAILABLE -> stringResource(R.string.sgw_reason_rus_available)
                }
                Text(
                    text = reasonText,
                    color = pills.emeraldText,
                    fontFamily = Manrope,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val serialLine = listOfNotNull(
                entry.serialId.takeIf { it.isNotBlank() },
                entry.codeName.takeIf { it.isNotBlank() && it != entry.serialId },
            ).distinct().joinToString(" · ")
            if (serialLine.isNotBlank()) {
                Text(
                    text = serialLine,
                    color = colors.text3,
                    fontFamily = WatermelonMono,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        // Right: Compact Action Pill (exact STORM DS parity)
        when {
            downloadingThis -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(pills.amberBg)
                        .border(1.dp, pills.amberText.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_downloading_short),
                        color = pills.amberText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
            installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (busy) colors.surface3 else colors.green)
                        .bouncingClickable(enabled = !busy, onClick = onActionClick)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_update_replace_action),
                        color = MaterialTheme.colors.onPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
            installStatus == SgwEntryInstallStatus.INSTALLED -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(pills.emeraldBg)
                        .border(1.dp, pills.emeraldText.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_status_installed),
                        color = pills.emeraldText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                    )
                }
            }
            else -> {
                val canClick = !busy && entry.canDownload
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 82.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (!canClick) colors.surface3 else colors.red)
                        .bouncingClickable(enabled = canClick, onClick = onActionClick)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.sgw_download_action),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SgwSelectedDetailsCard(
    item: SgwSelectedItem,
    isBusy: Boolean,
    downloadProgress: SgwDownloadProgress?,
    fallbackCoverUrl: String?,
    pills: StormPillPalette,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwStoreItem) -> List<String>,
    onCoverLoadSuccess: (SgwStoreItem, String) -> Unit,
    onCoverLoadError: (SgwStoreItem, String) -> Unit,
    showCloseButton: Boolean,
    onClose: () -> Unit,
    onActionClick: () -> Unit,
    onCancelDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val entry = item.entry
    val scrollState = rememberScrollState()

    var copiedId by remember(entry.key, entry.serialId) { mutableStateOf(false) }
    LaunchedEffect(copiedId) {
        if (copiedId) {
            delay(1600L)
            copiedId = false
        }
    }

    val cleanVersion = SgwVersionComparator.cleanVersionString(entry.version).ifBlank { "1.0" }
    val cleanTransVer = SgwVersionComparator.cleanVersionString(entry.effectiveTranslationVersion)
    val copyTarget = entry.serialId.takeIf { it.isNotBlank() }
        ?: entry.codeName.takeIf { it.isNotBlank() }
    val sizeText = when {
        entry.fileSizeBytes > 0L -> Formatter.formatShortFileSize(context, entry.fileSizeBytes)
        entry.sizeLabel.isNotBlank() -> entry.sizeLabel
        else -> ""
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(1.5.dp, colors.green, RoundedCornerShape(12.dp))
            .verticalScroll(scrollState)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header Row: Cover + Title + Pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(SaturnBoxArtAspectRatio),
            ) {
                SgwEntryCoverBox(
                    entry = entry,
                    fallbackCoverUrl = fallbackCoverUrl,
                    imageLoader = imageLoader,
                    boxArtIndexReady = boxArtIndexReady,
                    resolveCoverCandidates = resolveCoverCandidates,
                    onCoverLoadSuccess = onCoverLoadSuccess,
                    onCoverLoadError = onCoverLoadError,
                    isUpdate = item.installStatus == SgwEntryInstallStatus.UPDATE_AVAILABLE,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = entry.title,
                        color = colors.text,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        lineHeight = 18.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (showCloseButton) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = colors.text3,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { onClose() },
                        )
                    }
                }

                // Badges Row 1
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StormColorPill(
                        text = "${stringResource(R.string.sgw_meta_version)}: $cleanVersion",
                        bg = pills.cyanBg,
                        textColor = pills.cyanText,
                        fontSize = 10.sp,
                    )
                    if (entry.codeName.isNotBlank()) {
                        StormColorPill(
                            text = entry.codeName,
                            bg = pills.purpleBg,
                            textColor = pills.purpleText,
                            fontSize = 10.sp,
                            mono = true,
                        )
                    }
                    if (sizeText.isNotBlank()) {
                        StormColorPill(
                            text = sizeText,
                            bg = pills.amberBg,
                            textColor = pills.amberText,
                            fontSize = 10.sp,
                        )
                    }
                }

                // Badges Row 2
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val canonicalDetailsRegions = SgwVersionComparator.extractCanonicalRegions(entry.regions, "${entry.title} ${entry.rawTitle}")
                    if (canonicalDetailsRegions.isNotEmpty()) {
                        StormColorPill(
                            text = canonicalDetailsRegions.joinToString(", "),
                            bg = pills.blueBg,
                            textColor = pills.blueText,
                            fontSize = 10.sp,
                        )
                    }
                    if (entry.effectiveTranslator.isNotBlank()) {
                        StormColorPill(
                            text = entry.effectiveTranslator,
                            bg = pills.emeraldBg,
                            textColor = if (entry.isStormTeam) pills.stormTeamText else pills.emeraldText,
                            fontSize = 10.sp,
                        )
                    }
                    val typeStr = entry.translationType.takeIf { it.isNotBlank() }?.let { formatTranslationType(it) }
                    val progStr = entry.translationProgress.takeIf { it.isNotBlank() }?.let {
                        if (it.endsWith("%")) it else "$it%"
                    }
                    val coverageLabel = listOfNotNull(typeStr, progStr).joinToString(" ")
                    if (coverageLabel.isNotBlank()) {
                        StormColorPill(
                            text = coverageLabel,
                            bg = pills.purpleBg,
                            textColor = pills.purpleText,
                            fontSize = 10.sp,
                        )
                    }
                    if (cleanTransVer.isNotBlank()) {
                        StormColorPill(
                            text = stringResource(R.string.sgw_translation_ver_short, cleanTransVer),
                            bg = pills.purpleBg,
                            textColor = pills.purpleText,
                            fontSize = 10.sp,
                        )
                    }
                }

                // Platform + Copyable Title ID
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StormColorPill(
                        text = entry.platformName,
                        bg = pills.cyanBg,
                        textColor = pills.cyanText,
                        fontSize = 9.5.sp,
                    )
                    if (copyTarget != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(colors.surface2)
                                .border(0.8.dp, colors.line, RoundedCornerShape(5.dp))
                                .clickable {
                                    clipboard.setText(AnnotatedString(copyTarget))
                                    copiedId = true
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "ID: $copyTarget",
                                color = pills.blueText,
                                fontFamily = WatermelonMono,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Icon(
                                imageVector = if (copiedId) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.sgw_copy_id),
                                tint = if (copiedId) pills.emeraldText else colors.text3,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = stringResource(if (copiedId) R.string.sgw_copied else R.string.sgw_copy_id),
                                color = if (copiedId) pills.emeraldText else colors.text2,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        // Update Diff / Save Migration Hint
        item.updateInfo?.let { upd ->
            val localVer = SgwVersionComparator.cleanVersionString(upd.currentVersion).ifBlank { "1.0" }
            val remoteVer = SgwVersionComparator.cleanVersionString(upd.latestVersion).ifBlank { "1.0" }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(pills.emeraldBg)
                    .border(0.8.dp, pills.emeraldText.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "$localVer -> $remoteVer",
                    color = pills.emeraldText,
                    fontFamily = WatermelonMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                )
                Text(
                    text = stringResource(R.string.sgw_save_preserve_hint),
                    color = colors.text2,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                )
            }
        }

        // Description / Changelog (always expanded like STORM DS)
        val notes = entry.translationNotes.trim()
        if (notes.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.sgw_details_description_title),
                    color = colors.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                )
                Text(
                    text = notes,
                    color = colors.text2,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }

        // Action Button or Live Progress Bar for Selected Entry
        val isDownloadingThis = downloadProgress != null && downloadProgress.itemKey == entry.key
        if (isDownloadingThis && downloadProgress != null) {
            SgwInlineDownloadProgress(
                downloadProgress = downloadProgress,
                onCancelDownload = onCancelDownload,
            )
        } else {
            when (item.installStatus) {
                SgwEntryInstallStatus.UPDATE_AVAILABLE -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isBusy) colors.surface3 else colors.green)
                            .bouncingClickable(enabled = !isBusy, onClick = onActionClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_update_replace_action),
                            color = MaterialTheme.colors.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
                SgwEntryInstallStatus.INSTALLED -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(pills.emeraldBg)
                            .border(1.dp, pills.emeraldText.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_status_installed),
                            color = pills.emeraldText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
                SgwEntryInstallStatus.NOT_INSTALLED -> {
                    val canClick = !isBusy && entry.canDownload
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (!canClick) colors.surface3 else colors.red)
                            .bouncingClickable(enabled = canClick, onClick = onActionClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_download_action),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SgwDetailsPlaceholderCard(modifier: Modifier = Modifier) {
    val colors = watermelon
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.CloudDownload,
            contentDescription = null,
            tint = colors.green.copy(alpha = 0.7f),
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.sgw_select_game_hint),
            color = colors.text2,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SgwInlineDownloadProgress(
    downloadProgress: SgwDownloadProgress,
    onCancelDownload: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    val dlStr = Formatter.formatShortFileSize(context, downloadProgress.bytesDownloaded)
    val totStr = if (downloadProgress.totalBytes > 0L) {
        " / ${Formatter.formatShortFileSize(context, downloadProgress.totalBytes)}"
    } else {
        ""
    }
    val frac = if (downloadProgress.totalBytes > 0L) {
        (downloadProgress.bytesDownloaded.toFloat() / downloadProgress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface2)
            .border(1.dp, colors.green, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (frac != null) {
            LinearProgressIndicator(
                progress = frac,
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${downloadProgress.stageLabel}: $dlStr$totStr",
                color = colors.text2,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface3)
                    .clickable { onCancelDownload() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(R.string.cancel),
                    color = colors.red,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun SgwGlobalDownloadBar(
    downloadProgress: SgwDownloadProgress,
    onCancelDownload: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface2)
            .border(1.dp, colors.green, RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = downloadProgress.title,
                    color = colors.text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val dlStr = Formatter.formatShortFileSize(context, downloadProgress.bytesDownloaded)
                val totStr = if (downloadProgress.totalBytes > 0L) {
                    " / ${Formatter.formatShortFileSize(context, downloadProgress.totalBytes)}"
                } else {
                    ""
                }
                Text(
                    text = "${downloadProgress.stageLabel}: $dlStr$totStr",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colors.text2,
                    fontSize = 11.sp,
                )
            }
            Text(
                text = stringResource(R.string.cancel),
                color = colors.red,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                modifier = Modifier
                    .clickable { onCancelDownload() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        val frac = if (downloadProgress.totalBytes > 0L) {
            (downloadProgress.bytesDownloaded.toFloat() / downloadProgress.totalBytes.toFloat()).coerceIn(0f, 1f)
        } else null
        if (frac != null) {
            LinearProgressIndicator(
                progress = frac,
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(
                color = colors.green,
                backgroundColor = colors.surface3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SgwFilterChip(
    label: String,
    selected: Boolean,
    @androidx.annotation.DrawableRes iconRes: Int? = null,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.greenDim else colors.surface)
            .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (iconRes != null) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(id = iconRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
            }
            Text(
                text = label,
                color = if (selected) colors.green else colors.text2,
                fontFamily = Manrope,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SgwEmptyState(
    modifier: Modifier,
    message: String,
    actionLabel: String?,
    isLoading: Boolean,
    onAction: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                color = colors.text2,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
            )
            if (!actionLabel.isNullOrBlank()) {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isLoading) colors.surface3 else colors.red)
                        .clickable(enabled = !isLoading, onClick = onAction)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = actionLabel,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SgwEntryCoverBox(
    entry: SgwStoreItem,
    fallbackCoverUrl: String?,
    imageLoader: ImageLoader,
    boxArtIndexReady: Boolean,
    resolveCoverCandidates: suspend (SgwStoreItem) -> List<String>,
    onCoverLoadSuccess: (SgwStoreItem, String) -> Unit,
    onCoverLoadError: (SgwStoreItem, String) -> Unit,
    isUpdate: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
    val initialUrls = remember(entry.key, entry.coverUrl, fallbackCoverUrl) {
        listOfNotNull(
            entry.coverUrl?.takeIf { it.isNotBlank() },
            fallbackCoverUrl?.takeIf { it.isNotBlank() },
        ).distinct()
    }
    var candidateUrls by remember(entry.key, entry.coverUrl, fallbackCoverUrl, entry.codeName, entry.regions) {
        mutableStateOf(initialUrls)
    }
    var candidateIndex by remember(entry.key, entry.coverUrl, fallbackCoverUrl, entry.codeName, entry.regions) {
        mutableIntStateOf(0)
    }
    var fallbackProbeKey by remember(entry.key, entry.coverUrl, fallbackCoverUrl, entry.codeName, entry.regions) {
        mutableIntStateOf(0)
    }
    LaunchedEffect(entry.key, entry.coverUrl, fallbackCoverUrl, entry.codeName, entry.regions, boxArtIndexReady, fallbackProbeKey) {
        val resolved = (resolveCoverCandidates(entry) + listOfNotNull(fallbackCoverUrl?.takeIf { it.isNotBlank() })).distinct()
        if (resolved.isNotEmpty() && resolved != candidateUrls) {
            val prevSize = candidateUrls.size
            val samePrefix = prevSize > 0 && resolved.size >= prevSize &&
                candidateUrls.indices.all { resolved[it] == candidateUrls[it] }
            candidateUrls = resolved
            candidateIndex = if (samePrefix && candidateIndex < resolved.size) {
                candidateIndex
            } else {
                0
            }
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = when {
                isUpdate -> Icons.Filled.SystemUpdateAlt
                entry.hasRussian -> Icons.Filled.Translate
                else -> Icons.Filled.CloudDownload
            },
            contentDescription = null,
            tint = when {
                isUpdate || entry.hasRussian -> colors.green
                else -> colors.red
            },
            modifier = Modifier.size(24.dp),
        )
        val currentUrl = candidateUrls.getOrNull(candidateIndex)
        if (!currentUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(currentUrl)
                    .size(256, 256)
                    .precision(Precision.INEXACT)
                    .allowRgb565(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .crossfade(120)
                    .listener(
                        onSuccess = { _, _ ->
                            onCoverLoadSuccess(entry, currentUrl)
                        },
                        onError = { _, errorResult ->
                            val httpCode = (errorResult.throwable as? coil.network.HttpException)?.response?.code
                            if (httpCode == 404 || httpCode == 410) {
                                onCoverLoadError(entry, currentUrl)
                            }
                            if (candidateIndex + 1 < candidateUrls.size) {
                                candidateIndex++
                            } else {
                                candidateIndex = candidateUrls.size
                                if (fallbackProbeKey < 2) {
                                    fallbackProbeKey++
                                }
                            }
                        },
                    )
                    .build(),
                imageLoader = imageLoader,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun SgwStoreItem.matchesQuery(lowerQuery: String): Boolean {
    return title.lowercase(Locale.ROOT).contains(lowerQuery) ||
        rawTitle.lowercase(Locale.ROOT).contains(lowerQuery) ||
        codeName.lowercase(Locale.ROOT).contains(lowerQuery) ||
        serialId.lowercase(Locale.ROOT).contains(lowerQuery) ||
        effectiveTranslator.lowercase(Locale.ROOT).contains(lowerQuery) ||
        regions.any { it.lowercase(Locale.ROOT).contains(lowerQuery) }
}

private fun SgwStoreItem.matchesRegionFilter(regionFilter: SgwRegionFilter): Boolean {
    val targetTag = regionFilter.tag ?: return true
    val canonical = SgwVersionComparator.extractCanonicalRegions(regions, "$title $rawTitle")
    return targetTag in canonical
}

@Composable
private fun formatTranslationType(raw: String): String {
    val normalized = raw.trim().uppercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
    return when (normalized) {
        "TEXT_AND_TEXTURES" -> stringResource(R.string.sgw_trans_type_text_and_textures)
        "TEXT_ONLY", "TEXT" -> stringResource(R.string.sgw_trans_type_text_only)
        "TEXT_AND_VOICE" -> stringResource(R.string.sgw_trans_type_text_and_voice)
        "FULL", "TEXT_TEXTURES_VOICE" -> stringResource(R.string.sgw_trans_type_full)
        "VOICE", "VOICE_ONLY" -> stringResource(R.string.sgw_trans_type_voice)
        "SUBTITLES" -> stringResource(R.string.sgw_trans_type_subtitles)
        else -> raw.trim()
    }
}
