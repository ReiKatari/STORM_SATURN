package com.stormsaturn.emulator.ui.settings.vulkandriver

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import dagger.hilt.android.AndroidEntryPoint
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.StormTheme

import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.installImmersiveGuard

@AndroidEntryPoint
class VulkanDriverManagerActivity : AppCompatActivity() {

    private val viewModel by viewModels<VulkanDriverManagerViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        window.installImmersiveGuard()

        setContent {
            StormTheme {
                VulkanDriverManagerScreen(
                    viewModel = viewModel,
                    onBackClick = { finish() }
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
        if (hasFocus) window.applyImmersiveFullscreen()
    }
}
