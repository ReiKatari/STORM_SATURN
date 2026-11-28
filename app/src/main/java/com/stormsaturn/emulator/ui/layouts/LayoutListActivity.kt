package com.stormsaturn.emulator.ui.layouts

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import dagger.hilt.android.AndroidEntryPoint
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.ui.layouts.ui.LayoutsScreen
import com.stormsaturn.emulator.ui.layouts.viewmodel.LayoutsViewModel
import com.stormsaturn.emulator.ui.theme.StormTheme

@AndroidEntryPoint
class LayoutListActivity : AppCompatActivity() {

    private val viewModel: LayoutsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        com.stormsaturn.emulator.ui.theme.AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        window.applyImmersiveFullscreen()

        setContent {
            StormTheme {
                LayoutsScreen(
                    viewModel = viewModel,
                    onNavigateBack = ::finish,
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
}