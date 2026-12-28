package com.stormsaturn.emulator.ui.romlist

import com.stormsaturn.emulator.StormUserStorage
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.showImmersive

import android.app.Dialog
import android.app.SearchManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.content.SharedPreferences
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.ui.common.StormBlockFocusCycle
import com.stormsaturn.emulator.ui.common.StormTvCalibrationOverlayView
import com.stormsaturn.emulator.ui.common.TvCalibrationMode
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.getSystemService
import androidx.compose.runtime.collectAsState
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.noties.markwon.Markwon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.stormsaturn.emulator.BuildConfig
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.updates.showStormUpdateAvailableDialog
import com.stormsaturn.emulator.ui.updates.showStormUpdateInfoDialog
import com.stormsaturn.emulator.ui.updates.showStormUpdateProgressDialog
import com.stormsaturn.emulator.databinding.ActivityRomListBinding
import com.stormsaturn.emulator.domain.model.DownloadProgress
import com.stormsaturn.emulator.domain.model.SortingMode
import com.stormsaturn.emulator.domain.model.Version
import com.stormsaturn.emulator.domain.model.appupdate.AppUpdate
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.common.rom.EmulatorLaunchValidatorDelegate
import com.stormsaturn.emulator.github.services.GitHubUpdateInstallManager
import com.stormsaturn.emulator.ui.emulator.EmulatorActivity
import java.io.File
import com.stormsaturn.emulator.ui.settings.SettingsActivity
import javax.inject.Inject

@AndroidEntryPoint
class RomListActivity : AppCompatActivity() {
    companion object {
        private const val FRAGMENT_ROM_LIST = "ROM_LIST"
        private const val FRAGMENT_NO_ROM_DIRECTORIES = "NO_ROM_DIRECTORY"
    }

    @Inject lateinit var markwon: Markwon
    @Inject lateinit var settingsBackupManager: com.stormsaturn.emulator.impl.SettingsBackupManager
    private val viewModel: RomListViewModel by viewModels()
    private val updatesViewModel: UpdatesViewModel by viewModels()
    private lateinit var emulatorLauncherValidatorDelegate: EmulatorLaunchValidatorDelegate

