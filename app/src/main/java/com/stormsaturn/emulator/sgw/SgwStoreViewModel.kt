package com.stormsaturn.emulator.sgw

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

enum class SgwStoreTab {
    ALL,
    SATURN,
    VSATURN,
    HISATURN,
    STV,
    TRANSLATIONS,
    UPDATES,
}

typealias SgwCatalogFilter = SgwStoreTab

data class SgwStoreUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val filter: SgwStoreTab = SgwStoreTab.ALL,
    val allCatalogItems: List<SgwStoreItem> = emptyList(),
    val items: List<SgwStoreItem> = emptyList(),
    val allUpdateItems: List<SgwGameUpdateInfo> = emptyList(),
    val updateItems: List<SgwGameUpdateInfo> = emptyList(),
    val totalCatalogCount: Int = 0,
    val allCount: Int = 0,
    val saturnCount: Int = 0,
    val stvCount: Int = 0,
    val translationsCount: Int = 0,
    val updatesCount: Int = 0,
    val matchedLocalRomByItemKey: Map<String, Rom> = emptyMap(),
    val updatesByItemKey: Map<String, SgwGameUpdateInfo> = emptyMap(),
    val localRomByUri: Map<String, Rom> = emptyMap(),
    val installedRecordByItemKey: Map<String, SgwInstalledRecord> = emptyMap(),
    val fallbackCoverByItemKey: Map<String, String> = emptyMap(),
    val activeDownload: SgwDownloadProgress? = null,
    val lastStatusMessage: String? = null,
    val lastStatusIsError: Boolean = false,
)

