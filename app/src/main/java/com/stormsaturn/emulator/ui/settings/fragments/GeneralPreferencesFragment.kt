package com.stormsaturn.emulator.ui.settings.fragments

import com.stormsaturn.emulator.extensions.setSummarySafe

import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreference
import com.smp.masterswitchpreference.MasterSwitchPreference
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.DirectoryAccessValidator
import com.stormsaturn.emulator.common.UriPermissionManager
import com.stormsaturn.emulator.extensions.addOnPreferenceChangeListener
import com.stormsaturn.emulator.extensions.isSustainedPerformanceModeAvailable
import com.stormsaturn.emulator.impl.SettingsBackupManager
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentHelper
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsChoiceDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsConfirmDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import javax.inject.Inject

@AndroidEntryPoint
class GeneralPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    private val helper by lazy { PreferenceFragmentHelper(this, uriPermissionManager, directoryAccessValidator) }
    @Inject lateinit var uriPermissionManager: UriPermissionManager
    @Inject lateinit var directoryAccessValidator: DirectoryAccessValidator
    @Inject lateinit var settingsBackupManager: SettingsBackupManager

    private var rewindPreference: Preference? = null

    private val backupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { settingsBackupManager.backup(uri) }
                    .onSuccess {
                        withContext(Dispatchers.Main) {
                            if (!isAdded) return@withContext
                            val ctx = context ?: return@withContext
                            showSettingsComposeDialog(ctx) { dismiss ->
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
                            if (!isAdded) return@withContext
                            val ctx = context ?: return@withContext
                            Toast.makeText(ctx, R.string.settings_backup_error, Toast.LENGTH_SHORT).show()
                        }
                    }
            }
        }
    }

    private val restoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { settingsBackupManager.restore(uri) }
                    .onSuccess {
                        withContext(Dispatchers.Main) {
                            if (!isAdded) return@withContext
                            val ctx = context ?: return@withContext
                            showSettingsComposeDialog(ctx) { dismiss ->
                                SettingsConfirmDialogContent(
                                    title = getString(R.string.v780_settings_maintenance_title),
                                    message = getString(R.string.settings_restore_success),
                                    confirmText = getString(android.R.string.ok),
                                    cancelText = null,
                                    icon = Icons.Filled.CheckCircle,
                                    onConfirm = { activity?.recreate() },
                                    onDismiss = dismiss,
                                )
                            }
                        }
                    }
                    .onFailure {
                        withContext(Dispatchers.Main) {
                            if (!isAdded) return@withContext
                            val ctx = context ?: return@withContext
                            Toast.makeText(ctx, R.string.settings_restore_error, Toast.LENGTH_SHORT).show()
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

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        runCatching { setPreferencesFromResource(R.xml.pref_general, rootKey) }

        findPreference<Preference>("settings_export_json")?.setOnPreferenceClickListener {
            showExportBackupSheet()
            true
        }

        findPreference<Preference>("settings_import_json")?.setOnPreferenceClickListener {
            if (isLaunchedInGame()) {
                Toast.makeText(requireContext(), R.string.video_setting_cannot_change_ingame, Toast.LENGTH_SHORT).show()
                return@setOnPreferenceClickListener true
            }
            showImportRestoreSheet()
            true
        }

        findPreference<Preference>("settings_reset_defaults")?.setOnPreferenceClickListener {
            if (isLaunchedInGame()) {
                Toast.makeText(requireContext(), R.string.video_setting_cannot_change_ingame, Toast.LENGTH_SHORT).show()
                return@setOnPreferenceClickListener true
            }
            showResetDefaultsConfirmationDialog()
            true
        }

        findPreference<Preference>("enable_rewind")?.let { pref ->
            rewindPreference = pref
            pref.setOnPreferenceClickListener {
                com.stormsaturn.emulator.ui.settings.dialogs.showSettingsRewindDialog(requireContext()) {
                    updateRewindSummary()
                }
                true
            }
            updateRewindSummary()
        }
        findPreference<SwitchPreference>("enable_sustained_performance")?.let { pref ->
            pref.isVisible = requireContext().isSustainedPerformanceModeAvailable()
        }

        findPreference<ListPreference>(com.stormsaturn.emulator.common.AppLocaleSync.PREF_APP_LANGUAGE)?.let { langPref ->
            helper.bindPreferenceSummaryToValue(langPref)
            langPref.setOnPreferenceChangeListener { _, newValue ->
                val tag = newValue as? String ?: com.stormsaturn.emulator.common.AppLocaleSync.VALUE_DEFAULT
                com.stormsaturn.emulator.common.AppLocaleSync.applyLanguageTag(tag)
                activity?.recreate()
                true
            }
        }

        val accentPreference = findPreference<ListPreference>("theme_accent_color")
        if (accentPreference != null) {
            if (accentPreference.value.isNullOrEmpty()) {
                accentPreference.value = com.stormsaturn.emulator.ui.theme.AppThemeManager.DEFAULT_ACCENT_KEY
            }
            helper.bindPreferenceSummaryToValue(accentPreference)
            accentPreference.setOnPreferenceChangeListener { _, newValue ->
                val newAccent = newValue as String
                com.stormsaturn.emulator.ui.theme.AppThemeManager.accentColorState.value = newAccent
                accentPreference.sharedPreferences?.edit()?.putString("theme_accent_color", newAccent)?.apply()
                view?.post { applyAccentColorToViews() }
                activity?.recreate()
                true
            }
        }

        val themePreference = findPreference<ListPreference>("theme")
        if (themePreference != null) {
            helper.bindPreferenceSummaryToValue(themePreference)
            themePreference.setOnPreferenceChangeListener { _, newValue ->
                val newThemeKey = newValue as String
                com.stormsaturn.emulator.ui.theme.AppThemeManager.updateTheme(requireContext(), newThemeKey)
                accentPreference?.let { accPref ->
                    accPref.value = com.stormsaturn.emulator.ui.theme.AppThemeManager.DEFAULT_ACCENT_KEY
                }
                activity?.recreate()
                true
            }
        }

        val orientationLockPreference = findPreference<ListPreference>(com.stormsaturn.emulator.ui.theme.AppThemeManager.PREF_SCREEN_ORIENTATION_LOCK)
        if (orientationLockPreference != null) {
            if (orientationLockPreference.value.isNullOrEmpty()) {
                orientationLockPreference.value = com.stormsaturn.emulator.ui.theme.AppThemeManager.ORIENTATION_AUTO
            }
            helper.bindPreferenceSummaryToValue(orientationLockPreference)
            orientationLockPreference.addOnPreferenceChangeListener { _, newValue ->
                val newMode = newValue as String
                com.stormsaturn.emulator.ui.theme.AppThemeManager.orientationLockState.value = newMode
                orientationLockPreference.sharedPreferences?.edit()
                    ?.putString(com.stormsaturn.emulator.ui.theme.AppThemeManager.PREF_SCREEN_ORIENTATION_LOCK, newMode)
                    ?.apply()
                activity?.let { com.stormsaturn.emulator.ui.theme.AppThemeManager.applyOrientationLock(it) }
                true
            }
        }

        // Manage pause submenu
        updateManagePauseMenuSummary()
        findPreference<Preference>("manage_pause_menu")?.setOnPreferenceClickListener {
            val ctx = context ?: return@setOnPreferenceClickListener true
            val store = com.stormsaturn.emulator.ui.emulator.rom.PauseMenuCustomizationStore(ctx)
            val message = "${getString(R.string.v792_general_pause_menu_reset_confirm)}\n\n${getString(R.string.v820_general_pause_menu_customize_hint)}"
            showSettingsComposeDialog(ctx) { dismiss ->
                SettingsConfirmDialogContent(
                    title = getString(R.string.v792_general_pause_menu_title),
                    message = message,
                    confirmText = getString(R.string.v792_pause_reset_defaults),
                    cancelText = getString(android.R.string.cancel),
                    icon = Icons.Filled.RestartAlt,
                    isDestructive = true,
                    onConfirm = {
                        store.resetToDefaults()
                        updateManagePauseMenuSummary()
                        Toast.makeText(ctx, R.string.v792_general_pause_menu_reset_done, Toast.LENGTH_SHORT).show()
                    },
                    onDismiss = dismiss,
                )
            }
            true
        }

        findPreference<Preference>("manage_setting_snapshots")?.setOnPreferenceClickListener {
            showSnapshotsDialog()
            true
        }

        if (isLaunchedInGame()) {
            listOf(
                "manage_setting_snapshots",
                "settings_import_json",
                "settings_reset_defaults",
            ).forEach { key -> lockPreferenceInGame(key) }
        }
    }

    private fun updateManagePauseMenuSummary() {
        val pref = findPreference<Preference>("manage_pause_menu") ?: return
        val ctx = context ?: return
        val store = com.stormsaturn.emulator.ui.emulator.rom.PauseMenuCustomizationStore(ctx)
        val hiddenCount = store.getHiddenItems().size
        val hasCustom = store.getCustomOrder().isNotEmpty()
        val orderStr = getString(if (hasCustom) R.string.v793_general_order_custom else R.string.v793_general_order_default)
        pref.setSummarySafe(getString(R.string.v793_general_pause_summary_fmt, hiddenCount, orderStr))
    }

    private fun showSnapshotsDialog() {
        lifecycleScope.launch(Dispatchers.IO) {
            val snapshots = settingsBackupManager.listSnapshots()
            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext
                val ctx = context ?: return@withContext
                val createLabel = getString(R.string.v793_general_snapshot_create_now)
                val options = mutableListOf<CharSequence>(createLabel)
                val values = mutableListOf<CharSequence>("__create__")
                snapshots.forEachIndexed { index, snap ->
                    val reasonLabel = when (snap.reason) {
                        "auto" -> getString(R.string.v793_general_snapshot_auto_before_import)
                        else -> getString(R.string.v793_general_snapshot_manual)
                    }
                    options.add("📦 ${snap.displayDate} - $reasonLabel")
                    values.add(index.toString())
                }

                showSettingsComposeDialog(ctx) { dismiss ->
                    SettingsChoiceDialogContent(
                        title = getString(R.string.manage_setting_snapshots),
                        subtitle = getString(R.string.manage_setting_snapshots_summary),
                        icon = Icons.Filled.History,
                        options = options,
                        values = values,
                        selectedValue = null,
                        onSelect = { chosen ->
                            if (chosen == "__create__") {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    val created = settingsBackupManager.createSnapshot("manual")
                                    withContext(Dispatchers.Main) {
                                        val safeCtx = context ?: return@withContext
                                        val msg = if (created != null) {
                                            getString(R.string.v793_general_snapshot_saved_fmt, created.displayDate)
                                        } else {
                                            getString(R.string.settings_backup_error)
                                        }
                                        Toast.makeText(safeCtx, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                val index = chosen.toIntOrNull() ?: return@SettingsChoiceDialogContent
                                val selected = snapshots.getOrNull(index) ?: return@SettingsChoiceDialogContent
                                lifecycleScope.launch(Dispatchers.IO) {
                                    val ok = settingsBackupManager.restoreSnapshot(selected)
                                    withContext(Dispatchers.Main) {
                                        val safeCtx = context ?: return@withContext
                                        if (ok) {
                                            showSettingsComposeDialog(safeCtx) { confirmDismiss ->
                                                SettingsConfirmDialogContent(
                                                    title = getString(R.string.manage_setting_snapshots),
                                                    message = getString(R.string.settings_restore_success),
                                                    confirmText = getString(android.R.string.ok),
                                                    icon = Icons.Filled.CheckCircle,
                                                    onConfirm = { activity?.recreate() },
                                                    onDismiss = confirmDismiss,
                                                )
                                            }
                                        } else {
                                            Toast.makeText(safeCtx, R.string.settings_restore_error, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        },
                        onDismiss = dismiss,
                    )
                }
            }
        }
    }

    private fun showExportBackupSheet() {
        val ctx = context ?: return
        val options = listOf<CharSequence>(
            getString(R.string.v780_settings_export_json_title),
            getString(R.string.backup_settings),
            getString(R.string.v793_general_export_layouts_opt),
        )
        val values = listOf<CharSequence>("json", "folder", "layouts")
        showSettingsComposeDialog(ctx) { dismiss ->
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
                            val dateStr = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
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
        val ctx = context ?: return
        val options = listOf<CharSequence>(
            getString(R.string.v780_settings_import_json_title),
            getString(R.string.restore_settings),
            getString(R.string.import_storm_folder_settings),
            getString(R.string.v793_general_import_layouts_opt),
        )
        val values = listOf<CharSequence>("json", "folder", "storm_folder", "layouts")
        showSettingsComposeDialog(ctx) { dismiss ->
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
                if (!isAdded) return@withContext
                val ctx = context ?: return@withContext
                val msg = if (exported != null) {
                    getString(R.string.v793_general_layouts_saved_fmt, exported.name)
                } else {
                    getString(R.string.settings_backup_error)
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun importLayoutsAction() {
        lifecycleScope.launch(Dispatchers.IO) {
            val count = settingsBackupManager.importLayoutsFromStormFolder()
            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext
                val ctx = context ?: return@withContext
                if (count >= 0) {
                    val msg = getString(R.string.v793_general_layouts_imported_fmt, count)
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    activity?.recreate()
                } else {
                    Toast.makeText(ctx, R.string.settings_restore_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun importStormFolderAction() {
        lifecycleScope.launch(Dispatchers.IO) {
            val imported = runCatching { settingsBackupManager.syncExternalSettingsIfModified(force = true) }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext
                val ctx = context ?: return@withContext
                if (imported) {
                    showSettingsComposeDialog(ctx) { dismiss ->
                        SettingsConfirmDialogContent(
                            title = getString(R.string.v780_settings_maintenance_title),
                            message = getString(R.string.settings_restore_success),
                            confirmText = getString(android.R.string.ok),
                            cancelText = null,
                            icon = Icons.Filled.CheckCircle,
                            onConfirm = { activity?.recreate() },
                            onDismiss = dismiss,
                        )
                    }
                } else {
                    Toast.makeText(ctx, R.string.settings_restore_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateRewindSummary()
        updateManagePauseMenuSummary()
    }

    private fun updateRewindSummary() {
        val pref = rewindPreference ?: return
        val sp = PreferenceManager.getDefaultSharedPreferences(requireContext())
        val isEnabled = sp.getBoolean("enable_rewind", true)
        val period = sp.getInt("rewind_period", 5).coerceIn(1, 60)
        val rawWindow = sp.getInt("rewind_window", 60)
        val window = (if (rawWindow in 1..9) rawWindow * 10 else rawWindow).coerceIn(10, 300)
        pref.setSummarySafe(if (isEnabled) {
            val periodStr = getString(R.string.seconds_short, period)
            val windowStr = getString(R.string.seconds_short, window)
            getString(R.string.v820_rewind_summary_enabled_fmt, periodStr, windowStr)
        } else {
            getString(R.string.v820_rewind_summary_disabled)
        })
    }

    override fun getTitle() = getString(R.string.category_general)
    private fun exportSettingsToJson(uri: android.net.Uri) {
        val appContext = context?.applicationContext ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
                val all = prefs.all
                val sensitiveKeys = listOf("token", "ra_token", "password", "cookie", "secret", "auth", "_key", "api_key")

                val rootJson = org.json.JSONObject()
                rootJson.put("app", "STORM SATURN")
                val vName = (runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName }.getOrNull() ?: "2.0.8").removePrefix("v").removePrefix("V")
                rootJson.put("version", vName)
                rootJson.put("timestamp", System.currentTimeMillis())

                val itemsJson = org.json.JSONObject()
                for ((key, value) in all) {
                    val lowerKey = key.lowercase()
                    if (sensitiveKeys.any { lowerKey.contains(it) }) continue
                    if (value == null) continue

                    val entryObj = org.json.JSONObject()
                    when (value) {
                        is Boolean -> {
                            entryObj.put("type", "Boolean")
                            entryObj.put("value", value)
                        }
                        is Int -> {
                            entryObj.put("type", "Int")
                            entryObj.put("value", value)
                        }
                        is Long -> {
                            entryObj.put("type", "Long")
                            entryObj.put("value", value)
                        }
                        is Float -> {
                            entryObj.put("type", "Float")
                            entryObj.put("value", value.toDouble())
                        }
                        is String -> {
                            entryObj.put("type", "String")
                            entryObj.put("value", value)
                        }
                        is Set<*> -> {
                            entryObj.put("type", "StringSet")
                            val array = org.json.JSONArray()
                            for (item in value) {
                                if (item is String) array.put(item)
                            }
                            entryObj.put("value", array)
                        }
                        else -> continue
                    }
                    itemsJson.put(key, entryObj)
                }
                rootJson.put("preferences", itemsJson)

                appContext.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(rootJson.toString(2).toByteArray(Charsets.UTF_8))
                } ?: throw java.io.IOException("Cannot open output stream")
                itemsJson.length()
            }

            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext
                val ctx = context ?: return@withContext
                result.onSuccess {
                    Toast.makeText(ctx, getString(R.string.v780_settings_export_success), Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(ctx, getString(R.string.v780_settings_export_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun importSettingsFromJson(uri: android.net.Uri) {
        val appContext = context?.applicationContext ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val jsonText = appContext.contentResolver.openInputStream(uri)?.use { ins ->
                    ins.bufferedReader(Charsets.UTF_8).readText()
                } ?: throw java.io.IOException("Cannot open input stream")

                val rootJson = org.json.JSONObject(jsonText)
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
                    if (sensitiveKeys.any { lowerKey.contains(it) }) continue
                    if (key == "app" || key == "version" || key == "timestamp") continue

                    val objOrVal = prefsJson.get(key)
                    if (objOrVal is org.json.JSONObject && objOrVal.has("type") && objOrVal.has("value")) {
                        val type = objOrVal.getString("type")
                        when (type) {
                            "Boolean" -> {
                                editor.putBoolean(key, objOrVal.getBoolean("value"))
                                appliedCount++
                            }
                            "Int" -> {
                                val rawInt = objOrVal.getInt("value")
                                if (com.stormsaturn.emulator.impl.SettingsBackupManager.putTypedPreference(editor, key, rawInt, existingValues[key])) {
                                    appliedCount++
                                }
                            }
                            "Long" -> {
                                val rawLong = objOrVal.getLong("value")
                                if (com.stormsaturn.emulator.impl.SettingsBackupManager.putTypedPreference(editor, key, rawLong, existingValues[key])) {
                                    appliedCount++
                                }
                            }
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
                                for (i in 0 until arr.length()) {
                                    set.add(arr.getString(i))
                                }
                                editor.putStringSet(key, set)
                                appliedCount++
                            }
                        }
                    } else {
                        val normalized = if (key == "saturn_core_engine") "unified" else objOrVal
                        if (com.stormsaturn.emulator.impl.SettingsBackupManager.putTypedPreference(editor, key, normalized, existingValues[key])) {
                            appliedCount++
                        }
                    }
                }
                editor.apply()
                appliedCount
            }

            withContext(Dispatchers.Main) {
                if (!isAdded) return@withContext
                val ctx = context ?: return@withContext
                result.onSuccess { count ->
                    showSettingsComposeDialog(ctx) { dismiss ->
                        SettingsConfirmDialogContent(
                            title = getString(R.string.v780_settings_maintenance_title),
                            message = getString(R.string.v780_settings_import_success, count),
                            confirmText = getString(android.R.string.ok),
                            cancelText = null,
                            icon = Icons.Filled.CheckCircle,
                            onConfirm = { activity?.recreate() },
                            onDismiss = dismiss,
                        )
                    }
                }.onFailure {
                    Toast.makeText(ctx, getString(R.string.v780_settings_import_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showResetDefaultsConfirmationDialog() {
        val ctx = context ?: return
        showSettingsComposeDialog(ctx) { dismiss ->
            SettingsConfirmDialogContent(
                title = getString(R.string.v780_settings_reset_confirm_title),
                message = getString(R.string.v780_settings_reset_confirm_message),
                confirmText = getString(R.string.v780_settings_reset_defaults_title),
                cancelText = getString(android.R.string.cancel),
                icon = Icons.Filled.RestartAlt,
                isDestructive = true,
                onConfirm = { resetMainSettingsToDefaults() },
                onDismiss = dismiss,
            )
        }
    }

    private fun resetMainSettingsToDefaults() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        val preserved = mutableMapOf<String, Any?>()
        val all = prefs.all

        val preservePrefixes = listOf(
            "ra_",
            "rom_search_dirs",
            "save_state_location",
            "save_state_custom_dir",
            "saturn_",
            "pause_menu_",
            "firmware_pause_menu_",
        )

        for ((key, value) in all) {
            if (preservePrefixes.any { key.startsWith(it) || key == it }) {
                preserved[key] = value
            }
        }

        val editor = prefs.edit()
        editor.clear()

        for ((key, value) in preserved) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    editor.putStringSet(key, value as Set<String>)
                }
            }
        }
        editor.putBoolean("enable_storm_compiler", true)
        editor.apply()

        Toast.makeText(requireContext(), getString(R.string.v780_settings_reset_defaults_title), Toast.LENGTH_SHORT).show()
        activity?.recreate()
    }
}