    private var activeUpdateDialog: Dialog? = null
    private var downloadProgressDialog: Dialog? = null
    private val updateDownloadProgressFlow = MutableStateFlow<DownloadProgress?>(null)
    private var pendingUpdateApkPath: String? = null
    private var romBrowserDpadDownGate: (() -> Boolean)? = null
    private var romBrowserFocusBlockCycler: ((Boolean) -> Boolean)? = null
    private var tvCalibrationOverlayView: StormTvCalibrationOverlayView? = null
    private var tvCalibrationPrefs: SharedPreferences? = null
    private val tvCalibrationPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "tv_calibration_background" || key == "tv_calibration_mode") {
            refreshTvCalibrationBackground()
        }
    }
    private var hasPromptedStoragePermissionThisSession = false

    private lateinit var binding: ActivityRomListBinding

    val openSingleRomLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val vm = viewModel
            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                } catch (_: Throwable) {
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: Throwable) {}
                }
                val rom = vm.getRomAtUri(uri)
                if (rom != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        emulatorLauncherValidatorDelegate.validateRom(rom)
                    }
                } else {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(this@RomListActivity, getString(R.string.rom_launch_failed), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun openSingleRom() {
        openSingleRomLauncher.launch(arrayOf("*/*"))
    }
    private fun handleIncomingViewIntent(incomingIntent: Intent?) {
        if (incomingIntent?.action != Intent.ACTION_VIEW) return
        val uri = incomingIntent.data ?: return
        incomingIntent.action = null
        val docName = runCatching {
            androidx.documentfile.provider.DocumentFile.fromSingleUri(this, uri)?.name
        }.getOrNull().orEmpty().ifBlank { uri.lastPathSegment.orEmpty() }
        val lower = docName.lowercase()
        val vm = viewModel
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val writeGranted = runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                true
            }.getOrDefault(false)
            if (!writeGranted) {
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            val rom = vm.getRomAtUri(uri)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (rom != null) {
                    emulatorLauncherValidatorDelegate.validateRom(rom)
                } else {
                    Toast.makeText(this@RomListActivity, R.string.rom_launch_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingViewIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        com.stormsaturn.emulator.ui.theme.AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityRomListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupTvCalibrationOverlay()
        setSupportActionBar(binding.toolbar)
        supportActionBar?.hide()
        applyImmersiveMode()
        refreshTvCalibrationBackground()
        // Materialize ViewModelLazy on Main before any Dispatchers.IO intent worker touches it.
        viewModel.hashCode()

        fun applyLaunchTransition() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            }
        }

        emulatorLauncherValidatorDelegate = EmulatorLaunchValidatorDelegate(this, object : EmulatorLaunchValidatorDelegate.Callback {
            override fun onRomValidated(rom: Rom) {
                viewModel.setRomLastPlayedNow(rom)
                com.stormsaturn.emulator.ui.quickresume.QuickResumeStore.rememberLastRom(this@RomListActivity, rom)
                com.stormsaturn.emulator.ui.stats.PlayStatsStore.recordLaunch(this@RomListActivity, rom)
                val intent = EmulatorActivity.getRomEmulatorActivityIntent(this@RomListActivity, rom)
                startActivity(intent)
                applyLaunchTransition()
            }

            override fun onValidationAborted() {
                com.stormsaturn.emulator.ui.quickresume.QuickResumeRequest.clear()
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.hasSearchDirectories,
                    viewModel.romScanningStatus,
                ) { hasDirectories, scanningStatus ->
                    hasDirectories to scanningStatus
                }.collectLatest { (hasDirectories, scanningStatus) ->
                    val isScanning = scanningStatus == com.stormsaturn.emulator.domain.model.RomScanningStatus.SCANNING
                    val showRomList = hasDirectories || isScanning
                    if (showRomList) {
                        addRomListFragment()
                    } else {
                        addNoSearchDirectoriesFragment()
                    }
                    refreshTvCalibrationBackground(romListShowing = showRomList)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.invalidDirectoryAccessEvent.collectLatest {
                    showInvalidDirectoryAccessDialog()
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                updatesViewModel.appUpdate.collectLatest {
                    when (it.type) {
                        AppUpdate.Type.PRODUCTION -> showProdUpdateAvailableDialog(it)
                        AppUpdate.Type.NIGHTLY -> showNightlyUpdateAvailableDialog(it)
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                updatesViewModel.updateDownloadProgressEvent.collectLatest {
                    onDownloadProgressUpdated(it)
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                updatesViewModel.manualUpdateResult.collectLatest { result ->
                    when (result) {
                        is ManualUpdateResult.Checking -> {
                            Toast.makeText(this@RomListActivity, R.string.v800_checking_updates, Toast.LENGTH_SHORT).show()
                        }
                        is ManualUpdateResult.UpdateAvailable -> {
                            // Handled by appUpdate flow
                        }
                        is ManualUpdateResult.UpToDate -> {
                            val curVer = (runCatching {
                                packageManager.getPackageInfo(packageName, 0).versionName
                            }.getOrNull() ?: BuildConfig.VERSION_NAME).removePrefix("v").removePrefix("V")
                            activeUpdateDialog?.dismiss()
                            activeUpdateDialog = showStormUpdateInfoDialog(
                                context = this@RomListActivity,
                                title = getString(R.string.v800_update_up_to_date_title),
                                message = getString(R.string.v800_update_up_to_date_msg, curVer),
                                versionBadge = curVer,
                            )
                        }
                        is ManualUpdateResult.Error -> {
                            activeUpdateDialog?.dismiss()
                            activeUpdateDialog = showStormUpdateInfoDialog(
                                context = this@RomListActivity,
                                title = getString(R.string.v800_update_error),
                                message = result.message?.takeIf { it.isNotBlank() } ?: getString(R.string.v800_update_error),
                                isError = true,
                                onRetry = { updatesViewModel.checkForUpdatesManually() },
                            )
                        }
                    }
                }
            }
        }

        handleIncomingViewIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val imeVisible = StormBlockFocusCycle.isSoftwareKeyboardVisible(window?.decorView)
        if (!imeVisible && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (romBrowserDpadDownGate?.invoke() == true) {
                        return true
                    }
                }
                KeyEvent.KEYCODE_TAB -> {
                    if (event.repeatCount == 0 && cycleFocusBlock(forward = !event.isShiftPressed)) {
                        return true
                    }
                }
                KeyEvent.KEYCODE_BUTTON_L1 -> {
                    if (event.repeatCount == 0) {
                        if (cycleFocusBlock(forward = false)) return true
                        viewModel.cycleFilter(forward = false)
                        return true
                    }
                }
                KeyEvent.KEYCODE_BUTTON_R1 -> {
                    if (event.repeatCount == 0) {
                        if (cycleFocusBlock(forward = true)) return true
                        viewModel.cycleFilter(forward = true)
                        return true
                    }
                }
                KeyEvent.KEYCODE_PAGE_UP -> {
                    viewModel.cycleFilter(forward = false)
                    return true
                }
                KeyEvent.KEYCODE_PAGE_DOWN -> {
                    viewModel.cycleFilter(forward = true)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (StormBlockFocusCycle.isSoftwareKeyboardVisible(window?.decorView)) {
            return super.dispatchGenericMotionEvent(ev)
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun cycleFocusBlock(forward: Boolean): Boolean {
        if (romBrowserFocusBlockCycler?.invoke(forward) == true) {
            return true
        }
        val root = binding.root as? ViewGroup ?: return false
        val direction = if (forward) View.FOCUS_FORWARD else View.FOCUS_BACKWARD
        val current = currentFocus ?: root
        val next = current.focusSearch(direction) ?: root.focusSearch(direction)
        return next?.requestFocus() == true
    }

    internal fun setRomBrowserFocusBlockCycler(cycler: ((Boolean) -> Boolean)?) {
        romBrowserFocusBlockCycler = cycler
    }

    private fun setupTvCalibrationOverlay() {
        val root = binding.root as? ViewGroup ?: return
        val overlay = StormTvCalibrationOverlayView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            isFocusable = false
            isClickable = false
            visibility = View.GONE
        }
        root.addView(overlay, 0)
        tvCalibrationOverlayView = overlay
        tvCalibrationPrefs = PreferenceManager.getDefaultSharedPreferences(this).also {
            it.registerOnSharedPreferenceChangeListener(tvCalibrationPrefListener)
        }
        refreshTvCalibrationBackground()
    }

    private fun refreshTvCalibrationBackground(romListShowing: Boolean? = null) {
        val prefs = tvCalibrationPrefs ?: PreferenceManager.getDefaultSharedPreferences(this)
        val bgEnabled = prefs.getBoolean("tv_calibration_background", false)
        val mode = TvCalibrationMode.fromId(prefs.getString("tv_calibration_mode", "off"))
        val romListVisible = romListShowing
            ?: (supportFragmentManager.findFragmentById(R.id.layout_main) is RomListFragment)
        val active = bgEnabled && mode != TvCalibrationMode.OFF && !romListVisible
        tvCalibrationOverlayView?.let { overlay ->
            overlay.mode = mode
            overlay.overlayEnabled = active
            overlay.isDarkTheme = com.stormsaturn.emulator.ui.theme.AppThemeManager.isDarkTheme(this)
            overlay.visibility = if (active) View.VISIBLE else View.GONE
        }
        val anyBgActive = bgEnabled && mode != TvCalibrationMode.OFF
        binding.root.setBackgroundColor(
            if (anyBgActive) android.graphics.Color.TRANSPARENT else ContextCompat.getColor(this, R.color.colorBackground)
        )
    }

    internal fun setRomBrowserDpadDownGate(gate: (() -> Boolean)?) {
        romBrowserDpadDownGate = gate
    }

    override fun onStart() {
        super.onStart()
        updatesViewModel.ensureStartupCheck()
    }

    override fun onStop() {
        super.onStop()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.rom_list_menu, menu)

        val searchItem =  menu.findItem(R.id.action_search_roms)
        getSystemService<SearchManager>()?.let { searchManager ->
            val searchView = searchItem.actionView as SearchView
            searchView.apply {
                queryHint = getString(R.string.hint_search_roms)
                setSearchableInfo(searchManager.getSearchableInfo(componentName))
                setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                    override fun onQueryTextSubmit(query: String?): Boolean {
                        return true
                    }

                    override fun onQueryTextChange(newText: String?): Boolean {
                        viewModel.setRomSearchQuery(newText)
                        return true
                    }
                })
            }
        }

        // Fix for action items not appearing after closing the search view
        searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                return true
            }

            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                invalidateMenu()
                return true
            }
        })

        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_sort_alphabetically -> {
                viewModel.setRomSorting(SortingMode.ALPHABETICALLY)
                return true
            }
            R.id.action_sort_recent -> {
                viewModel.setRomSorting(SortingMode.RECENTLY_PLAYED)
                return true
            }
            R.id.action_sort_most_played -> {
                viewModel.setRomSorting(SortingMode.MOST_PLAYED)
                return true
            }
            R.id.action_random_rom -> {
                launchRandomRom()
                return true
            }
            R.id.action_rom_list_refresh -> {
                viewModel.refreshRoms()
                updatesViewModel.checkForUpdatesSilently()
                return true
            }
            R.id.action_player_stats -> {
                openPlayerStats()
                return true
            }
            R.id.action_report_problem -> {
                reportProblem(viewModel.browserState.value.continuePlaying.firstOrNull())
                return true
            }
            R.id.action_settings -> {
                val intent = Intent(this, SettingsActivity::class.java)
                startActivity(intent)
                return true
            }
        }
        return false
    }

    internal fun launchRandomRom() {
        val randomRom = viewModel.getRandomRom()
        if (randomRom != null) {
            val displayName = com.stormsaturn.emulator.ui.romlist.composables.romDisplayName(randomRom)
            Toast.makeText(
                this,
                getString(R.string.toast_random_rom_selected, displayName),
                Toast.LENGTH_SHORT
            ).show()
            launchRom(randomRom)
        } else {
            Toast.makeText(
                this,
                getString(R.string.toast_no_roms_found),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun checkForUpdatesManually() {
        updatesViewModel.checkForUpdatesManually()
    }

    fun checkForUpdatesSilently() {
        updatesViewModel.checkForUpdatesSilently()
    }

    internal fun openSettings() {
        val intent = Intent(this, SettingsActivity::class.java)
        startActivity(intent)
    }

    internal fun openRomsSettings() {
        val intent = Intent(this, SettingsActivity::class.java).apply {
            putExtra(SettingsActivity.KEY_ENTRY_POINT, SettingsActivity.ROMS_ENTRY_POINT)
        }
        startActivity(intent)
    }

    internal fun openSgwStore(initialFilter: String? = null, highlightRomUri: String? = null) {
        val intent = Intent(this, com.stormsaturn.emulator.sgw.SgwStoreActivity::class.java).apply {
            if (!initialFilter.isNullOrBlank()) {
                putExtra(com.stormsaturn.emulator.sgw.SgwStoreActivity.EXTRA_INITIAL_FILTER, initialFilter)
            }
            if (!highlightRomUri.isNullOrBlank()) {
                putExtra(com.stormsaturn.emulator.sgw.SgwStoreActivity.EXTRA_HIGHLIGHT_ROM_URI, highlightRomUri)
            }
        }
        startActivity(intent)
    }

    internal fun openPlayerStats() {
        val intent = Intent(this, com.stormsaturn.emulator.ui.stats.PlayerStatsActivity::class.java)
        startActivity(intent)
    }

    internal fun reportProblem(lastRom: Rom? = null) {
        com.stormsaturn.emulator.ui.diagnostics.ProblemReportGenerator.showDialogAndShare(this, lastRom)
    }

    private fun addNoSearchDirectoriesFragment() {
        supportActionBar?.hide()
        var noRomDirectoriesFragment = supportFragmentManager.findFragmentByTag(FRAGMENT_NO_ROM_DIRECTORIES) as NoRomSearchDirectoriesFragment?
        if (noRomDirectoriesFragment == null) {
            noRomDirectoriesFragment = NoRomSearchDirectoriesFragment.newInstance()
            supportFragmentManager.commit(allowStateLoss = true) {
                replace(R.id.layout_main, noRomDirectoriesFragment, FRAGMENT_NO_ROM_DIRECTORIES)
            }
        }
    }

    private fun addRomListFragment() {
        supportActionBar?.hide()
        var romListFragment = supportFragmentManager.findFragmentByTag(FRAGMENT_ROM_LIST) as RomListFragment?
        if (romListFragment == null) {
            romListFragment = RomListFragment.newInstance(true, RomListFragment.RomEnableCriteria.ENABLE_ALL)
            supportFragmentManager.commit(allowStateLoss = true) {
                replace(R.id.layout_main, romListFragment, FRAGMENT_ROM_LIST)
            }
        }
        romListFragment.setRomSelectedListener { rom -> launchRom(rom) }
    }

    private fun showProdUpdateAvailableDialog(update: AppUpdate) {
        if (isFinishing || isDestroyed) return
        val currentVersionStr = runCatching {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            pInfo.versionName ?: BuildConfig.VERSION_NAME
        }.getOrDefault(BuildConfig.VERSION_NAME)

        val newVersionStr = getReadableVersionString(update.newVersion)
        val rawDescription = update.description.ifBlank {
            "STORM SATURN ${newVersionStr.removePrefix("v").removePrefix("V")}"
        }

        activeUpdateDialog?.dismiss()
        val defaultPrefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
        val defaultSource = com.stormsaturn.emulator.github.UpdateDownloadSource.fromPreference(
            defaultPrefs.getString(
                com.stormsaturn.emulator.github.PREF_KEY_UPDATE_DOWNLOAD_SOURCE,
                com.stormsaturn.emulator.github.UpdateDownloadSource.ASK.preferenceValue,
            ),
        )
        activeUpdateDialog = showStormUpdateAvailableDialog(
            context = this,
            currentVersion = currentVersionStr,
            newVersion = newVersionStr,
            changelogMd = rawDescription,
            binarySizeBytes = update.binarySize,
            publishedEpochMillis = update.updateDate.toEpochMilliseconds(),
            sourceReleaseUrl = update.sourceReleaseUrl,
            downloadUrl = update.downloadUri.toString(),
            mirrorSources = update.mirrorSourcesMap(),
            defaultSource = defaultSource,
            onUpdateNow = { chosenSource -> startUpdateDownload(update.withSelectedSource(chosenSource)) },
            onRemindLater = {},
            onSkipVersion = { updatesViewModel.skipUpdate(update) },
        )
    }

    private fun showNightlyUpdateAvailableDialog(update: AppUpdate) {
        if (isFinishing || isDestroyed) return
        val currentVersionStr = runCatching {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            pInfo.versionName ?: BuildConfig.VERSION_NAME
        }.getOrDefault(BuildConfig.VERSION_NAME)

        activeUpdateDialog?.dismiss()
        activeUpdateDialog = showStormUpdateAvailableDialog(
            context = this,
            currentVersion = currentVersionStr,
            newVersion = getReadableVersionString(update.newVersion),
            changelogMd = update.description.ifBlank { getString(R.string.nightly_update_available_message) },
            binarySizeBytes = update.binarySize,
            publishedEpochMillis = update.updateDate.toEpochMilliseconds(),
            sourceReleaseUrl = update.sourceReleaseUrl,
            downloadUrl = update.downloadUri.toString(),
            mirrorSources = update.mirrorSourcesMap(),
            defaultSource = com.stormsaturn.emulator.github.UpdateDownloadSource.GITHUB,
            titleOverride = getString(R.string.nightly_update_available),
            onUpdateNow = { chosenSource -> startUpdateDownload(update.withSelectedSource(chosenSource)) },
            onRemindLater = {},
            onSkipVersion = { updatesViewModel.skipUpdate(update) },
        )
    }

    private fun startUpdateDownload(update: AppUpdate) {
        updateDownloadProgressFlow.value = DownloadProgress.DownloadUpdate(update.binarySize.coerceAtLeast(0L), 0L)
        downloadProgressDialog?.dismiss()
        downloadProgressDialog = showStormUpdateProgressDialog(
            context = this,
            versionLabel = getReadableVersionString(update.newVersion),
            progressFlow = updateDownloadProgressFlow,
            onMoveToBackground = { downloadProgressDialog = null },
        )
        updatesViewModel.downloadUpdate(update)
    }

    private fun onDownloadProgressUpdated(downloadProgress: DownloadProgress) {
        when (downloadProgress) {
            is DownloadProgress.DownloadUpdate -> {
                updateDownloadProgressFlow.value = downloadProgress
            }
            is DownloadProgress.DownloadComplete -> {
                updateDownloadProgressFlow.value = downloadProgress
                runCatching { downloadProgressDialog?.dismiss() }
                downloadProgressDialog = null
            }
            is DownloadProgress.DownloadFailed -> {
                updateDownloadProgressFlow.value = downloadProgress
                runCatching { downloadProgressDialog?.dismiss() }
                downloadProgressDialog = null
                Toast.makeText(this, R.string.update_download_failed, Toast.LENGTH_LONG).show()
            }
            is DownloadProgress.InstallPermissionRequired -> {
                updateDownloadProgressFlow.value = downloadProgress
                runCatching { downloadProgressDialog?.dismiss() }
                downloadProgressDialog = null
                pendingUpdateApkPath = downloadProgress.apkPath
                Toast.makeText(this, getString(R.string.update_install_permission_required), Toast.LENGTH_LONG).show()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching {
                        startActivity(
                            Intent(
                                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                android.net.Uri.parse("package:$packageName"),
                            )
                        )
                    }.onFailure {
                        pendingUpdateApkPath = null
                        Toast.makeText(this, R.string.update_download_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun getReadableVersionString(version: Version): String {
        val typeString = when(version.type) {
            Version.ReleaseType.ALPHA -> getString(R.string.version_alpha)
            Version.ReleaseType.BETA -> getString(R.string.version_beta)
            Version.ReleaseType.RC -> getString(R.string.version_rc)
            Version.ReleaseType.FINAL -> ""
            Version.ReleaseType.NIGHTLY -> return getString(R.string.version_nightly)
        }
        return "$typeString${if (typeString.isEmpty()) "" else " "}${version.major}.${version.minor}.${version.patch}"
    }

    private fun launchRom(rom: Rom) {
        emulatorLauncherValidatorDelegate.validateRom(rom)
    }

    private fun showInvalidDirectoryAccessDialog() {
        AlertDialog.Builder(this, com.stormsaturn.emulator.R.style.WatermelonAlertDialog)
            .setTitle(R.string.error_invalid_directory)
            .setMessage(R.string.error_invalid_directory_description)
            .setPositiveButton(R.string.ok, null)
            .setCancelable(true)
            .create().showImmersive()
    }

    override fun onDestroy() {
        tvCalibrationPrefs?.unregisterOnSharedPreferenceChangeListener(tvCalibrationPrefListener)
        tvCalibrationPrefs = null
        activeUpdateDialog?.dismiss()
        activeUpdateDialog = null
        downloadProgressDialog?.dismiss()
        downloadProgressDialog = null
        super.onDestroy()
    }

    private fun applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
        }
        window.applyImmersiveFullscreen()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        window.decorView.post {
            if (isFinishing || isDestroyed) return@post
            runCatching {
                val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
                windowInsetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())

                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    @Suppress("DEPRECATION")
                    window.decorView.systemUiVisibility = (
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            or View.SYSTEM_UI_FLAG_FULLSCREEN
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        runCatching { StormUserStorage.ensureAndMigrateAsync(this, force = true) }
        applyImmersiveMode()
        enablePhoneGameBoosterIntegration()
        checkAndRequestStoragePermission()
        com.stormsaturn.emulator.StormSaturnApplication.ensureSaturnDirectories(this)
        viewModel.refreshOnResume()
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            settingsBackupManager.syncExternalSettingsIfModified(force = false)
        }
        val pendingPath = pendingUpdateApkPath
        if (pendingPath != null) {
            val installManager = GitHubUpdateInstallManager(this)
            if (installManager.canRequestPackageInstalls()) {
                pendingUpdateApkPath = null
                val apkFile = File(pendingPath)
                if (!installManager.openInstaller(apkFile)) {
                    Toast.makeText(this, R.string.update_download_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun enablePhoneGameBoosterIntegration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display?.supportedModes?.maxByOrNull { it.refreshRate }?.let { maxMode ->
                    window.attributes = window.attributes.apply {
                        preferredDisplayModeId = maxMode.modeId
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val gameManager = getSystemService(android.app.GameManager::class.java)
                gameManager?.setGameState(
                    android.app.GameState(false, android.app.GameState.MODE_GAMEPLAY_UNINTERRUPTIBLE)
                )
            }
        } catch (_: Throwable) {}
    }

    private fun checkAndRequestStoragePermission() {
        if (hasPromptedStoragePermissionThisSession) {
            return
        }
        hasPromptedStoragePermissionThisSession = true

        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!android.os.Environment.isExternalStorageManager()) {
                val alreadyPromptedAllFiles = prefs.getBoolean("storage_all_files_prompted", false)
                if (!alreadyPromptedAllFiles) {
                    window.decorView.post {
                        if (isFinishing || isDestroyed) return@post
                        if (prefs.getBoolean("storage_all_files_prompted", false)) return@post
                        val markPrompted = {
                            prefs.edit().putBoolean("storage_all_files_prompted", true).commit()
                        }
                        showStoragePermissionPromptDialog(
                            activity = this,
                            onLater = { markPrompted() },
                            onGrant = {
                                markPrompted()
                                val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                    data = android.net.Uri.parse("package:$packageName")
                                    addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                                }
                                try {
                                    startActivity(intent)
                                } catch (_: android.content.ActivityNotFoundException) {
                                    try {
                                        startActivity(
                                            Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                                            }
                                        )
                                    } catch (_: android.content.ActivityNotFoundException) {
                                        Toast.makeText(this, R.string.rom_search_dir_saf_fallback_hint, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        )
                    }
                    return
                }
            }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val writeGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!writeGranted) {
                val alreadyPromptedLegacy = prefs.getBoolean("storage_legacy_prompted", false)
                if (!alreadyPromptedLegacy) {
                    prefs.edit().putBoolean("storage_legacy_prompted", true).commit()
                    androidx.core.app.ActivityCompat.requestPermissions(
                        this,
                        arrayOf(
                            android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                        ),
                        1001
                    )
                    return
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                val alreadyPromptedNotif = prefs.getBoolean("notifications_permission_prompted", false)
                if (!alreadyPromptedNotif) {
                    prefs.edit().putBoolean("notifications_permission_prompted", true).commit()
                    androidx.core.app.ActivityCompat.requestPermissions(
                        this,
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                        1002
                    )
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            val granted = grantResults.isNotEmpty() && grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED }
            if (!granted) {
                Toast.makeText(this, R.string.rom_search_dir_saf_fallback_hint, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveMode()
        }
    }
}
