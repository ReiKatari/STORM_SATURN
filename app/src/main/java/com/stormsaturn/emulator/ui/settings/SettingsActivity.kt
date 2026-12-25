package com.stormsaturn.emulator.ui.settings

import android.Manifest
import android.app.Dialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.Permission
import com.stormsaturn.emulator.common.contracts.FilePickerContract
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.isNotificationPermissionGranted
import com.stormsaturn.emulator.extensions.showImmersive
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.impl.SettingsBackupManager
import com.stormsaturn.emulator.multiplayer.MultiplayerActivity
import com.stormsaturn.emulator.ui.common.LoadingDialog
import com.stormsaturn.emulator.ui.emulator.rom.PauseMenuCustomizationStore
import com.stormsaturn.emulator.ui.emulator.rom.SaturnPauseOption
import com.stormsaturn.emulator.ui.emulator.ui.PauseMenuCustomizerDialog
import com.stormsaturn.emulator.ui.inputsetup.InputSetupActivity
import com.stormsaturn.emulator.ui.layouts.LayoutListActivity
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsChoiceDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsConfirmDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsRetroAchievementsLoginDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showCheatDatabaseSearchDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.settings.model.RetroAchievementsAccountState
import com.stormsaturn.emulator.ui.settings.viewmodel.CheatsPreferencesViewModel
import com.stormsaturn.emulator.ui.settings.viewmodel.RetroAchievementsSettingsViewModel
import com.stormsaturn.emulator.ui.settings.vulkandriver.VulkanDriverManagerActivity
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.LocalWatermelonColors
import com.stormsaturn.emulator.ui.theme.StormTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

enum class SettingsPage {
    HOME,
    SYSTEM,
    VIDEO,
    AUDIO,
    CONTROLS,
    GAMEPAD,
    TRANSLATOR,
    SAVE_FILES,
    RETRO_ACHIEVEMENTS,
    MULTIPLAYER,
    CHEATS,
    LIBRARY,
    GENERAL,
    ABOUT,
}

@AndroidEntryPoint
class SettingsActivity : AppCompatActivity() {

    companion object {
        const val KEY_ENTRY_POINT = "entry_point"
        const val KEY_IN_GAME = "in_game"
        const val KEY_LOCK_INPUT_MAPPING = "lock_input_mapping"
        const val KEY_LOCK_INPUT_LAYOUT = "lock_input_layout"
        const val KEY_LOCK_VIDEO_FILTERING = "lock_video_filtering"
        const val KEY_RA_RUNTIME_IDENTITY_LOCKED = "ra_runtime_identity_locked"
        const val KEY_RA_IN_GAME_LOGOUT_SUPPORTED = "ra_in_game_logout_supported"
        const val KEY_RA_LOGOUT_REQUESTED = "ra_logout_requested"
        const val KEY_RA_HARDCORE_RESET_REQUESTED = "ra_hardcore_reset_requested"

        const val CUSTOM_FIRMWARE_ENTRY_POINT = "custom_firmware_entry_point"
        const val TRANSLATOR_ENTRY_POINT = "translator"
        const val ROMS_ENTRY_POINT = "roms"
        const val KEY_RETURN_DIRECT_TO_GAME = "return_direct_to_game"
    }

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var shaderLibraryManager: RetroArchShaderLibraryManager
    @Inject lateinit var settingsBackupManager: SettingsBackupManager

    private val cheatsViewModel by viewModels<CheatsPreferencesViewModel>()
    private val raViewModel by viewModels<RetroAchievementsSettingsViewModel>()

    private val currentPageState = mutableStateOf(SettingsPage.HOME)
    private val externalSearchTriggerState = mutableIntStateOf(0)

    private var activeComposeDialog: Dialog? = null
    private var loginProgressDialog: LoadingDialog? = null

