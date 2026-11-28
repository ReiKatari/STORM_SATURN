package com.stormsaturn.emulator.ui.settings.fragments

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.preference.Preference
import com.stormsaturn.emulator.BuildConfig
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.impl.StormDeviceSystemInfoReporter
import com.stormsaturn.emulator.ui.settings.ManualUpdateChecker
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AboutPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_about, rootKey)

        findPreference<Preference>("about_version")?.summary =
            BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")

        findPreference<Preference>("manual_check_updates")?.setOnPreferenceClickListener {
            ManualUpdateChecker.checkNow(activity ?: requireContext())
            true
        }

        findPreference<Preference>("about_copy_diagnostics")?.setOnPreferenceClickListener {
            val report = StormDeviceSystemInfoReporter.saveUnifiedReport(requireContext())
            val cm = requireContext().getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("STORM SATURN Diagnostics", report))
            Toast.makeText(requireContext(), R.string.v780_about_copy_diagnostics_title, Toast.LENGTH_SHORT).show()
            true
        }

        findPreference<Preference>("about_github")?.setOnPreferenceClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ReiKatari/STORM_SATURN")))
            }
            true
        }
    }

    override fun getTitle(): String = getString(R.string.about_app_title)
}
