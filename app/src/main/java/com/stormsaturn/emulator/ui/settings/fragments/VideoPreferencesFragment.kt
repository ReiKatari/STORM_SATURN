package com.stormsaturn.emulator.ui.settings.fragments

import com.stormsaturn.emulator.extensions.setSummarySafe

import android.app.ActivityManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.getSystemService
import com.stormsaturn.emulator.StormSaturnAndroidInterface
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.lifecycle.lifecycleScope
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreference
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.VulkanDriverInfo
import com.stormsaturn.emulator.domain.model.VulkanDriverMode
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverManager
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverSupport
import com.stormsaturn.emulator.impl.FreedrenoSettings
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.impl.vulkandriver.OnlineVulkanDriverRepository
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinPickerDialog
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsChoiceDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsConfirmDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showTvCalibrationDialog
import com.stormsaturn.emulator.ui.settings.dialogs.showUnifiedSkinBezelDialog
import com.stormsaturn.emulator.ui.settings.preferences.InGameLockedListPreference
import com.stormsaturn.emulator.ui.settings.showRetroArchShaderPackDialog
import com.stormsaturn.emulator.ui.settings.vulkandriver.VulkanDriverManagerActivity
import com.stormsaturn.emulator.ui.updates.showStormUpdateInfoDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class VideoPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    companion object {
        private const val VULKAN_SYSTEM_DRIVER_VALUE = "system"
        const val FREEDRENO_SETTINGS_KEY = "video_freedreno_settings"
    }

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var shaderLibraryManager: RetroArchShaderLibraryManager

    private lateinit var adrenoVulkanDriverManager: AdrenoVulkanDriverManager
    private var activeVulkanDriverValue: String = VULKAN_SYSTEM_DRIVER_VALUE

    private val vulkanDriverImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                handleVulkanDriverImport(uri)
            }
        }

    private val shaderImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null || !isAdded) return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                val (count, firstRel) = withContext(Dispatchers.IO) {
                    shaderLibraryManager.importCustomShaderUri(uri)
                }
                val ctx = context ?: return@launch
                if (count > 0) {
                    if (!firstRel.isNullOrBlank()) {
                        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
                        sp.edit().putString("saturn_shader_preset", firstRel).apply()
                        val filter = sp.getString("saturn_shader_filter", "default") ?: "default"
                        val scale = sp.getString("saturn_shader_scale", "default") ?: "default"
                        com.stormsaturn.emulator.ui.settings.RetroArchShaderDialogs.applyConfiguredShaderToNative(
                            ctx, firstRel, filter, scale,
                        )
                    }
                    updateRetroArchShaderSummary()
                    Toast.makeText(ctx, getString(R.string.retroarch_shader_imported_fmt, count), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(ctx, R.string.video_retroarch_shader_error_corrupt, Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val bezelImportLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null || !isAdded) return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                val ctx = context ?: return@launch
                val imported = com.stormsaturn.emulator.data.BezelRepository.importCustomBezelUri(ctx, uri)
                if (imported != null) {
                    val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
                    val autoOrient = sp.getBoolean("auto_skin_bezel_orientation", false)
                    sp.edit().apply {
                        putBoolean(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED, true)
                        putString(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ID, imported.storageId)
                        if (!autoOrient) putBoolean("console_skin_enabled", false)
                    }.apply()
                    val skinNow = if (autoOrient) sp.getBoolean("console_skin_enabled", true) else false
                    findPreference<SwitchPreference>("image_bezel_enabled")?.isChecked = true
                    findPreference<SwitchPreference>("console_skin_enabled")?.isChecked = skinNow
                    updateImageBezelPickerState(true)
                    updateConsoleSkinPickerState(skinNow)
                    syncDisplayFrameInterlockState(bezelEnabled = true, skinEnabled = skinNow, autoOrient = autoOrient)
                    Toast.makeText(ctx, getString(R.string.saturn_image_bezel_imported_fmt, imported.title), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(ctx, R.string.saturn_image_bezel_import_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }

    private val prefChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (!isAdded || context == null) return@OnSharedPreferenceChangeListener
        when (key) {
            "saturn_shader_preset", "saturn_shader_filter", "saturn_shader_scale" -> updateRetroArchShaderSummary()
            "auto_skin_bezel_orientation" -> {
                val autoOrient = sp.getBoolean("auto_skin_bezel_orientation", false)
                val bezelEnabled = sp.getBoolean("image_bezel_enabled", false)
                val skinEnabled = sp.getBoolean("console_skin_enabled", false)
                findPreference<SwitchPreference>("auto_skin_bezel_orientation")?.isChecked = autoOrient
                findPreference<SwitchPreference>("image_bezel_enabled")?.isChecked = bezelEnabled
                findPreference<SwitchPreference>("console_skin_enabled")?.isChecked = skinEnabled
                updateImageBezelPickerState(bezelEnabled)
                updateConsoleSkinPickerState(skinEnabled)
                syncSkinBezelInterlockSummaries(bezelEnabled = bezelEnabled, skinEnabled = skinEnabled, autoOrient = autoOrient)
            }
            "image_bezel_enabled", "image_bezel_id" -> {
                val autoOrient = sp.getBoolean("auto_skin_bezel_orientation", false)
                val enabled = sp.getBoolean("image_bezel_enabled", false)
                findPreference<SwitchPreference>("image_bezel_enabled")?.isChecked = enabled
                updateImageBezelPickerState(enabled)
                if (!autoOrient && enabled && sp.getBoolean("console_skin_enabled", false)) {
                    sp.edit().putBoolean("console_skin_enabled", false).apply()
                    findPreference<SwitchPreference>("console_skin_enabled")?.isChecked = false
                    updateConsoleSkinPickerState(false)
                }
                syncSkinBezelInterlockSummaries(
                    bezelEnabled = enabled,
                    skinEnabled = if (!autoOrient && enabled) false else sp.getBoolean("console_skin_enabled", false),
                    autoOrient = autoOrient,
                )
            }
            "console_skin_enabled" -> {
                val autoOrient = sp.getBoolean("auto_skin_bezel_orientation", false)
                val enabled = sp.getBoolean("console_skin_enabled", false)
                findPreference<SwitchPreference>("console_skin_enabled")?.isChecked = enabled
                updateConsoleSkinPickerState(enabled)
                if (!autoOrient && enabled && sp.getBoolean("image_bezel_enabled", false)) {
                    sp.edit().putBoolean("image_bezel_enabled", false).apply()
                    findPreference<SwitchPreference>("image_bezel_enabled")?.isChecked = false
                    updateImageBezelPickerState(false)
                }
                syncSkinBezelInterlockSummaries(
                    bezelEnabled = if (!autoOrient && enabled) false else sp.getBoolean("image_bezel_enabled", false),
                    skinEnabled = enabled,
                    autoOrient = autoOrient,
                )
            }
            "vulkan_driver_mode", "selected_vulkan_driver_id", "installed_vulkan_drivers_json" -> {
                val rendererValue = findPreference<ListPreference>("video_renderer")?.value
                updateVulkanDriverCategoryState(rendererValue)
            }
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_video, rootKey)
        if (rootKey == FREEDRENO_SETTINGS_KEY) {
            setupFreedrenoSettingsSubScreen()
            return
        }
        adrenoVulkanDriverManager = AdrenoVulkanDriverManager(requireContext(), settingsRepository)

        val launchedInGame = isLaunchedInGame()
        val rendererPref = findPreference<ListPreference>("video_renderer")
        val internalResPref = findPreference<ListPreference>("video_internal_resolution")

        listOfNotNull(rendererPref, internalResPref).forEach { pref ->
            (pref as? InGameLockedListPreference)?.apply {
                isInGameLocked = launchedInGame
                inGameLockedMessageRes = R.string.video_setting_cannot_change_ingame
            }
        }

        internalResPref?.apply {
            setOnPreferenceChangeListener { pref, newValue ->
                updateInternalResolutionSummary(pref as ListPreference, newValue as? String)
                true
            }
            updateInternalResolutionSummary(this)
        }
        updateGpuApiInfo()

        // Quick Graphics Presets (STORM DS parity)
        findPreference<Preference>("video_quick_profile")?.apply {
            isEnabled = !launchedInGame
            if (launchedInGame) {
                setSummarySafe("${getString(R.string.v794_video_quick_profile_summary)} (${getString(R.string.video_setting_cannot_change_ingame)})")
            }
            setOnPreferenceClickListener {
                showVideoQuickProfileDialog()
                true
            }
        }

        rendererPref?.apply {
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, newValue ->
                val targetRenderer = (newValue as? String).orEmpty()
                if (targetRenderer.equals("vulkan", ignoreCase = true)) {
                    val vkSupported = NativeCoreLoader.load() &&
                        runCatching { NativeSaturnCore.nativeVkProbeSupport() }.getOrDefault(false)
                    if (!vkSupported) {
                        showStormUpdateInfoDialog(
                            context = requireContext(),
                            title = getString(R.string.renderer_unsupported_title),
                            message = getString(R.string.renderer_unsupported_message, "Vulkan"),
                            isError = true,
                        )
                        return@setOnPreferenceChangeListener false
                    }
                }
                updateVulkanDriverCategoryState(targetRenderer)
                updateGpuApiInfo()
                updateFsrVisibility(
                    modeVal = findPreference<ListPreference>("video_fsr_mode")?.value,
                    rendererValue = targetRenderer,
                )
                true
            }
        }

        // FSR upscaling + Frame Generation confirmation dialog (STORM DS parity)
        val fsrModePref = findPreference<ListPreference>("video_fsr_mode")
        val fsrQualityPref = findPreference<ListPreference>("video_fsr_quality_mode")
        val fsrSharpnessPref = findPreference<SeekBarPreference>("video_fsr_sharpness")

        updateFsrVisibility(fsrModePref?.value, rendererPref?.value)
        fsrModePref?.let { pref ->
            updateFsrModeSummary(pref, pref.value ?: "0")
            pref.setOnPreferenceChangeListener { _, newValue ->
                val modeStr = newValue as? String ?: "0"
                updateFsrModeSummary(pref, modeStr)
                updateFsrVisibility(modeStr, findPreference<ListPreference>("video_renderer")?.value)
                true
            }
        }
        fsrQualityPref?.setOnPreferenceChangeListener { _, newValue ->
            val mappedSharpness = when ((newValue as? String)?.trim()) {
                "0" -> 15
                "1" -> 30
                "2" -> 50
                "3" -> 65
                "4" -> 80
                "5" -> 90
                else -> null
            }
            if (mappedSharpness != null) {
                fsrSharpnessPref?.let { sharpPref ->
                    sharpPref.value = mappedSharpness
                    sharpPref.setSummarySafe(getString(R.string.video_fsr_sharpness_summary, mappedSharpness))
                }
            }
            true
        }
        fsrSharpnessPref?.let { pref ->
            pref.setSummarySafe(getString(R.string.video_fsr_sharpness_summary, pref.value))
            pref.setOnPreferenceChangeListener { _, newValue ->
                val v = ((newValue as? Int) ?: pref.value).coerceIn(0, 100)
                pref.setSummarySafe(getString(R.string.video_fsr_sharpness_summary, v))
                true
            }
        }

        findPreference<SwitchPreference>("video_frame_gen")?.let { fgPref ->
            fgPref.setOnPreferenceChangeListener { _, newValue ->
                val enable = newValue as? Boolean ?: false
                if (!enable) {
                    return@setOnPreferenceChangeListener true
                }
                val ctx = context ?: return@setOnPreferenceChangeListener false
                showSettingsComposeDialog(ctx) { dismiss ->
                    SettingsConfirmDialogContent(
                        title = getString(R.string.video_frame_gen_warning_title),
                        message = getString(R.string.video_frame_gen_warning_message),
                        confirmText = getString(R.string.video_frame_gen_enable_confirm),
                        cancelText = getString(R.string.cancel),
                        icon = Icons.Filled.Speed,
                        onConfirm = {
                            fgPref.isChecked = true
                            preferenceManager.sharedPreferences?.edit()?.putBoolean("video_frame_gen", true)?.apply()
                        },
                        onDismiss = dismiss,
                    )
                }
                false
            }
        }

        // 3D Depth controls
        val depthModePref = findPreference<ListPreference>("video_depth_3d_mode")
        val depthStrengthPref = findPreference<SeekBarPreference>("video_depth_3d_strength")
        val depthConvPref = findPreference<SeekBarPreference>("video_depth_3d_convergence")
        val depthGyroSensPref = findPreference<SeekBarPreference>("video_depth_3d_gyro_sensitivity")

        updateDepthVisibility(depthModePref?.value)
        depthModePref?.setOnPreferenceChangeListener { _, newValue ->
            updateDepthVisibility(newValue as? String)
            true
        }
        depthStrengthPref?.let { pref ->
            pref.setSummarySafe("${pref.value}%")
            pref.setOnPreferenceChangeListener { _, newValue ->
                pref.setSummarySafe("${(newValue as? Int) ?: pref.value}%")
                true
            }
        }
        depthConvPref?.let { pref ->
            pref.setSummarySafe(fmtConv(pref.value))
            pref.setOnPreferenceChangeListener { _, newValue ->
                pref.setSummarySafe(fmtConv((newValue as? Int) ?: pref.value))
                true
            }
        }
        depthGyroSensPref?.let { pref ->
            pref.setSummarySafe("${pref.value}%")
            pref.setOnPreferenceChangeListener { _, newValue ->
                pref.setSummarySafe("${(newValue as? Int) ?: pref.value}%")
                true
            }
        }

        // RetroArch Shader Pack (single unified entry, live active preset summary)
        updateRetroArchShaderSummary()
        findPreference<Preference>("video_retroarch_shader_settings")?.setOnPreferenceClickListener {
            showRetroArchShaderPackDialog(
                context = requireContext(),
                shaderLibraryManager = shaderLibraryManager,
                onImportCustomShader = {
                    shaderImportLauncher.launch(arrayOf("*/*"))
                },
            )
            true
        }

        // Vulkan Driver Center (exact 5-item STORM DS parity)
        setupVulkanDriverPreferences(rendererPref?.value)

        findPreference<Preference>("skin_bezel_unified")?.setOnPreferenceClickListener {
            showUnifiedSkinBezelDialog(requireContext())
            true
        }
        findPreference<Preference>("tv_calibration_mode")?.setOnPreferenceClickListener {
            showTvCalibrationDialog(requireContext()) {
                val sp = preferenceManager.sharedPreferences
                findPreference<SwitchPreference>("tv_calibration_background")?.isChecked =
                    sp?.getBoolean("tv_calibration_background", false) ?: false
            }
            true
        }
        findPreference<SwitchPreference>("tv_calibration_background")?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: false
            if (enabled) {
                val sp = preferenceManager.sharedPreferences
                val curMode = sp?.getString("tv_calibration_mode", "off")
                if (curMode.isNullOrBlank() || curMode == "off") {
                    sp?.edit()?.putString("tv_calibration_mode", "white_snow")?.apply()
                }
            }
            true
        }

        // Auto Portrait 3D Skin <-> Landscape Bezel + Artistic Bezels + Console 3D Skin
        val autoSkinBezelPref = findPreference<SwitchPreference>("auto_skin_bezel_orientation")
        val bezelEnabledPref = findPreference<SwitchPreference>("image_bezel_enabled")
        val bezelPickerPref = findPreference<Preference>("image_bezel_picker")
        val skinEnabledPref = findPreference<SwitchPreference>("console_skin_enabled")
        val skinPickerPref = findPreference<Preference>("console_skin_picker")
        val initialAutoOrient = preferenceManager.sharedPreferences?.getBoolean("auto_skin_bezel_orientation", false) ?: false
        var initialSkinEnabled = preferenceManager.sharedPreferences?.getBoolean("console_skin_enabled", false) ?: false
        var initialBezelEnabled = preferenceManager.sharedPreferences?.getBoolean("image_bezel_enabled", false) ?: false
        if (!initialAutoOrient && initialSkinEnabled && initialBezelEnabled) {
            initialBezelEnabled = false
            preferenceManager.sharedPreferences?.edit()?.putBoolean("image_bezel_enabled", false)?.apply()
        }
        autoSkinBezelPref?.isChecked = initialAutoOrient
        autoSkinBezelPref?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: false
            settingsRepository.setAutoSkinBezelOrientationEnabled(enabled)
            val spNow = preferenceManager.sharedPreferences
            val curSkin = spNow?.getBoolean("console_skin_enabled", enabled) ?: enabled
            val curBezel = spNow?.getBoolean("image_bezel_enabled", enabled) ?: enabled
            bezelEnabledPref?.isChecked = curBezel
            skinEnabledPref?.isChecked = curSkin
            updateImageBezelPickerState(curBezel)
            updateConsoleSkinPickerState(curSkin)
            syncSkinBezelInterlockSummaries(bezelEnabled = curBezel, skinEnabled = curSkin, autoOrient = enabled)
            true
        }

        bezelEnabledPref?.isChecked = initialBezelEnabled
        updateImageBezelPickerState(initialBezelEnabled)
        bezelEnabledPref?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: false
            val autoOrient = preferenceManager.sharedPreferences?.getBoolean("auto_skin_bezel_orientation", false) ?: false
            if (!autoOrient && enabled) {
                if (skinEnabledPref?.isChecked == true) {
                    skinEnabledPref.isChecked = false
                    preferenceManager.sharedPreferences?.edit()?.putBoolean("console_skin_enabled", false)?.apply()
                }
                updateConsoleSkinPickerState(false)
            }
            updateImageBezelPickerState(enabled)
            syncSkinBezelInterlockSummaries(
                bezelEnabled = enabled,
                skinEnabled = if (!autoOrient && enabled) false else (skinEnabledPref?.isChecked == true),
                autoOrient = autoOrient,
            )
            true
        }
        bezelPickerPref?.setOnPreferenceClickListener {
            com.stormsaturn.emulator.ui.emulator.skin.SaturnBezelPickerDialog.show(
                context = requireContext(),
                onImportBezel = {
                    bezelImportLauncher.launch(arrayOf("image/png", "image/webp", "image/jpeg", "application/octet-stream", "*/*"))
                },
            )
            true
        }

        // Console skin & HUD
        skinEnabledPref?.isChecked = initialSkinEnabled
        updateConsoleSkinPickerState(initialSkinEnabled)
        skinEnabledPref?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: false
            val autoOrient = preferenceManager.sharedPreferences?.getBoolean("auto_skin_bezel_orientation", false) ?: false
            if (!autoOrient && enabled) {
                if (bezelEnabledPref?.isChecked == true) {
                    bezelEnabledPref.isChecked = false
                    preferenceManager.sharedPreferences?.edit()?.putBoolean("image_bezel_enabled", false)?.apply()
                }
                updateImageBezelPickerState(false)
            }
            updateConsoleSkinPickerState(enabled)
            syncSkinBezelInterlockSummaries(
                bezelEnabled = if (!autoOrient && enabled) false else (bezelEnabledPref?.isChecked == true),
                skinEnabled = enabled,
                autoOrient = autoOrient,
            )
            true
        }
        syncSkinBezelInterlockSummaries(
            bezelEnabled = initialBezelEnabled,
            skinEnabled = initialSkinEnabled,
            autoOrient = initialAutoOrient,
        )
        skinPickerPref?.setOnPreferenceClickListener {
            SaturnSkinPickerDialog.show(requireContext(), settingsRepository)
            true
        }

        val fpsCounterPref = findPreference<ListPreference>("fps_counter_position")
        val resolutionHudPref = findPreference<ListPreference>("resolution_hud_position")
        if (fpsCounterPref != null && resolutionHudPref != null) {
            fpsCounterPref.setOnPreferenceChangeListener { _, newValue ->
                val newPos = newValue as? String ?: return@setOnPreferenceChangeListener true
                if (newPos != "hidden" && newPos == resolutionHudPref.value) {
                    val fallback = if (newPos == "top_left") "top_right" else "top_left"
                    resolutionHudPref.value = fallback
                    Toast.makeText(requireContext(), R.string.video_prefs_resolution_position_changed, Toast.LENGTH_SHORT).show()
                }
                true
            }
            resolutionHudPref.setOnPreferenceChangeListener { _, newValue ->
                val newPos = newValue as? String ?: return@setOnPreferenceChangeListener true
                if (newPos != "hidden" && newPos == fpsCounterPref.value) {
                    val fallback = if (newPos == "top_left") "top_right" else "top_left"
                    fpsCounterPref.value = fallback
                    Toast.makeText(requireContext(), R.string.video_prefs_fps_position_changed, Toast.LENGTH_SHORT).show()
                }
                true
            }
        }

        // Reset Enhancements
        findPreference<Preference>("video_reset_enhancements")?.apply {
            isEnabled = !launchedInGame
            if (launchedInGame) {
                setSummarySafe("${getString(R.string.v780_video_reset_enhancements_summary)} (${getString(R.string.video_setting_cannot_change_ingame)})")
            }
            setOnPreferenceClickListener {
                val ctx = context ?: return@setOnPreferenceClickListener true
                showSettingsComposeDialog(ctx) { dismiss ->
                    SettingsConfirmDialogContent(
                        title = getString(R.string.v780_video_reset_enhancements_title),
                        message = getString(R.string.v780_video_reset_enhancements_confirm_message),
                        confirmText = getString(R.string.v780_video_reset_enhancements_action),
                        cancelText = getString(R.string.cancel),
                        icon = Icons.Filled.RestartAlt,
                        isDestructive = true,
                        onConfirm = { resetVideoEnhancements() },
                        onDismiss = dismiss,
                    )
                }
                true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val ctx = context ?: return
        if (arguments?.getString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT) == FREEDRENO_SETTINGS_KEY) {
            return
        }
        PreferenceManager.getDefaultSharedPreferences(ctx).registerOnSharedPreferenceChangeListener(prefChangeListener)
        updateRetroArchShaderSummary()
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        findPreference<SwitchPreference>("tv_calibration_background")?.isChecked = sp.getBoolean("tv_calibration_background", false)
        val autoOrient = sp.getBoolean("auto_skin_bezel_orientation", false)
        val skinEnabled = sp.getBoolean("console_skin_enabled", false)
        var bezelEnabled = sp.getBoolean("image_bezel_enabled", false)
        if (!autoOrient && skinEnabled && bezelEnabled) {
            bezelEnabled = false
            sp.edit().putBoolean("image_bezel_enabled", false).apply()
        }
        findPreference<SwitchPreference>("auto_skin_bezel_orientation")?.isChecked = autoOrient
        findPreference<SwitchPreference>("image_bezel_enabled")?.isChecked = bezelEnabled
        updateImageBezelPickerState(bezelEnabled)
        findPreference<SwitchPreference>("console_skin_enabled")?.isChecked = skinEnabled
        updateConsoleSkinPickerState(skinEnabled)
        syncSkinBezelInterlockSummaries(bezelEnabled = bezelEnabled, skinEnabled = skinEnabled, autoOrient = autoOrient)
        val rendererValue = findPreference<ListPreference>("video_renderer")?.value
        updateVulkanDriverCategoryState(rendererValue)
        updateFsrVisibility(findPreference<ListPreference>("video_fsr_mode")?.value, rendererValue)
    }

    override fun onPause() {
        if (arguments?.getString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT) != FREEDRENO_SETTINGS_KEY) {
            context?.let {
                PreferenceManager.getDefaultSharedPreferences(it).unregisterOnSharedPreferenceChangeListener(prefChangeListener)
            }
        }
        super.onPause()
    }

    private fun updateImageBezelPickerState(enabled: Boolean) {
        val ctx = context ?: return
        findPreference<Preference>("image_bezel_picker")?.apply {
            isEnabled = enabled
            if (!enabled) {
                setSummarySafe(ctx.getString(R.string.saturn_image_bezel_none))
            } else {
                val id = PreferenceManager.getDefaultSharedPreferences(ctx)
                    .getString(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ID, com.stormsaturn.emulator.data.BezelRepository.BEZEL_ID_AUTO)
                val title = com.stormsaturn.emulator.data.BezelRepository.resolveLocalizedTitle(ctx, id)
                setSummarySafe("${ctx.getString(R.string.saturn_image_bezel_picker_summary)} ($title)")
            }
        }
    }

    private fun updateConsoleSkinPickerState(enabled: Boolean) {
        val ctx = context ?: return
        findPreference<Preference>("console_skin_picker")?.apply {
            isEnabled = enabled
            setSummarySafe(if (enabled) {
                ctx.getString(R.string.saturn_console_skin_summary)
            } else {
                ctx.getString(R.string.off)
            })
        }
    }

    private fun syncDisplayFrameInterlockState(
        bezelEnabled: Boolean,
        skinEnabled: Boolean,
        autoOrient: Boolean = false,
    ) {
        syncSkinBezelInterlockSummaries(bezelEnabled = bezelEnabled, skinEnabled = skinEnabled, autoOrient = autoOrient)
    }

    private fun syncSkinBezelInterlockSummaries(
        bezelEnabled: Boolean,
        skinEnabled: Boolean,
        autoOrient: Boolean = false,
    ) {
        val ctx = context ?: return
        findPreference<SwitchPreference>("image_bezel_enabled")?.setSummarySafe(
            if (!autoOrient && skinEnabled) {
                ctx.getString(R.string.video_interlock_locked_by_skin)
            } else {
                ctx.getString(R.string.saturn_image_bezel_enable_summary)
            },
        )
        findPreference<SwitchPreference>("console_skin_enabled")?.setSummarySafe(
            if (!autoOrient && bezelEnabled) {
                ctx.getString(R.string.video_interlock_locked_by_bezel)
            } else {
                ctx.getString(R.string.saturn_skin_enable_3d_summary)
            },
        )
    }

    private fun fmtConv(raw: Int): String {
        val signed = raw - 50
        return if (signed > 0) "+$signed%" else "$signed%"
    }

    private fun updateFsrModeSummary(pref: ListPreference, modeVal: String) {
        val idx = pref.findIndexOfValue(modeVal)
        val entry = if (idx >= 0 && idx < pref.entries.size) pref.entries[idx].toString() else modeVal
        val descRes = when (modeVal.trim()) {
            "1" -> R.string.saturn_fsr_desc_fsr1
            "2" -> R.string.saturn_fsr_desc_fsr3
            else -> R.string.saturn_fsr_desc_off
        }
        val text = "$entry\n${getString(descRes)}"
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }

    private fun updateFsrVisibility(modeVal: String?, rendererValue: String? = findPreference<ListPreference>("video_renderer")?.value) {
        val isSoftware = rendererValue.equals("software", ignoreCase = true)
        val active = !isSoftware && (modeVal?.toIntOrNull() ?: 0) != 0
        findPreference<Preference>("video_fsr_mode")?.isVisible = !isSoftware
        findPreference<Preference>("video_fsr_quality_mode")?.isVisible = active
        findPreference<Preference>("video_fsr_sharpness")?.isVisible = active
        findPreference<Preference>("video_frame_gen")?.isVisible = !isSoftware
    }

    private fun updateDepthVisibility(modeValue: String?) {
        val modeId = modeValue?.toIntOrNull() ?: 0
        val active = modeId != 0
        val isGyro = modeId == NativeSaturnCore.DEPTH_3D_GYRO_PARALLAX
        findPreference<Preference>("video_depth_3d_strength")?.apply {
            isVisible = active
            isEnabled = active
        }
        findPreference<Preference>("video_depth_3d_convergence")?.isVisible = active
        findPreference<Preference>("video_depth_3d_gyro_sensitivity")?.isVisible = isGyro
        findPreference<Preference>("video_depth_3d_invert_gyro")?.isVisible = isGyro
    }

    private fun updateRetroArchShaderSummary() {
        val ctx = context ?: return
        val pref = findPreference<Preference>("video_retroarch_shader_settings") ?: return
        val preset = PreferenceManager.getDefaultSharedPreferences(ctx)
            .getString("saturn_shader_preset", "")
            ?.trim()
            .orEmpty()
        pref.setSummarySafe(if (preset.isNotEmpty() && !preset.equals("none", ignoreCase = true)) {
            "${getString(R.string.retroarch_shader_pack_summary)} ($preset)"
        } else {
            "${getString(R.string.retroarch_shader_pack_summary)} (${getString(R.string.saturn_shader_preset_none)})"
        })
    }

    private fun setupVulkanDriverPreferences(rendererValue: String?) {
        val managerPref = findPreference<Preference>("video_vulkan_driver_manager")
        val modePref = findPreference<Preference>("video_vulkan_driver_mode")
        val importPref = findPreference<Preference>("video_vulkan_driver_import")
        val turboPref = findPreference<SwitchPreference>("video_vulkan_adreno_turbo")
        val removePref = findPreference<Preference>("video_vulkan_driver_remove")

        managerPref?.setOnPreferenceClickListener {
            if (!adrenoVulkanDriverManager.isSupported) {
                showVulkanDriverBlockedToast()
                return@setOnPreferenceClickListener true
            }
            startActivity(Intent(requireContext(), VulkanDriverManagerActivity::class.java))
            true
        }

        modePref?.isPersistent = false
        modePref?.setOnPreferenceClickListener {
            if (!adrenoVulkanDriverManager.isSupported) {
                showVulkanDriverBlockedToast()
                return@setOnPreferenceClickListener true
            }
            showVulkanDriverSelectionDialog()
            true
        }

        importPref?.setOnPreferenceClickListener {
            if (!adrenoVulkanDriverManager.isSupported) {
                showVulkanDriverBlockedToast()
                return@setOnPreferenceClickListener true
            }
            vulkanDriverImportLauncher.launch(
                arrayOf(
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/octet-stream",
                    "application/x-compressed",
                )
            )
            true
        }

        turboPref?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: false
            if (NativeCoreLoader.load()) {
                runCatching { NativeSaturnCore.nativeVkSetAdrenoTurbo(enabled) }
            }
            true
        }

        removePref?.setOnPreferenceClickListener {
            if (!adrenoVulkanDriverManager.isSupported) {
                showVulkanDriverBlockedToast()
                return@setOnPreferenceClickListener true
            }
            showRemoveVulkanDriverDialog()
            true
        }

        updateVulkanDriverCategoryState(rendererValue)
    }

    private fun getVulkanBlockedSummary(): String {
        val ctx = context ?: return ""
        val status = AdrenoVulkanDriverSupport.getSupportStatus(ctx)
        return when (status) {
            AdrenoVulkanDriverSupport.SupportStatus.UNSUPPORTED_LEGACY_BUILD ->
                getString(R.string.vulkan_driver_prefs_blocked_legacy_summary)
            AdrenoVulkanDriverSupport.SupportStatus.UNSUPPORTED_ANDROID_OR_ABI ->
                getString(R.string.vulkan_driver_prefs_blocked_abi_summary)
            AdrenoVulkanDriverSupport.SupportStatus.UNSUPPORTED_GPU,
            AdrenoVulkanDriverSupport.SupportStatus.SUPPORTED,
            -> getString(
                R.string.vulkan_driver_prefs_blocked_summary,
                AdrenoVulkanDriverSupport.getDeviceGpuDescription(),
            )
        }
    }

    private fun showVulkanDriverBlockedToast() {
        val ctx = context ?: return
        Toast.makeText(ctx, getVulkanBlockedSummary(), Toast.LENGTH_LONG).show()
    }

    private fun updateVulkanDriverCategoryState(rendererValue: String?) {
        val ctx = context ?: return
        val launchedInGame = isLaunchedInGame()
        val category = findPreference<PreferenceCategory>("video_vulkan_driver_cat") ?: return
        val managerPref = findPreference<Preference>("video_vulkan_driver_manager")
        val modePref = findPreference<Preference>("video_vulkan_driver_mode")
        val importPref = findPreference<Preference>("video_vulkan_driver_import")
        val turboPref = findPreference<SwitchPreference>("video_vulkan_adreno_turbo")
        val freedrenoPref = findPreference<Preference>(FREEDRENO_SETTINGS_KEY)
        val removePref = findPreference<Preference>("video_vulkan_driver_remove")

        val isVulkan = rendererValue.isNullOrBlank() || rendererValue.equals("vulkan", ignoreCase = true)
        val visible = isVulkan && !launchedInGame
        category.isVisible = visible
        if (!visible) return

        val supportStatus = AdrenoVulkanDriverSupport.getSupportStatus(ctx)
        if (supportStatus != AdrenoVulkanDriverSupport.SupportStatus.SUPPORTED) {
            val blockedSummary = getVulkanBlockedSummary()
            category.setSummarySafe(blockedSummary)
            managerPref?.isEnabled = false
            managerPref?.setSummarySafe(blockedSummary)
            modePref?.isEnabled = false
            activeVulkanDriverValue = VULKAN_SYSTEM_DRIVER_VALUE
            modePref?.setSummarySafe(blockedSummary)
            importPref?.isEnabled = false
            turboPref?.isEnabled = false
            freedrenoPref?.isVisible = false
            removePref?.isEnabled = false
            removePref?.isVisible = false
            return
        }

        category.setSummarySafe(null)
        managerPref?.isEnabled = true
        modePref?.isEnabled = true
        importPref?.isEnabled = true
        turboPref?.isEnabled = true
        freedrenoPref?.isVisible = AdrenoVulkanDriverSupport.supportsFreedreno(ctx)
        removePref?.isEnabled = true

        val installedDrivers = settingsRepository.getInstalledVulkanDrivers()
        val selectedDriverId = settingsRepository.getSelectedVulkanDriverId()
        val activeCustomDriver = if (settingsRepository.getVulkanDriverMode() == VulkanDriverMode.CUSTOM && selectedDriverId != null) {
            installedDrivers.firstOrNull { it.id == selectedDriverId }
        } else {
            null
        }

        activeVulkanDriverValue = activeCustomDriver?.id ?: VULKAN_SYSTEM_DRIVER_VALUE
        modePref?.setSummarySafe(if (activeCustomDriver != null) {
            getString(R.string.video_vulkan_driver_active_custom, activeCustomDriver.displayName)
        } else {
            getString(R.string.video_vulkan_driver_active_system)
        })

        removePref?.isVisible = installedDrivers.isNotEmpty()

        val subFamily = AdrenoVulkanDriverSupport.getSubFamily()
        val malisx2Supported = AdrenoVulkanDriverSupport.isMalisx2Supported()
        val recommendedLabel = OnlineVulkanDriverRepository.getRecommendedDriverDisplayTitle(subFamily, malisx2Supported)
        managerPref?.setSummarySafe(when {
            activeCustomDriver != null -> getString(R.string.video_vulkan_driver_manager_summary)
            recommendedLabel != null -> getString(R.string.video_prefs_recommended_driver_available, recommendedLabel)
            else -> getString(R.string.video_prefs_recommended_system_driver)
        })
    }

    private fun setupFreedrenoSettingsSubScreen() {
        preferenceScreen.isEnabled =
            AdrenoVulkanDriverSupport.supportsFreedreno(requireContext()) &&
            !isLaunchedInGame()
        for (variable in FreedrenoSettings.variables) {
            findPreference<EditTextPreference>(FreedrenoSettings.preferenceKey(variable))?.apply {
                summaryProvider = Preference.SummaryProvider<EditTextPreference> {
                    it.text?.takeIf { value -> value.isNotBlank() } ?: getString(R.string.freedreno_default)
                }
                setOnBindEditTextListener { it.setSingleLine(true) }
                setOnPreferenceChangeListener { _, value ->
                    val nextValue = value as String
                    if (!FreedrenoSettings.isValid(nextValue)) {
                        Toast.makeText(requireContext(), R.string.freedreno_invalid, Toast.LENGTH_LONG).show()
                    } else if (nextValue.trim() != text.orEmpty().trim()) {
                        FreedrenoRestartDialog.create(key, nextValue.trim())
                            .show(childFragmentManager, "freedreno_restart")
                    }
                    false
                }
            }
        }
    }

    private fun showVulkanDriverSelectionDialog() {
        val ctx = context ?: return
        val installedDrivers = settingsRepository.getInstalledVulkanDrivers()
        val values = listOf<CharSequence>(VULKAN_SYSTEM_DRIVER_VALUE) + installedDrivers.map { it.id }
        val options = listOf<CharSequence>(getString(R.string.video_vulkan_driver_mode_system)) +
            installedDrivers.map { it.displayName }
        val selectedValue = activeVulkanDriverValue

        showSettingsComposeDialog(ctx) { dismiss ->
            SettingsChoiceDialogContent(
                title = getString(R.string.video_vulkan_driver_mode),
                options = options,
                values = values,
                selectedValue = selectedValue,
                icon = Icons.Filled.Memory,
                onSelect = { chosen ->
                    if (chosen == VULKAN_SYSTEM_DRIVER_VALUE) {
                        adrenoVulkanDriverManager.setSystemDriver()
                    } else {
                        adrenoVulkanDriverManager.selectDriver(chosen)
                    }
                    updateVulkanDriverCategoryState(findPreference<ListPreference>("video_renderer")?.value)
                },
                onDismiss = dismiss,
            )
        }
    }

    private fun handleVulkanDriverImport(uri: Uri) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { adrenoVulkanDriverManager.importDriver(uri) }
            }
            if (!isAdded) return@launch
            val ctx = context ?: return@launch
            result.onSuccess { importResult ->
                updateVulkanDriverCategoryState(findPreference<ListPreference>("video_renderer")?.value)
                Toast.makeText(
                    ctx,
                    getString(R.string.video_vulkan_driver_import_success, importResult.displayName),
                    Toast.LENGTH_LONG,
                ).show()
            }.onFailure { throwable ->
                val importException = throwable as? AdrenoVulkanDriverManager.ImportException
                val messageText = when (importException?.reason) {
                    AdrenoVulkanDriverManager.ImportException.Reason.ApiTooLow ->
                        getString(R.string.vulkan_driver_import_min_api, importException.detailInt)
                    AdrenoVulkanDriverManager.ImportException.Reason.InvalidArchive ->
                        getString(R.string.vulkan_driver_import_invalid_archive)
                    AdrenoVulkanDriverManager.ImportException.Reason.NotZip ->
                        getString(R.string.video_vulkan_driver_import_not_zip)
                    AdrenoVulkanDriverManager.ImportException.Reason.NoDriver ->
                        getString(R.string.video_vulkan_driver_import_no_driver)
                    AdrenoVulkanDriverManager.ImportException.Reason.AmbiguousDriver ->
                        getString(R.string.video_vulkan_driver_import_ambiguous)
                    AdrenoVulkanDriverManager.ImportException.Reason.UnsupportedBuild ->
                        getString(R.string.video_vulkan_driver_unsupported)
                    else ->
                        getString(R.string.video_vulkan_driver_import_failed)
                }
                Toast.makeText(ctx, messageText, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showRemoveVulkanDriverDialog() {
        val ctx = context ?: return
        val installedDrivers = settingsRepository.getInstalledVulkanDrivers()
        if (installedDrivers.isEmpty()) {
            Toast.makeText(ctx, R.string.video_vulkan_driver_no_custom, Toast.LENGTH_SHORT).show()
            return
        }
        val options = installedDrivers.map<VulkanDriverInfo, CharSequence> { it.displayName }
        val values = installedDrivers.map<VulkanDriverInfo, CharSequence> { it.id }

        showSettingsComposeDialog(ctx) { dismiss ->
            SettingsChoiceDialogContent(
                title = getString(R.string.video_vulkan_driver_remove),
                subtitle = getString(R.string.video_vulkan_driver_remove_summary),
                options = options,
                values = values,
                selectedValue = null,
                icon = Icons.Filled.DeleteOutline,
                onSelect = { chosenId ->
                    val driver = installedDrivers.firstOrNull { it.id == chosenId } ?: return@SettingsChoiceDialogContent
                    adrenoVulkanDriverManager.removeDriver(driver.id)
                    updateVulkanDriverCategoryState(findPreference<ListPreference>("video_renderer")?.value)
                    Toast.makeText(
                        ctx,
                        getString(R.string.video_vulkan_driver_removed, driver.displayName),
                        Toast.LENGTH_LONG,
                    ).show()
                },
                onDismiss = dismiss,
            )
        }
    }

    private fun showVideoQuickProfileDialog() {
        val ctx = context ?: return
        val options = listOf<CharSequence>(
            getString(R.string.v794_video_preset_performance),
            getString(R.string.v794_video_preset_balanced),
            getString(R.string.v794_video_preset_ultra),
        )
        val values = listOf<CharSequence>("0", "1", "2")
        val prefs = preferenceManager.sharedPreferences
        val curRes = prefs?.getString("video_internal_resolution", "1") ?: "1"
        val curFsr = prefs?.getString("video_fsr_mode", "0") ?: "0"
        val selectedValue = when {
            curRes == "1" -> "0"
            curRes == "4" && curFsr != "0" -> "2"
            curRes == "2" -> "1"
            else -> null
        }

        showSettingsComposeDialog(ctx) { dismiss ->
            SettingsChoiceDialogContent(
                title = getString(R.string.v794_video_quick_profile_title),
                subtitle = getString(R.string.v794_video_quick_profile_summary),
                options = options,
                values = values,
                selectedValue = selectedValue,
                icon = Icons.Filled.Tune,
                onSelect = { chosen ->
                    val idx = chosen.toIntOrNull() ?: return@SettingsChoiceDialogContent
                    if (idx in options.indices) {
                        applyVideoQuickProfile(idx, options[idx].toString())
                    }
                },
                onDismiss = dismiss,
            )
        }
    }

    private fun applyVideoQuickProfile(presetIndex: Int, presetTitle: String) {
        val resValue = when (presetIndex) {
            0 -> "1"
            1 -> "2"
            2 -> "4"
            else -> "1"
        }
        val filteringValue = when (presetIndex) {
            0 -> "none"
            else -> "linear"
        }
        val fsrModeValue = when (presetIndex) {
            0 -> "0"
            1 -> "1"
            else -> "2"
        }
        val fsrQualityValue = when (presetIndex) {
            2 -> "1"
            1 -> "2"
            else -> "3"
        }
        val fsrSharpnessValue = when (presetIndex) {
            2 -> 30
            1 -> 50
            else -> 65
        }

        preferenceManager.sharedPreferences?.edit()?.apply {
            putString("video_internal_resolution", resValue)
            putString("video_filtering", filteringValue)
            putString("video_fsr_mode", fsrModeValue)
            putString("video_fsr_quality_mode", fsrQualityValue)
            putInt("video_fsr_sharpness", fsrSharpnessValue)
            putString("video_depth_3d_mode", "0")
            apply()
        }

        findPreference<ListPreference>("video_internal_resolution")?.value = resValue
        findPreference<ListPreference>("video_filtering")?.value = filteringValue
        findPreference<ListPreference>("video_fsr_mode")?.value = fsrModeValue
        findPreference<ListPreference>("video_fsr_quality_mode")?.value = fsrQualityValue
        findPreference<SeekBarPreference>("video_fsr_sharpness")?.let {
            it.value = fsrSharpnessValue
            it.setSummarySafe(getString(R.string.video_fsr_sharpness_summary, fsrSharpnessValue))
        }
        findPreference<ListPreference>("video_depth_3d_mode")?.value = "0"
        updateFsrVisibility(fsrModeValue)
        updateDepthVisibility("0")

        Toast.makeText(requireContext(), getString(R.string.v794_video_preset_applied, presetTitle), Toast.LENGTH_SHORT).show()
    }

    private fun resetVideoEnhancements() {
        preferenceManager.sharedPreferences?.edit()?.apply {
            putString("video_internal_resolution", "1")
            putString("video_filtering", "linear")
            putString("saturn_aspect_ratio", "4_3")
            putBoolean("saturn_widescreen_16_9", false)
            putBoolean("saturn_deinterlace", true)
            putBoolean("saturn_transparent_mesh", true)
            putInt("saturn_overscan_crop", 0)
            putString("video_fsr_mode", "0")
            putString("video_fsr_quality_mode", "1")
            putInt("video_fsr_sharpness", 30)
            putBoolean("video_frame_gen", false)
            putString("video_depth_3d_mode", "0")
            putInt("video_depth_3d_strength", 35)
            putInt("video_depth_3d_convergence", 50)
            putInt("video_depth_3d_gyro_sensitivity", 100)
            putBoolean("video_depth_3d_invert_gyro", false)
            remove("saturn_shader_preset")
            remove("saturn_shader_filter")
            remove("saturn_shader_scale")
            remove("retroarch_shader_params")
            apply()
        }
        if (NativeCoreLoader.load()) {
            runCatching {
                NativeSaturnCore.nativeClearRetroArchShaderParams()
                NativeSaturnCore.nativeSetRetroArchShader("")
            }
        }

        findPreference<ListPreference>("video_internal_resolution")?.value = "1"
        findPreference<ListPreference>("video_filtering")?.value = "linear"
        findPreference<ListPreference>("saturn_aspect_ratio")?.value = "4_3"
        findPreference<SwitchPreference>("saturn_widescreen_16_9")?.isChecked = false
        findPreference<SwitchPreference>("saturn_deinterlace")?.isChecked = true
        findPreference<SwitchPreference>("saturn_transparent_mesh")?.isChecked = true
        findPreference<SeekBarPreference>("saturn_overscan_crop")?.value = 0
        findPreference<ListPreference>("video_fsr_mode")?.value = "0"
        findPreference<ListPreference>("video_fsr_quality_mode")?.value = "1"
        findPreference<SeekBarPreference>("video_fsr_sharpness")?.let {
            it.value = 30
            it.setSummarySafe(getString(R.string.video_fsr_sharpness_summary, 30))
        }
        findPreference<SwitchPreference>("video_frame_gen")?.isChecked = false
        findPreference<ListPreference>("video_depth_3d_mode")?.value = "0"
        findPreference<SeekBarPreference>("video_depth_3d_strength")?.let {
            it.value = 35
            it.setSummarySafe("35%")
        }
        findPreference<SeekBarPreference>("video_depth_3d_convergence")?.let {
            it.value = 50
            it.setSummarySafe(fmtConv(50))
        }
        findPreference<SeekBarPreference>("video_depth_3d_gyro_sensitivity")?.let {
            it.value = 100
            it.setSummarySafe("100%")
        }
        findPreference<SwitchPreference>("video_depth_3d_invert_gyro")?.isChecked = false

        updateFsrVisibility("0")
        updateDepthVisibility("0")
        updateRetroArchShaderSummary()
        findPreference<ListPreference>("video_internal_resolution")?.let { updateInternalResolutionSummary(it) }

        Toast.makeText(requireContext(), R.string.v780_video_reset_enhancements_success, Toast.LENGTH_SHORT).show()
    }

    private fun updateInternalResolutionSummary(pref: ListPreference, overrideValue: String? = null) {
        val v = overrideValue ?: pref.value ?: "1"
        val idx = pref.findIndexOfValue(v)
        val entry = if (idx >= 0 && idx < pref.entries.size) pref.entries[idx].toString() else v
        val mult = v.toIntOrNull() ?: 1
        val text = if (mult >= 8) {
            getString(R.string.v780_internal_resolution_warning_summary, entry)
        } else {
            entry
        }
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }

    private fun updateGpuApiInfo() {
        val ctx = context ?: return
        val pref = findPreference<Preference>("video_gpu_api_info") ?: return
        val actMgr = ctx.getSystemService<ActivityManager>()
        val rawGles = actMgr?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        val glesStr = if (rawGles > 0) "${rawGles ushr 16}.${rawGles and 0xFFFF}" else "?"
        val vkFeature = ctx.packageManager.let { pm -> pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION) || pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) || java.io.File("/system/lib64/libvulkan.so").exists() || java.io.File("/system/lib/libvulkan.so").exists() }
        val vkHw = StormSaturnAndroidInterface.getVulkanGpuInfo()
        val vkVer = vkHw?.apiVersion?.takeIf { it.isNotBlank() }
            ?: if (vkFeature) "1.0+" else getString(R.string.v780_diagnostics_vulkan_unsupported)
        val gpuLabel = vkHw?.deviceName?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        pref.setSummarySafe(getString(R.string.video_gpu_api_info_summary, "$vkVer$gpuLabel", glesStr))
    }

    override fun getTitle(): String {
        val rootKey = arguments?.getString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT)
        return when (rootKey) {
            FREEDRENO_SETTINGS_KEY -> getString(R.string.freedreno_settings)
            else -> getString(R.string.category_video)
        }
    }
}
