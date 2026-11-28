package com.stormsaturn.emulator.ui.settings.fragments

import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.PreferenceManager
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
        updateHardcoreOverclockState()
    }

    override fun onResume() {
        super.onResume()
        updateHardcoreOverclockState()
    }

    private fun updateHardcoreOverclockState() {
        val ocPref = findPreference<ListPreference>("saturn_sh2_overclock") ?: return
        val ctx = context ?: return
        val hardcore = PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean("ra_hardcore_enabled", false)
        ocPref.isEnabled = !hardcore
        if (hardcore) {
            ocPref.summary = getString(R.string.saturn_sh2_overclock_hardcore_locked)
        } else {
            ocPref.summary = "%s"
        }
    }

    override fun getTitle(): String = getString(R.string.category_system)
}
