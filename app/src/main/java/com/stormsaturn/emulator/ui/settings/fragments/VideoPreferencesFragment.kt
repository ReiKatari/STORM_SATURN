package com.stormsaturn.emulator.ui.settings.fragments

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreference
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinPickerDialog
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.showRetroArchShaderPackDialog
import com.stormsaturn.emulator.ui.settings.vulkandriver.VulkanDriverManagerActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class VideoPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var shaderLibraryManager: RetroArchShaderLibraryManager

    private var cachedVulkanInfo: String? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_video, rootKey)

        val rendererPref = findPreference<ListPreference>("video_renderer")
        rendererPref?.summaryProvider = null
        rendererPref?.setOnPreferenceChangeListener { pref, newValue ->
            val lp = pref as? ListPreference
            val idx = lp?.findIndexOfValue(newValue as? String) ?: -1
            val label = if (idx >= 0) lp?.entries?.getOrNull(idx)?.toString() else null
            val info = cachedVulkanInfo
            lp?.summary = if (!info.isNullOrBlank() && label != null) "$label ($info)" else (label ?: lp?.entry)
            true
        }

        lifecycleScope.launch(Dispatchers.IO) {
            if (NativeCoreLoader.load()) {
                val vkInfo = runCatching { NativeSaturnCore.nativeVkProbeInfo() }.getOrNull()
                if (!vkInfo.isNullOrBlank()) {
                    cachedVulkanInfo = vkInfo
                    withContext(Dispatchers.Main) {
                        if (!isAdded) return@withContext
                        rendererPref?.let { pref ->
                            pref.summaryProvider = null
                            pref.summary = "${pref.entry ?: "Vulkan"} ($vkInfo)"
                        }
                    }
                }
            }
        }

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

        fun updateFsrVisibility(modeVal: String?, qualityVal: String?) {
            val active = (modeVal?.toIntOrNull() ?: 0) != 0
            val isCustom = qualityVal?.trim()?.equals("4", ignoreCase = true) == true ||
                qualityVal?.trim()?.equals("custom", ignoreCase = true) == true
            fsrQualityPref?.isVisible = active
            fsrSharpnessPref?.isVisible = active && isCustom
        }

        updateFsrVisibility(fsrModePref?.value, fsrQualityPref?.value)
        fsrModePref?.setOnPreferenceChangeListener { _, newValue ->
            updateFsrVisibility(newValue as? String, fsrQualityPref?.value)
            true
        }
        fsrQualityPref?.setOnPreferenceChangeListener { _, newValue ->
            updateFsrVisibility(fsrModePref?.value, newValue as? String)
            true
        }
        fsrSharpnessPref?.let { pref ->
            pref.summary = getString(R.string.video_fsr_sharpness_summary, pref.value)
            pref.setOnPreferenceChangeListener { _, newValue ->
                val v = (newValue as? Int) ?: pref.value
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

    override fun getTitle(): String = getString(R.string.category_video)
}
