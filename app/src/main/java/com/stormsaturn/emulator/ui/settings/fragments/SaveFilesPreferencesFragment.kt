package com.stormsaturn.emulator.ui.settings.fragments

import com.stormsaturn.emulator.extensions.setSummarySafe

import android.net.Uri
import android.os.Bundle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreference
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.DirectoryAccessValidator
import com.stormsaturn.emulator.common.UriPermissionManager
import com.stormsaturn.emulator.impl.SettingsBackupManager
import com.stormsaturn.emulator.extensions.addOnPreferenceChangeListener
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentHelper
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsConfirmDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.settings.preferences.StoragePickerPreference
import javax.inject.Inject

@AndroidEntryPoint
class SaveFilesPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    private val helper by lazy { PreferenceFragmentHelper(this, uriPermissionManager, directoryAccessValidator) }
    @Inject lateinit var uriPermissionManager: UriPermissionManager
    @Inject lateinit var directoryAccessValidator: DirectoryAccessValidator
    @Inject lateinit var settingsBackupManager: SettingsBackupManager

    private var saveNextToRomPref: SwitchPreference? = null
    private var saveFileDirPref: StoragePickerPreference? = null
    private var autoLoadStatePref: SwitchPreference? = null

    override fun getTitle() = getString(R.string.category_save_files)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_save_files, rootKey)
        saveNextToRomPref = findPreference("save_next_to_rom_file")
        saveFileDirPref = findPreference("save_file_dir")
        autoLoadStatePref = findPreference("auto_load_state_on_launch")

        saveFileDirPref?.let { pref ->
            helper.bindPreferenceSummaryToValue(pref)
            helper.setupStoragePickerPreference(pref) { uri, persistDirectory ->
                handleSettingsMirror(uri, persistDirectory)
            }
        }
        syncSaveFileDirVisibility(saveNextToRomPref?.isChecked ?: false)
        saveNextToRomPref?.addOnPreferenceChangeListener { _, newValue ->
            if (newValue is Boolean) {
                syncSaveFileDirVisibility(newValue)
            }
            true
        }

        val customDirPref = findPreference<StoragePickerPreference>("save_state_custom_dir")
        if (customDirPref != null) {
            helper.bindPreferenceSummaryToValue(customDirPref)
            helper.setupStoragePickerPreference(customDirPref) { _, persistDirectory ->
                persistDirectory()
            }
        }

        findPreference<androidx.preference.ListPreference>("save_state_location")?.let { pref ->
            helper.bindPreferenceSummaryToValue(pref)
            customDirPref?.isVisible = (pref.value == "custom_dir")
            pref.addOnPreferenceChangeListener { _, newValue ->
                customDirPref?.isVisible = (newValue == "custom_dir")
                true
            }
        }

        findPreference<androidx.preference.ListPreference>("periodic_auto_save_interval_minutes")?.let { pref ->
            helper.bindPreferenceSummaryToValue(pref)
        }

        updateSavePathSummaries()

        updateAutoLoadStateSummary()
    }

    override fun onResume() {
        super.onResume()
        syncSaveFileDirVisibility(saveNextToRomPref?.isChecked ?: false)
        updateSavePathSummaries()

        updateAutoLoadStateSummary()
    }

    private fun updateSavePathSummaries() {
        val ctx = context ?: return
        val saturnRoot = com.stormsaturn.emulator.StormSaturnApplication.resolveSaturnRootDir(ctx).absolutePath
        val customSaveUri = runCatching {
            PreferenceManager.getDefaultSharedPreferences(ctx).getString("save_file_dir", null)
        }.getOrNull()?.takeIf { it.isNotBlank() }?.let(Uri::parse)
        val effectiveSavesPath = customSaveUri?.let { uri ->
            com.stormsaturn.emulator.impl.SaturnSaveFileResolver.resolveDirectDirectory(ctx, uri)?.absolutePath
                ?: uri.lastPathSegment
                ?: uri.toString()
        } ?: "$saturnRoot/saves"
        findPreference<androidx.preference.Preference>("saturn_backup_saves_info")?.summary =
            getString(R.string.pref_saturn_backup_saves_summary_path, effectiveSavesPath)
        findPreference<androidx.preference.Preference>("saturn_quicksaves_info")?.summary =
            getString(R.string.pref_saturn_quicksaves_summary_path, "$saturnRoot/quicksaves")
    }

    private fun syncSaveFileDirVisibility(saveNextToRom: Boolean) {
        saveFileDirPref?.isVisible = !saveNextToRom
    }

    private fun updateAutoLoadStateSummary() {
        val pref = autoLoadStatePref ?: return
        val ctx = context ?: return
        val baseSummary = getString(R.string.auto_load_state_on_launch_summary)
        val hardcoreEnabled = PreferenceManager.getDefaultSharedPreferences(ctx)
            .getBoolean("ra_hardcore_enabled", false)
        pref.setSummarySafe(if (hardcoreEnabled) {
            "$baseSummary\n${getString(R.string.v820_auto_load_ra_hardcore_notice)}"
        } else {
            baseSummary
        })
    }

    private fun handleSettingsMirror(uri: Uri, persistDirectory: () -> Unit) {
        if (!settingsBackupManager.isMirrorEnabled()) {
            persistDirectory()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val hasMirror = withContext(Dispatchers.IO) {
                settingsBackupManager.hasMirrorAt(uri)
            }
            if (!hasMirror) {
                persistDirectory()
                settingsBackupManager.requestMirrorWrite()
                return@launch
            }

            if (!isAdded) return@launch
            val ctx = context ?: return@launch
            showSettingsComposeDialog(ctx) { dismiss ->
                SettingsConfirmDialogContent(
                    title = getString(R.string.settings_mirror_detected_title),
                    message = getString(R.string.settings_mirror_detected_message),
                    confirmText = getString(R.string.settings_mirror_restore),
                    cancelText = getString(R.string.settings_mirror_ignore),
                    icon = Icons.Filled.SettingsBackupRestore,
                    onConfirm = {
                        viewLifecycleOwner.lifecycleScope.launch {
                            withContext(Dispatchers.IO) {
                                settingsBackupManager.restoreMirrorFrom(uri)
                            }
                            persistDirectory()
                            settingsBackupManager.requestMirrorWrite()
                        }
                    },
                    onCancel = {
                        viewLifecycleOwner.lifecycleScope.launch {
                            persistDirectory()
                            withContext(Dispatchers.IO) {
                                settingsBackupManager.overwriteMirrorAt(uri)
                            }
                            settingsBackupManager.requestMirrorWrite()
                        }
                    },
                    onDismiss = dismiss,
                )
            }
        }
    }
}
