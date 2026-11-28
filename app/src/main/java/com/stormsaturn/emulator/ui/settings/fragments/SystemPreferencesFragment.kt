package com.stormsaturn.emulator.ui.settings.fragments

import android.os.Bundle
import androidx.preference.Preference
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.dialogs.showSaturnBiosCartridgeDialog
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SystemPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_system, rootKey)

        findPreference<Preference>("saturn_bios_cartridge_manager")?.setOnPreferenceClickListener {
            showSaturnBiosCartridgeDialog(requireContext(), settingsRepository)
            true
        }
    }

    override fun getTitle(): String = getString(R.string.category_system)
}
