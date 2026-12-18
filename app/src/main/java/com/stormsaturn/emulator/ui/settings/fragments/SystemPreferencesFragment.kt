package com.stormsaturn.emulator.ui.settings.fragments

import com.stormsaturn.emulator.extensions.setSummarySafe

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
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsChoiceDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SystemPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        context?.let { ctx ->
            sanitizeSystemPreferenceTypes(PreferenceManager.getDefaultSharedPreferences(ctx))
        }
        setPreferencesFromResource(R.xml.pref_system, rootKey)
        setupUnifiedCoreAndCompiler()
        updateHardcoreOverclockState()
    }

    private fun sanitizeSystemPreferenceTypes(prefs: android.content.SharedPreferences) {
        val rawAll = prefs.all
        val stringKeys = mapOf(
            "saturn_exec_profile" to "auto",
            "storm_compiler_mode" to "2",
            "performance_mode" to "auto",
            "saturn_sh2_overclock" to "100",
            "saturn_console_model" to "auto",
            "saturn_region" to "0",
        )
        val boolKeys = mapOf(
            "saturn_threaded_vdp" to true,
            "saturn_threaded_scsp" to true,
            "saturn_rbg_compute" to true,
            "saturn_fast_cd" to true,
            "saturn_sh2_cache" to false,
            "show_boot_screen" to true,
        )
        val editor = prefs.edit()
        var dirty = false
        for ((k, fallback) in stringKeys) {
            if (rawAll.containsKey(k) && rawAll[k] !is String) {
                val coerced = rawAll[k]?.toString()?.takeIf { it.isNotBlank() } ?: fallback
                editor.putString(k, coerced)
                dirty = true
            }
        }
        val jitVal = rawAll["storm_jit_cache_mb"]
        if (rawAll.containsKey("storm_jit_cache_mb") && jitVal !is Int) {
            val coercedInt = when (jitVal) {
                is Number -> jitVal.toInt()
                is String -> jitVal.toIntOrNull() ?: 64
                else -> 64
            }.coerceIn(32, 256)
            editor.putInt("storm_jit_cache_mb", coercedInt)
            dirty = true
        }
        for ((k, fallback) in boolKeys) {
            val v = rawAll[k]
            if (rawAll.containsKey(k) && v !is Boolean) {
                val coercedBool = when (v) {
                    is String -> v.equals("true", ignoreCase = true) || v == "1"
                    is Number -> v.toInt() != 0
                    else -> fallback
                }
                editor.putBoolean(k, coercedBool)
                dirty = true
            }
        }
        if (dirty) editor.apply()
    }

    override fun onResume() {
        super.onResume()
        updateHardcoreOverclockState()
    }

    override fun showStyledListPreferenceDialog(preference: ListPreference) {
        val ctx = context ?: return
        val entries = preference.entries ?: return
        val entryValues = preference.entryValues ?: return
        val currentValue = preference.value
        val icon = resolvePreferenceIcon(preference.key)

        showSettingsComposeDialog(ctx, fullScreen = true) { dismiss ->
            SettingsChoiceDialogContent(
                title = preference.title?.toString() ?: "",
                subtitle = runCatching { preference.summary?.toString() }.getOrNull()?.takeIf { it != "%s" },
                icon = icon,
                options = entries.toList(),
                values = entryValues.toList(),
                selectedValue = currentValue,
                onSelect = { newValue ->
                    if (preference.callChangeListener(newValue)) {
                        preference.value = newValue
                    }
                },
                onDismiss = dismiss,
                fullScreen = true,
            )
        }
    }

    private fun setupUnifiedCoreAndCompiler() {
        val ctx = context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)

        val execPref = findPreference<ListPreference>("saturn_exec_profile")
        execPref?.let { pref ->
            val currentExec = if (pref.value == "ymir_threaded") {
                pref.value = "storm_threaded"
                "storm_threaded"
            } else {
                pref.value ?: "auto"
            }
            updateExecProfileSummary(pref, currentExec)
            pref.setOnPreferenceChangeListener { p, newValue ->
                val profile = newValue as? String ?: "auto"
                prefs.edit().putString("saturn_core_engine", "unified").apply()
                if (profile == "storm_threaded" || profile == "ymir_threaded") {
                    findPreference<SwitchPreference>("saturn_threaded_vdp")?.isChecked = true
                    findPreference<SwitchPreference>("saturn_threaded_scsp")?.isChecked = true
                }
                updateExecProfileSummary(p as ListPreference, profile)
                true
            }
        }

        val jitCachePref = findPreference<SeekBarPreference>("storm_jit_cache_mb")
        jitCachePref?.let { pref ->
            pref.setSummarySafe(getString(R.string.storm_jit_cache_mb_summary, pref.value.coerceIn(32, 256)))
            pref.setOnPreferenceChangeListener { p, newValue ->
                val mb = (newValue as? Int)?.coerceIn(32, 256) ?: 64
                p.setSummarySafe(getString(R.string.storm_jit_cache_mb_summary, mb))
                true
            }
        }

        findPreference<Preference>("system_open_multiplayer_hub")?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), com.stormsaturn.emulator.multiplayer.MultiplayerActivity::class.java))
            true
        }

        val compilerModePref = findPreference<ListPreference>("storm_compiler_mode")
        compilerModePref?.let { pref ->
            val normalizedInitial = normalizeCompilerMode(pref.value)
            if (pref.value != normalizedInitial) {
                pref.value = normalizedInitial
            }
            updateCompilerModeSummary(pref, normalizedInitial)
            pref.setOnPreferenceChangeListener { p, newValue ->
                val mode = normalizeCompilerMode(newValue as? String)
                val hardcore = prefs.getBoolean("ra_hardcore_enabled", false)
                val effectiveMode = if (hardcore && mode == "ultra") "performance" else mode
                val enableCompiler = effectiveMode != "compatibility"
                val perfMode = when (effectiveMode) {
                    "compatibility" -> "battery"
                    "balanced" -> "balanced"
                    "performance", "ultra" -> "performance"
                    else -> "auto"
                }
                prefs.edit()
                    .putBoolean("enable_storm_compiler", enableCompiler)
                    .putString("performance_mode", perfMode)
                    .apply()
                findPreference<ListPreference>("performance_mode")?.let { pp ->
                    pp.value = perfMode
                    updatePerfModeSummary(pp, perfMode)
                }
                if (hardcore && mode == "ultra") {
                    pref.value = "performance"
                    updateCompilerModeSummary(pref, "performance")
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

    private fun normalizeCompilerMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "0", "compatibility", "safe" -> "compatibility"
        "1", "balanced" -> "balanced"
        "2", "performance", "turbo" -> "performance"
        "3", "ultra", "extreme" -> "ultra"
        "auto", null, "" -> "auto"
        else -> "auto"
    }

    private fun safeListEntry(pref: ListPreference, value: String): String {
        val entries = pref.entries ?: return value
        val idx = pref.findIndexOfValue(value)
        return if (idx >= 0 && idx < entries.size) entries[idx]?.toString() ?: value else value
    }

    private fun updatePerfModeSummary(pref: ListPreference, value: String) {
        val entry = safeListEntry(pref, value)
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
        val normalized = if (value == "ymir_threaded") "storm_threaded" else value
        val entry = safeListEntry(pref, normalized)
        val descRes = when (normalized) {
            "hw_upscale" -> R.string.storm_exec_profile_desc_hw_upscale
            "max_accuracy" -> R.string.storm_exec_profile_desc_max_accuracy
            "storm_threaded" -> R.string.storm_exec_profile_desc_ymir_threaded
            else -> R.string.storm_exec_profile_desc_auto_hybrid
        }
        val text = "$entry\n${getString(descRes)}"
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }

    private fun updateCompilerModeSummary(pref: ListPreference, value: String) {
        val normalized = normalizeCompilerMode(value)
        val entry = safeListEntry(pref, normalized)
        val descRes = when (normalized) {
            "compatibility" -> R.string.storm_compiler_mode_desc_compatibility
            "balanced" -> R.string.storm_compiler_mode_desc_balanced
            "performance" -> R.string.storm_compiler_mode_desc_performance
            "ultra" -> R.string.storm_compiler_mode_desc_ultra
            else -> R.string.storm_compiler_mode_desc_auto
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
                    val rawIdx = ocPref.findIndexOfValue(v)
                    val entries = ocPref.entries
                    val entry = if (entries != null && rawIdx >= 0 && rawIdx < entries.size) {
                        entries[rawIdx]?.toString() ?: "$v%"
                    } else {
                        "$v%"
                    }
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
            if (hardcore && normalizeCompilerMode(modePref.value) == "ultra") {
                modePref.value = "performance"
                updateCompilerModeSummary(modePref, "performance")
            }
        }
    }

    override fun getTitle(): String = getString(R.string.category_system)
}
