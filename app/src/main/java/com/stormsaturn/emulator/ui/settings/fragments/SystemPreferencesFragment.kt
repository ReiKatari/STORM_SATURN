package com.stormsaturn.emulator.ui.settings.fragments

import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.PreferenceManager
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreference
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SystemPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_system, rootKey)
        setupUnifiedCoreAndCompiler()
        updateHardcoreOverclockState()
    }

    override fun onResume() {
        super.onResume()
        updateHardcoreOverclockState()
    }

    private fun setupUnifiedCoreAndCompiler() {
        val ctx = context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)

        val execPref = findPreference<ListPreference>("saturn_exec_profile")
        execPref?.setOnPreferenceChangeListener { _, newValue ->
            val profile = newValue as? String ?: "auto"
            val mappedEngine = when (profile) {
                "hw_upscale" -> "yabasanshiro"
                "max_accuracy" -> "beetle"
                "ymir_threaded" -> "emir"
                else -> "unified"
            }
            prefs.edit().putString("saturn_core_engine", mappedEngine).apply()
            if (profile == "ymir_threaded") {
                findPreference<SwitchPreference>("saturn_threaded_vdp")?.isChecked = true
                findPreference<SwitchPreference>("saturn_threaded_scsp")?.isChecked = true
            }
            true
        }

        val jitCachePref = findPreference<SeekBarPreference>("storm_jit_cache_mb")
        jitCachePref?.let { pref ->
            pref.summary = getString(R.string.storm_jit_cache_mb_summary, pref.value.coerceIn(32, 256))
            pref.setOnPreferenceChangeListener { p, newValue ->
                val mb = (newValue as? Int)?.coerceIn(32, 256) ?: 64
                p.summary = getString(R.string.storm_jit_cache_mb_summary, mb)
                true
            }
        }

        val compilerModePref = findPreference<ListPreference>("storm_compiler_mode")
        compilerModePref?.setOnPreferenceChangeListener { _, newValue ->
            val mode = newValue as? String ?: "2"
            val hardcore = prefs.getBoolean("ra_hardcore_enabled", false)
            val effectiveMode = if (hardcore && mode == "3") "2" else mode
            val enableCompiler = effectiveMode != "0"
            val perfMode = when (effectiveMode) {
                "0" -> "battery"
                "1" -> "balanced"
                else -> "performance"
            }
            prefs.edit()
                .putBoolean("enable_storm_compiler", enableCompiler)
                .putString("performance_mode", perfMode)
                .apply()
            if (hardcore && mode == "3") {
                compilerModePref.value = "2"
                return@setOnPreferenceChangeListener false
            }
            true
        }
    }

    private fun updateHardcoreOverclockState() {
        val ctx = context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val hardcore = prefs.getBoolean("ra_hardcore_enabled", false)

        findPreference<ListPreference>("saturn_sh2_overclock")?.let { ocPref ->
            ocPref.isEnabled = !hardcore
            ocPref.summary = if (hardcore) {
                getString(R.string.saturn_sh2_overclock_hardcore_locked)
            } else {
                "%s"
            }
        }

        findPreference<ListPreference>("storm_compiler_mode")?.let { modePref ->
            if (hardcore && modePref.value == "3") {
                modePref.value = "2"
            }
        }
    }

    override fun getTitle(): String = getString(R.string.category_system)
}
