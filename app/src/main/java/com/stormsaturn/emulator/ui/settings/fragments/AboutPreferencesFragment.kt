package com.stormsaturn.emulator.ui.settings.fragments

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SwitchPreference
import com.stormsaturn.emulator.BuildConfig
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.DirectoryAccessValidator
import com.stormsaturn.emulator.common.UriPermissionManager
import com.stormsaturn.emulator.github.GitHubUpdateChannel
import com.stormsaturn.emulator.impl.StormDeviceSystemInfoReporter
import com.stormsaturn.emulator.ui.settings.ManualUpdateChecker
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentHelper
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class AboutPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    private val helper by lazy { PreferenceFragmentHelper(this, uriPermissionManager, directoryAccessValidator) }
    @Inject lateinit var uriPermissionManager: UriPermissionManager
    @Inject lateinit var directoryAccessValidator: DirectoryAccessValidator

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_about, rootKey)

        findPreference<Preference>("about_version")?.summary =
            BuildConfig.VERSION_NAME.removePrefix("v").removePrefix("V")

        hideDependentsWhenInactive("github_check_for_updates", "github_update_channel")
        findPreference<ListPreference>("github_update_channel")?.let { channelPref ->
            val stableVal = GitHubUpdateChannel.STABLE.preferenceValue
            if (channelPref.value != stableVal) {
                channelPref.value = stableVal
            }
            helper.bindPreferenceSummaryToValue(channelPref)
        }
        findPreference<ListPreference>("update_download_source")?.let { sourcePref ->
            helper.bindPreferenceSummaryToValue(sourcePref)
        }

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

    override fun onResume() {
        super.onResume()
        findPreference<Preference>("github_update_channel")?.isVisible =
            findPreference<SwitchPreference>("github_check_for_updates")?.isChecked ?: true
    }

    override fun getTitle(): String = getString(R.string.about_app_title)
}
