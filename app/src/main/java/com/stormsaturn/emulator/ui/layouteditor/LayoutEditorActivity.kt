package com.stormsaturn.emulator.ui.layouteditor

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.layout.Insets
import com.stormsaturn.emulator.domain.model.layout.ScreenFold
import com.stormsaturn.emulator.domain.model.ui.Orientation
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.setLayoutOrientation
import com.stormsaturn.emulator.impl.ScreenUnitsConverter
import com.stormsaturn.emulator.impl.layout.DeviceLayoutDisplayMapper
import com.stormsaturn.emulator.ui.backgrounds.BackgroundsActivity
import com.stormsaturn.emulator.ui.layouteditor.model.LayoutTarget
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.StormTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@AndroidEntryPoint
class LayoutEditorActivity : AppCompatActivity() {
    companion object {
        const val KEY_LAYOUT_ID = "layout_id"
        const val KEY_IS_EXTERNAL = "is_external"
    }

    enum class MenuOption(@field:StringRes val stringRes: Int) {
        UNDO(R.string.action_layout_undo),
        MULTI_SELECT(R.string.action_layout_multiselect),
        LIVE_TEST(R.string.action_layout_live_test),
        PROPERTIES(R.string.properties),
        BACKGROUNDS(R.string.background),
        REVERT(R.string.revert_changes),
        RESET(R.string.reset_default),
        SAVE_AS_NEW(R.string.save_as_new),
        SAVE_AND_EXIT(R.string.save_and_exit),
        EXIT_WITHOUT_SAVING(R.string.exit_without_saving)
    }

    @Inject
    lateinit var screenUnitsConverter: ScreenUnitsConverter
    @Inject
    lateinit var deviceLayoutDisplayMapper: DeviceLayoutDisplayMapper

    private val viewModel: LayoutEditorViewModel by viewModels()

    private val mainScreenBackgroundPickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == RESULT_OK) {
                val backgroundId = it.data
                    ?.getStringExtra(BackgroundsActivity.KEY_SELECTED_BACKGROUND_ID)
                    ?.let { id -> UUID.fromString(id) }
                viewModel.setBackgroundPropertiesBackgroundId(LayoutTarget.MAIN_SCREEN, backgroundId)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)

        val (initialWidth, initialHeight) = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val displayMetrics = resources.displayMetrics
            displayMetrics.widthPixels to displayMetrics.heightPixels
        }
        if (initialWidth > 0 && initialHeight > 0) {
            viewModel.setCurrentUiSize(initialWidth, initialHeight)
        }
        viewModel.setUiInsets(Insets.Zero)
        viewModel.setScreenFolds(emptyList())
        updateDisplays()
        updateOrientation(resources.configuration)

        setContent {
            StormTheme {
                StormComposeLayoutEditor(
                    viewModel = viewModel,
                    onOpenBackgroundPicker = { _, selectedBgId ->
                        val intent = Intent(this@LayoutEditorActivity, BackgroundsActivity::class.java).apply {
                            putExtra(BackgroundsActivity.KEY_INITIAL_BACKGROUND_ID, selectedBgId?.toString())
                        }
                        mainScreenBackgroundPickerLauncher.launch(intent)
                    },
                    onExit = { finish() },
                    onSizeChanged = { w, h ->
                        if (w > 0 && h > 0) {
                            viewModel.setCurrentUiSize(w, h)
                        }
                    },
                )
            }
        }
        setupFullscreen()

        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val uiInsets = if (viewModel.shouldIgnoreDisplayCutoutInLayouts()) {
                Insets.Zero
            } else {
                Insets(insets.left, insets.top, insets.right, insets.bottom)
            }
            viewModel.setUiInsets(uiInsets)
            windowInsets
        }

        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.currentLayout.collect { state ->
                    if (state != null) {
                        setLayoutOrientation(state.orientation)
                    }
                }
            }
        }
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@LayoutEditorActivity)
                    .windowLayoutInfo(this@LayoutEditorActivity)
                    .collect { info ->
                        val folds = info.displayFeatures.mapNotNull {
                            if (it is FoldingFeature) {
                                ScreenFold(
                                    orientation = if (it.orientation == FoldingFeature.Orientation.HORIZONTAL) {
                                        Orientation.LANDSCAPE
                                    } else {
                                        Orientation.PORTRAIT
                                    },
                                    type = if (it.isSeparating) ScreenFold.FoldType.SEAMLESS else ScreenFold.FoldType.GAP,
                                    foldBounds = Rect(it.bounds.left, it.bounds.top, it.bounds.width(), it.bounds.height()),
                                )
                            } else {
                                null
                            }
                        }
                        viewModel.setScreenFolds(folds)
                    }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setupFullscreen()
        updateDisplays()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        setupFullscreen()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOrientation(newConfig)
        window.decorView.post { updateDisplays() }
    }

    private fun updateOrientation(configuration: Configuration) {
        val orientation = if (configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            Orientation.PORTRAIT
        } else {
            Orientation.LANDSCAPE
        }
        viewModel.setCurrentSystemOrientation(orientation)
    }

    private fun updateDisplays() {
        val currentDisplay = ContextCompat.getDisplayOrDefault(this)
        val displays = deviceLayoutDisplayMapper.mapDisplaysToLayoutDisplays(currentDisplay, null)
        viewModel.setConnectedDisplays(displays)
    }

    private fun setupFullscreen() {
        window.applyImmersiveFullscreen()
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
    }
}
