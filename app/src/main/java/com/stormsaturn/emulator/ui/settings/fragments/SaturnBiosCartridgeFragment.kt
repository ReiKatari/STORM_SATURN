package com.stormsaturn.emulator.ui.settings.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.dialogs.SaturnBiosCartridgeScreenContent
import com.stormsaturn.emulator.ui.theme.StormTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SaturnBiosCartridgeFragment : Fragment(), PreferenceFragmentTitleProvider {

    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                StormTheme {
                    SaturnBiosCartridgeScreenContent(
                        settingsRepository = settingsRepository,
                        embeddedInSettings = true,
                        onDismiss = null,
                    )
                }
            }
        }
    }

    override fun getTitle(): String = getString(R.string.saturn_bios_manager_title)
}
