package com.stormsaturn.emulator.ui.romlist

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.io.File
import com.stormsaturn.emulator.common.DirectoryAccessValidator
import com.stormsaturn.emulator.common.Permission
import com.stormsaturn.emulator.common.UriPermissionManager
import com.stormsaturn.emulator.domain.model.RomFilter
import com.stormsaturn.emulator.domain.model.RomModFilter
import com.stormsaturn.emulator.domain.model.RomModFilterOption
import com.stormsaturn.emulator.domain.model.RomViewMode
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.SortingMode
import com.stormsaturn.emulator.domain.model.SortingOrder
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.RomDirectoryScanStatus
import com.stormsaturn.emulator.domain.model.rom.RomModTagExtractor
import com.stormsaturn.emulator.domain.repositories.RetroAchievementsRepository
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.RomIconProvider
import com.stormsaturn.emulator.ui.quickresume.QuickResumeStore
import com.stormsaturn.emulator.utils.EventSharedFlow
import com.stormsaturn.emulator.utils.SubjectSharedFlow
import java.text.Normalizer
import java.util.Calendar
import javax.inject.Inject

@HiltViewModel
class RomListViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val romsRepository: RomsRepository,
    private val settingsRepository: SettingsRepository,
    private val romIconProvider: RomIconProvider,
    private val uriPermissionManager: UriPermissionManager,
    private val directoryAccessValidator: DirectoryAccessValidator,
    private val retroAchievementsRepository: RetroAchievementsRepository,
    private val boxArtRepository: com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository,
    private val saveStatesRepository: com.stormsaturn.emulator.domain.repositories.SaveStatesRepository,
    private val romSaveFileManager: com.stormsaturn.emulator.impl.RomSaveFileManager,
    private val saturnRomCache: com.stormsaturn.emulator.impl.SaturnRomCache,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sgwUpdatesByUri = MutableStateFlow<Map<String, com.stormsaturn.emulator.sgw.SgwGameUpdateInfo>>(emptyMap())
    val sgwUpdatesByUri: StateFlow<Map<String, com.stormsaturn.emulator.sgw.SgwGameUpdateInfo>> = _sgwUpdatesByUri.asStateFlow()

    private val _boxArtByUri = MutableStateFlow<Map<String, String>>(emptyMap())
    val boxArtByUri: StateFlow<Map<String, String>> = _boxArtByUri.asStateFlow()

    val isRaCoverEnabled: StateFlow<Boolean> = settingsRepository.observeRaCoverEnabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.isRaCoverEnabled())

    val isRaBadgesEnabled: StateFlow<Boolean> = settingsRepository.observeRaBadgesEnabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.isRaBadgesEnabled())

    private val boxArtRequestsInFlight = mutableSetOf<String>()
    private val pendingBoxArtRoms = java.util.concurrent.ConcurrentHashMap<String, Rom>()
    private val raCoverRequestsInFlight = mutableSetOf<String>()
    private val raCoverAttemptedHashes = mutableSetOf<String>()
    private val boxArtSemaphore = Semaphore(6)

    private val _sortingMode = MutableStateFlow(settingsRepository.getRomSortingMode())
    private val _sortingOrder = MutableStateFlow(settingsRepository.getRomSortingOrder())
    private val _filter = MutableStateFlow(RomFilter.ALL)
    private val _modFilter = MutableStateFlow<RomModFilter>(RomModFilter.NONE)

    val viewMode: StateFlow<RomViewMode> = settingsRepository.observeRomViewMode()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.getRomViewMode())

    val confirmedAchievementHashes: StateFlow<Set<String>> = retroAchievementsRepository.observeKnownAchievementHashes()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** True when the user is logged into RetroAchievements. Badge is hidden when false. */
    private val _isRaAuthenticated = MutableStateFlow(retroAchievementsRepository.isUserAuthenticatedSync())
    val isRaAuthenticated: StateFlow<Boolean> = _isRaAuthenticated.asStateFlow()

    private val _raTitleFallbackCovers = MutableStateFlow<Map<String, String>>(emptyMap())
    private val raTitleFallbackLock = Any()

    /**
     * (rom.retroAchievementsHash -> RA badge URL) for every game whose RA data is cached locally,
     * supplemented by title-matched official RA badges for unhashed translations/mods.
     */
    val raCoverByHash: StateFlow<Map<String, String>> = combine(
        retroAchievementsRepository.observeRomCoverIcons(),
        _raTitleFallbackCovers,
        settingsRepository.observeRaCoverEnabled(),
    ) { covers, fallbackCovers, enabled ->
        if (enabled) fallbackCovers + covers else emptyMap()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _hasSearchDirectories = SubjectSharedFlow<Boolean>()
    val hasSearchDirectories: Flow<Boolean> = _hasSearchDirectories

    private val _invalidDirectoryAccessEvent = EventSharedFlow<Unit>()
    val invalidDirectoryAccessEvent: Flow<Unit> = _invalidDirectoryAccessEvent

    val onRomIconFilteringChanged = settingsRepository.observeRomIconFiltering()

    val romScanningStatus = romsRepository.getRomScanningStatus()

    private val romsWithParents = MutableStateFlow<List<RomWithParent>>(emptyList())
    private val sgwDirectPlayEnabled = settingsRepository.observeSgwDirectPlayEnabled()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.isSgwDirectPlayEnabled())
    private val sgwCatalogItems = MutableStateFlow<List<com.stormsaturn.emulator.sgw.SgwStoreItem>>(emptyList())
    private val cloudFavoritesRevision = MutableStateFlow(0)
    private val _romsWithSavesUris = MutableStateFlow<Set<String>>(emptySet())
    private val savesRefreshTrigger = MutableStateFlow(0)
    private val rootDirectories = MutableStateFlow<List<RootDirectory>>(emptyList())
    private val _browserState = MutableStateFlow(
        RomBrowserUiState(
            entries = emptyList(),
            breadcrumbs = emptyList(),
            canNavigateUp = false,
            isSearchActive = false,
            isAtVirtualRoot = true
        )
    )
    val browserState = _browserState.asStateFlow()
    private val _directoryStatusUi = MutableStateFlow<List<DirectoryCacheStatusUi>>(emptyList())
    val directoryStatusUi = _directoryStatusUi.asStateFlow()
    private val defaultPrefs by lazy {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
    }

    init {
        QuickResumeStore.ensureQuickSavesLoaded(context)
        refreshAuthenticationState()

        viewModelScope.launch(Dispatchers.IO) {
            loadRaTitleFallbackCovers()
        }

        viewModelScope.launch(Dispatchers.IO) {
            val cached = runCatching { boxArtRepository.getAllCachedMatches() }.getOrDefault(emptyMap())
            if (cached.isNotEmpty()) {
                _boxArtByUri.update { current -> cached + current.filterValues { it.isNotEmpty() } }
            }
            boxArtRepository.coverUpdates.collect { (uri, url) ->
                if (uri.isEmpty()) {
                    _boxArtByUri.update { current -> current.filterValues { it.isNotEmpty() } }
                    val toRetry = romsWithParents.value.map { it.rom }.take(60)
                    toRetry.forEach { requestBoxArt(it) }
                } else {
                    _boxArtByUri.update { current ->
                        if (url != null) current + (uri to url) else current - uri
                    }
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            boxArtRepository.indexReady
                .collect { ready ->
                    if (ready && pendingBoxArtRoms.isNotEmpty()) {
                        val toRetry = pendingBoxArtRoms.keys.toList().mapNotNull { pendingBoxArtRoms.remove(it) }
                        toRetry.forEach { requestBoxArt(it) }
                    }
                }
        }

        viewModelScope.launch(Dispatchers.IO) {
            combine(
                settingsRepository.observeBoxArtEnabled(),
                settingsRepository.observeRaCoverEnabled(),
                boxArtRepository.indexReady,
                romsWithParents,
            ) { boxEnabled, raEnabled, _, romList ->
                Triple(boxEnabled, raEnabled, romList)
            }
                .distinctUntilChanged { old, new ->
                    old.first == new.first && old.second == new.second && old.third.size == new.third.size
                }
                .collect { (boxEnabled, raEnabled, romList) ->
                    if ((boxEnabled || raEnabled) && romList.isNotEmpty()) {
                        com.stormsaturn.emulator.ui.romlist.composables.clearFailedCoverUrls()
                        synchronized(raCoverRequestsInFlight) {
                            raCoverAttemptedHashes.clear()
                        }
                        if (boxEnabled) {
                            _boxArtByUri.update { current -> current.filterValues { it.isNotEmpty() } }
                            if (!boxArtRepository.indexReady.value) {
                                boxArtRepository.forceRetryIndexDownload()
                            }
                        }
                        romList.forEach { requestBoxArt(it.rom) }
                    }
                }
        }

        viewModelScope.launch {
            combine(
                settingsRepository.observeRomSearchDirectories(),
                sgwDirectPlayEnabled,
            ) { directories, directPlay ->
                directories to directPlay
            }.distinctUntilChanged().collect { (directories, directPlay) ->
                val roots = buildRootDirectories(directories)
                rootDirectories.value = roots
                _hasSearchDirectories.tryEmit(roots.isNotEmpty() || directPlay)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            sgwDirectPlayEnabled.collectLatest { enabled ->
                if (enabled) {
                    runCatching {
                        com.stormsaturn.emulator.sgw.SgwApiClient.fetchStoreCatalog(context, forceRefresh = false)
                    }.onSuccess { cached ->
                        sgwCatalogItems.value = cached
                    }
                    runCatching {
                        com.stormsaturn.emulator.sgw.SgwApiClient.fetchStoreCatalog(context, forceRefresh = true)
                    }.onSuccess { fresh ->
                        sgwCatalogItems.value = fresh
                    }
                } else {
                    sgwCatalogItems.value = emptyList()
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            @OptIn(FlowPreview::class)
            combine(
                romsWithParents,
                com.stormsaturn.emulator.sgw.SgwInstalledIndexStore.revisionFlow,
            ) { list, _ -> list }
                .debounce(400L)
                .collectLatest { list ->
                    if (list.isEmpty()) {
                        _sgwUpdatesByUri.value = emptyMap()
                        return@collectLatest
                    }
                    refreshSgwGameUpdates(roms = list.map { it.rom }, forceRefresh = false)
                }
        }

        viewModelScope.launch {
            combine(
                romsRepository.getRoms(),
                sgwDirectPlayEnabled,
                sgwCatalogItems,
                cloudFavoritesRevision,
            ) { localList, directPlay, catalog, _ ->
                withContext(Dispatchers.Default) {
                    val combinedList = if (directPlay && catalog.isNotEmpty()) {
                        val cloudRoms = com.stormsaturn.emulator.sgw.SgwDirectPlayManager.mergeUnmatchedCloudRoms(
                            context = context,
                            localRoms = localList,
                            catalog = catalog,
                        )
                        localList + cloudRoms
                    } else {
                        localList
                    }
                    combinedList.map { rom ->
                        val parentDocId = rom.parentTreeUri?.let { uri ->
                            runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                                ?: runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
                                ?: uri.lastPathSegment
                        }
                        buildRomWithParent(rom, parentDocId)
                    }
                }
            }.collect { romsWithDocIds ->
                romsWithParents.value = romsWithDocIds
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            combine(romsWithParents, _filter, savesRefreshTrigger) { roms, filter, _ ->
                roms to filter
            }.collectLatest { (roms, filter) ->
                if (filter == RomFilter.HAS_SAVES) {
                    _romsWithSavesUris.value = computeRomsWithSaves(roms.map { it.rom })
                }
            }
        }

        // Compute sorted list once and cache it, so changes in filters (e.g. clicking "Favorites")
        // or typing in the search bar doesn't re-sort the entire 15k+ ROM library each keystroke.
        val sortedRomsFlow = combine(
            romsWithParents,
            _sortingMode,
            _sortingOrder,
        ) { roms, mode, order ->
            withContext(Dispatchers.Default) {
                Triple(sortRoms(roms, mode, order), mode, order)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, Triple(emptyList<RomWithParent>(), _sortingMode.value, _sortingOrder.value))

        @OptIn(FlowPreview::class)
        val debouncedQuery = _searchQuery
            .debounce(200L)
            .distinctUntilChanged()

        viewModelScope.launch {
            combine(
                sortedRomsFlow,
                debouncedQuery,
                rootDirectories,
                _filter,
                viewMode,
                _sortingOrder,
                _romsWithSavesUris,
                QuickResumeStore.quickSaveTimestampsFlow,
                _modFilter,
            ) { values: Array<Any?> ->
                @Suppress("UNCHECKED_CAST")
                val sortedTriple = values[0] as Triple<List<RomWithParent>, SortingMode, SortingOrder>
                @Suppress("UNCHECKED_CAST")
                val roots = values[2] as List<RootDirectory>
                @Suppress("UNCHECKED_CAST")
                val romsWithSaves = values[6] as Set<String>
                @Suppress("UNCHECKED_CAST")
                val quickSaveTimestamps = values[7] as Map<String, Long>
                buildBrowserState(
                    sortedRoms = sortedTriple.first,
                    query = values[1] as String,
                    roots = roots,
                    sortingMode = sortedTriple.second,
                    sortingOrder = values[5] as SortingOrder,
                    filter = values[3] as RomFilter,
                    modFilter = values[8] as RomModFilter,
                    viewMode = values[4] as RomViewMode,
                    romsWithSavesUris = romsWithSaves,
                    quickSaveTimestamps = quickSaveTimestamps,
                )
            }.collect { state ->
                _browserState.value = state
            }
        }

        viewModelScope.launch {
            combine(
                rootDirectories,
                romsRepository.observeRomDirectoryScanStatuses()
            ) { roots, statuses ->
                buildDirectoryStatusUi(roots, statuses)
            }.collect { statusUi ->
                _directoryStatusUi.value = statusUi
            }
        }
    }

    private fun buildRootDirectories(userDirectories: Array<Uri>): List<RootDirectory> {
        val merged = com.stormsaturn.emulator.impl.FileSystemRomsRepository.resolveMergedDirectories(userDirectories)
        return merged.map { directory ->
            val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(directory) }.getOrNull()
            val docId = treeDocId
                ?: runCatching { DocumentsContract.getDocumentId(directory) }.getOrNull()
                ?: directory.path
                ?: directory.toString()
            val displayName = if (treeDocId != null) {
                extractDirectoryDisplayName(treeDocId)
            } else {
                directory.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
                    ?: directory.path?.substringAfterLast('/')?.ifBlank { null }
                    ?: docId
            }
            val relativePath = if (treeDocId != null) {
                extractRelativePath(treeDocId)
            } else {
                directory.path ?: displayName
            }
            RootDirectory(
                uri = directory,
                docId = docId,
                displayName = displayName,
                relativePath = relativePath,
            )
        }
    }

    fun refreshOnResume() {
        viewModelScope.launch(Dispatchers.IO) {
            com.stormsaturn.emulator.utils.RemovableStorageHelper.invalidateCache()
            val updatedRoots = buildRootDirectories(settingsRepository.getRomSearchDirectories())
            val prevUris = rootDirectories.value.map { it.uri.toString() }
            val nextUris = updatedRoots.map { it.uri.toString() }
            if (prevUris != nextUris) {
                rootDirectories.value = updatedRoots
                _hasSearchDirectories.tryEmit(updatedRoots.isNotEmpty() || sgwDirectPlayEnabled.value)
                romsRepository.rescanRoms()
            }
            val currentRoms = romsWithParents.value.filterNot { it.rom.isCloudSgw }.map { it.rom }
            if (currentRoms.isNotEmpty()) {
                refreshSgwGameUpdates(roms = currentRoms, forceRefresh = false)
            }
        }
    }

    fun refreshAuthenticationState() {
        viewModelScope.launch {
            _isRaAuthenticated.value = retroAchievementsRepository.isUserAuthenticated()
        }
    }

    fun requestBoxArt(rom: Rom) {
        if (rom.isCloudSgw && !rom.sgwCoverUrl.isNullOrBlank()) {
            val key = rom.uri.toString()
            if (_boxArtByUri.value[key].isNullOrBlank()) {
                _boxArtByUri.update { it + (key to rom.sgwCoverUrl) }
            }
            return
        }
        val isRaEnabled = settingsRepository.isRaCoverEnabled()
        val isBoxArtEnabled = settingsRepository.isBoxArtEnabled()

        if (!isRaEnabled && !isBoxArtEnabled) {
            val key = rom.uri.toString()
            if (!_boxArtByUri.value.containsKey(key)) {
                val shouldCheckCustom: Boolean
                synchronized(boxArtRequestsInFlight) {
                    shouldCheckCustom = boxArtRequestsInFlight.add(key)
                }
                if (shouldCheckCustom) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val localFile = runCatching { boxArtRepository.getCustomCoverFile(rom) }.getOrNull()
                            if (localFile != null && localFile.isFile && localFile.length() > 0L) {
                                _boxArtByUri.update { it + (key to "file://${localFile.absolutePath}?t=${localFile.lastModified()}") }
                            }
                        } finally {
                            synchronized(boxArtRequestsInFlight) {
                                boxArtRequestsInFlight.remove(key)
                            }
                        }
                    }
                }
            }
            return
        }

        if (isRaEnabled) {
            val raHash = rom.retroAchievementsHash
            val raLookupKey = raHash.ifBlank { rom.uri.toString() }
            if (!raCoverByHash.value.containsKey(raLookupKey)) {
                val shouldFetchRa: Boolean
                synchronized(raCoverRequestsInFlight) {
                    shouldFetchRa = !raCoverAttemptedHashes.contains(raLookupKey) && raCoverRequestsInFlight.add(raLookupKey)
                }
                if (shouldFetchRa) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val exactGameData = if (raHash.isNotBlank()) {
                                retroAchievementsRepository.getUserGameData(raHash, false).getOrNull()
                            } else {
                                null
                            }
                            if (exactGameData == null) {
                                val candidates = com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository
                                    .extractTitleCandidates(rom.config.customName, rom.fileName, rom.name)
                                val fallbackIcon = retroAchievementsRepository.resolveGameCoverIconByTitle(candidates)
                                if (!fallbackIcon.isNullOrBlank()) {
                                    _raTitleFallbackCovers.update { it + (raLookupKey to fallbackIcon) }
                                    persistRaTitleFallbackCover(raLookupKey, fallbackIcon)
                                }
                            }
                            synchronized(raCoverRequestsInFlight) {
                                raCoverAttemptedHashes.add(raLookupKey)
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            synchronized(raCoverRequestsInFlight) {
                                raCoverAttemptedHashes.add(raLookupKey)
                            }
                        } finally {
                            synchronized(raCoverRequestsInFlight) {
                                raCoverRequestsInFlight.remove(raLookupKey)
                            }
                        }
                    }
                }
            }
        }

        if (isBoxArtEnabled) {
            val key = rom.uri.toString()
            if (!_boxArtByUri.value.containsKey(key)) {
                val shouldFetchBoxArt: Boolean
                synchronized(boxArtRequestsInFlight) {
                    shouldFetchBoxArt = boxArtRequestsInFlight.add(key)
                }
                if (shouldFetchBoxArt) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val result = boxArtSemaphore.withPermit {
                                runCatching { boxArtRepository.lookupBoxArt(rom) }.getOrNull()
                            }
                            when (result) {
                                is com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository.BoxArtLookupResult.Found -> {
                                    pendingBoxArtRoms.remove(key)
                                    _boxArtByUri.update { it + (key to result.url) }
                                }
                                com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository.BoxArtLookupResult.NotFound -> {
                                    pendingBoxArtRoms.remove(key)
                                    _boxArtByUri.update { it + (key to "") }
                                }
                                com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository.BoxArtLookupResult.IndexPending, null -> {
                                    if (!boxArtRepository.indexReady.value) {
                                        pendingBoxArtRoms[key] = rom
                                        if (boxArtRepository.indexReady.value) {
                                            pendingBoxArtRoms.remove(key)?.let { requestBoxArt(it) }
                                        }
                                    }
                                }
                            }
                        } finally {
                            synchronized(boxArtRequestsInFlight) {
                                boxArtRequestsInFlight.remove(key)
                            }
                        }
                    }
                }
            }
        }
    }

    fun refreshRoms() {
        com.stormsaturn.emulator.ui.romlist.composables.clearFailedCoverUrls()
        synchronized(raCoverRequestsInFlight) {
            raCoverAttemptedHashes.clear()
        }
        if (settingsRepository.isBoxArtEnabled()) {
            _boxArtByUri.update { current -> current.filterValues { it.isNotEmpty() } }
            boxArtRepository.forceRetryIndexDownload()
        }
        refreshSavesStatus()
        com.stormsaturn.emulator.utils.RemovableStorageHelper.invalidateCache()
        romsRepository.rescanRoms()
        viewModelScope.launch(Dispatchers.IO) {
            val localRoms = romsWithParents.value.filterNot { it.rom.isCloudSgw }.map { it.rom }
            if (sgwDirectPlayEnabled.value) {
                runCatching {
                    com.stormsaturn.emulator.sgw.SgwApiClient.fetchStoreCatalog(context, forceRefresh = true)
                }.onSuccess { fresh ->
                    sgwCatalogItems.value = fresh
                }
            }
            refreshSgwGameUpdates(roms = localRoms, forceRefresh = true)
        }
    }

    suspend fun refreshSgwGameUpdates(
        roms: List<Rom> = romsWithParents.value.map { it.rom },
        forceRefresh: Boolean = false,
    ) {
        if (roms.isEmpty()) return
        runCatching {
            val catalog = com.stormsaturn.emulator.sgw.SgwApiClient.fetchStoreCatalog(
                context = context,
                forceRefresh = forceRefresh,
            )
            com.stormsaturn.emulator.sgw.SgwGameUpdateChecker.findUpdatesForRoms(
                context = context,
                roms = roms,
                storeItems = catalog,
            )
        }.onSuccess { found ->
            _sgwUpdatesByUri.value = found
        }
    }

    fun refreshSavesStatus() {
        savesRefreshTrigger.value++
    }

    fun setRomLastPlayedNow(rom: Rom) {
        viewModelScope.launch {
            romsRepository.setRomLastPlayed(rom, Calendar.getInstance().time)
        }
    }

    fun setRomSearchQuery(query: String?) {
        _searchQuery.value = query.orEmpty()
    }

    fun setRomSorting(sortingMode: SortingMode) {
        if (sortingMode == _sortingMode.value) {
            val newSortingOrder = if (_sortingOrder.value == SortingOrder.ASCENDING)
                SortingOrder.DESCENDING
            else
                SortingOrder.ASCENDING

            settingsRepository.setRomSortingOrder(newSortingOrder)
            _sortingOrder.value = newSortingOrder
        } else {
            settingsRepository.setRomSortingMode(sortingMode)
            settingsRepository.setRomSortingOrder(sortingMode.defaultOrder)

            _sortingMode.value = sortingMode
            _sortingOrder.value = sortingMode.defaultOrder
        }
    }

    fun setFilter(filter: RomFilter) {
        _filter.value = filter
        if (filter == RomFilter.ALL) {
            _modFilter.value = RomModFilter.NONE
        }
    }

    fun toggleModFilter(modFilter: RomModFilter) {
        _modFilter.value = if (_modFilter.value == modFilter) {
            RomModFilter.NONE
        } else {
            modFilter
        }
    }

    fun cycleFilter(forward: Boolean) {
        val order = RomFilter.values()
        val idx = order.indexOf(_filter.value).coerceAtLeast(0)
        val next = if (forward) (idx + 1) % order.size else (idx - 1 + order.size) % order.size
        val nextFilter = order[next]
        _filter.value = nextFilter
        if (nextFilter == RomFilter.ALL) {
            _modFilter.value = RomModFilter.NONE
        }
    }

    fun toggleViewMode() {
        val next = when (viewMode.value) {
            RomViewMode.GRID -> RomViewMode.LIST
            RomViewMode.LIST -> RomViewMode.GRID
        }
        settingsRepository.setRomViewMode(next)
    }

    fun toggleFavorite(rom: Rom) {
        if (rom.isCloudSgw) {
            com.stormsaturn.emulator.sgw.SgwDirectPlayManager.setCloudFavorite(
                context = context,
                uriString = rom.uri.toString(),
                isFavorite = !rom.isFavorite,
            )
            cloudFavoritesRevision.value++
            return
        }
        viewModelScope.launch {
            romsRepository.setRomFavorite(rom, !rom.isFavorite)
        }
    }

    fun deleteRom(rom: Rom, onComplete: (RomDeleteResult) -> Unit) {
        viewModelScope.launch {
            val res = RomDeletionHelper.deleteLocalRom(
                context = context,
                rom = rom,
                romsRepository = romsRepository,
                romCache = saturnRomCache,
                boxArtRepository = boxArtRepository,
            )
            if (res.success) {
                _sgwUpdatesByUri.update { it - rom.uri.toString() }
            }
            onComplete(res)
        }
    }

    fun addRomSearchDirectory(directoryUri: Uri) {
        val accessValidationResult = directoryAccessValidator.getDirectoryAccessForPermission(directoryUri, Permission.READ_WRITE)

        if (accessValidationResult == DirectoryAccessValidator.DirectoryAccessResult.OK) {
            uriPermissionManager.persistDirectoryPermissions(directoryUri, Permission.READ_WRITE)
            settingsRepository.addRomSearchDirectory(directoryUri)
        } else {
            _invalidDirectoryAccessEvent.tryEmit(Unit)
        }
    }

    suspend fun getRomIcon(rom: Rom): RomIcon {
        val romIconBitmap = romIconProvider.getRomIcon(rom)
        val iconFiltering = settingsRepository.getRomIconFiltering()
        return RomIcon(romIconBitmap, iconFiltering)
    }

    private suspend fun buildBrowserState(
        sortedRoms: List<RomWithParent>,
        query: String,
        roots: List<RootDirectory>,
        sortingMode: SortingMode,
        sortingOrder: SortingOrder,
        filter: RomFilter,
        modFilter: RomModFilter,
        viewMode: RomViewMode,
        romsWithSavesUris: Set<String>,
        quickSaveTimestamps: Map<String, Long>,
    ): RomBrowserUiState = withContext(Dispatchers.Default) {
        val continuePlaying = sortedRoms
            .mapNotNull { it.rom.takeIf { rom -> rom.lastPlayed != null } }
            .sortedByDescending { it.lastPlayed }
            .take(10)

        val quickResumeTimestamp = continuePlaying.firstOrNull()?.let { topRom ->
            quickSaveTimestamps[topRom.uri.toString()]?.takeIf { it > 0L }
        }
        val quickResumeHasSave = quickResumeTimestamp != null && quickResumeTimestamp > 0L

        val modTagsByRomIdx = ArrayList<List<String>>(sortedRoms.size)
        val modCounts = LinkedHashMap<String, Int>()
        var totalModRomsCount = 0
        for (item in sortedRoms) {
            val tags = RomModTagExtractor.extractModTags(item.rom)
            modTagsByRomIdx.add(tags)
            if (tags.isNotEmpty()) {
                totalModRomsCount++
                for (tag in tags) {
                    modCounts[tag] = (modCounts[tag] ?: 0) + 1
                }
            }
        }
        val availableModOptions = RomModTagExtractor.sortModFilterOptions(modCounts)
        val effectiveModFilter = if (
            modFilter is RomModFilter.SPECIFIC &&
            sortedRoms.isNotEmpty() &&
            availableModOptions.none { it.tag.equals(modFilter.tag, ignoreCase = true) }
        ) {
            RomModFilter.NONE
        } else {
            modFilter
        }

        if (roots.isEmpty() && sortedRoms.isEmpty()) {
            return@withContext RomBrowserUiState(
                entries = emptyList(),
                breadcrumbs = emptyList(),
                canNavigateUp = false,
                isSearchActive = query.isNotEmpty(),
                isAtVirtualRoot = true,
                searchQuery = query,
                viewMode = viewMode,
                filter = filter,
                modFilter = effectiveModFilter,
                availableModOptions = availableModOptions,
                totalModRomsCount = totalModRomsCount,
                sortingMode = sortingMode,
                sortingOrder = sortingOrder,
                continuePlaying = continuePlaying,
                quickResumeHasSaveState = quickResumeHasSave,
                quickResumeSaveTimestamp = quickResumeTimestamp,
                alphabetIndex = emptyMap(),
            )
        }

        if (query.isNotEmpty()) {
            val filtered = filterRoms(sortedRoms, query).filter { item ->
                matchesFilter(item.rom, filter, romsWithSavesUris) &&
                    RomModTagExtractor.matchesModFilter(RomModTagExtractor.extractModTags(item.rom), effectiveModFilter)
            }
            val romEntries = filtered.map { RomBrowserEntry.RomItem(it.rom) }
            return@withContext RomBrowserUiState(
                entries = romEntries,
                breadcrumbs = emptyList(),
                canNavigateUp = false,
                isSearchActive = true,
                isAtVirtualRoot = false,
                searchQuery = query,
                viewMode = viewMode,
                filter = filter,
                modFilter = effectiveModFilter,
                availableModOptions = availableModOptions,
                totalModRomsCount = totalModRomsCount,
                sortingMode = sortingMode,
                sortingOrder = sortingOrder,
                continuePlaying = continuePlaying,
                quickResumeHasSaveState = quickResumeHasSave,
                quickResumeSaveTimestamp = quickResumeTimestamp,
                alphabetIndex = computeAlphabetIndex(romEntries, sortingMode),
            )
        }

        val entries = ArrayList<RomBrowserEntry>(sortedRoms.size)
        sortedRoms.forEachIndexed { idx, item ->
            val tags = modTagsByRomIdx[idx]
            if (matchesFilter(item.rom, filter, romsWithSavesUris) &&
                RomModTagExtractor.matchesModFilter(tags, effectiveModFilter)
            ) {
                entries.add(RomBrowserEntry.RomItem(item.rom))
            }
        }

        RomBrowserUiState(
            entries = entries,
            breadcrumbs = emptyList(),
            canNavigateUp = false,
            isSearchActive = false,
            isAtVirtualRoot = true,
            searchQuery = query,
            viewMode = viewMode,
            filter = filter,
            modFilter = effectiveModFilter,
            availableModOptions = availableModOptions,
            totalModRomsCount = totalModRomsCount,
            sortingMode = sortingMode,
            sortingOrder = sortingOrder,
            continuePlaying = continuePlaying,
            quickResumeHasSaveState = quickResumeHasSave,
            quickResumeSaveTimestamp = quickResumeTimestamp,
            alphabetIndex = computeAlphabetIndex(entries, sortingMode),
        )
    }

    private suspend fun computeRomsWithSaves(roms: List<Rom>): Set<String> = withContext(Dispatchers.IO) {
        val semaphore = Semaphore(6)
        coroutineScope {
            roms.map { rom ->
                async {
                    semaphore.withPermit {
                        val hasSaves = romSaveFileManager.hasSaveFile(rom) ||
                            runCatching { saveStatesRepository.getRomQuickSaveStateSlot(rom).exists }.getOrDefault(false) ||
                            runCatching { saveStatesRepository.getPeriodicAutoSaveSlot(rom).exists }.getOrDefault(false) ||
                            runCatching { saveStatesRepository.getRomSaveStates(rom).any { it.exists } }.getOrDefault(false)
                        if (hasSaves) rom.uri.toString() else null
                    }
                }
            }.awaitAll().filterNotNullTo(HashSet())
        }
    }

    private fun isRomAllowedByDsiStorage(rom: Rom): Boolean = true

    private fun matchesFilter(rom: Rom, filter: RomFilter, romsWithSavesUris: Set<String> = _romsWithSavesUris.value): Boolean {
        return when (filter) {
            RomFilter.ALL -> true
            RomFilter.FAVORITES -> rom.isFavorite
            RomFilter.RECENTLY_PLAYED -> rom.lastPlayed != null
            RomFilter.UNPLAYED -> rom.lastPlayed == null && rom.totalPlayTime.inWholeSeconds <= 0L
            RomFilter.HAS_SAVES -> rom.uri.toString() in romsWithSavesUris
            RomFilter.SATURN_ONLY,
            RomFilter.VSATURN_ONLY,
            RomFilter.HISATURN_ONLY,
            RomFilter.STV_ONLY -> filter.matchesSystem(
                com.stormsaturn.emulator.ui.romlist.composables.resolveRomConsoleSystem(defaultPrefs, rom),
            )
            RomFilter.MULTI_DISC -> rom.isMultiDisc
            RomFilter.TRANSLATED_RUS -> rom.isTranslatedRus
            RomFilter.WITH_RETRO_ACHIEVEMENTS -> rom.retroAchievementsHash.isNotEmpty() || rom.sgwHasRetroAchievements
        }
    }

    private fun computeAlphabetIndex(entries: List<RomBrowserEntry>, sortingMode: SortingMode): Map<Char, Int> {
        if (sortingMode != SortingMode.ALPHABETICALLY) return emptyMap()
        val map = LinkedHashMap<Char, Int>()
        var firstRomIndex = -1

        entries.forEachIndexed { index, entry ->
            // Folders aren't part of the alphabet; they get a dedicated folder icon at the top.
            if (entry !is RomBrowserEntry.RomItem) return@forEachIndexed
            if (firstRomIndex == -1) firstRomIndex = index
            val rawName = com.stormsaturn.emulator.ui.romlist.composables.romDisplayName(entry.rom).trim()
            val normalized = java.text.Normalizer.normalize(rawName, java.text.Normalizer.Form.NFKD)
                .replace(Regex("\\p{Mn}+"), "")
            val firstRaw = normalized.firstOrNull() ?: return@forEachIndexed
            val asciiUpper = when {
                firstRaw in 'a'..'z' -> ('A' + (firstRaw - 'a'))
                firstRaw in 'A'..'Z' -> firstRaw
                else -> firstRaw.uppercaseChar()
            }
            val key = when {
                asciiUpper in 'A'..'Z' -> asciiUpper
                asciiUpper.isLetter() -> asciiUpper
                else -> '#'
            }
            map.putIfAbsent(key, index)
        }

        if (firstRomIndex != -1) {
            val resultMap = LinkedHashMap<Char, Int>()
            resultMap['#'] = firstRomIndex
            map.forEach { (k, v) ->
                if (k != '#') resultMap[k] = v
            }
            return resultMap
        }
        return map
    }

    private fun sortRoms(roms: List<RomWithParent>, sortingMode: SortingMode, sortingOrder: SortingOrder): List<RomWithParent> {
        return runCatching {
            val comparator = when (sortingMode) {
                SortingMode.ALPHABETICALLY -> buildAlphabeticalRomComparator(sortingOrder)
                SortingMode.RECENTLY_PLAYED -> buildRecentlyPlayedRomComparator(sortingOrder)
                SortingMode.MOST_PLAYED -> buildMostPlayedRomComparator(sortingOrder)
                SortingMode.PLATFORM -> buildPlatformRomComparator(sortingOrder)
            }
            roms.sortedWith { o1, o2 -> comparator.compare(o1.rom, o2.rom) }
        }.getOrElse {
            roms
        }
    }

    private fun filterRoms(roms: List<RomWithParent>, query: String): List<RomWithParent> {
        val normalizedQuery = normalizeForSearch(query)
        if (normalizedQuery.isEmpty()) return roms
        return roms.filter { it.searchKey.contains(normalizedQuery) }
    }

    private fun buildRomWithParent(rom: Rom, parentDocId: String?): RomWithParent {
        val searchKey = normalizeForSearch(com.stormsaturn.emulator.ui.romlist.composables.romDisplayName(rom)) +
            "\u0000" + normalizeForSearch(rom.name) +
            "\u0000" + normalizeForSearch(rom.fileName) +
            "\u0000" + normalizeForSearch(rom.developerName) +
            "\u0000" + normalizeForSearch(rom.gameCode) +
            (rom.config.customName?.let { "\u0000" + normalizeForSearch(it) } ?: "")
        return RomWithParent(rom, parentDocId, searchKey)
    }

    private fun extractDirectoryDisplayName(docId: String): String {
        val path = extractRelativePath(docId)
        val segment = path.substringAfterLast('/', path)
        return segment.ifEmpty { path.ifEmpty { docId } }
    }

    private fun extractRelativePath(docId: String): String {
        return Uri.decode(docId.substringAfter(':', docId))
    }

    private fun buildAlphabeticalRomComparator(sortingOrder: SortingOrder): Comparator<Rom> {
        return Comparator { o1: Rom, o2: Rom ->
            val name1 = com.stormsaturn.emulator.ui.romlist.composables.romDisplayName(o1)
            val name2 = com.stormsaturn.emulator.ui.romlist.composables.romDisplayName(o2)
            val result = name1.compareTo(name2, ignoreCase = true).takeIf { it != 0 }
                ?: o1.fileName.compareTo(o2.fileName, ignoreCase = true).takeIf { it != 0 }
                ?: o1.uri.toString().compareTo(o2.uri.toString())
            if (sortingOrder == SortingOrder.ASCENDING) result else -result
        }
    }

    private fun buildRecentlyPlayedRomComparator(sortingOrder: SortingOrder): Comparator<Rom> {
        val nameComparator = buildAlphabeticalRomComparator(SortingOrder.ASCENDING)
        return Comparator { o1: Rom, o2: Rom ->
            val date1 = o1.lastPlayed
            val date2 = o2.lastPlayed
            val dateComparison = when {
                date1 == null && date2 == null -> 0
                date1 == null -> 1
                date2 == null -> -1
                else -> if (sortingOrder == SortingOrder.ASCENDING) date1.compareTo(date2) else date2.compareTo(date1)
            }
            if (dateComparison != 0) dateComparison else nameComparator.compare(o1, o2)
        }
    }

    private fun buildMostPlayedRomComparator(sortingOrder: SortingOrder): Comparator<Rom> {
        val nameComparator = buildAlphabeticalRomComparator(SortingOrder.ASCENDING)
        return Comparator { o1, o2 ->
            val playTimeComparison = if (sortingOrder == SortingOrder.ASCENDING) {
                o1.totalPlayTime.compareTo(o2.totalPlayTime)
            } else {
                o2.totalPlayTime.compareTo(o1.totalPlayTime)
            }
            if (playTimeComparison != 0) playTimeComparison else nameComparator.compare(o1, o2)
        }
    }

    private fun buildPlatformRomComparator(sortingOrder: SortingOrder): Comparator<Rom> {
        val nameComparator = buildAlphabeticalRomComparator(SortingOrder.ASCENDING)
        return Comparator { o1, o2 ->
            val p1 = com.stormsaturn.emulator.ui.romlist.composables.resolveRomConsoleSystem(defaultPrefs, o1).ordinal
            val p2 = com.stormsaturn.emulator.ui.romlist.composables.resolveRomConsoleSystem(defaultPrefs, o2).ordinal
            val cmp = if (sortingOrder == SortingOrder.ASCENDING) p1.compareTo(p2) else p2.compareTo(p1)
            if (cmp != 0) cmp else nameComparator.compare(o1, o2)
        }
    }


    private fun buildDirectoryStatusUi(
        roots: List<RootDirectory>,
        statuses: List<RomDirectoryScanStatus>
    ): List<DirectoryCacheStatusUi> {
        val statusMap = statuses.associateBy { it.directoryUri.toString() }
        return roots.map { root ->
            val status = statusMap[root.uri.toString()]
            DirectoryCacheStatusUi(
                directoryName = root.displayName,
                lastScanTimestamp = status?.lastScanTimestamp,
                result = status?.result ?: RomDirectoryScanStatus.ScanResult.NOT_SCANNED
            )
        }
    }

    private data class RomWithParent(
        val rom: Rom,
        val parentDocId: String?,
        // Pre-computed (NFD, ASCII-only, lowercase) name + filename for fast search.
        // Avoids re-normalizing 15k+ ROMs on every search keystroke.
        val searchKey: String,
    )

    companion object {
        private val combiningMarksRegex = "\\p{M}".toRegex()

        fun normalizeForSearch(input: String): String {
            val eReplaced = input.replace('ё', 'е').replace('Ё', 'е')
            return Normalizer.normalize(eReplaced, Normalizer.Form.NFD)
                .replace(combiningMarksRegex, "")
                .lowercase()
                .trim()
        }
    }

    private data class RootDirectory(
        val uri: Uri,
        val docId: String,
        val displayName: String,
        val relativePath: String
    )

    fun getRandomRom(): Rom? {
        val currentRomEntries = _browserState.value.entries.filterIsInstance<RomBrowserEntry.RomItem>().map { it.rom }
        if (currentRomEntries.isNotEmpty()) {
            return currentRomEntries.random()
        }
        val allMatching = romsWithParents.value.map { it.rom }.filter { matchesFilter(it, _filter.value) }
        return allMatching.randomOrNull()
    }

    private fun raTitleCoversFile(): File {
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        return File(dir, "ra_title_covers_v1.json")
    }

    private fun loadRaTitleFallbackCovers() {
        val loaded = synchronized(raTitleFallbackLock) {
            runCatching {
                val f = raTitleCoversFile()
                if (!f.isFile || f.length() < 2L) return@runCatching emptyMap()
                val obj = org.json.JSONObject(f.readText(Charsets.UTF_8))
                buildMap<String, String>(obj.length()) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k, "").trim()
                        if (v.isNotEmpty()) put(k, v)
                    }
                }
            }.getOrDefault(emptyMap())
        }
        if (loaded.isNotEmpty()) {
            _raTitleFallbackCovers.value = loaded
        }
    }

    private fun persistRaTitleFallbackCover(lookupKey: String, iconUrl: String) {
        synchronized(raTitleFallbackLock) {
            runCatching {
                val f = raTitleCoversFile()
                val obj = if (f.isFile && f.length() >= 2L) {
                    runCatching { org.json.JSONObject(f.readText(Charsets.UTF_8)) }.getOrDefault(org.json.JSONObject())
                } else {
                    org.json.JSONObject()
                }
                obj.put(lookupKey, iconUrl)
                val tmp = File(f.parentFile, "${f.name}.tmp")
                tmp.writeText(obj.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(f)) {
                    tmp.copyTo(f, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    suspend fun getRomAtUri(uri: Uri): Rom? {
        return romsRepository.getRomAtUri(uri)
    }

    data class DirectoryCacheStatusUi(
        val directoryName: String,
        val lastScanTimestamp: Long?,
        val result: RomDirectoryScanStatus.ScanResult
    )
}
