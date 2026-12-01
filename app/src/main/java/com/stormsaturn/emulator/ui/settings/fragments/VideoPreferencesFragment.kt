package com.stormsaturn.emulator.ui.settings.fragments

import android.content.Intent
import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreference
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.VulkanDriverMode
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverSupport
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.impl.vulkandriver.OnlineVulkanDriverRepository
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinPickerDialog
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.preferences.InGameLockedListPreference
import com.stormsaturn.emulator.ui.settings.showRetroArchShaderPackDialog
import com.stormsaturn.emulator.ui.settings.vulkandriver.VulkanDriverManagerActivity
import com.stormsaturn.emulator.ui.updates.showStormUpdateInfoDialog
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class VideoPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var shaderLibraryManager: RetroArchShaderLibraryManager

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_video, rootKey)

        val launchedInGame = isLaunchedInGame()
        val rendererPref = findPreference<ListPreference>("video_renderer")
        val internalResPref = findPreference<ListPreference>("video_internal_resolution")

        listOfNotNull(rendererPref, internalResPref).forEach { pref ->
            (pref as? InGameLockedListPreference)?.apply {
                isInGameLocked = launchedInGame
                inGameLockedMessageRes = R.string.video_setting_cannot_change_ingame
            }
        }

        fun updateVulkanDriverCategoryState(rendererValue: String?) {
            val category = findPreference<PreferenceCategory>("video_vulkan_driver_cat")
            val managerPref = findPreference<Preference>("video_vulkan_driver_manager")
            val turboPref = findPreference<SwitchPreference>("video_vulkan_adreno_turbo")
            val isVulkan = rendererValue.isNullOrBlank() || rendererValue.equals("vulkan", ignoreCase = true)
            val visible = isVulkan && !launchedInGame
            category?.isVisible = visible
            if (!visible) return

            val ctx = context ?: return
            val supportStatus = AdrenoVulkanDriverSupport.getSupportStatus(ctx)
            if (supportStatus != AdrenoVulkanDriverSupport.SupportStatus.SUPPORTED) {
                val blockedSummary = when (supportStatus) {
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
                category?.summary = blockedSummary
                managerPref?.summary = blockedSummary
                turboPref?.isEnabled = false
                return
            }

            category?.summary = null
            turboPref?.isEnabled = true
            val subFamily = AdrenoVulkanDriverSupport.getSubFamily()
            val recommendedLabel = OnlineVulkanDriverRepository.getRecommendedDriverDisplayTitle(subFamily)
            val customName = settingsRepository.getCustomVulkanDriverDisplayName()
            val hasCustomActive = settingsRepository.getVulkanDriverMode() == VulkanDriverMode.CUSTOM &&
                !customName.isNullOrBlank()

            managerPref?.summary = when {
                hasCustomActive -> getString(R.string.video_vulkan_driver_active_custom, customName)
                recommendedLabel != null -> getString(R.string.video_prefs_recommended_driver_available, recommendedLabel)
                else -> getString(R.string.video_prefs_recommended_system_driver)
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
                true
            }
        }
        updateVulkanDriverCategoryState(rendererPref?.value)

        val depthModePref = findPreference<ListPreference>("video_depth_3d_mode")
        val depthStrengthPref = findPreference<SeekBarPreference>("video_depth_3d_strength")
        val depthConvPref = findPreference<SeekBarPreference>("video_depth_3d_convergence")
        val depthGyroSensPref = findPreference<SeekBarPreference>("video_depth_3d_gyro_sensitivity")
        val depthInvertGyroPref = findPreference<SwitchPreference>("video_depth_3d_invert_gyro")

        fun updateDepthVisibility(modeValue: String?) {
            val modeId = modeValue?.toIntOrNull() ?: 0
            val active = modeId != 0
            val isGyro = modeId == NativeSaturnCore.DEPTH_3D_GYRO_PARALLAX
            depthStrengthPref?.isVisible = active
            depthConvPref?.isVisible = active
            depthGyroSensPref?.isVisible = isGyro
            depthInvertGyroPref?.isVisible = isGyro
        }

        updateDepthVisibility(depthModePref?.value)
        depthModePref?.setOnPreferenceChangeListener { _, newValue ->
            updateDepthVisibility(newValue as? String)
            true
        }

        depthStrengthPref?.let { pref ->
            pref.summary = "${pref.value}%"
            pref.setOnPreferenceChangeListener { _, newValue ->
                pref.summary = "${(newValue as? Int) ?: pref.value}%"
                true
            }
        }

        depthConvPref?.let { pref ->
            fun fmtConv(raw: Int): String {
                val signed = raw - 50
                return if (signed > 0) "+$signed%" else "$signed%"
            }
            pref.summary = fmtConv(pref.value)
            pref.setOnPreferenceChangeListener { _, newValue ->
                pref.summary = fmtConv((newValue as? Int) ?: pref.value)
                true
            }
        }

        depthGyroSensPref?.let { pref ->
            pref.summary = "${pref.value}%"
            pref.setOnPreferenceChangeListener { _, newValue ->
                pref.summary = "${(newValue as? Int) ?: pref.value}%"
                true
            }
        }

        val fsrModePref = findPreference<ListPreference>("video_fsr_mode")
        val fsrQualityPref = findPreference<ListPreference>("video_fsr_quality_mode")
        val fsrSharpnessPref = findPreference<SeekBarPreference>("video_fsr_sharpness")

        fun updateFsrVisibility(modeVal: String?) {
            val active = (modeVal?.toIntOrNull() ?: 0) != 0
            fsrQualityPref?.isVisible = active
            fsrSharpnessPref?.isVisible = active
        }

        updateFsrVisibility(fsrModePref?.value)
        fsrModePref?.setOnPreferenceChangeListener { _, newValue ->
            updateFsrVisibility(newValue as? String)
            true
        }
        fsrQualityPref?.setOnPreferenceChangeListener { _, newValue ->
            val mappedSharpness = when ((newValue as? String)?.trim()) {
                "0" -> 25
                "1" -> 50
                "2" -> 65
                "3" -> 80
                else -> null
            }
            if (mappedSharpness != null) {
                fsrSharpnessPref?.let { sharpPref ->
                    sharpPref.value = mappedSharpness
                    sharpPref.summary = getString(R.string.video_fsr_sharpness_summary, mappedSharpness)
                }
            }
            true
        }
        fsrSharpnessPref?.let { pref ->
            pref.summary = getString(R.string.video_fsr_sharpness_summary, pref.value)
            pref.setOnPreferenceChangeListener { _, newValue ->
                val v = ((newValue as? Int) ?: pref.value).coerceIn(0, 100)
                pref.summary = getString(R.string.video_fsr_sharpness_summary, v)
                true
            }
        }

        findPreference<Preference>("video_retroarch_shader_settings")?.setOnPreferenceClickListener {
            showRetroArchShaderPackDialog(requireContext(), shaderLibraryManager)
            true
        }

        findPreference<Preference>("video_vulkan_driver_manager")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), VulkanDriverManagerActivity::class.java))
            true
        }

        findPreference<SwitchPreference>("video_vulkan_adreno_turbo")?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: false
            if (NativeCoreLoader.load()) {
                runCatching { NativeSaturnCore.nativeVkSetAdrenoTurbo(enabled) }
            }
            true
        }

        findPreference<Preference>("console_skin_picker")?.setOnPreferenceClickListener {
            SaturnSkinPickerDialog.show(requireContext(), settingsRepository)
            true
        }
    }

    override fun onResume() {
        super.onResume()
        val launchedInGame = isLaunchedInGame()
        val rendererPref = findPreference<ListPreference>("video_renderer")
        val isVulkan = rendererPref?.value.isNullOrBlank() ||
            rendererPref?.value.equals("vulkan", ignoreCase = true)
        if (isVulkan && !launchedInGame) {
            val ctx = context ?: return
            if (AdrenoVulkanDriverSupport.getSupportStatus(ctx) == AdrenoVulkanDriverSupport.SupportStatus.SUPPORTED) {
                val subFamily = AdrenoVulkanDriverSupport.getSubFamily()
                val recommendedLabel = OnlineVulkanDriverRepository.getRecommendedDriverDisplayTitle(subFamily)
                val customName = settingsRepository.getCustomVulkanDriverDisplayName()
                val hasCustomActive = settingsRepository.getVulkanDriverMode() == VulkanDriverMode.CUSTOM &&
                    !customName.isNullOrBlank()
                findPreference<Preference>("video_vulkan_driver_manager")?.summary = when {
                    hasCustomActive -> getString(R.string.video_vulkan_driver_active_custom, customName)
                    recommendedLabel != null -> getString(R.string.video_prefs_recommended_driver_available, recommendedLabel)
                    else -> getString(R.string.video_prefs_recommended_system_driver)
                }
            }
        }
    }

    override fun getTitle(): String = getString(R.string.category_video)
}