    private val biosDirLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            persistTreePermission(uri)
            settingsRepository.setBiosDirectory(uri)
            Toast.makeText(this, R.string.ok, Toast.LENGTH_SHORT).show()
        }
    }

    private val romDirLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            persistTreePermission(uri)
            settingsRepository.addRomSearchDirectory(uri)
            Toast.makeText(this, R.string.ok, Toast.LENGTH_SHORT).show()
        }
    }

    private val savesDirLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            persistTreePermission(uri)
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putString("save_file_dir", uri.toString())
                .apply()
            Toast.makeText(this, R.string.ok, Toast.LENGTH_SHORT).show()
        }
    }

    private val cheatFilePickerLauncher = registerForActivityResult(FilePickerContract(Permission.READ)) { uri ->
        if (uri != null) {
            cheatsViewModel.importCheatsDatabase(uri)
            CheatsImportProgressDialog().show(supportFragmentManager, null)
        }
    }

    private val cheatNotificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        launchCheatsImportPicker()
    }

    private val backupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            persistTreePermission(uri)
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { settingsBackupManager.backup(uri) }
                    .onSuccess {
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) return@withContext
                            showComposeDialog { dismiss ->
                                SettingsConfirmDialogContent(
                                    title = getString(R.string.v780_settings_maintenance_title),
                                    message = getString(R.string.settings_backup_success),
                                    confirmText = getString(android.R.string.ok),
                                    cancelText = null,
                                    icon = Icons.Filled.CheckCircle,
                                    onConfirm = {},
                                    onDismiss = dismiss,
                                )
                            }
                        }
                    }
                    .onFailure {
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) return@withContext
                            Toast.makeText(this@SettingsActivity, R.string.settings_backup_error, Toast.LENGTH_SHORT).show()
                        }
                    }
            }
        }
    }

    private val restoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            persistTreePermission(uri)
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { settingsBackupManager.restore(uri) }
                    .onSuccess {
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) return@withContext
                            showComposeDialog { dismiss ->
                                SettingsConfirmDialogContent(
                                    title = getString(R.string.v780_settings_maintenance_title),
                                    message = getString(R.string.settings_restore_success),
                                    confirmText = getString(android.R.string.ok),
                                    cancelText = null,
                                    icon = Icons.Filled.CheckCircle,
                                    onConfirm = { recreate() },
                                    onDismiss = dismiss,
                                )
                            }
                        }
                    }
                    .onFailure {
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) return@withContext
                            Toast.makeText(this@SettingsActivity, R.string.settings_restore_error, Toast.LENGTH_SHORT).show()
                        }
                    }
            }
        }
    }

    private val exportJsonLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            exportSettingsToJson(uri)
        }
    }

    private val importJsonLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importSettingsFromJson(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            val rawEntry = intent.extras?.getString(KEY_ENTRY_POINT)
            currentPageState.value = resolveEntryPage(rawEntry)
        } else {
            val savedName = savedInstanceState.getString("compose_settings_page")
            currentPageState.value = savedName?.let { runCatching { SettingsPage.valueOf(it) }.getOrNull() } ?: SettingsPage.HOME
        }

        val isInGame = intent.getBooleanExtra(KEY_IN_GAME, false)
        val lockInputMapping = intent.getBooleanExtra(KEY_LOCK_INPUT_MAPPING, false)
        val lockInputLayout = intent.getBooleanExtra(KEY_LOCK_INPUT_LAYOUT, false)
        val lockVideoFiltering = intent.getBooleanExtra(KEY_LOCK_VIDEO_FILTERING, false)

        observeRetroAchievementsState()

        setContent {
            StormTheme {
                StormSettingsScreen(
                    currentPage = currentPageState.value,
                    onNavigatePage = { page ->
                        if (page == SettingsPage.MULTIPLAYER) {
                            startActivity(Intent(this@SettingsActivity, MultiplayerActivity::class.java))
                        } else {
                            currentPageState.value = page
                        }
                    },
                    onBack = {
                        if (currentPageState.value == SettingsPage.HOME) {
                            finish()
                        } else if (currentPageState.value == SettingsPage.GAMEPAD) {
                            currentPageState.value = SettingsPage.CONTROLS
                        } else {
                            currentPageState.value = SettingsPage.HOME
                        }
                    },
                    launchedInGame = isInGame,
                    onReturnToGame = {
                        val returnIntent = Intent().apply {
                            putExtra(KEY_RETURN_DIRECT_TO_GAME, true)
                        }
                        setResult(RESULT_OK, returnIntent)
                        finish()
                    },
                    settingsRepository = settingsRepository,
                    shaderLibraryManager = shaderLibraryManager,
                    lockInputMapping = lockInputMapping,
                    lockInputLayout = lockInputLayout,
                    lockVideoFiltering = lockVideoFiltering,
                    onOpenMultiplayer = {
                        startActivity(Intent(this@SettingsActivity, MultiplayerActivity::class.java))
                    },
                    onOpenInputSetup = {
                        startActivity(InputSetupActivity.getGlobalIntent(this@SettingsActivity))
                    },
                    onOpenLayouts = {
                        startActivity(Intent(this@SettingsActivity, LayoutListActivity::class.java))
                    },
                    onOpenVulkanDrivers = {
                        startActivity(Intent(this@SettingsActivity, VulkanDriverManagerActivity::class.java))
                    },
                    onOpenBiosDirectoryPicker = { biosDirLauncher.launch(null) },
                    onOpenRomDirectoryPicker = { romDirLauncher.launch(null) },
                    onOpenSavesDirectoryPicker = { savesDirLauncher.launch(null) },
                    onOpenCheatsImport = { requestCheatsImport() },
                    onSearchCheatsDatabase = { openCheatsSearchDialog() },
                    onClearCheatsDatabase = { openCheatsClearDialog() },
                    onOpenExportSettings = { showExportBackupSheet() },
                    onOpenImportSettings = {
                        if (isInGame) {
                            Toast.makeText(this@SettingsActivity, R.string.video_setting_cannot_change_ingame, Toast.LENGTH_SHORT).show()
                        } else {
                            showImportRestoreSheet()
                        }
                    },
                    onOpenPauseCustomizer = { openPauseCustomizerDialog() },
                    onOpenRaLogin = { handleRaAccountClick() },
                    onOpenSearchExternal = { openSearchDialog() },
                    externalSearchTrigger = externalSearchTriggerState.intValue,
                )
            }
        }
        applyImmersiveMode()
    }

    override fun onDestroy() {
        loginProgressDialog?.dismiss()
        loginProgressDialog = null
        activeComposeDialog?.dismiss()
        activeComposeDialog = null
        super.onDestroy()
    }

    private fun persistTreePermission(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    private fun showComposeDialog(content: @Composable (dismiss: () -> Unit) -> Unit) {
        activeComposeDialog?.dismiss()
        val colors = AppThemeManager.getCurrentWatermelonColors(this)
        activeComposeDialog = showSettingsComposeDialog(this) { dismiss ->
            CompositionLocalProvider(LocalWatermelonColors provides colors) {
                content(dismiss)
            }
        }
    }

    private fun observeRetroAchievementsState() {
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                raViewModel.accountState.collect { }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                raViewModel.loggingIn.collect { loggingIn ->
                    loginProgressDialog?.dismiss()
                    loginProgressDialog = null
                    if (loggingIn && !isFinishing && !isDestroyed) {
                        loginProgressDialog = LoadingDialog(this@SettingsActivity).apply { show() }
                    }
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                raViewModel.loginErrorEvent.collect {
                    Toast.makeText(this@SettingsActivity, R.string.retro_achievements_login_error_short, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun requestCheatsImport() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isNotificationPermissionGranted()) {
            cheatNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            launchCheatsImportPicker()
        }
    }

    private fun launchCheatsImportPicker() {
        if (cheatsViewModel.areCheatsBeingImported()) {
            CheatsImportProgressDialog().show(supportFragmentManager, null)
        } else {
            cheatFilePickerLauncher.launch(
                Pair(null, arrayOf("text/xml", "application/xml", "application/zip", "application/octet-stream", "*/*")),
            )
        }
    }

    private fun openCheatsSearchDialog() {
        lifecycleScope.launch {
            val (games, _) = cheatsViewModel.getDatabaseStats()
            if (isFinishing || isDestroyed) return@launch
            activeComposeDialog?.dismiss()
            activeComposeDialog = showCheatDatabaseSearchDialog(
                context = this@SettingsActivity,
                totalGamesCount = games,
                onSearch = { query -> cheatsViewModel.searchGames(query) },
            )
        }
    }

    private fun openCheatsClearDialog() {
        showComposeDialog { dismiss ->
            SettingsConfirmDialogContent(
                title = getString(R.string.cheats_clear_database_confirm_title),
                message = getString(R.string.cheats_clear_database_confirm_message),
                confirmText = getString(R.string.cheats_clear_database_confirm_action),
                cancelText = getString(R.string.cancel),
                icon = Icons.Filled.DeleteSweep,
                isDestructive = true,
                onConfirm = {
                    lifecycleScope.launch {
                        cheatsViewModel.clearCheatDatabase()
                        if (isFinishing || isDestroyed) return@launch
                        Toast.makeText(this@SettingsActivity, R.string.cheats_clear_database_success, Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = dismiss,
            )
        }
    }

    private fun openPauseCustomizerDialog() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val store = PauseMenuCustomizationStore(this)
        val extended = prefs.getBoolean("extended_pause_menu_enabled", false)
        showComposeDialog { dismiss ->
            StormTheme {
                PauseMenuCustomizerDialog(
                    availableOptions = SaturnPauseOption.entries.toList(),
                    store = store,
                    isExtendedEnabled = extended,
                    onDismiss = dismiss,
                    onApplied = {
                        prefs.edit().putLong("pause_menu_customization_epoch", System.currentTimeMillis()).apply()
                        dismiss()
                    },
                )
            }
        }
    }

    private fun handleRaAccountClick() {
        val state = raViewModel.accountState.value
        val runtimeIdentityLocked = intent.getBooleanExtra(KEY_RA_RUNTIME_IDENTITY_LOCKED, false)
        when (state) {
            is RetroAchievementsAccountState.LoggedIn -> showRaLogoutConfirmationDialog()
            is RetroAchievementsAccountState.LoginExpired -> {
                if (runtimeIdentityLocked) {
                    showRaInGameBlockedDialog()
                } else {
                    showRaLoginDialog(state.existingUsername)
                }
            }
            RetroAchievementsAccountState.LoggedOut,
            RetroAchievementsAccountState.Unknown -> {
                if (runtimeIdentityLocked) {
                    showRaInGameBlockedDialog()
                } else {
                    showRaLoginDialog(null)
                }
            }
        }
    }

    private fun showRaLoginDialog(existingUsername: String?) {
        showComposeDialog { dismiss ->
            SettingsRetroAchievementsLoginDialogContent(
                existingUsername = existingUsername,
                onLogin = { username, password -> raViewModel.login(username, password) },
                onDismiss = dismiss,
            )
        }
    }

    private fun showRaLogoutConfirmationDialog() {
        val inGameRuntimeIdentityLocked =
            intent.getBooleanExtra(KEY_IN_GAME, false) &&
                intent.getBooleanExtra(KEY_RA_RUNTIME_IDENTITY_LOCKED, false)
        val inGameLogoutSupported =
            inGameRuntimeIdentityLocked &&
                intent.getBooleanExtra(KEY_RA_IN_GAME_LOGOUT_SUPPORTED, false)
        if (inGameRuntimeIdentityLocked && !inGameLogoutSupported) {
            showRaInGameBlockedDialog()
            return
        }
        val messageRes = if (inGameLogoutSupported) {
            R.string.retroachievements_logout_confirmation_in_game
        } else {
            R.string.retroachievements_logout_confirmation
        }
        showComposeDialog { dismiss ->
            SettingsConfirmDialogContent(
                title = getString(R.string.retroachievements_logout),
                message = getString(messageRes),
                confirmText = getString(R.string.retroachievements_logout),
                cancelText = getString(R.string.cancel),
                isDestructive = true,
                onConfirm = {
                    if (inGameLogoutSupported) {
                        setResult(RESULT_OK, Intent().putExtra(KEY_RA_LOGOUT_REQUESTED, true))
                        finish()
                    } else {
                        raViewModel.logoutFromRetroAchievements()
                    }
                },
                onDismiss = dismiss,
            )
        }
    }

    private fun showRaInGameBlockedDialog() {
        showComposeDialog { dismiss ->
            SettingsConfirmDialogContent(
                title = getString(R.string.retroachievements),
                message = getString(R.string.retroachievements_account_change_blocked_in_game),
                confirmText = getString(android.R.string.ok),
                onConfirm = {},
                onDismiss = dismiss,
            )
        }
    }

    private fun showExportBackupSheet() {
        val options = listOf<CharSequence>(
            getString(R.string.v780_settings_export_json_title),
            getString(R.string.backup_settings),
            getString(R.string.v793_general_export_layouts_opt),
        )
        val values = listOf<CharSequence>("json", "folder", "layouts")
        showComposeDialog { dismiss ->
            SettingsChoiceDialogContent(
                title = getString(R.string.storm_backup_export_title),
                subtitle = getString(R.string.storm_backup_export_summary),
                icon = Icons.Filled.Save,
                options = options,
                values = values,
                selectedValue = null,
                onSelect = { chosen ->
                    when (chosen) {
                        "json" -> {
                            val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                            exportJsonLauncher.launch("storm_saturn_settings_$dateStr.json")
                        }
                        "folder" -> backupLauncher.launch(null)
                        "layouts" -> exportLayoutsAction()
                    }
                },
                onDismiss = dismiss,
            )
        }
    }

    private fun showImportRestoreSheet() {
        val options = listOf<CharSequence>(
            getString(R.string.v780_settings_import_json_title),
            getString(R.string.restore_settings),
            getString(R.string.import_storm_folder_settings),
            getString(R.string.v793_general_import_layouts_opt),
        )
        val values = listOf<CharSequence>("json", "folder", "storm_folder", "layouts")
        showComposeDialog { dismiss ->
            SettingsChoiceDialogContent(
                title = getString(R.string.storm_import_restore_title),
                subtitle = getString(R.string.storm_import_restore_summary),
                icon = Icons.Filled.SettingsBackupRestore,
                options = options,
                values = values,
                selectedValue = null,
                onSelect = { chosen ->
                    when (chosen) {
                        "json" -> importJsonLauncher.launch(arrayOf("application/json", "text/*"))
                        "folder" -> restoreLauncher.launch(null)
                        "storm_folder" -> importStormFolderAction()
                        "layouts" -> importLayoutsAction()
                    }
                },
                onDismiss = dismiss,
            )
        }
    }

    private fun exportLayoutsAction() {
        lifecycleScope.launch(Dispatchers.IO) {
            val exported = settingsBackupManager.exportLayoutsToStormFolder()
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                val msg = if (exported != null) {
                    getString(R.string.v793_general_layouts_saved_fmt, exported.name)
                } else {
                    getString(R.string.settings_backup_error)
                }
                Toast.makeText(this@SettingsActivity, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun importLayoutsAction() {
        lifecycleScope.launch(Dispatchers.IO) {
            val count = settingsBackupManager.importLayoutsFromStormFolder()
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                if (count >= 0) {
                    Toast.makeText(this@SettingsActivity, getString(R.string.v793_general_layouts_imported_fmt, count), Toast.LENGTH_SHORT).show()
                    recreate()
                } else {
                    Toast.makeText(this@SettingsActivity, R.string.settings_restore_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun importStormFolderAction() {
        lifecycleScope.launch(Dispatchers.IO) {
            val imported = runCatching { settingsBackupManager.syncExternalSettingsIfModified(force = true) }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                if (imported) {
                    showComposeDialog { dismiss ->
                        SettingsConfirmDialogContent(
                            title = getString(R.string.v780_settings_maintenance_title),
                            message = getString(R.string.settings_restore_success),
                            confirmText = getString(android.R.string.ok),
                            cancelText = null,
                            icon = Icons.Filled.CheckCircle,
                            onConfirm = { recreate() },
                            onDismiss = dismiss,
                        )
                    }
                } else {
                    Toast.makeText(this@SettingsActivity, R.string.settings_restore_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun exportSettingsToJson(uri: Uri) {
        val appContext = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
                val sensitiveKeys = listOf("token", "ra_token", "password", "cookie", "secret", "auth", "_key", "api_key")
                val rootJson = JSONObject()
                rootJson.put("app", "STORM SATURN")
                val vName = (runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName }.getOrNull() ?: "2.4.16")
                    .removePrefix("v").removePrefix("V")
                rootJson.put("version", vName)
                rootJson.put("timestamp", System.currentTimeMillis())

                val itemsJson = JSONObject()
                for ((key, value) in prefs.all) {
                    val lowerKey = key.lowercase()
                    if (sensitiveKeys.any { lowerKey.contains(it) } || value == null) continue
                    val entryObj = JSONObject()
                    when (value) {
                        is Boolean -> entryObj.put("type", "Boolean").put("value", value)
                        is Int -> entryObj.put("type", "Int").put("value", value)
                        is Long -> entryObj.put("type", "Long").put("value", value)
                        is Float -> entryObj.put("type", "Float").put("value", value.toDouble())
                        is String -> entryObj.put("type", "String").put("value", value)
                        is Set<*> -> {
                            val arr = JSONArray()
                            value.filterIsInstance<String>().forEach { arr.put(it) }
                            entryObj.put("type", "StringSet").put("value", arr)
                        }
                        else -> continue
                    }
                    itemsJson.put(key, entryObj)
                }
                rootJson.put("preferences", itemsJson)
                appContext.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(rootJson.toString(2).toByteArray(Charsets.UTF_8))
                } ?: throw IOException("Cannot open output stream")
                itemsJson.length()
            }
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                result.onSuccess {
                    Toast.makeText(this@SettingsActivity, getString(R.string.v780_settings_export_success), Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(this@SettingsActivity, getString(R.string.v780_settings_export_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun importSettingsFromJson(uri: Uri) {
        val appContext = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val jsonText = appContext.contentResolver.openInputStream(uri)?.use { ins ->
                    ins.bufferedReader(Charsets.UTF_8).readText()
                } ?: throw IOException("Cannot open input stream")
                val rootJson = JSONObject(jsonText)
                val prefsJson = if (rootJson.has("preferences")) rootJson.getJSONObject("preferences") else rootJson
                val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
                val existingValues = prefs.all.toMap()
                val editor = prefs.edit()
                var appliedCount = 0
                val sensitiveKeys = listOf("token", "ra_token", "password", "cookie", "secret", "auth", "_key", "api_key")
                val keys = prefsJson.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val lowerKey = key.lowercase()
                    if (sensitiveKeys.any { lowerKey.contains(it) } || key == "app" || key == "version" || key == "timestamp") continue
                    val objOrVal = prefsJson.get(key)
                    if (objOrVal is JSONObject && objOrVal.has("type") && objOrVal.has("value")) {
                        when (objOrVal.getString("type")) {
                            "Boolean" -> {
                                editor.putBoolean(key, objOrVal.getBoolean("value"))
                                appliedCount++
                            }
                            "Int" -> if (SettingsBackupManager.putTypedPreference(editor, key, objOrVal.getInt("value"), existingValues[key])) appliedCount++
                            "Long" -> if (SettingsBackupManager.putTypedPreference(editor, key, objOrVal.getLong("value"), existingValues[key])) appliedCount++
                            "Float" -> {
                                editor.putFloat(key, objOrVal.getDouble("value").toFloat())
                                appliedCount++
                            }
                            "String" -> {
                                val strVal = if (key == "saturn_core_engine") "unified" else objOrVal.getString("value")
                                editor.putString(key, strVal)
                                appliedCount++
                            }
                            "StringSet" -> {
                                val arr = objOrVal.getJSONArray("value")
                                val set = mutableSetOf<String>()
                                for (i in 0 until arr.length()) set.add(arr.getString(i))
                                editor.putStringSet(key, set)
                                appliedCount++
                            }
                        }
                    } else {
                        val normalized = if (key == "saturn_core_engine") "unified" else objOrVal
                        if (SettingsBackupManager.putTypedPreference(editor, key, normalized, existingValues[key])) appliedCount++
                    }
                }
                editor.apply()
                appliedCount
            }
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                result.onSuccess { count ->
                    showComposeDialog { dismiss ->
                        SettingsConfirmDialogContent(
                            title = getString(R.string.v780_settings_maintenance_title),
                            message = getString(R.string.v780_settings_import_success, count),
                            confirmText = getString(android.R.string.ok),
                            cancelText = null,
                            icon = Icons.Filled.CheckCircle,
                            onConfirm = { recreate() },
                            onDismiss = dismiss,
                        )
                    }
                }.onFailure {
                    Toast.makeText(this@SettingsActivity, getString(R.string.v780_settings_import_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("compose_settings_page", currentPageState.value.name)
    }

    private fun resolveEntryPage(rawEntry: String?): SettingsPage = when (rawEntry?.uppercase()) {
        CUSTOM_FIRMWARE_ENTRY_POINT.uppercase(), "SYSTEM", "SYSTEM_CORE" -> SettingsPage.SYSTEM
        "VIDEO", "VIDEO_SHADERS" -> SettingsPage.VIDEO
        "AUDIO" -> SettingsPage.AUDIO
        "CONTROLS", "INPUT" -> SettingsPage.CONTROLS
        "GAMEPAD" -> SettingsPage.GAMEPAD
        TRANSLATOR_ENTRY_POINT.uppercase() -> SettingsPage.TRANSLATOR
        "SAVE_FILES" -> SettingsPage.SAVE_FILES
        "RETRO_ACHIEVEMENTS", "ACHIEVEMENTS" -> SettingsPage.RETRO_ACHIEVEMENTS
        "MULTIPLAYER", "NETPLAY" -> SettingsPage.MULTIPLAYER
        "CHEATS" -> SettingsPage.CHEATS
        ROMS_ENTRY_POINT.uppercase(), "LIBRARY" -> SettingsPage.LIBRARY
        "GENERAL", "APPEARANCE" -> SettingsPage.GENERAL
        "ABOUT", "ABOUT_UPDATES" -> SettingsPage.ABOUT
        else -> SettingsPage.HOME
    }

    private fun applyImmersiveMode() {
        window.decorView.post {
            if (!isFinishing && !isDestroyed) {
                runCatching { window.applyImmersiveFullscreen() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    /** Kept for source compatibility with legacy fragment classes on disk. */
    fun onPreferenceFocused(@Suppress("UNUSED_PARAMETER") preference: Preference) = Unit

    fun openSearchDialog() {
        SettingsSearchDialog(this, this).showImmersive()
    }

    fun navigateToPreference(fragmentClassName: String, @Suppress("UNUSED_PARAMETER") preferenceKey: String?, @Suppress("UNUSED_PARAMETER") preferenceRootKey: String? = null) {
        val lower = fragmentClassName.lowercase()
        currentPageState.value = when {
            "system" in lower || "bios" in lower -> SettingsPage.SYSTEM
            "video" in lower -> SettingsPage.VIDEO
            "audio" in lower -> SettingsPage.AUDIO
            "input" in lower -> SettingsPage.CONTROLS
            "translator" in lower -> SettingsPage.TRANSLATOR
            "retroachievements" in lower -> SettingsPage.RETRO_ACHIEVEMENTS
            "cheat" in lower -> SettingsPage.CHEATS
            "roms" in lower -> SettingsPage.LIBRARY
            "savefiles" in lower -> SettingsPage.SAVE_FILES
            "general" in lower -> SettingsPage.GENERAL
            "about" in lower -> SettingsPage.ABOUT
            else -> SettingsPage.HOME
        }
    }
}
