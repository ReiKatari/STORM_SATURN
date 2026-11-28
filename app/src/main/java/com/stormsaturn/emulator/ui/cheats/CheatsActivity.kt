package com.stormsaturn.emulator.ui.cheats

import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.parcelable
import com.stormsaturn.emulator.parcelables.RomInfoParcelable
import com.stormsaturn.emulator.ui.cheats.ui.CheatsScreen
import com.stormsaturn.emulator.ui.theme.StormTheme

@AndroidEntryPoint
class CheatsActivity : AppCompatActivity() {
    companion object {
        const val KEY_ROM_INFO = "key_rom_info"
    }

    private val viewModel: CheatsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        com.stormsaturn.emulator.ui.theme.AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)

        val romInfo = intent.parcelable<RomInfoParcelable>(KEY_ROM_INFO)
        val initialScreen = if (romInfo == null) CheatsNavigation.GameList else CheatsNavigation.GameFolders(null)

        setContent {
            StormTheme {
                CheatsScreen(
                    viewModel = viewModel,
                    initialScreen = initialScreen,
                )
            }
        }

        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.cheatChangesCommittedEvent.collectLatest {
                    if (!it) {
                        Toast.makeText(this@CheatsActivity, R.string.failed_save_cheat_changes, Toast.LENGTH_LONG).show()
                    }
                    finish()
                }
            }
        }
        applyImmersiveMode()
    }

    private fun applyImmersiveMode() {
        window.applyImmersiveFullscreen()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveMode()
        }
    }
}