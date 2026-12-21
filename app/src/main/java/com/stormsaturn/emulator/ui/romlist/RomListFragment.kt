package com.stormsaturn.emulator.ui.romlist

import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.showImmersive

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.stormsaturn.emulator.domain.model.RomScanningStatus
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.RomSaveFileManager
import com.stormsaturn.emulator.parcelables.RomParcelable
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.romdetails.RomDetailsActivity
import com.stormsaturn.emulator.ui.romlist.composables.RomBrowserScreen
import com.stormsaturn.emulator.ui.romlist.composables.RomContextMenu
import com.stormsaturn.emulator.ui.romlist.composables.RomDeleteConfirmDialog
import com.stormsaturn.emulator.ui.romlist.composables.SgwStreamLaunchDialog
import com.stormsaturn.emulator.ui.romlist.composables.romDisplayName
import com.stormsaturn.emulator.ui.romlist.composables.showTopCenterToast
import com.stormsaturn.emulator.ui.theme.StormTheme

@AndroidEntryPoint
class RomListFragment : Fragment() {
    companion object {
        private const val KEY_ALLOW_ROM_CONFIGURATION = "allow_rom_configuration"
        private const val KEY_ROM_ENABLE_CRITERIA = "rom_enable_criteria"

        fun newInstance(allowRomConfiguration: Boolean, enableCriteria: RomEnableCriteria): RomListFragment {
            return RomListFragment().also {
                it.arguments = bundleOf(
                    KEY_ALLOW_ROM_CONFIGURATION to allowRomConfiguration,
                    KEY_ROM_ENABLE_CRITERIA to enableCriteria.toString(),
                )
            }
        }
    }

    enum class RomEnableCriteria {
        ENABLE_ALL,
    }

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var romSaveFileManager: RomSaveFileManager
    @Inject lateinit var boxArtRepository: com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository

