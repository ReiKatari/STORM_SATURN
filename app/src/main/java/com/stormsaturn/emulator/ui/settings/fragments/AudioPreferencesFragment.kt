package com.stormsaturn.emulator.ui.settings.fragments

import com.stormsaturn.emulator.extensions.setSummarySafe

import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SeekBarPreference
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AudioPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    override fun getTitle() = getString(R.string.category_audio)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_audio, rootKey)

        findPreference<SeekBarPreference>("audio_volume")?.let { volumePref ->
            volumePref.min = 0
            volumePref.max = 200
            volumePref.setSummarySafe("${volumePref.value.coerceIn(0, 200)}%")
            volumePref.setOnPreferenceChangeListener { _, newValue ->
                val pct = (newValue as? Int)?.coerceIn(0, 200) ?: 100
                volumePref.setSummarySafe("$pct%")
                true
            }
        }

        findPreference<ListPreference>("audio_interpolation")?.let { interpPref ->
            updateListSummary(interpPref, interpPref.value)
            interpPref.setOnPreferenceChangeListener { _, newValue ->
                updateListSummary(interpPref, newValue as? String)
                true
            }
        }

        findPreference<ListPreference>("audio_latency")?.let { latencyPref ->
            updateListSummary(latencyPref, latencyPref.value)
            latencyPref.setOnPreferenceChangeListener { _, newValue ->
                updateListSummary(latencyPref, newValue as? String)
                true
            }
        }

        findPreference<ListPreference>("audio_stereo_panorama")?.let { panoPref ->
            updateStereoPanoramaSummary(panoPref, panoPref.value)
            panoPref.setOnPreferenceChangeListener { _, newValue ->
                updateStereoPanoramaSummary(panoPref, newValue as? String)
                true
            }
        }
    }

    private fun updateStereoPanoramaSummary(pref: ListPreference, value: String?) {
        val level = value?.toIntOrNull()?.coerceIn(0, 12) ?: 0
        val text = if (level <= 0) {
            getString(R.string.audio_stereo_panorama_off)
        } else {
            getString(R.string.audio_stereo_panorama_level, level)
        }
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }

    private fun updateListSummary(pref: ListPreference, value: String?) {
        val idx = value?.let { pref.findIndexOfValue(it) } ?: -1
        val text = (if (idx >= 0) pref.entries?.getOrNull(idx) else pref.value)?.toString() ?: ""
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { text }
    }
}