@HiltViewModel
class SgwStoreViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val romsRepository: RomsRepository,
    private val settingsRepository: SettingsRepository,
    private val boxArtRepository: BoxArtRepository,
) : ViewModel() {

    private val rawCatalog = MutableStateFlow<List<SgwStoreItem>>(emptyList())
    private val fallbackCovers = MutableStateFlow<Map<String, String>>(emptyMap())
    private val isLoading = MutableStateFlow(true)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val filter = MutableStateFlow(SgwStoreTab.ALL)
    private val activeDownload = MutableStateFlow<SgwDownloadProgress?>(null)
    private val statusMessage = MutableStateFlow<Pair<String, Boolean>?>(null)

    private var downloadJob: Job? = null
    @Volatile
    private var downloadCancelled = false

    val imageHttpClient: OkHttpClient = SgwApiClient.imageClient
    val boxArtIndexReady: StateFlow<Boolean> = boxArtRepository.indexReady

    val uiState: StateFlow<SgwStoreUiState> = combine(
        rawCatalog,
        fallbackCovers,
        isLoading,
        errorMessage,
        searchQuery,
        filter,
        romsRepository.getRoms(),
        activeDownload,
        statusMessage,
        SgwInstalledIndexStore.revisionFlow,
    ) { values: Array<Any?> ->
        @Suppress("UNCHECKED_CAST")
        val catalog = values[0] as List<SgwStoreItem>
        @Suppress("UNCHECKED_CAST")
        val coverMap = values[1] as Map<String, String>
        val loading = values[2] as Boolean
        val error = values[3] as String?
        val query = values[4] as String
        val activeFilter = values[5] as SgwStoreTab
        @Suppress("UNCHECKED_CAST")
        val localRoms = values[6] as List<Rom>
        val download = values[7] as SgwDownloadProgress?
        @Suppress("UNCHECKED_CAST")
        val status = values[8] as Pair<String, Boolean>?

        val matchResult = SgwGameUpdateChecker.matchLocalRomsToCatalog(context, localRoms, catalog)
        val localByUri = localRoms.associateBy { it.uri.toString() }

        val allCount = catalog.size
        val saturnCount = catalog.count { it.platform.matchesFilter(SgwPlatform.SATURN) }
        val stvCount = catalog.count { it.platform.matchesFilter(SgwPlatform.STV) }
        val translationsCount = catalog.count { it.hasRussian }
        val updatesListAll = matchResult.updatesByRomUri.values.distinctBy { it.storeItem.key }
        val updatesCount = updatesListAll.size

        val normQuery = query.trim().lowercase()
        val filteredItems = catalog.filter { item ->
            val matchesFilter = when (activeFilter) {
                SgwStoreTab.ALL -> true
                SgwStoreTab.SATURN -> item.platform.matchesFilter(SgwPlatform.SATURN)
                SgwStoreTab.VSATURN -> item.platform.matchesFilter(SgwPlatform.V_SATURN)
                SgwStoreTab.HISATURN -> item.platform.matchesFilter(SgwPlatform.HI_SATURN)
                SgwStoreTab.STV -> item.platform.matchesFilter(SgwPlatform.STV)
                SgwStoreTab.TRANSLATIONS -> item.hasRussian
                SgwStoreTab.UPDATES -> matchResult.updatesByItemKey.containsKey(item.key)
            }
            if (!matchesFilter) return@filter false
            matchesQuery(item, normQuery)
        }

        val filteredUpdates = updatesListAll.filter { upd ->
            normQuery.isEmpty() ||
                upd.romName.lowercase().contains(normQuery) ||
                matchesQuery(upd.storeItem, normQuery)
        }

        SgwStoreUiState(
            isLoading = loading,
            errorMessage = error,
            searchQuery = query,
            filter = activeFilter,
            allCatalogItems = catalog,
            items = filteredItems,
            allUpdateItems = updatesListAll,
            updateItems = filteredUpdates,
            totalCatalogCount = allCount,
            allCount = allCount,
            saturnCount = saturnCount,
            stvCount = stvCount,
            translationsCount = translationsCount,
            updatesCount = updatesCount,
            matchedLocalRomByItemKey = matchResult.installedRomByItemKey,
            updatesByItemKey = matchResult.updatesByItemKey,
            localRomByUri = localByUri,
            installedRecordByItemKey = matchResult.installedRecordByItemKey,
            fallbackCoverByItemKey = coverMap,
            activeDownload = download,
            lastStatusMessage = status?.first,
            lastStatusIsError = status?.second ?: false,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, SgwStoreUiState())

    init {
        boxArtRepository.ensureIndexLoaded()
        refreshCatalog(forceRefresh = false)
    }

    private fun coverEntryKey(entry: SgwStoreItem): String {
        return "${entry.key}_${entry.codeName}"
    }

    suspend fun resolveCoverCandidates(entry: SgwStoreItem): List<String> {
        val entryKey = coverEntryKey(entry)
        val candidates = LinkedHashSet<String>()
        entry.coverUrl?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            candidates.add(raw)
            candidates.addAll(boxArtRepository.getAlternateCoverUrls(raw))
        }
        boxArtRepository.getCachedSgwCoverWinner(entryKey)?.let { cachedWinner ->
            candidates.add(cachedWinner)
        }
        val libretro = boxArtRepository.resolveCoverCandidatesForStoreEntry(
            title = entry.title,
            rawTitle = entry.rawTitle,
            regions = entry.regions,
            isStv = entry.platform == SgwPlatform.STV,
            codeName = entry.codeName,
        )
        candidates.addAll(libretro)
        return candidates.toList()
    }

    fun onCoverLoadSuccess(entry: SgwStoreItem, url: String) {
        boxArtRepository.recordSgwCoverWinner(coverEntryKey(entry), url)
    }

    fun onCoverLoadError(entry: SgwStoreItem, url: String) {
        boxArtRepository.recordFailedCoverUrl(url, isPermanent = true)
    }

    private fun matchesQuery(item: SgwStoreItem, normQuery: String): Boolean {
        if (normQuery.isEmpty()) return true
        return item.title.lowercase().contains(normQuery) ||
            item.rawTitle.lowercase().contains(normQuery) ||
            item.codeName.lowercase().contains(normQuery) ||
            item.serialId.lowercase().contains(normQuery) ||
            item.effectiveTranslator.lowercase().contains(normQuery) ||
            item.regions.any { it.lowercase().contains(normQuery) } ||
            item.platformName.lowercase().contains(normQuery) ||
            item.platform.badgeLabel.lowercase().contains(normQuery) ||
            item.platformSlug.lowercase().contains(normQuery)
    }

    fun onResume() {
        romsRepository.rescanRoms()
        viewModelScope.launch(Dispatchers.IO) {
            SgwInstalledIndexStore.pruneMissingEntries(context)
        }
    }

    fun refreshCatalog(forceRefresh: Boolean = true) {
        if (forceRefresh) {
            romsRepository.rescanRoms()
        }
        viewModelScope.launch {
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                SgwInstalledIndexStore.pruneMissingEntries(context)
            }
            isLoading.value = true
            errorMessage.value = null
            runCatching {
                SgwApiClient.fetchStoreCatalog(context, forceRefresh = forceRefresh)
            }.onSuccess { list ->
                rawCatalog.value = list
                isLoading.value = false
                resolveRegionalFallbackCovers(list)
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Network error"
                isLoading.value = false
            }
        }
    }

    private fun resolveRegionalFallbackCovers(catalog: List<SgwStoreItem>) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolved = HashMap<String, String>()
            for (item in catalog) {
                val url = runCatching {
                    boxArtRepository.resolveCoverForStoreEntry(
                        title = item.title,
                        rawTitle = item.rawTitle,
                        regions = item.regions,
                        isStv = item.platform == SgwPlatform.STV,
                        codeName = item.codeName,
                    )
                }.getOrNull()
                if (!url.isNullOrBlank()) {
                    resolved[item.key] = url
                }
            }
            if (resolved.isNotEmpty()) {
                fallbackCovers.value = resolved
            }
        }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setFilter(newFilter: SgwStoreTab) {
        filter.value = newFilter
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun startInstallOrUpdate(
        item: SgwStoreItem,
        choice: SgwDownloadSourceChoice,
        replacingRom: Rom?,
    ) {
        if (downloadJob?.isActive == true) return
        downloadCancelled = false
        downloadJob = viewModelScope.launch {
            val res = SgwRomInstaller.installOrUpdate(
                context = context,
                settingsRepository = settingsRepository,
                romsRepository = romsRepository,
                boxArtRepository = boxArtRepository,
                item = item,
                choice = choice,
                replacingRom = replacingRom,
                isCancelled = { downloadCancelled },
                onProgress = { prog -> activeDownload.value = prog },
            )
            activeDownload.value = null
            res.onSuccess { ok ->
                val msg = context.getString(
                    R.string.sgw_operation_success,
                    ok.finalFileName,
                    ok.migratedSavesCount,
                    ok.migratedStatesCount,
                )
                statusMessage.value = Pair(msg, false)
            }.onFailure { err ->
                if (!downloadCancelled) {
                    val detail = if (err is SgwHttpDownloadException && err.httpStatusCode == 404) {
                        context.getString(R.string.sgw_http_404_error)
                    } else {
                        err.message ?: "Error"
                    }
                    val msg = context.getString(R.string.sgw_operation_failed, detail)
                    statusMessage.value = Pair(msg, true)
                }
            }
        }
    }

    fun cancelActiveDownload() {
        downloadCancelled = true
        downloadJob?.cancel()
        downloadJob = null
        activeDownload.value = null
        statusMessage.value = Pair(context.getString(R.string.cancel), false)
    }
}