    private val romListViewModel: RomListViewModel by activityViewModels()
    private var pendingCoverRom: Rom? = null
    private val pickCustomCoverLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        val rom = pendingCoverRom
        pendingCoverRom = null
        if (uri != null && rom != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                val success = boxArtRepository.saveCustomCover(requireContext(), rom, uri)
                if (success) {
                    android.widget.Toast.makeText(requireContext(), R.string.custom_cover_updated, android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    android.widget.Toast.makeText(requireContext(), R.string.custom_cover_error, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    private var romSelectedListener: ((Rom) -> Unit)? = null
    private var pendingSaveImportRom: Rom? = null

    private val saveFileImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val rom = pendingSaveImportRom
        pendingSaveImportRom = null

        if (uri != null && rom != null) {
            validateAndConfirmSaveImport(rom, uri)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val allowRomConfiguration = arguments?.getBoolean(KEY_ALLOW_ROM_CONFIGURATION) ?: true

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                StormTheme {
                    val state by romListViewModel.browserState.collectAsState()
                    val scanningStatus by romListViewModel.romScanningStatus
                        .collectAsState(initial = RomScanningStatus.NOT_SCANNING)
                    val confirmedAchievementHashes by romListViewModel.confirmedAchievementHashes.collectAsState()
                    val isRaAuthenticated by romListViewModel.isRaAuthenticated.collectAsState()
                    val isRaBadgesEnabled by romListViewModel.isRaBadgesEnabled.collectAsState()
                    val raCoverByHash by romListViewModel.raCoverByHash.collectAsState()
                    val boxArtByUri by romListViewModel.boxArtByUri.collectAsState()
                    val sgwUpdatesByUri by romListViewModel.sgwUpdatesByUri.collectAsState()
                    val searchQuery by romListViewModel.searchQuery.collectAsState()
                    var contextRomUri by remember { mutableStateOf<String?>(null) }
                    var pendingDeleteRom by remember { mutableStateOf<Rom?>(null) }
                    var isDeletingRom by remember { mutableStateOf(false) }
                    var streamingRom by remember { mutableStateOf<Rom?>(null) }
                    var streamBytesDownloaded by remember { mutableStateOf(0L) }
                    var streamTotalBytes by remember { mutableStateOf(-1L) }
                    var streamStage by remember { mutableStateOf("") }
                    var streamCancelled by remember { mutableStateOf(false) }
                    var activeStreamJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

                    val currentContextRom: Rom? = remember(contextRomUri, state.entries, state.continuePlaying) {
                        val target = contextRomUri ?: return@remember null
                        state.entries.firstNotNullOfOrNull {
                            (it as? RomBrowserEntry.RomItem)?.rom?.takeIf { r -> r.uri.toString() == target }
                        } ?: state.continuePlaying.firstOrNull { it.uri.toString() == target }
                    }

                    val checkAndLaunch = { rom: Rom ->
                        if (!rom.isCloudSgw) {
                            romSelectedListener?.invoke(rom)
                        } else if (streamingRom == null) {
                            streamingRom = rom
                            streamBytesDownloaded = 0L
                            streamTotalBytes = rom.sgwFileSizeBytes.takeIf { it > 0L } ?: -1L
                            streamStage = getString(R.string.sgw_stage_connecting)
                            streamCancelled = false
                            activeStreamJob = viewLifecycleOwner.lifecycleScope.launch {
                                val res = com.stormsaturn.emulator.sgw.SgwDirectPlayManager.streamToCache(
                                    context = requireContext(),
                                    rom = rom,
                                    isCancelled = { streamCancelled },
                                    onProgress = { cur, total, stage ->
                                        streamBytesDownloaded = cur
                                        streamTotalBytes = total
                                        streamStage = stage
                                    },
                                )
                                streamingRom = null
                                activeStreamJob = null
                                if (res.isSuccess) {
                                    romSelectedListener?.invoke(rom)
                                } else if (!streamCancelled) {
                                    showTopCenterToast(
                                        requireContext(),
                                        res.exceptionOrNull()?.message ?: getString(R.string.rom_launch_failed),
                                        Toast.LENGTH_LONG,
                                    )
                                }
                            }
                        }
                    }

                    val topContinueRom = state.continuePlaying.firstOrNull()
                    androidx.compose.runtime.LaunchedEffect(topContinueRom?.uri, topContinueRom?.lastPlayed) {
                        if (topContinueRom != null) {
                            com.stormsaturn.emulator.ui.quickresume.QuickResumeStore.syncFromContinuePlaying(
                                requireContext(),
                                topContinueRom,
                            )
                        }
                    }

                    RomBrowserScreen(
                        state = state,
                        coverByHash = raCoverByHash,
                        boxArtByUri = boxArtByUri,
                        searchQuery = searchQuery,
                        allowConfiguration = allowRomConfiguration,
                        scanningStatus = scanningStatus,
                        confirmedAchievementHashes = confirmedAchievementHashes,
                        isRaAuthenticated = isRaAuthenticated,
                        isRaBadgesEnabled = isRaBadgesEnabled,
                        sgwUpdatesByUri = sgwUpdatesByUri,
                        onOpenSgwStore = { openUpdatesTab, highlightRomUri ->
                            (activity as? RomListActivity)?.openSgwStore(
                                initialFilter = if (openUpdatesTab) com.stormsaturn.emulator.sgw.SgwCatalogFilter.UPDATES.name else null,
                                highlightRomUri = highlightRomUri,
                            )
                        },
                        onFolderClick = {},
                        onRomClick = { rom ->
                            checkAndLaunch(rom)
                        },
                        onQuickResumeRom = { rom ->
                            if (state.quickResumeHasSaveState ||
                                com.stormsaturn.emulator.ui.quickresume.QuickResumeStore.getQuickSaveTimestamp(requireContext(), rom.uri.toString()) != null
                            ) {
                                com.stormsaturn.emulator.ui.quickresume.QuickResumeRequest.request(rom.uri)
                            }
                            checkAndLaunch(rom)
                        },
                        onRomLongPress = { rom -> contextRomUri = rom.uri.toString() },
                        onRomConfigClick = { rom -> contextRomUri = rom.uri.toString() },
                        onRomVisible = { rom -> romListViewModel.requestBoxArt(rom) },
                        onFilterSelected = { filter -> romListViewModel.setFilter(filter) },
                        onModFilterSelected = { modFilter -> romListViewModel.toggleModFilter(modFilter) },
                        onSortSelected = { mode -> romListViewModel.setRomSorting(mode) },
                        onNavigateUp = {},
                        onRefresh = {
                            romListViewModel.refreshRoms()
                            (activity as? RomListActivity)?.checkForUpdatesSilently()
                        },
                        onSearchQueryChanged = { query ->
                            romListViewModel.setRomSearchQuery(query)
                        },
                        onToggleViewMode = { romListViewModel.toggleViewMode() },
                        onOpenSingleRom = { (activity as? RomListActivity)?.openSingleRom() },
                        onRandomRom = { (activity as? RomListActivity)?.launchRandomRom() },
                        onCheckUpdates = { (activity as? RomListActivity)?.checkForUpdatesManually() },
                        onOpenMultiplayer = { startActivity(Intent(requireContext(), com.stormsaturn.emulator.multiplayer.MultiplayerActivity::class.java)) },
                        onOpenSettings = { (activity as? RomListActivity)?.openSettings() },
                        onOpenPlayerStats = { (activity as? RomListActivity)?.openPlayerStats() },
                        onReportProblem = { (activity as? RomListActivity)?.reportProblem(topContinueRom) },
                        onDpadDownGateChanged = { gate ->
                            (activity as? RomListActivity)?.setRomBrowserDpadDownGate(gate)
                        },
                        onBlockFocusCycleChanged = { cycler ->
                            (activity as? RomListActivity)?.setRomBrowserFocusBlockCycler(cycler)
                        },
                    )

                    RomContextMenu(
                        rom = currentContextRom,
                        onDismiss = { contextRomUri = null },
                        onToggleFavorite = { rom -> romListViewModel.toggleFavorite(rom) },
                        onShowDetails = { rom -> openRomDetails(rom) },
                        onSendSaveFile = { rom -> shareSaveFile(rom) },
                        onImportSaveFile = { rom -> requestSaveFileImport(rom) },
                        onLaunchRom = { rom -> checkAndLaunch(rom) },
                        onPickCustomCover = { rom ->
                            pendingCoverRom = rom
                            pickCustomCoverLauncher.launch("image/*")
                        },
                        onClearCustomCover = { rom ->
                            viewLifecycleOwner.lifecycleScope.launch {
                                val success = boxArtRepository.clearCustomCover(requireContext(), rom)
                                if (success) {
                                    android.widget.Toast.makeText(requireContext(), R.string.custom_cover_removed, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onDeleteRom = { rom ->
                            if (!rom.isCloudSgw) {
                                pendingDeleteRom = rom
                            }
                        },
                    )

                    pendingDeleteRom?.let { targetRom ->
                        RomDeleteConfirmDialog(
                            rom = targetRom,
                            isDeleting = isDeletingRom,
                            onConfirm = {
                                if (isDeletingRom) return@RomDeleteConfirmDialog
                                isDeletingRom = true
                                romListViewModel.deleteRom(targetRom) { result ->
                                    isDeletingRom = false
                                    pendingDeleteRom = null
                                    val ctx = context ?: return@deleteRom
                                    val msg = when {
                                        result.success -> getString(R.string.rom_delete_success, romDisplayName(targetRom))
                                        result.needsWritePermission -> getString(R.string.rom_delete_need_write_permission)
                                        else -> result.errorMessage ?: getString(R.string.rom_delete_failed)
                                    }
                                    showTopCenterToast(ctx, msg, Toast.LENGTH_LONG)
                                }
                            },
                            onDismiss = {
                                if (!isDeletingRom) pendingDeleteRom = null
                            },
                        )
                    }

                    streamingRom?.let { cloudRom ->
                        SgwStreamLaunchDialog(
                            rom = cloudRom,
                            bytesDownloaded = streamBytesDownloaded,
                            totalBytes = streamTotalBytes,
                            stageLabel = streamStage,
                            onCancel = {
                                streamCancelled = true
                                activeStreamJob?.cancel()
                                activeStreamJob = null
                                streamingRom = null
                            },
                        )
                    }
                }
            }
        }
    }

    private fun openRomDetails(rom: Rom) {
        val intent = Intent(requireContext(), RomDetailsActivity::class.java).apply {
            putExtra(RomDetailsActivity.KEY_ROM, RomParcelable(rom))
        }
        startActivity(intent)
    }

    private fun shareSaveFile(rom: Rom) {
        viewLifecycleOwner.lifecycleScope.launch {
            val sharedSaveFile = runCatching {
                withContext(Dispatchers.IO) {
                    romSaveFileManager.prepareShareFile(rom)
                }
            }.getOrElse {
                Toast.makeText(requireContext(), R.string.rom_save_file_share_failed, Toast.LENGTH_LONG).show()
                return@launch
            }

            if (sharedSaveFile == null) {
                Toast.makeText(requireContext(), R.string.rom_save_file_missing, Toast.LENGTH_LONG).show()
                return@launch
            }

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, sharedSaveFile.uri)
                putExtra(Intent.EXTRA_TITLE, sharedSaveFile.fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newUri(requireContext().contentResolver, sharedSaveFile.fileName, sharedSaveFile.uri)
            }
            val chooser = Intent.createChooser(shareIntent, getString(R.string.rom_save_file_share_chooser))
            runCatching { startActivity(chooser) }
                .onFailure {
                    Toast.makeText(requireContext(), R.string.rom_save_file_share_failed, Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun requestSaveFileImport(rom: Rom) {
        pendingSaveImportRom = rom
        saveFileImportLauncher.launch(arrayOf("*/*"))
    }

    private fun validateAndConfirmSaveImport(rom: Rom, sourceUri: Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val isPlausibleSaveFile = runCatching {
                withContext(Dispatchers.IO) {
                    romSaveFileManager.isPlausibleSaveFile(sourceUri)
                }
            }.getOrDefault(false)

            if (!isPlausibleSaveFile) {
                Toast.makeText(requireContext(), R.string.rom_save_file_import_invalid, Toast.LENGTH_LONG).show()
                return@launch
            }

            AlertDialog.Builder(requireContext(), com.stormsaturn.emulator.R.style.WatermelonAlertDialog)
                .setTitle(R.string.rom_save_file_import_title)
                .setMessage(getString(R.string.rom_save_file_import_message, rom.config.customName ?: rom.name))
                .setPositiveButton(android.R.string.ok) { _, _ -> importSaveFile(rom, sourceUri) }
                .setNegativeButton(android.R.string.cancel, null)
                .create().showImmersive()
        }
    }

    private fun importSaveFile(rom: Rom, sourceUri: Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    romSaveFileManager.importSaveFile(rom, sourceUri)
                }
            }
            val message = if (result.isSuccess) {
                R.string.rom_save_file_import_success
            } else {
                R.string.rom_save_file_import_failed
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        romListViewModel.refreshAuthenticationState()
        romListViewModel.refreshSavesStatus()
    }

    fun setRomSelectedListener(listener: (Rom) -> Unit) {
        romSelectedListener = listener
    }
}
