package com.stormsaturn.emulator.ui.settings.fragments

import android.content.Intent
import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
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
        execPref?.let { pref ->
            updateExecProfileSummary(pref, pref.value ?: "auto")
            pref.setOnPreferenceChangeListener { p, newValue ->
                val profile = newValue as? String ?: "auto"
                prefs.edit().putString("saturn_core_engine", "unified").apply()
                if (profile == "ymir_threaded") {
                    findPreference<SwitchPreference>("saturn_threaded_vdp")?.isChecked = true
                    findPreference<SwitchPreference>("saturn_threaded_scsp")?.isChecked = true
                }
                updateExecProfileSummary(p as ListPreference, profile)
                true
            }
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

        findPreference<Preference>("system_open_multiplayer_hub")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), com.stormsaturn.emulator.multiplayer.MultiplayerActivity::class.java))
            true
        }

        val compilerModePref = findPreference<ListPreference>("storm_compiler_mode")
        compilerModePref?.let { pref ->
            updateCompilerModeSummary(pref, pref.value ?: "2")
            pref.setOnPreferenceChangeListener { p, newValue ->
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
                findPreference<ListPreference>("performance_mode")?.let { pp ->
                    pp.value = perfMode
                    updatePerfModeSummary(pp, perfMode)
                }
                if (hardcore && mode == "3") {
                    pref.value = "2"
                    updateCompilerModeSummary(pref, "2")
                    return@setOnPreferenceChangeListener false
                }
                updateCompilerModeSummary(p as ListPreference, effectiveMode)
                true
            }
        }

        val perfModePref = findPreference<ListPreference>("performance_mode")
        perfModePref?.let { pref ->
            updatePerfModeSummary(pref, pref.value ?: "auto")
            pref.setOnPreferenceChangeListener { p, newValue ->
                val mode = newValue as? String ?: "auto"
                updatePerfModeSummary(p as ListPreference, mode)
                true
            }
        }
    }

    private fun updatePerfModeSummary(pref: ListPreference, value: String) {
        val idx = pref.findIndexOfValue(value)
        val entry = if (idx >= 0 && idx < pref.entries.size) pref.entries[idx].toString() else value
        val descRes = when (value) {
            "battery" -> R.string.saturn_perf_desc_battery
            "balanced" -> R.string.saturn_perf_desc_balanced
            "performance" -> R.string.saturn_perf_desc_performance
            else -> R.string.saturn_perf_desc_auto
        }
        val text = "$entry\n${getString(descRes)}"
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }

    private fun updateExecProfileSummary(pref: ListPreference, value: String) {
        val idx = pref.findIndexOfValue(value)
        val entry = if (idx >= 0 && idx < pref.entries.size) pref.entries[idx].toString() else value
        val descRes = when (value) {
            "hw_upscale" -> R.string.storm_exec_profile_desc_hw_upscale
            "max_accuracy" -> R.string.storm_exec_profile_desc_max_accuracy
            "ymir_threaded" -> R.string.storm_exec_profile_desc_ymir_threaded
            else -> R.string.storm_exec_profile_desc_auto_hybrid
        }
        val text = "$entry\n${getString(descRes)}"
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }

    private fun updateCompilerModeSummary(pref: ListPreference, value: String) {
        val idx = pref.findIndexOfValue(value)
        val entry = if (idx >= 0 && idx < pref.entries.size) pref.entries[idx].toString() else value
        val descRes = when (value) {
            "0" -> R.string.storm_compiler_mode_desc_safe
            "1" -> R.string.storm_compiler_mode_desc_balanced
            "3" -> R.string.storm_compiler_mode_desc_extreme
            else -> R.string.storm_compiler_mode_desc_turbo
        }
        val text = "$entry\n${getString(descRes)}"
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }

    private fun updateHardcoreOverclockState() {
        val ctx = context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val hardcore = prefs.getBoolean("ra_hardcore_enabled", false)

        findPreference<ListPreference>("saturn_sh2_overclock")?.let { ocPref ->
            ocPref.isEnabled = !hardcore
            if (hardcore) {
                val lockedText = getString(R.string.saturn_sh2_overclock_hardcore_locked)
                ocPref.summaryProvider = Preference.SummaryProvider<ListPreference> { lockedText }
            } else {
                val updateOcSummary: (String) -> Unit = { v ->
                    val idx = ocPref.findIndexOfValue(v)
                    val entry = if (idx >= 0 && idx < ocPref.entries.size) ocPref.entries[idx].toString() else "$v%"
                    val text = getString(R.string.saturn_overclock_desc_fmt, entry)
                    ocPref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
                }
                updateOcSummary(ocPref.value ?: "100")
                ocPref.setOnPreferenceChangeListener { _, nv ->
                    updateOcSummary(nv as? String ?: "100")
                    true
                }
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
