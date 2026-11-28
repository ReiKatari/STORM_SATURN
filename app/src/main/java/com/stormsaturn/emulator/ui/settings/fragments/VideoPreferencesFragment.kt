package com.stormsaturn.emulator.ui.settings.fragments

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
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

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_video, rootKey)

        val rendererPref = findPreference<ListPreference>("video_renderer")
        lifecycleScope.launch(Dispatchers.IO) {
            if (NativeCoreLoader.load()) {
                val vkInfo = runCatching { NativeSaturnCore.nativeVkProbeInfo() }.getOrNull()
                if (!vkInfo.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        rendererPref?.summary = "${rendererPref?.entry ?: "Vulkan"} ($vkInfo)"
                    }
                }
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
