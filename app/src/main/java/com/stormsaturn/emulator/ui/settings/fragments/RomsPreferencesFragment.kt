package com.stormsaturn.emulator.ui.settings.fragments

import com.stormsaturn.emulator.extensions.showImmersive

import com.stormsaturn.emulator.extensions.setSummarySafe

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreference
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.DirectoryAccessValidator
import com.stormsaturn.emulator.common.UriPermissionManager
import com.stormsaturn.emulator.extensions.addOnPreferenceChangeListener
import com.stormsaturn.emulator.impl.SettingsBackupManager
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentHelper
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsConfirmDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.settings.preferences.StoragePickerPreference
import com.stormsaturn.emulator.ui.settings.viewmodel.RomPreferencesViewModel
import com.stormsaturn.emulator.utils.FileUtils
import com.stormsaturn.emulator.utils.SizeUtils
import javax.inject.Inject

@AndroidEntryPoint
class RomsPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    private val viewModel by viewModels<RomPreferencesViewModel>()
    private val helper by lazy { PreferenceFragmentHelper(this, uriPermissionManager, directoryAccessValidator) }
    @Inject lateinit var uriPermissionManager: UriPermissionManager
    @Inject lateinit var directoryAccessValidator: DirectoryAccessValidator
    @Inject lateinit var settingsBackupManager: SettingsBackupManager

    private var clearRomCachePreference: Preference? = null
    private val volumeFolderLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            val ctx = context ?: return@registerForActivityResult
            uriPermissionManager.persistDirectoryPermissions(uri, com.stormsaturn.emulator.common.Permission.READ_WRITE)
            val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
            val dirs = (prefs.getStringSet("rom_search_dirs", emptySet()) ?: emptySet()).toMutableSet()
            dirs.add(uri.toString())
            prefs.edit().putStringSet("rom_search_dirs", dirs).apply()
            updateRomSearchDirsSummary(dirs)
        }
    }
    private var romSearchDirsPref: StoragePickerPreference? = null
    private var libretroCoversPref: SwitchPreference? = null
    private var raCoversPref: SwitchPreference? = null

    override fun getTitle() = getString(R.string.category_roms)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_roms, rootKey)
        clearRomCachePreference = findPreference<Preference>("rom_cache_clear") ?: findPreference("clear_rom_cache")

        romSearchDirsPref = findPreference<StoragePickerPreference>("rom_search_dirs")
        romSearchDirsPref?.let { dirsPref ->
            helper.setupStoragePickerPreference(dirsPref) { uri, persistDirectory ->
                handleSettingsMirror(uri, persistDirectory)
            }
            dirsPref.addOnPreferenceChangeListener { _, newValue ->
                updateRomSearchDirsSummary(newValue as? Set<*>)
                true
            }
            updateRomSearchDirsSummary()
        }
        findPreference<Preference>("rom_storage_volumes")?.setOnPreferenceClickListener {
            val ctx = context ?: return@setOnPreferenceClickListener true
            val volumes = com.stormsaturn.emulator.utils.RemovableStorageHelper.listStorageVolumes(ctx)
            val labels = volumes.map { vol ->
                val kindTitle = when (vol.kind) {
                    com.stormsaturn.emulator.utils.StorageVolumeKind.INTERNAL -> getString(R.string.storage_volume_internal)
                    com.stormsaturn.emulator.utils.StorageVolumeKind.MICRO_SD -> getString(R.string.storage_volume_microsd)
                    com.stormsaturn.emulator.utils.StorageVolumeKind.USB_OTG -> getString(R.string.storage_volume_usb)
                }
                val suffix = vol.path?.let { " ($it)" }.orEmpty()
                "$kindTitle$suffix"
            }.toTypedArray()
            androidx.appcompat.app.AlertDialog.Builder(ctx, com.stormsaturn.emulator.R.style.WatermelonAlertDialog)
                .setTitle(R.string.storage_volumes_quick_title)
                .setItems(labels) { _, idx ->
                    volumeFolderLauncher.launch(
                        com.stormsaturn.emulator.utils.RemovableStorageHelper.createVolumePickerIntent(volumes[idx]),
                    )
                }
                .setNegativeButton(android.R.string.cancel, null)
                .create().showImmersive()
            true
        }

        findPreference<ListPreference>("rom_card_style")?.let { cardStylePreference ->
            helper.bindPreferenceSummaryToValue(cardStylePreference)
            cardStylePreference.addOnPreferenceChangeListener { _, newValue ->
                val newStyle = newValue as String
                com.stormsaturn.emulator.ui.theme.AppThemeManager.cardStyleState.value = newStyle
                cardStylePreference.sharedPreferences?.edit()?.putString("rom_card_style", newStyle)?.apply()
                true
            }
        }

        libretroCoversPref = findPreference("rom_libretro_covers_enabled")
        raCoversPref = findPreference("rom_ra_covers_enabled")

        setupCoverPreferences()
        updateRaCoversSummary()

        clearRomCachePreference?.setOnPreferenceClickListener {
            val ctx = context ?: return@setOnPreferenceClickListener true
            showSettingsComposeDialog(ctx) { dismiss ->
                SettingsConfirmDialogContent(
                    title = getString(R.string.v780_clear_rom_cache_confirm_title),
                    message = getString(R.string.v780_clear_rom_cache_confirm_message),
                    confirmText = getString(R.string.v780_clear_rom_cache_confirm_title),
                    cancelText = getString(android.R.string.cancel),
                    icon = Icons.Filled.DeleteForever,
                    isDestructive = true,
                    onConfirm = {
                        viewLifecycleOwner.lifecycleScope.launch {
                            val cleared = viewModel.clearRomCache()
                            val safeCtx = context ?: return@launch
                            if (!cleared) {
                                Toast.makeText(safeCtx, R.string.error_clear_rom_cache, Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(safeCtx, R.string.v780_clear_rom_cache_success, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onDismiss = dismiss,
                )
            }
            true
        }
    }

    override fun onResume() {
        super.onResume()
        updateRomSearchDirsSummary()
        updateRaCoversSummary()
    }

    private fun setupCoverPreferences() {
        libretroCoversPref?.setOnPreferenceChangeListener { _, _ ->
            view?.post { if (isAdded) updateRaCoversSummary() }
            true
        }
        raCoversPref?.setOnPreferenceChangeListener { _, _ ->
            view?.post { if (isAdded) updateRaCoversSummary() }
            true
        }
    }

    private fun updateRomSearchDirsSummary(overrideDirs: Set<*>? = null) {
        val pref = romSearchDirsPref ?: return
        val ctx = context ?: return
        val rawDirs = overrideDirs
            ?: PreferenceManager.getDefaultSharedPreferences(ctx).getStringSet("rom_search_dirs", emptySet())
            ?: emptySet<String>()
        val names = rawDirs.mapNotNull { entry ->
            val uriStr = entry as? String ?: return@mapNotNull null
            val uri = uriStr.toUri()
            val resolved = FileUtils.getAbsolutePathFromSAFUri(ctx, uri)
                ?: DocumentFile.fromTreeUri(ctx, uri)?.name
                ?: uri.lastPathSegment
                ?: uriStr
            val decoded = Uri.decode(resolved).trimEnd('/')
            val folderName = decoded.substringAfterLast(':').substringAfterLast('/').ifBlank { decoded }
            folderName.takeIf { it.isNotBlank() }
        }
        pref.setSummarySafe(if (names.isEmpty()) {
            getString(R.string.v820_rom_search_dirs_empty)
        } else {
            names.joinToString(", ")
        })
    }

    private fun updateRaCoversSummary() {
        val pref = raCoversPref ?: return
        val ctx = context ?: return
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        val isRaSignedIn = !sp.getString("ra_username", null).isNullOrBlank() &&
            !sp.getString("ra_token", null).isNullOrBlank()
        val libretroEnabled = libretroCoversPref?.isChecked == true
        val fallbackTarget = if (libretroEnabled) {
            getString(R.string.v820_ra_covers_fallback_gametdb_and_icon)
        } else {
            getString(R.string.v820_ra_covers_fallback_icon_only)
        }
        pref.setSummarySafe(if (isRaSignedIn) {
            getString(R.string.v820_ra_covers_summary_signed_in, fallbackTarget)
        } else {
            getString(R.string.v820_ra_covers_summary_not_signed_in, fallbackTarget)
        })
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.romCacheSize.collect {
                    val cacheSizeRepresentation = SizeUtils.getBestSizeStringRepresentation(requireContext(), it)
                    val summaryStr = getString(R.string.cache_size, cacheSizeRepresentation)
                    clearRomCachePreference?.setSummarySafe(summaryStr)
                    findPreference<Preference>("clear_rom_cache")?.setSummarySafe(summaryStr)
                }
            }
        }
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
                settingsBackupManager.rememberMirrorFallback(uri)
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
                            settingsBackupManager.rememberMirrorFallback(uri)
                            withContext(Dispatchers.IO) {
                                settingsBackupManager.restoreMirrorFrom(uri)
                            }
                            persistDirectory()
                            settingsBackupManager.requestMirrorWrite()
                        }
                    },
                    onCancel = {
                        viewLifecycleOwner.lifecycleScope.launch {
                            settingsBackupManager.rememberMirrorFallback(uri)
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
