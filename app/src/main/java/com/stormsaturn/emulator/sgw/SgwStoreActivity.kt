package com.stormsaturn.emulator.sgw

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.installImmersiveGuard
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.StormTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class SgwStoreActivity : ComponentActivity() {

    private val viewModel: SgwStoreViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        window.installImmersiveGuard()

        val initialFilterName = intent?.getStringExtra(EXTRA_INITIAL_FILTER)
        if (initialFilterName == SgwCatalogFilter.UPDATES.name) {
            viewModel.setFilter(SgwCatalogFilter.UPDATES)
        } else if (initialFilterName == SgwCatalogFilter.TRANSLATIONS.name) {
            viewModel.setFilter(SgwCatalogFilter.TRANSLATIONS)
        }
        val highlightedRomUri = intent?.getStringExtra(EXTRA_HIGHLIGHT_ROM_URI)

        setContent {
            StormTheme {
                val state by viewModel.uiState.collectAsState()
                val boxArtIndexReady by viewModel.boxArtIndexReady.collectAsState()
                SgwStoreScreen(
                    state = state,
                    highlightedRomUri = highlightedRomUri,
                    boxArtIndexReady = boxArtIndexReady,
                    imageHttpClient = viewModel.imageHttpClient,
                    resolveCoverCandidates = viewModel::resolveCoverCandidates,
                    onCoverLoadSuccess = viewModel::onCoverLoadSuccess,
                    onCoverLoadError = viewModel::onCoverLoadError,
                    onBack = { finish() },
                    onRefresh = { viewModel.refreshCatalog(forceRefresh = true) },
                    onSearchQueryChanged = { viewModel.setSearchQuery(it) },
                    onFilterChanged = { viewModel.setFilter(it) },
                    onInstallOrUpdate = { item, choice, replacing ->
                        viewModel.startInstallOrUpdate(item, choice, replacing)
                    },
                    onCancelDownload = { viewModel.cancelActiveDownload() },
                    onDismissStatus = { viewModel.clearStatusMessage() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.applyImmersiveFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.applyImmersiveFullscreen()
        }
    }

    companion object {
        const val EXTRA_INITIAL_FILTER = "extra_sgw_initial_filter"
        const val EXTRA_HIGHLIGHT_ROM_URI = "extra_sgw_highlight_rom_uri"
    }
}
