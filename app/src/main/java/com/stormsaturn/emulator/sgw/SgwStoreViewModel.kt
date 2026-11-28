package com.stormsaturn.emulator.sgw

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SgwCatalogFilter {
    ALL,
    SATURN,
    RETROACHIEVEMENTS,
    RUSSIAN,
    UPDATES,
}

data class SgwStoreUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val filter: SgwCatalogFilter = SgwCatalogFilter.ALL,
    val items: List<SgwStoreItem> = emptyList(),
    val matchedLocalRomByItemKey: Map<String, Rom> = emptyMap(),
    val updatesByItemKey: Map<String, SgwGameUpdateInfo> = emptyMap(),
    val installedRecordByItemKey: Map<String, SgwInstalledRecord> = emptyMap(),
    val activeDownload: SgwDownloadProgress? = null,
    val lastStatusMessage: String? = null,
    val lastStatusIsError: Boolean = false,
)

@HiltViewModel
class SgwStoreViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val romsRepository: RomsRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val rawCatalog = MutableStateFlow<List<SgwStoreItem>>(emptyList())
    private val isLoading = MutableStateFlow(true)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val filter = MutableStateFlow(SgwCatalogFilter.ALL)
    private val activeDownload = MutableStateFlow<SgwDownloadProgress?>(null)
    private val statusMessage = MutableStateFlow<Pair<String, Boolean>?>(null)

    private var downloadJob: Job? = null
    @Volatile
    private var downloadCancelled = false

    val uiState: StateFlow<SgwStoreUiState> = combine(
        rawCatalog,
        isLoading,
        errorMessage,
        searchQuery,
        filter,
        romsRepository.getRoms(),
        activeDownload,
        statusMessage,
    ) { values: Array<Any?> ->
        @Suppress("UNCHECKED_CAST")
        val catalog = values[0] as List<SgwStoreItem>
        val loading = values[1] as Boolean
        val error = values[2] as String?
        val query = values[3] as String
        val activeFilter = values[4] as SgwCatalogFilter
        @Suppress("UNCHECKED_CAST")
        val localRoms = values[5] as List<Rom>
        val download = values[6] as SgwDownloadProgress?
        @Suppress("UNCHECKED_CAST")
        val status = values[7] as Pair<String, Boolean>?

        val matchedLocalByKey = HashMap<String, Rom>()
        val updatesByKey = HashMap<String, SgwGameUpdateInfo>()
        val installedByKey = HashMap<String, SgwInstalledRecord>()

        val updatesByRomUri = SgwGameUpdateChecker.findUpdatesForRoms(context, localRoms, catalog)
        val updatesByGameId = updatesByRomUri.values.associateBy { it.storeItem.key }

        val trackedAll = SgwInstalledIndexStore.getAll(context)
        val trackedByGameId = trackedAll.filter { it.gameId > 0 }.associateBy { it.gameId }
        val localByUri = localRoms.associateBy { it.uri.toString() }

        for (item in catalog) {
            val tracked = trackedByGameId[item.gameId]
            if (tracked != null) {
                installedByKey[item.key] = tracked
                localByUri[tracked.romUri]?.let { matchedLocalByKey[item.key] = it }
            }
            val update = updatesByGameId[item.key]
            if (update != null) {
                updatesByKey[item.key] = update
                localByUri[update.romUri]?.let { matchedLocalByKey[item.key] = it }
            } else if (!matchedLocalByKey.containsKey(item.key)) {
                val titleMatched = localRoms.firstOrNull { rom ->
                    !false && SgwVersionComparator.titlesMatch(
                        localTitle = rom.name,
                        localFileName = rom.fileName,
                        siteTitle = item.title,
                        siteAltTitles = listOf(item.rawTitle),
                    )
                }
                if (titleMatched != null) {
                    matchedLocalByKey[item.key] = titleMatched
                }
            }
        }

        val normQuery = query.trim().lowercase()
        val filteredItems = catalog.filter { item ->
            val matchesFilter = when (activeFilter) {
                SgwCatalogFilter.ALL -> true
                SgwCatalogFilter.SATURN -> true
                SgwCatalogFilter.RETROACHIEVEMENTS -> item.hasRetroAchievements
                SgwCatalogFilter.RUSSIAN -> item.hasRussian
                SgwCatalogFilter.UPDATES -> updatesByKey.containsKey(item.key)
            }
            if (!matchesFilter) return@filter false
            if (normQuery.isEmpty()) return@filter true
            item.title.lowercase().contains(normQuery) ||
                item.rawTitle.lowercase().contains(normQuery) ||
                item.serialId.lowercase().contains(normQuery) ||
                item.platformName.lowercase().contains(normQuery)
        }

        SgwStoreUiState(
            isLoading = loading,
            errorMessage = error,
            searchQuery = query,
            filter = activeFilter,
            items = filteredItems,
            matchedLocalRomByItemKey = matchedLocalByKey,
            updatesByItemKey = updatesByKey,
            installedRecordByItemKey = installedByKey,
            activeDownload = download,
            lastStatusMessage = status?.first,
            lastStatusIsError = status?.second ?: false,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SgwStoreUiState())

    init {
        refreshCatalog(forceRefresh = false)
    }

    fun refreshCatalog(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            isLoading.value = true
            errorMessage.value = null
            runCatching {
                SgwApiClient.fetchStoreCatalog(context, forceRefresh = forceRefresh)
            }.onSuccess { list ->
                rawCatalog.value = list
                isLoading.value = false
            }.onFailure { err ->
                errorMessage.value = err.message ?: "Network error"
                isLoading.value = false
            }
        }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setFilter(newFilter: SgwCatalogFilter) {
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
                item = item,
                choice = choice,
                replacingRom = replacingRom,
                isCancelled = { downloadCancelled },
                onProgress = { prog -> activeDownload.value = prog },
            )
            activeDownload.value = null
            res.onSuccess {
                statusMessage.value = Pair(
                    if (replacingRom != null) {
                        "Обновлено с сохранением прогресса: ${item.title}"
                    } else {
                        "Установлено в библиотеку: ${item.title}"
                    },
                    false,
                )
            }.onFailure { err ->
                if (!downloadCancelled) {
                    statusMessage.value = Pair(err.message ?: "Ошибка загрузки", true)
                }
            }
        }
    }

    fun cancelActiveDownload() {
        downloadCancelled = true
        downloadJob?.cancel()
        downloadJob = null
        activeDownload.value = null
        statusMessage.value = Pair("Загрузка отменена", false)
    }
}
