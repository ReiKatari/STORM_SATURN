package com.stormsaturn.emulator.ui.emulator
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverManager

import androidx.compose.foundation.layout.navigationBarsPadding
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.core.content.getSystemService
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.bios.SaturnBiosDirectoryResolver
import com.stormsaturn.emulator.bios.StormSaturnToolsDownloader
import com.stormsaturn.emulator.common.vibration.TouchVibrator
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.databinding.ActivityEmulatorBinding
import com.stormsaturn.emulator.domain.model.*
import com.stormsaturn.emulator.domain.model.input.FastForwardMode
import com.stormsaturn.emulator.domain.model.input.LeftControlMode
import com.stormsaturn.emulator.domain.model.layout.Insets
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration
import com.stormsaturn.emulator.domain.model.layout.UILayout
import com.stormsaturn.emulator.domain.model.retroachievements.RAEvent
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.ui.Orientation
import com.stormsaturn.emulator.domain.repositories.LayoutsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.installImmersiveGuard
import com.stormsaturn.emulator.extensions.parcelable
import com.stormsaturn.emulator.impl.emulator.SaturnRuntimeBridge
import com.stormsaturn.emulator.impl.layout.UILayoutProvider
import com.stormsaturn.emulator.parcelables.RomParcelable
import com.stormsaturn.emulator.translator.GameTranslatorManager
import com.stormsaturn.emulator.ui.common.views.ButtonThemeManager
import com.stormsaturn.emulator.ui.emulator.composables.Saturn3DBootScreen
import com.stormsaturn.emulator.ui.emulator.input.GamepadPortRouter
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinOverlayView
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinPickerDialog
import com.stormsaturn.emulator.ui.emulator.ui.DiscSwapperDialog
import com.stormsaturn.emulator.ui.emulator.ui.DpadStyle
import com.stormsaturn.emulator.ui.emulator.ui.SaturnAchievementListDialog
import com.stormsaturn.emulator.ui.emulator.ui.SaturnCheatsRamOverlay
import com.stormsaturn.emulator.ui.emulator.ui.SaturnOverlayPickerDialog
import com.stormsaturn.emulator.ui.emulator.ui.SaturnHotkeyDockOverlay
import com.stormsaturn.emulator.ui.emulator.ui.SaturnPauseMenuOverlay
import com.stormsaturn.emulator.ui.emulator.ui.SaturnQuickSlotsOverlay
import com.stormsaturn.emulator.ui.emulator.ui.SaturnScreenLayoutOverlay
import com.stormsaturn.emulator.ui.emulator.ui.StormComposeGamepadOverlay
import com.stormsaturn.emulator.ui.emulator.ui.StormFastForwardRadialMenu
import com.stormsaturn.emulator.ui.emulator.ui.StormRewindRadialMenu
import com.stormsaturn.emulator.ui.layouteditor.model.LayoutTarget
import com.stormsaturn.emulator.ui.layouts.LayoutListActivity
import com.stormsaturn.emulator.ui.romdetails.RomDetailsActivity
import com.stormsaturn.emulator.ui.settings.SettingsActivity
import com.stormsaturn.emulator.ui.settings.dialogs.showButtonColorThemePickerDialog
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.StormTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.LockSupport
import javax.inject.Inject
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.min

@AndroidEntryPoint
class EmulatorActivity : AppCompatActivity(), EmulatorSurfaceView.Listener, SensorEventListener {

    companion object {
        const val KEY_ROM = "rom"
        const val KEY_URI = "uri"

        fun getRomEmulatorActivityIntent(context: Context, rom: Rom): Intent {
            return Intent(context, EmulatorActivity::class.java).apply {
                action = "${context.packageName}.LAUNCH_ROM"
                putExtra(KEY_ROM, RomParcelable(rom))
            }
        }
    }

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var layoutsRepository: LayoutsRepository
    @Inject lateinit var uiLayoutProvider: UILayoutProvider
    @Inject lateinit var touchVibrator: TouchVibrator

    private val viewModel: EmulatorViewModel by viewModels()
    private lateinit var binding: ActivityEmulatorBinding

    @Volatile private var nativeHandle: Long = 0L
    @Volatile private var running = AtomicBoolean(false)
    @Volatile private var isDestroying = false
    private val nativeResourcesReleased = AtomicBoolean(false)
    @Volatile private var emuThread: Thread? = null
    @Volatile private var presentThread: Thread? = null
    private val frameReadyToPresent = AtomicBoolean(false)
    private val renderSurfaceLock = Any()
    private val pendingVkInitSurface = AtomicReference<Triple<Surface, Int, Int>?>(null)
    private val pendingVkResize = AtomicReference<Pair<Int, Int>?>(null)
    private val pendingVkDestroy = AtomicBoolean(false)
    private val vkDestroySignal = AtomicReference<CountDownLatch?>(null)
    @Volatile private var activityPaused = false
    @Volatile private var vulkanInitialized = false
    @Volatile private var vkConsecutiveRenderFails = 0
    @Volatile private var glesInitialized = false
    @Volatile private var glesRendererAttached = false
    @Volatile private var useVulkan = true
    @Volatile private var currentKeyMask: Int = 0
    @Volatile private var currentAnalogX: Int = 0
    @Volatile private var currentAnalogY: Int = 0

    private var activeRom: Rom? = null
    private var activeConfig: EmulatorConfiguration? = null
    @Volatile private var activeSaveSession: com.stormsaturn.emulator.impl.SaturnSaveFileResolver.SaveSession? = null
    @Volatile private var lastAudioLatencyMode: Int = 1
    @Volatile private var audioStarted: Boolean = false
    private var lastDiscPath: String? = null
    private var sessionStartMs: Long = 0L
    private var translatorManager: GameTranslatorManager? = null
    private val connectedControllerManager = com.stormsaturn.emulator.ui.emulator.input.ConnectedControllerManager()
    @Volatile private var physicalKeyMask: Int = 0
    @Volatile private var physicalAxisKeyMask: Int = 0
    @Volatile private var physicalAnalogX: Int = 0
    @Volatile private var physicalAnalogY: Int = 0
    private var activeAxisInputs: Set<Input> = emptySet()
    private val activeAxisAssignments = LinkedHashSet<InputConfig.Assignment.Axis>()
    private val heldPhysicalKeyCodes = LinkedHashSet<Int>()
    private val heldDigitalFrontendInputs = LinkedHashSet<Input>()
    private val activeChordInputsByTrigger = HashMap<Int, Input>()
    private val activeChordModifierByTrigger = HashMap<Int, Int>()
    @Volatile private var physicalComboMask: Int = 0
    @Volatile private var cachedControllerConfig: ControllerConfiguration? = null
    @Volatile private var physicalKeyMaskP2: Int = 0
    @Volatile private var physicalAxisKeyMaskP2: Int = 0
    @Volatile private var physicalAnalogXP2: Int = 0
    @Volatile private var physicalAnalogYP2: Int = 0
    private var activeAxisInputsP2: Set<Input> = emptySet()
    private val activeAxisAssignmentsP2 = LinkedHashSet<InputConfig.Assignment.Axis>()
    private val heldPhysicalKeyCodesP2 = LinkedHashSet<Int>()
    private val heldDigitalFrontendInputsP2 = LinkedHashSet<Input>()
    private val activeChordInputsByTriggerP2 = HashMap<Int, Input>()
    private val activeChordModifierByTriggerP2 = HashMap<Int, Int>()
    @Volatile private var physicalComboMaskP2: Int = 0
    @Volatile private var cachedControllerConfigP2: ControllerConfiguration? = null
    @Volatile private var slowMotionActive: Boolean = false
    @Volatile private var hardwareTurboActive: Boolean = false
    private var hardwareTurboPulseTick: Int = 0
    private val frameAdvanceRequested = AtomicBoolean(false)
    private val rewindHoldDriver = com.stormsaturn.emulator.ui.emulator.input.RewindHoldDriver()
    private val rewindHoldActive: AtomicBoolean
        get() = rewindHoldDriver.rewindHoldActive
    private val rewindResumeHandler = Handler(Looper.getMainLooper())
    @Volatile private var rewindTapActive: Boolean = false
    private val rewindResumeRunnable = Runnable {
        rewindTapActive = false
        if (!rewindHoldActive.get()) {
            rewindActiveState = false
            binding.viewLayoutControls.setRewindActive(false)
            val h = nativeHandle
            if (h != 0L) {
                NativeSaturnCore.nativeSetRewindActive(h, false)
            }
            val muteFf = viewModel.fastForwardActive.value && settingsRepository.isMuteOnFastForwardEnabled()
            NativeSaturnCore.nativeAudioPause(pauseMenuVisible || viewModel.isPaused.value || !soundEnabledState || muteFf)
        }
    }
    private val fastForwardMode: FastForwardMode
        get() = FastForwardMode.fromPreferenceValue(
            PreferenceManager.getDefaultSharedPreferences(this).getString("input_fast_forward_mode", FastForwardMode.TOGGLE.prefValue),
        )
    private var periodicAutoSaveJob: kotlinx.coroutines.Job? = null
    private var ffHeldKeyActive: Boolean = false
    private var consoleSkinPrefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private val settingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK &&
            result.data?.getBooleanExtra(SettingsActivity.KEY_RA_HARDCORE_RESET_REQUESTED, false) == true
        ) {
            val h = nativeHandle
            if (h != 0L) {
                viewModel.enableHardcoreMode(h)
                NativeSaturnCore.nativeReset(h)
                val discPath = lastDiscPath
                val rom = activeRom
                if (rom != null && !discPath.isNullOrBlank()) {
                    viewModel.startRetroAchievements(h, discPath, rom, activeConfig?.coreEngine ?: SaturnCoreEngine.UNIFIED)
                }
                showBanner(getString(R.string.saturn_hardcore_reset))
            }
        }
        ButtonThemeManager.init(this)
        binding.viewLayoutControls.refreshThemeVisuals()
        composeThemeRevisionState++
        AppThemeManager.applyOrientationLock(this)
        uiLayoutProvider.notifyConsoleSkinChanged()
        refreshRuntimeConfigurationAfterChildReturn()
        if (reopenPauseAfterSubOverlay) {
            reopenPauseAfterSubOverlay = false
            pauseMenuVisible = true
        }
    }

    private val bezelImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val imported = com.stormsaturn.emulator.data.BezelRepository.importCustomBezelUri(this@EmulatorActivity, uri)
            if (imported != null) {
                val spImport = PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                val autoOrientImport = spImport.getBoolean("auto_skin_bezel_orientation", false)
                spImport.edit().apply {
                    putBoolean(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED, true)
                    putString(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ID, imported.storageId)
                    if (!autoOrientImport) putBoolean("console_skin_enabled", false)
                }.apply()
                Toast.makeText(
                    this@EmulatorActivity,
                    getString(R.string.saturn_image_bezel_imported_fmt, imported.title),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                Toast.makeText(this@EmulatorActivity, R.string.saturn_image_bezel_import_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val layoutEditorLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        activeLayoutIdState = settingsRepository.getSelectedLayoutId()
        uiLayoutProvider.notifyConsoleSkinChanged()
        refreshRuntimeConfigurationAfterChildReturn()
        if (reopenPauseAfterSubOverlay) {
            reopenPauseAfterSubOverlay = false
            pauseMenuVisible = true
        }
    }

    private val romSettingsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshRuntimeConfigurationAfterChildReturn()
        if (reopenPauseAfterSubOverlay) {
            reopenPauseAfterSubOverlay = false
            pauseMenuVisible = true
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        translatorManager?.onMediaProjectionResult(result.resultCode, result.data)
    }

    private var sensorManager: SensorManager? = null
    private var gyroSensor: Sensor? = null

    private var showBootScreenState by mutableStateOf(false)
    private var bootStatusText by mutableStateOf("")
    private var pauseMenuVisible by mutableStateOf(false)
    private var reopenPauseAfterSubOverlay by mutableStateOf(false)
    private var showDiscSwapDialog by mutableStateOf(false)
    private var showSlotsDialog by mutableStateOf(false)
    private var showRamCheatDialog by mutableStateOf(false)
    private var showScreenLayoutOverlay by mutableStateOf(false)
    private var showAchievementsDialog by mutableStateOf(false)
    private var showExternalPickerDialog by mutableStateOf(false)
    private var padTypeP1State by mutableStateOf(SaturnPadType.STANDARD_6BTN)
    private var showFastForwardWheel by mutableStateOf(false)
    private var fastForwardMultiplierState by mutableStateOf(-1f)
    private var showRewindWheel by mutableStateOf(false)
    private var rewindSpeedMultiplierState by mutableStateOf(1.0f)
    private var rewindActiveState by mutableStateOf(false)
    private var hotkeyDockVisibleState by mutableStateOf(true)
    private var hotkeyDockOpacityState by mutableStateOf(0.85f)
    private var currentUiLayoutState by mutableStateOf<UILayout?>(null)
    private var composeDpadStyleState by mutableStateOf(DpadStyle.CROSS)
    private var composeTouchVisibleState by mutableStateOf(true)
    private var composeTouchAlphaState by mutableStateOf(0.75f)
    private var composeTouchHapticsState by mutableStateOf(true)
    private var composeRightStickEnabledState by mutableStateOf(false)
    private var composeRightStickMappingState by mutableStateOf(RightStickMapping.ANALOG_3D)
    private var composeThemeRevisionState by mutableIntStateOf(0)
    private var composeSkinTouchIdState by mutableStateOf<String?>(null)
    @Volatile private var gamepadDeadzoneThreshold: Int = 4915
    private var availableLayoutsState by mutableStateOf<List<LayoutConfiguration>>(emptyList())
    private var activeLayoutIdState by mutableStateOf(LayoutConfiguration.DEFAULT_ID)
    private var soundEnabledState by mutableStateOf(true)
    private var discCountState by mutableIntStateOf(1)
    private var currentDiscIndexState by mutableIntStateOf(0)
    private var raToastBanner by mutableStateOf<String?>(null)
    private var saturnViewportRect by mutableStateOf<Rect?>(null)
    private var currentScreenBounds by mutableStateOf<Rect?>(null)
    private var lastInstantiatedLayoutOrientation: Orientation? = null
    @Volatile private var currentUiInsets: Insets = Insets.Zero
    @Volatile private var lastHudUpdateMs: Long = 0L
    private val emulatedFramesInWindow = AtomicLong(0L)
    @Volatile private var lastHudSampleNs: Long = 0L
    @Volatile private var measuredEmulatedFps: Float = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        AppThemeManager.applyOrientationLock(this)
        ButtonThemeManager.init(this)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityEmulatorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        hideSystemBars()
        connectedControllerManager.onControllerDisconnected = { _ ->
            clearPhysicalControllerStates()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    translatorManager?.hasActiveTranslationOverlay() == true -> {
                        translatorManager?.dismissTranslation()
                        translatorActiveState = false
                    }
                    showFastForwardWheel -> showFastForwardWheel = false
                    showRewindWheel -> showRewindWheel = false
                    showScreenLayoutOverlay -> closeSubOverlayAndMaybeReopenPause { showScreenLayoutOverlay = false }
                    showAchievementsDialog -> closeSubOverlayAndMaybeReopenPause { showAchievementsDialog = false }
                    showSlotsDialog -> closeSubOverlayAndMaybeReopenPause { showSlotsDialog = false }
                    showRamCheatDialog -> closeSubOverlayAndMaybeReopenPause { showRamCheatDialog = false }
                    showDiscSwapDialog -> closeSubOverlayAndMaybeReopenPause { showDiscSwapDialog = false }
                    else -> togglePauseMenu()
                }
            }
        })

        val rom = intent.parcelable<RomParcelable>(KEY_ROM)?.rom
        if (rom != null) {
            initializeSessionWithRom(rom)
        } else {
            val fallbackUri = intent.getStringExtra(KEY_URI)?.let(android.net.Uri::parse) ?: intent.data
            if (fallbackUri == null) {
                Toast.makeText(this, R.string.rom_launch_failed, Toast.LENGTH_SHORT).show()
                finish()
                return
            }
            lifecycleScope.launch {
                val resolved = viewModel.resolveRomByUri(fallbackUri)
                if (resolved == null || isFinishing || isDestroyed) {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this@EmulatorActivity, R.string.rom_launch_failed, Toast.LENGTH_SHORT).show()
                        finish()
                    }
                    return@launch
                }
                initializeSessionWithRom(resolved)
            }
        }
    }

    private fun initializeSessionWithRom(rom: Rom) {
        activeRom = rom
        activeLayoutIdState = settingsRepository.getSelectedLayoutId()
        soundEnabledState = settingsRepository.isSoundEnabled()

        val sharedPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        consoleSkinPrefListener?.let { sharedPrefs.unregisterOnSharedPreferenceChangeListener(it) }
        val skinListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "console_skin_enabled",
                "auto_skin_bezel_orientation",
                com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED,
                com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ID,
                "video_fill_fullscreen",
                "video_screen_zoom_percent",
                "video_screen_width_percent",
                "video_screen_height_percent",
                "video_screen_offset_x_percent",
                "video_screen_offset_y_percent" -> {
                    runOnUiThread {
                        uiLayoutProvider.notifyConsoleSkinChanged()
                        val updated = (activeConfig)?.copy(
                            fillFullscreen = settingsRepository.isFillFullscreenEnabled(),
                            screenZoomPercent = settingsRepository.getScreenZoomPercent(),
                            screenWidthPercent = settingsRepository.getScreenWidthPercent(),
                            screenHeightPercent = settingsRepository.getScreenHeightPercent(),
                            screenOffsetXPercent = settingsRepository.getScreenOffsetXPercent(),
                            screenOffsetYPercent = settingsRepository.getScreenOffsetYPercent(),
                        )
                        if (updated != null) {
                            activeConfig = updated
                            computeViewportRect(updated)
                        }
                    }
                }
                "input_disable_touch_controls",
                "input_hide_touch_on_gamepad",
                "input_keep_hotkeys_on_gamepad" -> {
                    runOnUiThread {
                        val sp2 = PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                        val behRaw = sp2.getString("soft_input_behaviour", null).orEmpty()
                        val beh = runCatching {
                            com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour.valueOf(behRaw.uppercase())
                        }.getOrDefault(
                            com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour.HIDE_SYSTEM_BUTTONS_WHEN_CONTROLLERS_CONNECTED,
                        )
                        val disableT = sp2.getBoolean("input_disable_touch_controls", false)
                        val hideOnGp2 = sp2.getBoolean("input_hide_touch_on_gamepad", true)
                        val keepHk2 = sp2.getBoolean("input_keep_hotkeys_on_gamepad", true)
                        val gpConn2 = connectedControllerManager.hasPhysicalGamepad.value
                        hotkeyDockOpacityState = (sp2.getInt("input_opacity", 75).coerceIn(25, 100) / 100f)
                        hotkeyDockVisibleState = !disableT && (!gpConn2 || !hideOnGp2 || keepHk2)
                        composeTouchAlphaState = (sp2.getInt("input_opacity", 75).coerceIn(15, 100) / 100f)
                        composeTouchHapticsState = sp2.getBoolean("input_touch_haptic_feedback_enabled", true)
                        composeTouchVisibleState = !disableT && (!gpConn2 || !hideOnGp2) &&
                            beh != com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour.ALWAYS_INVISIBLE
                        binding.viewLayoutControls.configureSettings(
                            softInputBehaviour = beh,
                            inputAlpha = (sp2.getInt("input_opacity", 75).coerceIn(15, 100) / 100f),
                            hapticEnabled = sp2.getBoolean("input_touch_haptic_feedback_enabled", true),
                            controllersConnected = gpConn2,
                            disableAllTouch = disableT,
                            hideTouchOnGamepad = hideOnGp2,
                            keepHotkeysOnGamepad = keepHk2,
                        )
                    }
                }
                "input_right_stick_enabled", "input_right_stick_mapping" -> {
                    val rsEnabled = settingsRepository.isRightStickEnabled()
                    val rsMapping = settingsRepository.getRightStickMapping()
                    composeRightStickEnabledState = rsEnabled
                    composeRightStickMappingState = rsMapping
                    binding.viewLayoutControls.configureRightStick(
                        enabled = rsEnabled,
                        mapping = rsMapping,
                    )
                }
                DpadStyle.PREF_DPAD_STYLE, LeftControlMode.PREF_KEY -> {
                    runOnUiThread {
                        val isStv = activeRom?.let { resolveActiveSystem(it) } == SaturnConsoleSystem.SEGA_STV
                        val style = DpadStyle.read(sp, isArcadeSystem = isStv)
                        composeDpadStyleState = style
                        binding.viewLayoutControls.setLeftControlMode(style.toLeftControlMode(isStv).prefValue)
                    }
                }
                "button_color_theme" -> {
                    runOnUiThread {
                        ButtonThemeManager.init(this@EmulatorActivity)
                        composeThemeRevisionState++
                        binding.viewLayoutControls.refreshThemeVisuals()
                    }
                }
                "input_gamepad_analog_deadzone" -> {
                    refreshGamepadDeadzoneThreshold(sp)
                }
                "saturn_pad_type_p2" -> {
                    val h = nativeHandle
                    val cfg = activeConfig
                    if (h != 0L && cfg != null) {
                        lifecycleScope.launch(Dispatchers.IO) {
                            val rootDir = StormSaturnApplication.resolveSaturnRootDir(this@EmulatorActivity)
                            val biosDir = SaturnBiosDirectoryResolver.resolveReadableBiosDir(this@EmulatorActivity, settingsRepository)
                            val saveDir = activeSaveSession?.nativeSaveDir ?: File(rootDir, "saves").apply { mkdirs() }
                            applyNativeConfiguration(h, cfg, biosDir, saveDir)
                        }
                    }
                }
                "saturn_shader_preset", "saturn_shader_filter", "saturn_shader_scale" -> {
                    val rawPreset = sp.getString("saturn_shader_preset", "").orEmpty()
                    val filter = sp.getString("saturn_shader_filter", "default") ?: "default"
                    val scale = sp.getString("saturn_shader_scale", "default") ?: "default"
                    com.stormsaturn.emulator.ui.settings.RetroArchShaderDialogs.applyConfiguredShaderToNative(
                        context = this@EmulatorActivity,
                        rawPreset = rawPreset,
                        filterOverride = filter,
                        scaleOverride = scale,
                    )
                }
            }
        }
        consoleSkinPrefListener = skinListener
        sharedPrefs.registerOnSharedPreferenceChangeListener(skinListener)

        reloadControllerConfiguration()
        reloadControllerConfigurationP2()
        refreshGamepadDeadzoneThreshold(sharedPrefs)
        getSystemService<InputManager>()?.registerInputDeviceListener(connectedControllerManager, null)
        connectedControllerManager.startTrackingControllers()

        sensorManager = getSystemService(SensorManager::class.java)
        gyroSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        setupRuntimeControls()
        setupComposeLayers(rom)
        observeLayoutAndHudState()
        setupTranslator(rom)
        observeRaEvents()
        bootSaturnSession(rom)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hideSystemBars()
        binding.root.post {
            val w = binding.root.width
            val h = binding.root.height
            if (w > 0 && h > 0) {
                uiLayoutProvider.updateUiSize(w, h)
                uiLayoutProvider.updateCurrentOrientation(
                    if (w > h) Orientation.LANDSCAPE else Orientation.PORTRAIT,
                )
                uiLayoutProvider.updateUiInsets(currentUiInsets)
            }
            activeConfig?.let { computeViewportRect(it) }
            applyHudPosition()
        }
    }

    private fun setupTranslator(rom: Rom) {
        translatorManager = GameTranslatorManager(
            activity = this,
            surfaceProvider = { if (useVulkan) binding.surfaceMain else binding.glSurfaceMain },
            screenshotProvider = { captureActiveSaturnFrameBitmap() },
            onPauseEmulator = { setEmulationPausedFromTranslator(true) },
            onResumeEmulator = { setEmulationPausedFromTranslator(false) },
        ).also { tm ->
            tm.requestMediaProjectionPermission = { intent -> mediaProjectionLauncher.launch(intent) }
            tm.attachOverlay(binding.viewTranslationOverlay)
            val title = rom.config.customName ?: rom.name
            val hash = rom.retroAchievementsHash.ifBlank { null }
            tm.setCurrentGame(title, null, hash)
        }
    }

    private fun hideSystemBars() {
        window.installImmersiveGuard()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.applyImmersiveFullscreen()
        }
    }

    private var translatorActiveState by mutableStateOf(false)

    private fun setupRuntimeControls() {
        val controls = binding.viewLayoutControls
        // Runtime controls are now rendered in Jetpack Compose (StormComposeGamepadOverlay).
        controls.visibility = android.view.View.GONE
        controls.isClickable = false
        controls.isFocusable = false
        controls.touchVibrator = touchVibrator
        controls.setExtraButtonsVisible(false)
        controls.setAnalogPadActive(viewModel.analogPadActive.value)
        composeRightStickEnabledState = settingsRepository.isRightStickEnabled()
        composeRightStickMappingState = settingsRepository.getRightStickMapping()
        controls.configureRightStick(
            enabled = composeRightStickEnabledState,
            mapping = composeRightStickMappingState,
        )
        controls.listener = object : SaturnRuntimeLayoutView.Listener {
            override fun onKeyMaskChanged(mask: Int) {
                currentKeyMask = mask
                val h = nativeHandle
                if (h != 0L) pushCombinedNativeKeys(h)
            }

            override fun onAnalogChanged(lx: Int, ly: Int) {
                currentAnalogX = lx
                currentAnalogY = ly
                val h = nativeHandle
                if (h != 0L) NativeSaturnCore.nativeSetAnalog(h, 0, lx, ly, 0, 0)
            }

            override fun onPauseClicked() = togglePauseMenu()

            override fun onQuickSaveClicked() = performQuickSave(viewModel.activeQuickSlot.value)

            override fun onQuickSaveLongPressed() {
                setEmulationPaused(true)
                showSlotsDialog = true
            }

            override fun onQuickLoadClicked() = performQuickLoad(viewModel.activeQuickSlot.value)

            override fun onQuickLoadLongPressed() {
                setEmulationPaused(true)
                showSlotsDialog = true
            }

            override fun onRewindClicked() = performRewindStep()

            override fun onRewindSetActive(active: Boolean) = setRewindFromTouch(active)

            override fun onRewindLongPressed() {
                showRewindWheel = true
            }

            override fun onRewindWheelRequested() {
                showRewindWheel = true
            }

            override fun onFastForwardToggled(active: Boolean) {
                setFastForwardDirect(active)
                showBanner(getString(if (viewModel.fastForwardActive.value) R.string.saturn_fast_forward_on else R.string.saturn_fast_forward_off))
            }

            override fun onFastForwardLongPressed() {
                showFastForwardWheel = true
            }

            override fun onFastForwardWheelRequested() {
                showFastForwardWheel = true
            }

            override fun onDiscSwapClicked() {
                setEmulationPaused(true)
                openDiscSwapper()
            }

            override fun onTranslateClicked() = triggerScreenTranslation()

            override fun onScreenshotClicked() = performTakeScreenshot()

            override fun onToggleAnalogClicked() = toggleAnalogPadMode()

            override fun onToggleExtraButtonsChanged(visible: Boolean) = Unit

            override fun onLockRotationClicked() = toggleOrientationLock()

            override fun onResetClicked() {
                val h = nativeHandle
                if (h != 0L) {
                    lifecycleScope.launch(Dispatchers.IO) {
                        runCatching { NativeSaturnCore.nativeReset(h) }
                    }
                }
            }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun observeLayoutAndHudState() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val ignoreCutout = settingsRepository.shouldIgnoreDisplayCutoutInLayouts()
            currentUiInsets = if (ignoreCutout) {
                Insets.Zero
            } else {
                val cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
                Insets(cutout.left, cutout.top, cutout.right, cutout.bottom)
            }
            uiLayoutProvider.updateUiInsets(currentUiInsets)
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val w = right - left
            val h = bottom - top
            val oldW = oldRight - oldLeft
            val oldH = oldBottom - oldTop
            if (w > 0 && h > 0 && (w != oldW || h != oldH)) {
                uiLayoutProvider.updateUiSize(w, h)
                uiLayoutProvider.updateCurrentOrientation(
                    if (w > h) Orientation.LANDSCAPE else Orientation.PORTRAIT,
                )
                uiLayoutProvider.updateUiInsets(currentUiInsets)
                val cfg = activeConfig
                if (cfg != null) {
                    computeViewportRect(cfg)
                } else {
                    lifecycleScope.launch {
                        computeViewportRect(activeConfig ?: settingsRepository.getEmulatorConfiguration())
                    }
                }
            }
        }

        binding.viewLayoutControls.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val w = right - left
            val h = bottom - top
            val oldW = oldRight - oldLeft
            val oldH = oldBottom - oldTop
            if (w > 0 && h > 0 && (w != oldW || h != oldH)) {
                activeConfig?.let { computeViewportRect(it) }
            }
        }

        lifecycleScope.launch {
            layoutsRepository.getLayouts().collectLatest { list ->
                availableLayoutsState = list
            }
        }

        lifecycleScope.launch {
            settingsRepository.observeSelectedLayoutId()
                .flatMapLatest { id ->
                    activeLayoutIdState = id
                    layoutsRepository.observeLayout(id)
                }
                .collectLatest { cfg ->
                    uiLayoutProvider.setCurrentLayoutConfiguration(cfg)
                }
        }

        lifecycleScope.launch {
            uiLayoutProvider.currentLayout.collectLatest { pair ->
                val (variant, uiLayout) = pair ?: return@collectLatest
                lastInstantiatedLayoutOrientation = variant.orientation
                currentUiLayoutState = uiLayout
                binding.viewLayoutControls.instantiateLayout(uiLayout, LayoutTarget.MAIN_SCREEN)
                currentScreenBounds = uiLayout.mainScreenLayout.components
                    ?.firstOrNull { it.component == LayoutComponent.SATURN_SCREEN }
                    ?.rect
                val cfg = activeConfig
                if (cfg != null) {
                    computeViewportRect(cfg)
                } else {
                    computeViewportRect(settingsRepository.getEmulatorConfiguration())
                }
                binding.root.post {
                    applySkin3DTouchAlignmentIfActive(variant.orientation == Orientation.LANDSCAPE)
                }
            }
        }

        lifecycleScope.launch {
            combine(
                settingsRepository.getSoftInputBehaviour(),
                settingsRepository.getSoftInputOpacity(),
                settingsRepository.isTouchHapticFeedbackEnabled(),
            ) { behaviour, opacityPct, haptic ->
                Triple(behaviour, (opacityPct.coerceIn(10, 100) / 100f), haptic)
            }.combine(connectedControllerManager.hasPhysicalGamepad) { triple, gpConn -> triple to gpConn }.collectLatest { (triple, gpConn) ->
                val (behaviour, alpha, haptic) = triple
                val sp = PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                val disableTouch = sp.getBoolean("input_disable_touch_controls", false)
                val hideOnGp = sp.getBoolean("input_hide_touch_on_gamepad", true)
                val keepHotkeys = sp.getBoolean("input_keep_hotkeys_on_gamepad", true)
                hotkeyDockOpacityState = alpha.coerceIn(0.35f, 1.0f)
                hotkeyDockVisibleState = !disableTouch &&
                    behaviour != com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour.ALWAYS_INVISIBLE &&
                    (!gpConn || !hideOnGp || keepHotkeys)
                composeTouchAlphaState = alpha.coerceIn(0.15f, 1.0f)
                composeTouchHapticsState = haptic
                composeTouchVisibleState = !disableTouch &&
                    behaviour != com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour.ALWAYS_INVISIBLE &&
                    (!gpConn || !hideOnGp)
                binding.viewLayoutControls.configureSettings(
                    softInputBehaviour = behaviour,
                    inputAlpha = alpha,
                    hapticEnabled = haptic,
                    controllersConnected = gpConn,
                    disableAllTouch = disableTouch,
                    hideTouchOnGamepad = hideOnGp,
                    keepHotkeysOnGamepad = keepHotkeys,
                )
            }
        }

        lifecycleScope.launch {
            viewModel.analogPadActive.collectLatest { active ->
                binding.viewLayoutControls.setAnalogPadActive(active)
            }
        }

        lifecycleScope.launch {
            viewModel.fastForwardActive.collectLatest { active ->
                binding.viewLayoutControls.setFastForwardActive(active)
                val h = nativeHandle
                if (h != 0L) {
                    applyFastForwardAndAudioState(h, active)
                }
            }
        }
    }

    private fun resolveActiveSystem(rom: Rom): SaturnConsoleSystem {
        val overrideModel = rom.config.consoleModel ?: SaturnConsoleSystem.fromPreference(settingsRepository.getConsoleModel())
        val pathHint = listOfNotNull(
            android.net.Uri.decode(rom.uri.toString()),
            rom.parentTreeUri?.let { android.net.Uri.decode(it.toString()) },
        ).joinToString(" ")
        return SaturnConsoleSystem.detectForMetadata(
            fileName = rom.fileName,
            romName = rom.name,
            developerName = rom.developerName,
            productId = rom.productId,
            format = if (rom.fileName.endsWith(".zip", ignoreCase = true)) "STV" else rom.format,
            overrideModel = overrideModel,
            pathHint = pathHint,
        )
    }

    private fun setupComposeLayers(rom: Rom) {
        val activeConsoleSys = resolveActiveSystem(rom)
        val isStvSystem = activeConsoleSys == SaturnConsoleSystem.SEGA_STV
        uiLayoutProvider.updateConsoleSystem(activeConsoleSys)
        binding.viewLayoutControls.setStvArcadeMode(isStvSystem)
        val initialStyle = DpadStyle.read(
            PreferenceManager.getDefaultSharedPreferences(this),
            isArcadeSystem = isStvSystem,
        )
        composeDpadStyleState = initialStyle
        binding.viewLayoutControls.setLeftControlMode(initialStyle.toLeftControlMode(isStvSystem).prefValue)
        binding.layoutConsoleSkin.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.layoutConsoleSkin.setContent {
            StormTheme {
                SaturnSkinOverlayView(
                    screenRect = saturnViewportRect,
                    consoleSystem = resolveActiveSystem(rom),
                )
            }
        }

        binding.composeEmulatorOverlay.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.composeEmulatorOverlay.setContent {
            StormTheme {
                val cfg = activeConfig
                val ffActiveCompose by viewModel.fastForwardActive.collectAsState()
                val analogActiveCompose by viewModel.analogPadActive.collectAsState()
                Box(modifier = Modifier.fillMaxSize()) {
                    StormComposeGamepadOverlay(
                        uiLayout = currentUiLayoutState,
                        saturnViewportRect = saturnViewportRect,
                        isStvArcadeMode = isStvSystem,
                        dpadStyle = composeDpadStyleState,
                        analogPadActive = analogActiveCompose || (padTypeP1State == SaturnPadType.CONTROL_PAD_3D),
                        rightStickEnabled = composeRightStickEnabledState,
                        rightStickMapping = composeRightStickMappingState,
                        inputAlpha = composeTouchAlphaState,
                        hapticsEnabled = composeTouchHapticsState,
                        visible = composeTouchVisibleState && !pauseMenuVisible && !showScreenLayoutOverlay && !showSlotsDialog && !showDiscSwapDialog && !showRamCheatDialog && !showAchievementsDialog && !showBootScreenState,
                        skinAssetPathOrId = composeSkinTouchIdState,
                        themeRevision = composeThemeRevisionState,
                        onKeyMaskChanged = { mask ->
                            currentKeyMask = mask
                            val h = nativeHandle
                            if (h != 0L) pushCombinedNativeKeys(h)
                        },
                        onAnalogChanged = { lx, ly ->
                            currentAnalogX = lx
                            currentAnalogY = ly
                            val h = nativeHandle
                            if (h != 0L) NativeSaturnCore.nativeSetAnalog(h, 0, lx, ly, 0, 0)
                        },
                    )
                    SaturnHotkeyDockOverlay(
                        saturnViewportRect = saturnViewportRect,
                        fastForwardActive = ffActiveCompose,
                        fastForwardMultiplier = fastForwardMultiplierState,
                        rewindActive = rewindActiveState,
                        rewindSpeedMultiplier = rewindSpeedMultiplierState,
                        isAnalog3dPad = analogActiveCompose || (padTypeP1State == SaturnPadType.CONTROL_PAD_3D),
                        discCount = discCountState,
                        inputAlpha = hotkeyDockOpacityState,
                        visible = hotkeyDockVisibleState && !pauseMenuVisible && !showScreenLayoutOverlay && !showSlotsDialog && !showDiscSwapDialog && !showRamCheatDialog && !showAchievementsDialog && !showBootScreenState,
                        onOpenMenu = { togglePauseMenu() },
                        onQuickSave = { performQuickSave(viewModel.activeQuickSlot.value) },
                        onQuickSaveLongPress = {
                            setEmulationPaused(true)
                            showSlotsDialog = true
                        },
                        onQuickLoad = { performQuickLoad(viewModel.activeQuickSlot.value) },
                        onQuickLoadLongPress = {
                            setEmulationPaused(true)
                            showSlotsDialog = true
                        },
                        onSetFastForwardActive = { active ->
                            setFastForwardDirect(active)
                            showBanner(getString(if (viewModel.fastForwardActive.value) R.string.saturn_fast_forward_on else R.string.saturn_fast_forward_off))
                        },
                        onOpenFastForwardWheel = { showFastForwardWheel = true },
                        onSetRewindActive = { active -> setRewindFromTouch(active) },
                        onOpenRewindWheel = { showRewindWheel = true },
                        onScreenshot = { performTakeScreenshot() },
                        onOpenLayout = {
                            setEmulationPaused(true)
                            showScreenLayoutOverlay = true
                        },
                        onDiscSwap = {
                            setEmulationPaused(true)
                            openDiscSwapper()
                        },
                        onToggleAnalog = { toggleAnalogPadMode() },
                    )
                    if (showBootScreenState) {
                        val coreLabel = cfg?.coreEngine?.displayName ?: SaturnCoreEngine.UNIFIED.displayName
                        Saturn3DBootScreen(
                            gameTitle = rom.config.customName ?: rom.name,
                            coreLabel = coreLabel,
                            statusText = bootStatusText.ifBlank { getString(R.string.saturn_boot_initializing) },
                        )
                    }

                    if (showFastForwardWheel) {
                        StormFastForwardRadialMenu(
                            currentMultiplier = fastForwardMultiplierState,
                            onSelect = { opt ->
                                fastForwardMultiplierState = opt.multiplier
                                settingsRepository.setFastForwardSpeedMultiplier(opt.multiplier)
                                val h = nativeHandle
                                if (h != 0L && viewModel.fastForwardActive.value) {
                                    val nativeMult = if (opt.multiplier <= 0f) 16.0f else opt.multiplier
                                    runCatching { NativeSaturnCore.nativeSetFastForward(h, nativeMult) }
                                }
                                showFastForwardWheel = false
                                showBanner("${getString(R.string.input_fast_forward)}: ${opt.label}")
                            },
                            onDismiss = { showFastForwardWheel = false },
                        )
                    }

                    if (showRewindWheel) {
                        StormRewindRadialMenu(
                            currentMultiplier = rewindSpeedMultiplierState,
                            onSelect = { opt ->
                                rewindSpeedMultiplierState = opt.multiplier
                                settingsRepository.setRewindSpeedMultiplier(opt.multiplier)
                                showRewindWheel = false
                                showBanner("${getString(R.string.rewind)}: ${opt.label}")
                            },
                            onDismiss = { showRewindWheel = false },
                        )
                    }

                    raToastBanner?.let { banner ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 22.dp, start = 16.dp, end = 16.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xEB1D5FD6), Color(0xEB2563EB))))
                                .border(1.5.dp, Color(0xCC60A5FA), RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = banner,
                                color = Color.White,
                                fontFamily = SpaceGrotesk,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        binding.layoutPauseMenu.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)

        // Wave 2: Floating In-Game SGW Walkthrough Overlay (transparent touch passthrough)
        binding.stormWalkthroughOverlay.setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.stormWalkthroughOverlay.setContent {
            StormTheme {
                val hardcore by viewModel.hardcoreActive.collectAsState()
                val title = activeRom?.let { it.config.customName ?: it.name } ?: ""
                StormWalkthroughHudHost(
                    gameTitle = title,
                    platformName = "Sega Saturn",
                    sgwPlatformId = 246,
                    isRaHardcore = hardcore,
                )
            }
        }

        binding.layoutPauseMenu.setContent {
            StormTheme {
                val hardcore by viewModel.hardcoreActive.collectAsState()
                val activeSlot by viewModel.activeQuickSlot.collectAsState()
                val depthMode by viewModel.depth3dMode.collectAsState()
                val depthStrength by viewModel.depth3dStrength.collectAsState()
                val fastForward by viewModel.fastForwardActive.collectAsState()
                var extendedPauseMenu by remember {
                    mutableStateOf(settingsRepository.isExtendedPauseMenuEnabled())
                }

                val anyChildModalOpen = showDiscSwapDialog ||
                    showSlotsDialog ||
                    showRamCheatDialog ||
                    showScreenLayoutOverlay ||
                    showAchievementsDialog ||
                    showExternalPickerDialog

                LaunchedEffect(
                    pauseMenuVisible,
                    anyChildModalOpen,
                ) {
                    val suppressed = pauseMenuVisible || anyChildModalOpen
                    translatorManager?.setTemporarilySuppressedByModal(suppressed)
                }

                if (pauseMenuVisible && !anyChildModalOpen) {
                    val nowMs = System.currentTimeMillis()
                    val elapsedSessionMs = if (sessionStartMs > 0L) (nowMs - sessionStartMs).coerceAtLeast(0L) else 0L
                    SaturnPauseMenuOverlay(
                        rom = rom,
                        gameTitle = rom.config.customName ?: rom.name,
                        sessionDurationMs = elapsedSessionMs,
                        activeQuickSlot = activeSlot,
                        hardcoreActive = hardcore,
                        fastForwardActive = fastForward,
                        soundEnabled = soundEnabledState,
                        depth3dMode = depthMode,
                        depth3dStrength = depthStrength,
                        discCount = discCountState,
                        isExtendedPauseMenuEnabled = extendedPauseMenu,
                        isAnalog3dPad = (padTypeP1State == SaturnPadType.CONTROL_PAD_3D),
                        fastForwardMultiplier = fastForwardMultiplierState,
                        onToggleExtendedPauseMenu = { enabled ->
                            extendedPauseMenu = enabled
                            settingsRepository.setExtendedPauseMenuEnabled(enabled)
                        },
                        onToggleControllerMode = {
                            val nextPad = if (padTypeP1State == SaturnPadType.CONTROL_PAD_3D) {
                                SaturnPadType.STANDARD_6BTN
                            } else {
                                SaturnPadType.CONTROL_PAD_3D
                            }
                            padTypeP1State = nextPad
                            val updatedCfg = activeConfig?.copy(padTypeP1 = nextPad)
                            if (updatedCfg != null) {
                                activeConfig = updatedCfg
                            }
                            val isStvNow = resolveActiveSystem(rom) == SaturnConsoleSystem.SEGA_STV
                            if (!isStvNow) {
                                binding.viewLayoutControls.setAnalogPadActive(nextPad == SaturnPadType.CONTROL_PAD_3D)
                            }
                            showBanner(
                                getString(
                                    if (nextPad == SaturnPadType.CONTROL_PAD_3D) {
                                        R.string.saturn_pad_mode_3d_banner
                                    } else {
                                        R.string.saturn_pad_mode_6b_banner
                                    },
                                ),
                            )
                            val h = nativeHandle
                            if (h != 0L) {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    val cfgToApply = updatedCfg ?: viewModel.loadConfigForRom(rom).copy(padTypeP1 = nextPad)
                                    val rootDir = StormSaturnApplication.resolveSaturnRootDir(this@EmulatorActivity)
                                    val biosDir = SaturnBiosDirectoryResolver.resolveReadableBiosDir(this@EmulatorActivity, settingsRepository)
                                    val saveDir = activeSaveSession?.nativeSaveDir ?: File(rootDir, "saves").apply { mkdirs() }
                                    applyNativeConfiguration(h, cfgToApply, biosDir, saveDir)
                                }
                            }
                        },
                        onResume = { setEmulationPaused(false) },
                        onQuickSave = { performQuickSave(activeSlot) },
                        onQuickLoad = { performQuickLoad(activeSlot) },
                        onOpenSaveSlots = { openSubOverlayFromPause { showSlotsDialog = true } },
                        onRewindStep = { performRewindStep() },
                        onToggleFastForward = {
                            val next = viewModel.toggleFastForward(nativeHandle)
                            binding.viewLayoutControls.setFastForwardActive(next)
                            showBanner(getString(if (next) R.string.saturn_fast_forward_on else R.string.saturn_fast_forward_off))
                        },
                        onOpenDiscSwap = { openSubOverlayFromPause { openDiscSwapper() } },
                        onOpenScreenLayout = { openSubOverlayFromPause { showScreenLayoutOverlay = true } },
                        onOpenAchievements = { openSubOverlayFromPause { showAchievementsDialog = true } },
                        onOpenLayoutEditor = {
                            openSubOverlayFromPause {
                                layoutEditorLauncher.launch(Intent(this@EmulatorActivity, LayoutListActivity::class.java))
                            }
                        },
                        onCycleDepth3dMode = {
                            val entries = SaturnDepth3dMode.entries
                            val nextMode = entries[(entries.indexOf(depthMode) + 1) % entries.size]
                            val cfg = activeConfig
                            viewModel.updateDepth3dMode(nextMode, cfg?.fsrMode ?: 0, isEffectiveFrameGen(cfg))
                            registerOrUnregisterGyro(nextMode)
                            showBanner(getString(R.string.saturn_3d_mode_changed_fmt, nextMode.localizedName(this@EmulatorActivity)))
                        },
                        onDepth3dStrengthChanged = { s ->
                            val cfg = activeConfig
                            viewModel.updateDepth3dStrength(s, cfg?.fsrMode ?: 0, isEffectiveFrameGen(cfg))
                        },
                        onOpenSkinPicker = {
                            showExternalPickerDialog = true
                            SaturnSkinPickerDialog.show(this@EmulatorActivity, settingsRepository)
                                .setOnDismissListener { showExternalPickerDialog = false }
                        },
                        onOpenButtonThemePicker = {
                            val currentTheme = PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                                .getString("button_color_theme", "saturn_model2_jp")
                            showExternalPickerDialog = true
                            showButtonColorThemePickerDialog(this@EmulatorActivity, currentTheme) { key ->
                                PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                                    .edit()
                                    .putString("button_color_theme", key)
                                    .apply()
                                ButtonThemeManager.init(this@EmulatorActivity)
                                binding.viewLayoutControls.refreshThemeVisuals()
                            }.setOnDismissListener { showExternalPickerDialog = false }
                        },
                        onOpenCheatsAndRam = { openSubOverlayFromPause { showRamCheatDialog = true } },
                        onToggleTranslator = {
                            setEmulationPaused(false)
                            binding.root.post { triggerScreenTranslation() }
                        },
                        onOpenTranslatorSettings = {
                            setEmulationPaused(false)
                            binding.root.post { translatorManager?.showQuickEngineSelectorDialog() }
                        },
                        onTakeScreenshot = { performTakeScreenshot() },
                        onToggleAudio = {
                            soundEnabledState = !soundEnabledState
                            val h = nativeHandle
                            if (h != 0L) {
                                applyFastForwardAndAudioState(h, viewModel.fastForwardActive.value)
                            } else {
                                NativeSaturnCore.nativeAudioPause(!soundEnabledState || pauseMenuVisible)
                            }
                            showBanner(
                                getString(
                                    if (soundEnabledState) R.string.saturn_audio_unmuted else R.string.saturn_audio_muted,
                                ),
                            )
                        },
                        onOpenSettings = {
                            openSubOverlayFromPause {
                                settingsLauncher.launch(Intent(this@EmulatorActivity, SettingsActivity::class.java).apply {
                                    putExtra(SettingsActivity.KEY_IN_GAME, true)
                                })
                            }
                        },
                        onOpenRomSettings = {
                            openSubOverlayFromPause {
                                romSettingsLauncher.launch(Intent(this@EmulatorActivity, RomDetailsActivity::class.java).apply {
                                    putExtra(RomDetailsActivity.KEY_ROM, RomParcelable(rom))
                                })
                            }
                        },
                        onReset = {
                            val h = nativeHandle
                            if (h != 0L) NativeSaturnCore.nativeReset(h)
                            setEmulationPaused(false)
                        },
                        onExit = { finish() },
                    )
                }

                if (showDiscSwapDialog) {
                    DiscSwapperDialog(
                        discCount = discCountState,
                        currentDiscIndex = currentDiscIndexState,
                        onSelectDisc = { idx ->
                            val h = nativeHandle
                            if (h != 0L) {
                                NativeSaturnCore.nativeDiscSwap(h, idx)
                                currentDiscIndexState = idx
                                showBanner(getString(R.string.saturn_swapped_to_disc, idx + 1))
                            }
                        },
                        onDismiss = { closeSubOverlayAndMaybeReopenPause { showDiscSwapDialog = false } },
                        onResumeGame = {
                            reopenPauseAfterSubOverlay = false
                            showDiscSwapDialog = false
                            setEmulationPaused(false)
                        },
                    )
                }

                if (showSlotsDialog) {
                    SaturnQuickSlotsOverlay(
                        rom = rom,
                        activeSlot = activeSlot,
                        hardcoreActive = hardcore,
                        resolveSlotFile = { slot -> viewModel.getQuickSaveFile(rom, slot) },
                        resolveThumbFile = { slot -> viewModel.getQuickSaveThumbFile(rom, slot) },
                        onSelectSlot = { viewModel.setActiveQuickSlot(it) },
                        onSaveToSlot = { slot ->
                            performQuickSave(slot)
                            closeSubOverlayAndMaybeReopenPause { showSlotsDialog = false }
                        },
                        onLoadFromSlot = { slot ->
                            performQuickLoad(slot)
                            closeSubOverlayAndMaybeReopenPause { showSlotsDialog = false }
                        },
                        onDismiss = { closeSubOverlayAndMaybeReopenPause { showSlotsDialog = false } },
                        onResumeGame = {
                            reopenPauseAfterSubOverlay = false
                            showSlotsDialog = false
                            setEmulationPaused(false)
                        },
                    )
                }

                if (showScreenLayoutOverlay && !showExternalPickerDialog) {
                    SaturnScreenLayoutOverlay(
                        currentAspectRatio = activeConfig?.aspectRatio ?: settingsRepository.getSaturnAspectRatio(),
                        currentOrientationLock = AppThemeManager.getOrientationLock(this@EmulatorActivity),
                        availableLayouts = availableLayoutsState,
                        activeLayoutId = activeLayoutIdState,
                        onAspectRatioSelected = { ar ->
                            settingsRepository.setSaturnAspectRatio(ar)
                            val updatedCfg = (activeConfig ?: return@SaturnScreenLayoutOverlay).copy(aspectRatio = ar)
                            activeConfig = updatedCfg
                            uiLayoutProvider.notifyConsoleSkinChanged()
                            computeViewportRect(updatedCfg)
                        },
                        onOrientationLockSelected = { lock ->
                            PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                                .edit()
                                .putString(AppThemeManager.PREF_SCREEN_ORIENTATION_LOCK, lock)
                                .apply()
                            AppThemeManager.applyOrientationLock(this@EmulatorActivity)
                            binding.viewLayoutControls.setRotationLockedActive(lock != AppThemeManager.ORIENTATION_AUTO)
                        },
                        onLayoutSelected = { id ->
                            activeLayoutIdState = id
                            settingsRepository.setSelectedLayoutId(id)
                        },
                        onOpenLayoutEditor = {
                            showScreenLayoutOverlay = false
                            layoutEditorLauncher.launch(Intent(this@EmulatorActivity, LayoutListActivity::class.java))
                        },
                        onOpenSkinPicker = {
                            showExternalPickerDialog = true
                            SaturnSkinPickerDialog.show(this@EmulatorActivity, settingsRepository)
                                .setOnDismissListener { showExternalPickerDialog = false }
                        },
                        onOpenButtonThemePicker = {
                            val currentTheme = PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                                .getString("button_color_theme", "saturn_model2_jp")
                            showExternalPickerDialog = true
                            showButtonColorThemePickerDialog(this@EmulatorActivity, currentTheme) { key ->
                                PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                                    .edit()
                                    .putString("button_color_theme", key)
                                    .apply()
                                ButtonThemeManager.init(this@EmulatorActivity)
                                binding.viewLayoutControls.refreshThemeVisuals()
                            }.setOnDismissListener { showExternalPickerDialog = false }
                        },
                        onDismiss = { closeSubOverlayAndMaybeReopenPause { showScreenLayoutOverlay = false } },
                        onOpenOverlayPicker = {
                            showExternalPickerDialog = true
                            val isStv = resolveActiveSystem(rom) == SaturnConsoleSystem.SEGA_STV
                            SaturnOverlayPickerDialog.show(
                                context = this@EmulatorActivity,
                                isArcadeSystem = isStv,
                                onModeSelected = { selected ->
                                    val norm = LeftControlMode.normalize(selected, isStv)
                                    binding.viewLayoutControls.setLeftControlMode(norm.prefValue)
                                },
                                onOpenButtonTheme = {
                                    val currentTheme = PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                                        .getString("button_color_theme", "saturn_model2_jp")
                                    showExternalPickerDialog = true
                                    showButtonColorThemePickerDialog(this@EmulatorActivity, currentTheme) { key ->
                                        PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                                            .edit()
                                            .putString("button_color_theme", key)
                                            .apply()
                                        ButtonThemeManager.init(this@EmulatorActivity)
                                        binding.viewLayoutControls.refreshThemeVisuals()
                                    }.setOnDismissListener { showExternalPickerDialog = false }
                                },
                            ).setOnDismissListener { showExternalPickerDialog = false }
                        },
                        onOpenBezelPicker = {
                            showExternalPickerDialog = true
                            com.stormsaturn.emulator.ui.emulator.skin.SaturnBezelPickerDialog.show(
                                context = this@EmulatorActivity,
                                activeSystem = resolveActiveSystem(rom),
                                onImportBezel = {
                                    bezelImportLauncher.launch(arrayOf("image/png", "image/webp", "image/jpeg", "application/octet-stream", "*/*"))
                                },
                            ).setOnDismissListener { showExternalPickerDialog = false }
                        },
                        onResumeGame = {
                            reopenPauseAfterSubOverlay = false
                            showScreenLayoutOverlay = false
                            setEmulationPaused(false)
                        },
                        currentFillFullscreen = activeConfig?.fillFullscreen ?: settingsRepository.isFillFullscreenEnabled(),
                        currentZoomPercent = activeConfig?.screenZoomPercent ?: settingsRepository.getScreenZoomPercent(),
                        currentWidthPercent = activeConfig?.screenWidthPercent ?: settingsRepository.getScreenWidthPercent(),
                        currentHeightPercent = activeConfig?.screenHeightPercent ?: settingsRepository.getScreenHeightPercent(),
                        currentOffsetXPercent = activeConfig?.screenOffsetXPercent ?: settingsRepository.getScreenOffsetXPercent(),
                        currentOffsetYPercent = activeConfig?.screenOffsetYPercent ?: settingsRepository.getScreenOffsetYPercent(),
                        onScreenGeometryChanged = { fill, zoom, wPct, hPct, ox, oy ->
                            settingsRepository.setFillFullscreenEnabled(fill)
                            settingsRepository.setScreenZoomPercent(zoom)
                            settingsRepository.setScreenWidthPercent(wPct)
                            settingsRepository.setScreenHeightPercent(hPct)
                            settingsRepository.setScreenOffsetXPercent(ox)
                            settingsRepository.setScreenOffsetYPercent(oy)
                            val updatedCfg = (activeConfig ?: return@SaturnScreenLayoutOverlay).copy(
                                fillFullscreen = fill,
                                screenZoomPercent = zoom,
                                screenWidthPercent = wPct,
                                screenHeightPercent = hPct,
                                screenOffsetXPercent = ox,
                                screenOffsetYPercent = oy,
                            )
                            activeConfig = updatedCfg
                            uiLayoutProvider.notifyConsoleSkinChanged()
                            computeViewportRect(updatedCfg)
                        },
                    )
                }

                if (showRamCheatDialog) {
                    SaturnCheatsRamOverlay(
                        rom = rom,
                        nativeHandle = nativeHandle,
                        hardcoreActive = hardcore,
                        cheatsRepository = viewModel.cheatsRepo,
                        onCheatsUpdated = {
                            lifecycleScope.launch(Dispatchers.IO) {
                                viewModel.syncCheatsToNative(nativeHandle, rom)
                            }
                        },
                        onSwitchToSoftcore = { viewModel.disableHardcoreMode(nativeHandle) },
                        onDismiss = { closeSubOverlayAndMaybeReopenPause { showRamCheatDialog = false } },
                        onResumeGame = {
                            reopenPauseAfterSubOverlay = false
                            showRamCheatDialog = false
                            setEmulationPaused(false)
                        },
                    )
                }

                if (showAchievementsDialog) {
                    SaturnAchievementListDialog(
                        rom = rom,
                        viewModel = viewModel,
                        onDismiss = { closeSubOverlayAndMaybeReopenPause { showAchievementsDialog = false } },
                        onResumeGame = {
                            reopenPauseAfterSubOverlay = false
                            showAchievementsDialog = false
                            setEmulationPaused(false)
                        },
                    )
                }
            }
        }
    }

    private fun observeRaEvents() {
        lifecycleScope.launch {
            viewModel.raBridge.events.collect { ev ->
                when (ev) {
                    is RAEvent.OnAchievementTriggered ->
                        showBanner(getString(R.string.saturn_ra_unlocked_fmt, ev.achievementId))
                    is RAEvent.OnAchievementPrimed ->
                        showBanner(getString(R.string.saturn_ra_challenge_fmt, ev.achievementId))
                    else -> Unit
                }
            }
        }
    }

    private fun showBanner(text: String) {
        raToastBanner = text
        lifecycleScope.launch {
            delay(3000L)
            if (raToastBanner == text) raToastBanner = null
        }
    }

    private fun bootSaturnSession(rom: Rom) {
        lifecycleScope.launch {
            bootStatusText = getString(R.string.saturn_boot_preparing_disc)
            val discPath = viewModel.resolveDiscLocalPath(rom)
            lastDiscPath = discPath
            if (discPath.isNullOrBlank()) {
                Toast.makeText(this@EmulatorActivity, R.string.rom_launch_failed, Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }

            val config = viewModel.loadConfigForRom(rom)
            activeConfig = config
            padTypeP1State = config.padTypeP1
            fastForwardMultiplierState = config.fastForwardSpeedMultiplier
            rewindSpeedMultiplierState = config.rewindSpeedMultiplier
            soundEnabledState = config.soundEnabled

            val vkSupported = withContext(Dispatchers.IO) {
                NativeCoreLoader.load() && NativeSaturnCore.nativeVkProbeSupport()
            }
            useVulkan = config.rendererConfiguration.renderer == VideoRenderer.VULKAN && vkSupported

            withContext(Dispatchers.Main) {
                configureSurface(config)
                computeViewportRect(config)
                applyHudPosition()
            }

            val rootDir = StormSaturnApplication.resolveSaturnRootDir(this@EmulatorActivity)
            val biosDir = withContext(Dispatchers.IO) {
                SaturnBiosDirectoryResolver.resolveReadableBiosDir(this@EmulatorActivity, settingsRepository)
            }
            var effectiveEngine = config.coreEngine
            val needsRealBios = !config.hleBiosFallback
            if (needsRealBios && !StormSaturnToolsDownloader.hasMainSaturnBios(biosDir)) {
                bootStatusText = getString(R.string.saturn_bios_downloading_fmt, 0)
                val dlRes = StormSaturnToolsDownloader.downloadAndInstall(this@EmulatorActivity, biosDir) { prog ->
                    lifecycleScope.launch(Dispatchers.Main) {
                        bootStatusText = when (prog.stage) {
                            StormSaturnToolsDownloader.Progress.Stage.FETCHING_META ->
                                getString(R.string.saturn_bios_downloading_fmt, 0)
                            StormSaturnToolsDownloader.Progress.Stage.DOWNLOADING -> {
                                val pct = if (prog.totalBytes > 0L) ((prog.downloadedBytes * 100L) / prog.totalBytes).toInt().coerceIn(0, 100) else 0
                                getString(R.string.saturn_bios_downloading_fmt, pct)
                            }
                            StormSaturnToolsDownloader.Progress.Stage.EXTRACTING ->
                                getString(R.string.saturn_bios_extracting)
                        }
                    }
                }
                if (!dlRes.success && !StormSaturnToolsDownloader.hasMainSaturnBios(biosDir)) {
                    if (config.hleBiosFallback) {
                        effectiveEngine = SaturnCoreEngine.UNIFIED
                        if (config.coreEngine != effectiveEngine) {
                            activeConfig = config.copy(coreEngine = effectiveEngine)
                        }
                        Log.w("EmulatorActivity", "Main Saturn BIOS missing; continuing with UNIFIED HLE fallback")
                    } else {
                        Toast.makeText(
                            this@EmulatorActivity,
                            getString(R.string.saturn_launch_err_bios_missing),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
            val effectiveConfig = activeConfig ?: config

            bootStatusText = getString(R.string.saturn_boot_loading_core, effectiveConfig.coreEngine.displayName)
            val initResult = withContext(Dispatchers.IO) {
                if (!NativeCoreLoader.load()) return@withContext -3
                val handle = NativeSaturnCore.nativeCreate()
                if (handle == 0L) return@withContext -3
                nativeHandle = handle

                val saveSession = com.stormsaturn.emulator.impl.SaturnSaveFileResolver.prepareSession(
                    context = this@EmulatorActivity,
                    settingsRepository = settingsRepository,
                    rom = rom,
                    localDiscPath = discPath,
                )
                activeSaveSession = saveSession
                NativeSaturnCore.nativeSyncBiosAliases(biosDir.absolutePath)

                applyNativeConfiguration(handle, effectiveConfig, biosDir, saveSession.nativeSaveDir)

                NativeSaturnCore.nativeSetCompilerOptions(
                    handle = handle,
                    enabled = effectiveConfig.stormCompilerEnabled,
                    perfMode = effectiveConfig.performanceMode,
                    sh2OverclockPct = effectiveConfig.sh2OverclockPct,
                )
                applyExtendedNativeCompilerAndConsole(handle, rom, effectiveConfig)
                runCatching { com.stormsaturn.emulator.impl.SaturnSaveFileResolver.stageYabaSanshiroBackupRam(saveSession) }

                val loadRc = NativeSaturnCore.nativeLoadGame(handle, discPath)
                if (loadRc != 0) {
                    NativeSaturnCore.nativeDestroy(handle)
                    nativeHandle = 0L
                    return@withContext loadRc
                }
                SaturnRuntimeBridge.attachSession(handle, 0L, emptyList())

                if (saveSession.nativeInternalSaveFile.isFile) {
                    runCatching { NativeSaturnCore.nativeLoadBackupRam(handle, saveSession.nativeInternalSaveFile.absolutePath) }
                }

                // Configure RetroArch shader & post-process
                effectiveConfig.rendererConfiguration.retroArchShader.presetPath?.let { preset ->
                    val rawPath = com.stormsaturn.emulator.ui.settings.RetroArchShaderDialogs
                        .resolvePresetFilePath(this@EmulatorActivity, preset)
                        ?: File(File(rootDir, "shaders/retroarch-shaders/installed"), preset).takeIf { it.isFile }?.absolutePath
                        ?: File(File(rootDir, "shaders/retroarch-shaders"), preset).takeIf { it.isFile }?.absolutePath
                    if (!rawPath.isNullOrBlank()) {
                        val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this@EmulatorActivity)
                        val shaderFilter = sp.getString("saturn_shader_filter", "default") ?: "default"
                        val shaderScale = sp.getString("saturn_shader_scale", "default") ?: "default"
                        com.stormsaturn.emulator.ui.settings.RetroArchShaderDialogs.applyConfiguredShaderToNative(
                            context = this@EmulatorActivity,
                            rawPreset = rawPath,
                            filterOverride = shaderFilter,
                            scaleOverride = shaderScale,
                        )
                    }
                }
                NativeSaturnCore.nativeSetPostProcess(
                    fsrMode = effectiveConfig.fsrMode,
                    rcasSharpness = effectiveConfig.fsrQualityMode.effectiveSharpnessFactor(effectiveConfig.fsrSharpness),
                    fsrQuality = effectiveConfig.fsrQualityMode.nativeId,
                    frameGenEnabled = isEffectiveFrameGen(effectiveConfig),
                    frameGenAlpha = 0.5f,
                    depth3dMode = effectiveConfig.depth3dMode.nativeId,
                    depth3dFactor = effectiveConfig.depth3dStrength / 100f,
                )
                NativeSaturnCore.nativeSetDepth3dAdvanced(
                    convergence = effectiveConfig.depth3dConvergence,
                    gyroSensitivity = effectiveConfig.depth3dGyroSensitivity,
                )

                val audioLatencyMode = toNativeAudioLatency(settingsRepository.getAudioLatency())
                lastAudioLatencyMode = audioLatencyMode
                NativeSaturnCore.nativeSetAudioStereoPanorama(handle, effectiveConfig.audioStereoPanorama)
                audioStarted = if (effectiveConfig.soundEnabled) {
                    NativeSaturnCore.nativeAudioStartWithLatency(handle, audioLatencyMode)
                } else {
                    false
                }

                discCountState = NativeSaturnCore.nativeDiscGetCount(handle).coerceAtLeast(1)
                currentDiscIndexState = NativeSaturnCore.nativeDiscGetIndex(handle).coerceAtLeast(0)
                0
            }

            if (initResult != 0) {
                val errMsgRes = when (initResult) {
                    -5 -> R.string.saturn_launch_err_bios_missing
                    -3 -> R.string.saturn_launch_err_core_load
                    else -> R.string.saturn_launch_err_disc_load
                }
                Toast.makeText(this@EmulatorActivity, errMsgRes, Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }

            computeViewportRect(effectiveConfig)
            registerOrUnregisterGyro(effectiveConfig.depth3dMode)
            viewModel.startRetroAchievements(nativeHandle, discPath, rom, effectiveConfig.coreEngine)
            if (com.stormsaturn.emulator.ui.quickresume.QuickResumeRequest.consumeFor(rom.uri)) {
                val quickSlot = viewModel.activeQuickSlot.value.coerceAtLeast(1)
                if (viewModel.getQuickSaveFile(rom, quickSlot).isFile) {
                    performQuickLoad(quickSlot)
                }
            } else if (
                settingsRepository.isAutoLoadStateOnLaunchEnabled() &&
                !viewModel.hardcoreActive.value &&
                !(settingsRepository.isRetroAchievementsEnabled() && settingsRepository.isRetroAchievementsHardcoreEnabled())
            ) {
                val quickSlot = viewModel.activeQuickSlot.value.coerceIn(1, 11)
                if (viewModel.getQuickSaveFile(rom, quickSlot).isFile) {
                    performQuickLoad(quickSlot)
                }
            }
            StormSaturnForegroundService.start(this@EmulatorActivity, rom.config.customName ?: rom.name)
            sessionStartMs = System.currentTimeMillis()
            startEmulationLoop()
            startPeriodicAutoSaveLoop(rom)

            if (effectiveConfig.showBootScreen) {
                showBootScreenState = true
                delay(1200L)
            }
            showBootScreenState = false
        }
    }

    private fun isEffectiveFrameGen(config: EmulatorConfiguration?): Boolean {
        if (config == null || !config.frameGenEnabled) return false
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        val refreshHz = display?.refreshRate ?: 60f
        // 60Hz FIFO FrameGen guard: avoid halving cadence on 60Hz panels
        return refreshHz >= 75f
    }

    private fun configureSurface(config: EmulatorConfiguration) {
        if (useVulkan) {
            binding.surfaceMain.isVisible = true
            binding.glSurfaceMain.isVisible = false
            binding.surfaceMain.setListener(this)
        } else {
            binding.surfaceMain.setListener(null)
            binding.surfaceMain.isVisible = false
            binding.glSurfaceMain.isVisible = true
            if (!glesRendererAttached) {
                glesRendererAttached = true
                binding.glSurfaceMain.setEGLContextClientVersion(3)
                binding.glSurfaceMain.setRenderer(object : GLSurfaceView.Renderer {
                    override fun onSurfaceCreated(gl: GL10?, cfg: EGLConfig?) {
                        glesInitialized = NativeSaturnCore.nativeGlesInit()
                    }

                    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                        if (glesInitialized) NativeSaturnCore.nativeGlesResize(width, height)
                    }

                    override fun onDrawFrame(gl: GL10?) {
                        val h = nativeHandle
                        val liveCfg = activeConfig ?: config
                        if (glesInitialized && h != 0L) {
                            NativeSaturnCore.nativeGlesRender(
                                h,
                                toNativeFilterMode(liveCfg.rendererConfiguration.videoFiltering),
                                liveCfg.aspectRatio.nativeAspectMode,
                            )
                        }
                    }
                })
                binding.glSurfaceMain.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
            if (!activityPaused) {
                binding.glSurfaceMain.onResume()
            }
            computeViewportRect(config)
        }
    }

    private fun computeViewportRect(config: EmulatorConfiguration) {
        binding.root.post {
            if (binding.root.width <= 0 || binding.root.height <= 0) return@post
            val totalW = binding.root.width
            val totalH = binding.root.height
            val currentRootOrientation = if (totalW > totalH) Orientation.LANDSCAPE else Orientation.PORTRAIT
            if (lastInstantiatedLayoutOrientation != null && lastInstantiatedLayoutOrientation != currentRootOrientation) {
                return@post
            }
            val rawBounds = if (config.fillFullscreen) {
                Rect(0, 0, totalW, totalH)
            } else {
                val screenRect = binding.viewLayoutControls.getSaturnScreenRect()
                val validOrientation = screenRect != null &&
                    screenRect.width > 64 && screenRect.height > 64 &&
                    screenRect.x >= 0 && screenRect.y >= 0 &&
                    screenRect.x + screenRect.width <= totalW &&
                    screenRect.y + screenRect.height <= totalH
                if (validOrientation && screenRect != null) {
                    if (totalW > totalH) {
                        val centeredX = ((totalW - screenRect.width) / 2).coerceIn(0, (totalW - screenRect.width).coerceAtLeast(0))
                        val centeredY = ((totalH - screenRect.height) / 2).coerceIn(0, (totalH - screenRect.height).coerceAtLeast(0))
                        Rect(centeredX, centeredY, screenRect.width, screenRect.height)
                    } else {
                        screenRect
                    }
                } else {
                    Rect(0, 0, totalW, totalH)
                }
            }

            val wantWideExpand = totalW > totalH && (
                config.aspectRatio == SaturnAspectRatio.RATIO_16_9 ||
                    config.aspectRatio == SaturnAspectRatio.RATIO_16_10 ||
                    config.aspectRatio == SaturnAspectRatio.STRETCH
                )
            val expandedBounds = if (!config.fillFullscreen && wantWideExpand && rawBounds.height > 0) {
                val targetRatio = config.aspectRatio.ratio ?: (totalW.toFloat() / totalH.toFloat())
                val desiredW = (rawBounds.height * targetRatio + 0.5f).toInt().coerceIn(rawBounds.width, totalW)
                val centerX = rawBounds.x + rawBounds.width / 2
                val nx = (centerX - desiredW / 2).coerceIn(0, (totalW - desiredW).coerceAtLeast(0))
                rawBounds.copy(x = nx, width = desiredW)
            } else {
                rawBounds
            }

            val bx = expandedBounds.x.coerceIn(0, totalW - 1)
            val by = expandedBounds.y.coerceIn(0, totalH - 1)
            val bw = expandedBounds.width.coerceIn(1, totalW - bx)
            val bh = expandedBounds.height.coerceIn(1, totalH - by)

            val (w, h) = when (config.aspectRatio) {
                SaturnAspectRatio.STRETCH -> bw to bh
                SaturnAspectRatio.INTEGER -> {
                    val intScale = min(bw / 320, bh / 240)
                    if (intScale >= 1) {
                        (320 * intScale) to (240 * intScale)
                    } else {
                        fitAspectInside(bw, bh, 4f / 3f)
                    }
                }
                else -> {
                    val targetAspect = config.aspectRatio.ratio ?: (bw.toFloat() / bh.toFloat())
                    fitAspectInside(bw, bh, targetAspect)
                }
            }
            val zoomScale = config.screenZoomPercent.coerceIn(50, 150) / 100f
            val widthScale = config.screenWidthPercent.coerceIn(70, 130) / 100f
            val heightScale = config.screenHeightPercent.coerceIn(70, 130) / 100f
            val finalW = (w * zoomScale * widthScale + 0.5f).toInt().coerceIn(64, totalW)
            val finalH = (h * zoomScale * heightScale + 0.5f).toInt().coerceIn(64, totalH)
            val baseX = bx + (bw - finalW) / 2
            val baseY = by + (bh - finalH) / 2
            val shiftX = ((config.screenOffsetXPercent.coerceIn(-25, 25) / 100f) * totalW).toInt()
            val shiftY = ((config.screenOffsetYPercent.coerceIn(-25, 25) / 100f) * totalH).toInt()
            val x = (baseX + shiftX).coerceIn(0, (totalW - finalW).coerceAtLeast(0))
            val y = (baseY + shiftY).coerceIn(0, (totalH - finalH).coerceAtLeast(0))
            val rect = Rect(x, y, finalW, finalH)
            saturnViewportRect = rect
            currentScreenBounds = rect
            binding.viewLayoutControls.updateComponentRect(LayoutComponent.SATURN_SCREEN, rect)
            runCatching {
                if (NativeCoreLoader.load()) {
                    NativeSaturnCore.nativeSetViewportRect(rect.x, rect.y, rect.width, rect.height, totalW, totalH)
                }
            }
            translatorManager?.updateScreenRect(rect, totalW, totalH)
            if (!useVulkan && glesInitialized) {
                binding.glSurfaceMain.requestRender()
            }
        }
    }

    private fun applySkin3DTouchAlignmentIfActive(isLandscape: Boolean) {
        val sp = PreferenceManager.getDefaultSharedPreferences(this)
        val autoOrient = sp.getBoolean("auto_skin_bezel_orientation", false)
        val skinEnabledPref = sp.getBoolean("console_skin_enabled", false)
        val bezelEnabledPref = sp.getBoolean(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED, false)
        val use3dSkin = if (autoOrient) !isLandscape else (!bezelEnabledPref && skinEnabledPref)

        val isCustomLayout = activeLayoutIdState != com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.DEFAULT_ID &&
            activeLayoutIdState != com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.EVEN_LANDSCAPE_ID &&
            activeLayoutIdState != com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.UNEVEN_LANDSCAPE_ID &&
            activeLayoutIdState != com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.EVEN_PORTRAIT_ID &&
            activeLayoutIdState != com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.PROPORTIONAL_LANDSCAPE_ID &&
            activeLayoutIdState != com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.FULLSCREEN_LANDSCAPE_ID

        if (!use3dSkin || isCustomLayout) {
            composeSkinTouchIdState = null
            binding.viewLayoutControls.applySkin3DTouchAlignment(null, isLandscape, enabled = false)
            return
        }

        val skinThemeKey = sp.getString("console_skin_theme", "aurora_auto_theme") ?: "aurora_auto_theme"
        val rawTheme = com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinTheme.fromKey(skinThemeKey)
        val theme = if (autoOrient && rawTheme == com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinTheme.NONE) {
            com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinTheme.AURORA_AUTO_THEME
        } else {
            rawTheme
        }
        val styleKey = com.stormsaturn.emulator.ui.emulator.skin.Skin3DRepository.resolveStyleForTheme(theme)
        if (styleKey == null) {
            composeSkinTouchIdState = null
            binding.viewLayoutControls.applySkin3DTouchAlignment(null, isLandscape, enabled = false)
            return
        }
        val sys = activeRom?.let { resolveActiveSystem(it) } ?: SaturnConsoleSystem.SEGA_SATURN
        val platKey = com.stormsaturn.emulator.ui.emulator.skin.Skin3DRepository.platformKey(sys)
        composeSkinTouchIdState = "${platKey}__${styleKey}"
        binding.viewLayoutControls.applySkin3DTouchAlignment(
            skinAssetPathOrId = "${platKey}__${styleKey}",
            isLandscape = isLandscape,
            enabled = true,
        )
    }

    private fun fitAspectInside(bw: Int, bh: Int, targetAspect: Float): Pair<Int, Int> {
        val boxAspect = bw.toFloat() / bh.toFloat()
        return if (boxAspect > targetAspect) {
            val h = bh
            val w = (h * targetAspect + 0.5f).toInt().coerceIn(1, bw)
            w to h
        } else {
            val w = bw
            val h = (w / targetAspect + 0.5f).toInt().coerceIn(1, bh)
            w to h
        }
    }

    private fun processPendingVulkanSurfaceLifecycle() {
        if (pendingVkDestroy.getAndSet(false)) {
            synchronized(renderSurfaceLock) {
                if (vulkanInitialized) {
                    vulkanInitialized = false
                    NativeSaturnCore.nativeVkDestroy()
                }
            }
            vkDestroySignal.getAndSet(null)?.countDown()
        }

        if (useVulkan && !activityPaused && running.get()) {
            val pendingInit = pendingVkInitSurface.getAndSet(null)
            if (pendingInit != null) {
                val (surface, _, _) = pendingInit
                if (surface.isValid) {
                    val customDriverPath = resolveEffectiveCustomVulkanDriverPath()
                    val tmpDir = File(cacheDir, "adrenotools/tmp").apply { mkdirs() }.absolutePath
                    var ok = false
                    synchronized(renderSurfaceLock) {
                        if (vulkanInitialized) {
                            NativeSaturnCore.nativeVkDestroy()
                            vulkanInitialized = false
                        }
                        ok = NativeSaturnCore.nativeVkInit(
                            surface,
                            customDriverPath,
                            applicationInfo.nativeLibraryDir,
                            tmpDir,
                        )
                        vulkanInitialized = ok
                        if (ok) {
                            vkConsecutiveRenderFails = 0
                            val vp = saturnViewportRect
                            val rootW = binding.root.width
                            val rootH = binding.root.height
                            if (vp != null && rootW > 0 && rootH > 0) {
                                runCatching {
                                    NativeSaturnCore.nativeSetViewportRect(vp.x, vp.y, vp.width, vp.height, rootW, rootH)
                                }
                            }
                        }
                    }
                    if (!ok && running.get()) {
                        useVulkan = false
                        runOnUiThread {
                            activeConfig?.let { configureSurface(it) }
                        }
                    }
                }
            }
        }

        val resize = pendingVkResize.getAndSet(null)
        if (resize != null && useVulkan && vulkanInitialized) {
            synchronized(renderSurfaceLock) {
                if (vulkanInitialized) {
                    NativeSaturnCore.nativeVkResize(resize.first, resize.second)
                }
            }
        }
    }

    private fun openSubOverlayFromPause(showAction: () -> Unit) {
        if (pauseMenuVisible) {
            reopenPauseAfterSubOverlay = true
            pauseMenuVisible = false
        }
        showAction()
    }

    private fun closeSubOverlayAndMaybeReopenPause(hideAction: () -> Unit) {
        hideAction()
        if (reopenPauseAfterSubOverlay) {
            reopenPauseAfterSubOverlay = false
            pauseMenuVisible = true
        }
    }

    private fun applyFastForwardAndAudioState(handle: Long, ffActive: Boolean) {
        val ffMult = activeConfig?.fastForwardSpeedMultiplier ?: settingsRepository.getFastForwardSpeedMultiplier()
        val effectiveMult = if (ffActive) {
            if (ffMult <= 0f) 16.0f else ffMult.coerceIn(0.25f, 16f)
        } else {
            1.0f
        }
        NativeSaturnCore.nativeSetFastForward(handle, effectiveMult)
        val muteOnFf = ffActive && settingsRepository.isMuteOnFastForwardEnabled()
        NativeSaturnCore.nativeAudioPause(pauseMenuVisible || viewModel.isPaused.value || !soundEnabledState || muteOnFf)
    }

    private fun startPeriodicAutoSaveLoop(rom: Rom) {
        periodicAutoSaveJob?.cancel()
        val intervalMinutes = settingsRepository.getPeriodicAutoSaveIntervalMinutes().coerceAtLeast(0)
        if (intervalMinutes <= 0) return
        val intervalMs = intervalMinutes * 60_000L
        periodicAutoSaveJob = lifecycleScope.launch(Dispatchers.IO) {
            while (running.get()) {
                delay(intervalMs)
                if (!running.get() || isDestroying) break
                if (activityPaused || viewModel.isPaused.value || viewModel.hardcoreActive.value) continue
                val h = nativeHandle
                if (h == 0L) continue
                val slot = viewModel.activeQuickSlot.value.coerceIn(1, 11)
                val stateFile = viewModel.getQuickSaveFile(rom, slot)
                val rc = runCatching { NativeSaturnCore.nativeSaveStateFile(h, stateFile.absolutePath) }.getOrDefault(-1)
                if (rc == 0) {
                    runCatching { captureScreenshotTo(h, viewModel.getQuickSaveThumbFile(rom, slot)) }
                }
            }
        }
    }

    private fun toggleAnalogPadMode() {
        val romNow = activeRom
        val isStv = romNow?.let { resolveActiveSystem(it) } == SaturnConsoleSystem.SEGA_STV
        val sp = PreferenceManager.getDefaultSharedPreferences(this)
        val currentMode = LeftControlMode.normalize(
            LeftControlMode.fromPrefValue(sp.getInt(LeftControlMode.PREF_KEY, 0)),
            isArcadeSystem = isStv,
        )
        val nextMode = LeftControlMode.cycleNext(currentMode, isArcadeSystem = isStv)
        val nextStyle = DpadStyle.fromLeftControlMode(nextMode, isStv)
        DpadStyle.write(sp, nextStyle, isArcadeSystem = isStv)
        composeDpadStyleState = nextStyle
        binding.viewLayoutControls.setLeftControlMode(nextMode.prefValue)
        val bannerRes = when {
            isStv && nextMode == LeftControlMode.FLOATING_STICK -> R.string.saturn_left_mode_floating_arcade
            isStv -> R.string.saturn_left_mode_arcade_lever
            nextMode == LeftControlMode.VIRTUAL_STICK -> R.string.saturn_left_mode_stick
            nextMode == LeftControlMode.FLOATING_STICK -> R.string.saturn_left_mode_floating
            else -> R.string.saturn_left_mode_dpad
        }
        showBanner(getString(bannerRes))
    }

    private fun toggleOrientationLock() {
        val curLock = AppThemeManager.getOrientationLock(this)
        val isPortraitNow = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val nextLock = when (curLock) {
            AppThemeManager.ORIENTATION_AUTO ->
                if (isPortraitNow) AppThemeManager.ORIENTATION_PORTRAIT else AppThemeManager.ORIENTATION_LANDSCAPE
            AppThemeManager.ORIENTATION_PORTRAIT -> AppThemeManager.ORIENTATION_LANDSCAPE
            else -> AppThemeManager.ORIENTATION_AUTO
        }
        PreferenceManager.getDefaultSharedPreferences(this)
            .edit()
            .putString(AppThemeManager.PREF_SCREEN_ORIENTATION_LOCK, nextLock)
            .apply()
        AppThemeManager.applyOrientationLock(this)
        binding.viewLayoutControls.setRotationLockedActive(nextLock != AppThemeManager.ORIENTATION_AUTO)
        val label = when (nextLock) {
            AppThemeManager.ORIENTATION_PORTRAIT -> getString(R.string.saturn_orientation_portrait)
            AppThemeManager.ORIENTATION_LANDSCAPE -> getString(R.string.saturn_orientation_landscape)
            else -> getString(R.string.saturn_orientation_auto)
        }
        showBanner(getString(R.string.saturn_rotation_locked_fmt, label))
    }

    private fun cycleScreenLayout() {
        val list = availableLayoutsState
        if (list.isEmpty()) return
        val curIdx = list.indexOfFirst { it.id == activeLayoutIdState }
        val next = list[(curIdx + 1) % list.size]
        val nextId = next.id ?: return
        activeLayoutIdState = nextId
        settingsRepository.setSelectedLayoutId(nextId)
        val name = next.name?.takeIf { it.isNotBlank() } ?: getString(R.string.input_cycle_layout)
        showBanner(name)
    }

    private fun toggleSlowMotion() {
        if (!slowMotionActive && viewModel.hardcoreActive.value) {
            showBanner(getString(R.string.saturn_load_blocked_hardcore))
            return
        }
        slowMotionActive = !slowMotionActive
        if (slowMotionActive && viewModel.fastForwardActive.value) {
            viewModel.toggleFastForward(nativeHandle)
            binding.viewLayoutControls.setFastForwardActive(false)
        }
        val h = nativeHandle
        if (h != 0L) {
            applyFastForwardAndAudioState(h, viewModel.fastForwardActive.value)
        }
        val speedPct = (settingsRepository.getSlowMotionSpeed().coerceIn(0.1f, 0.9f) * 100f).toInt()
        val label = getString(R.string.input_slow_motion)
        showBanner(if (slowMotionActive) "$label (${speedPct}%)" else "$label: OFF")
    }

    private fun performFrameAdvance() {
        val h = nativeHandle
        if (h == 0L) return
        if (!viewModel.isPaused.value) {
            pauseMenuVisible = false
            viewModel.setPaused(true)
            NativeSaturnCore.nativeAudioPause(true)
            activeRom?.let { StormSaturnForegroundService.update(this, it.config.customName ?: it.name, true) }
        } else if (pauseMenuVisible) {
            pauseMenuVisible = false
        }
        frameAdvanceRequested.set(true)
        emuThread?.let { LockSupport.unpark(it) }
    }

    private fun toggleHardwareTurbo() {
        hardwareTurboActive = !hardwareTurboActive
        hardwareTurboPulseTick = 0
        val h = nativeHandle
        if (h != 0L && !hardwareTurboActive) {
            pushCombinedNativeKeys(h)
        }
        val label = getString(R.string.input_toggle_hardware_turbo)
        showBanner(if (hardwareTurboActive) "$label: ON" else "$label: OFF")
    }

    private fun pushCombinedNativeKeys(handle: Long, turboPulseOff: Boolean = false) {
        val turboButtonsMask = NativeSaturnCore.KEY_A or
            NativeSaturnCore.KEY_B or
            NativeSaturnCore.KEY_C or
            NativeSaturnCore.KEY_X or
            NativeSaturnCore.KEY_Y or
            NativeSaturnCore.KEY_Z or
            NativeSaturnCore.KEY_L or
            NativeSaturnCore.KEY_R

        var combinedP1 = GamepadPortRouter.combineMasksForPort(
            port = 0,
            activeVirtualPort = 0,
            touchMask = currentKeyMask,
            physicalMaskP1 = physicalKeyMask,
            physicalAxisMaskP1 = physicalAxisKeyMask,
            physicalComboMaskP1 = physicalComboMask,
            physicalMaskP2 = physicalKeyMaskP2,
            physicalAxisMaskP2 = physicalAxisKeyMaskP2,
            physicalComboMaskP2 = physicalComboMaskP2,
        )
        var combinedP2 = GamepadPortRouter.combineMasksForPort(
            port = 1,
            activeVirtualPort = 0,
            touchMask = currentKeyMask,
            physicalMaskP1 = physicalKeyMask,
            physicalAxisMaskP1 = physicalAxisKeyMask,
            physicalComboMaskP1 = physicalComboMask,
            physicalMaskP2 = physicalKeyMaskP2,
            physicalAxisMaskP2 = physicalAxisKeyMaskP2,
            physicalComboMaskP2 = physicalComboMaskP2,
        )
        if (turboPulseOff) {
            combinedP1 = combinedP1 and turboButtonsMask.inv()
            combinedP2 = combinedP2 and turboButtonsMask.inv()
        }
        NativeSaturnCore.nativeSetKeys(handle, 0, combinedP1)
        NativeSaturnCore.nativeSetKeys(handle, 1, combinedP2)
    }

    private fun applyNativeConfiguration(
        handle: Long,
        config: EmulatorConfiguration,
        biosDir: File,
        saveDir: File,
    ) {
        NativeSaturnCore.nativeConfigure(
            handle = handle,
            coreId = config.coreEngine.nativeId,
            resolutionScale = config.rendererConfiguration.resolutionScaling,
            region = config.region.nativeId,
            cartridge = config.cartridge.nativeId,
            padTypeP1 = (settingsRepository.getSaturnPadTypeP2().nativeId shl 8) or (config.padTypeP1.nativeId and 0xFF),
            hleBiosFallback = config.hleBiosFallback,
            deinterlace = config.deinterlace,
            transparentMesh = config.transparentMesh,
            sh2Cache = config.sh2Cache,
            threadedVdp = config.threadedVdp,
            overscanCrop = config.overscanCrop,
            firstScanline = config.overscanCrop.coerceIn(0, 40),
            lastScanline = (239 - config.overscanCrop).coerceIn(200, 239),
            widescreen169 = config.widescreen169,
            frameSkip = config.frameSkip,
            videoFilter = config.rendererConfiguration.videoFiltering.ordinal,
            depth3dMode = config.depth3dMode.nativeId,
            depth3dStrength = config.depth3dStrength,
            masterVolume = if (config.soundEnabled) (config.volume.coerceIn(0, 200) / 100f).coerceIn(0f, 2.0f) else 0f,
            audioInterpMode = config.audioInterpolation.ordinal,
            rewindEnabled = config.rewindEnabled,
            rewindBufferMb = 64,
            coresDir = applicationInfo.nativeLibraryDir,
            systemDir = biosDir.absolutePath,
            saveDir = saveDir.absolutePath,
        )
        NativeSaturnCore.nativeSetAudioStereoPanorama(handle, config.audioStereoPanorama)
    }

    private fun presentActiveFrame(handle: Long, cfg: EmulatorConfiguration?) {
        if (useVulkan) {
            var triggerGlesFallback = false
            synchronized(renderSurfaceLock) {
                if (vulkanInitialized && !activityPaused && !pendingVkDestroy.get()) {
                    val vkOk = NativeSaturnCore.nativeVkRender(
                        handle,
                        toNativeFilterMode(cfg?.rendererConfiguration?.videoFiltering),
                        cfg?.aspectRatio?.nativeAspectMode ?: 0,
                    )
                    if (vkOk) {
                        vkConsecutiveRenderFails = 0
                    } else {
                        vkConsecutiveRenderFails++
                        if (vkConsecutiveRenderFails >= 3) {
                            Log.w("EmulatorActivity", "Vulkan render failed $vkConsecutiveRenderFails times; falling back to OpenGL ES 3.2")
                            vulkanInitialized = false
                            NativeSaturnCore.nativeVkDestroy()
                            triggerGlesFallback = true
                        }
                    }
                }
            }
            if (triggerGlesFallback && running.get()) {
                vkConsecutiveRenderFails = 0
                useVulkan = false
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        activeConfig?.let { configureSurface(it) }
                    }
                }
            }
        } else if (glesInitialized) {
            binding.glSurfaceMain.requestRender()
        }
    }

    private fun paceToDeadline(deadlineNs: Long, periodNs: Long): Long? {
        val nowNs = System.nanoTime()
        val remainingNs = deadlineNs - nowNs
        if (remainingNs > 0L) {
            if (remainingNs > 100_000L) {
                LockSupport.parkNanos(remainingNs - 100_000L)
            }
            while (running.get() && !activityPaused && !pendingVkDestroy.get() &&
                System.nanoTime() < deadlineNs
            ) {
                Thread.onSpinWait()
            }
            return null
        } else if (remainingNs < -periodNs * 4L) {
            return nowNs
        }
        return null
    }

    private fun signalPresentFrame() {
        if (useVulkan) {
            frameReadyToPresent.set(true)
            presentThread?.let { LockSupport.unpark(it) }
        } else if (glesInitialized) {
            binding.glSurfaceMain.requestRender()
        }
    }

    private fun startPresentLoop() {
        if (presentThread?.isAlive == true) return
        presentThread = Thread({
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY) }
            while (running.get()) {
                processPendingVulkanSurfaceLifecycle()
                if (!frameReadyToPresent.getAndSet(false)) {
                    if (running.get() &&
                        !frameReadyToPresent.get() &&
                        !pendingVkDestroy.get() &&
                        pendingVkInitSurface.get() == null &&
                        pendingVkResize.get() == null
                    ) {
                        LockSupport.parkNanos(16_000_000L)
                    }
                    continue
                }
                val h = nativeHandle
                if (h == 0L || activityPaused || !useVulkan) {
                    continue
                }
                presentActiveFrame(h, activeConfig)
            }
            processPendingVulkanSurfaceLifecycle()
        }, "StormSaturnPresentThread").apply { start() }
    }

    private fun startEmulationLoop() {
        if (!running.compareAndSet(false, true)) return
        startPresentLoop()
        emuThread = Thread({
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY) }
            try {
                var nextFrameDeadlineNs = System.nanoTime()
                var targetFps = 59.826f
                var lastFpsSyncMs = 0L
                lastHudSampleNs = System.nanoTime()
                emulatedFramesInWindow.set(0L)
                while (running.get()) {
                    val h = nativeHandle
                    if (h == 0L || viewModel.isPaused.value || activityPaused) {
                        if (!activityPaused && h != 0L && frameAdvanceRequested.compareAndSet(true, false)) {
                            NativeSaturnCore.nativeRunFrame(h)
                            emulatedFramesInWindow.incrementAndGet()
                            signalPresentFrame()
                        } else {
                            LockSupport.parkNanos(16_000_000L)
                        }
                        nextFrameDeadlineNs = System.nanoTime()
                        continue
                    }

                    val cfg = activeConfig
                    val ffActive = viewModel.fastForwardActive.value
                    val basePeriodNs = (1_000_000_000.0 / targetFps.toDouble()).toLong()
                    val rewindAction = rewindHoldDriver.stepFrame(
                        hardcoreMode = viewModel.hardcoreActive.value,
                        availableRewindFrames = { NativeSaturnCore.nativeRewindAvailableFrames(h) },
                        onRewindActiveChanged = { active ->
                            NativeSaturnCore.nativeSetRewindActive(h, active)
                            runOnUiThread { binding.viewLayoutControls.setRewindActive(active) }
                            if (!active) {
                                val muteFf = viewModel.fastForwardActive.value && settingsRepository.isMuteOnFastForwardEnabled()
                                NativeSaturnCore.nativeAudioPause(pauseMenuVisible || viewModel.isPaused.value || !soundEnabledState || muteFf || slowMotionActive)
                            }
                        },
                        onRewindStep = {
                            val rc = NativeSaturnCore.nativeRewindStep(h)
                            if (rc == 0) {
                                signalPresentFrame()
                                true
                            } else {
                                false
                            }
                        },
                        speedMultiplier = rewindSpeedMultiplierState,
                    )
                    if (rewindAction == com.stormsaturn.emulator.ui.emulator.input.RewindHoldDriver.FrameAction.STEP_REWIND) {
                        nextFrameDeadlineNs += basePeriodNs
                        paceToDeadline(nextFrameDeadlineNs, basePeriodNs)?.let { nextFrameDeadlineNs = it }
                        continue
                    }
                    if (rewindAction == com.stormsaturn.emulator.ui.emulator.input.RewindHoldDriver.FrameAction.HOLD_WAIT_EMPTY) {
                        LockSupport.parkNanos(16_000_000L)
                        nextFrameDeadlineNs = System.nanoTime()
                        continue
                    }

                    val periodNs = if (!ffActive && slowMotionActive && !viewModel.hardcoreActive.value) {
                        val slowSpeed = settingsRepository.getSlowMotionSpeed().coerceIn(0.1f, 0.9f).toDouble()
                        (basePeriodNs.toDouble() / slowSpeed).toLong()
                    } else {
                        basePeriodNs
                    }

                    if (hardwareTurboActive) {
                        hardwareTurboPulseTick = (hardwareTurboPulseTick + 1) and 3
                        pushCombinedNativeKeys(h, turboPulseOff = (hardwareTurboPulseTick >= 2))
                    }

                    if (!ffActive) {
                        NativeSaturnCore.nativeRunFrame(h)
                        emulatedFramesInWindow.incrementAndGet()
                        signalPresentFrame()
                    } else {
                        val ffMult = cfg?.fastForwardSpeedMultiplier ?: settingsRepository.getFastForwardSpeedMultiplier()
                        if (ffMult <= 0f) {
                            val lastPresentNs = System.nanoTime()
                            var subFrames = 0
                            while (running.get() && !viewModel.isPaused.value && !activityPaused &&
                                viewModel.fastForwardActive.value && subFrames < 8
                            ) {
                                NativeSaturnCore.nativeRunFrames(h, 2, 1)
                                subFrames += 2
                                emulatedFramesInWindow.addAndGet(2L)
                                if (System.nanoTime() - lastPresentNs >= 12_000_000L) break
                                Thread.yield()
                            }
                            signalPresentFrame()
                            LockSupport.parkNanos(500_000L)
                            nextFrameDeadlineNs = System.nanoTime()
                        } else if (ffMult < 0.98f) {
                            val slowMult = ffMult.coerceIn(0.25f, 0.98f)
                            NativeSaturnCore.nativeRunFrame(h)
                            emulatedFramesInWindow.incrementAndGet()
                            signalPresentFrame()
                            nextFrameDeadlineNs += (periodNs.toDouble() / slowMult.toDouble()).toLong()
                            val resetNs = paceToDeadline(nextFrameDeadlineNs, periodNs)
                            if (resetNs != null) {
                                nextFrameDeadlineNs = resetNs
                            }
                        } else if (ffMult <= 1.05f) {
                            NativeSaturnCore.nativeRunFrame(h)
                            emulatedFramesInWindow.incrementAndGet()
                            signalPresentFrame()
                            nextFrameDeadlineNs += periodNs
                            val resetNs = paceToDeadline(nextFrameDeadlineNs, periodNs)
                            if (resetNs != null) {
                                nextFrameDeadlineNs = resetNs
                            }
                        } else {
                            val cappedMult = ffMult.coerceIn(1.25f, 8f)
                            val batch = kotlin.math.ceil(cappedMult.toDouble()).toInt().coerceIn(2, 6)
                            NativeSaturnCore.nativeRunFrames(h, batch, 1)
                            emulatedFramesInWindow.addAndGet(batch.toLong())
                            signalPresentFrame()
                            nextFrameDeadlineNs += (periodNs.toDouble() * batch.toDouble() / cappedMult.toDouble()).toLong()
                            val resetNs = paceToDeadline(nextFrameDeadlineNs, periodNs)
                            if (resetNs != null) {
                                nextFrameDeadlineNs = resetNs
                                LockSupport.parkNanos(500_000L)
                            }
                        }
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastHudUpdateMs >= 500L) {
                        if (soundEnabledState && !viewModel.isPaused.value) {
                            NativeSaturnCore.nativeAudioCheckHealth()
                        }
                        val nowNs = System.nanoTime()
                        val elapsedNs = (nowNs - lastHudSampleNs).coerceAtLeast(1_000_000L)
                        val framesDone = emulatedFramesInWindow.getAndSet(0L)
                        if (lastHudSampleNs != 0L) {
                            measuredEmulatedFps = (framesDone.toDouble() * 1_000_000_000.0 / elapsedNs.toDouble()).toFloat()
                        }
                        lastHudSampleNs = nowNs
                        lastHudUpdateMs = now
                        binding.root.post {
                            if (!isFinishing && !isDestroyed && nativeHandle == h && h != 0L) {
                                updateHudMetrics(h)
                            }
                        }
                    }
                    if (now - lastFpsSyncMs >= 1000L) {
                        lastFpsSyncMs = now
                        val fps = runCatching { NativeSaturnCore.nativeGetVideoFps(h) }.getOrDefault(0f)
                        if (fps in 45f..65f) {
                            targetFps = fps
                        }
                    }

                    if (!ffActive) {
                        nextFrameDeadlineNs += periodNs
                        paceToDeadline(nextFrameDeadlineNs, periodNs)?.let { nextFrameDeadlineNs = it }
                    }
                }
            } finally {
                if (isDestroying && !running.get()) {
                    releaseNativeResourcesIfNeeded()
                }
            }
        }, "StormSaturnEmuThread").apply { start() }
    }

    private fun parseResolutionHudPosition(raw: String?): FpsCounterPosition = when (raw?.trim()?.lowercase()) {
        "top_left" -> FpsCounterPosition.TOP_LEFT
        "top_right" -> FpsCounterPosition.TOP_RIGHT
        "bottom_left" -> FpsCounterPosition.BOTTOM_LEFT
        "bottom_right" -> FpsCounterPosition.BOTTOM_RIGHT
        else -> FpsCounterPosition.HIDDEN
    }

    private fun applyHudPosition() {
        val fpsPos = settingsRepository.getFpsCounterPosition()
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val rawResPref = prefs.getString("resolution_hud_position", null)
        // Separate Resolution HUD setting with clean fallback avoids overlap if FPS is active
        val resPos = if (rawResPref != null) {
            parseResolutionHudPosition(rawResPref)
        } else {
            FpsCounterPosition.HIDDEN
        }
        val effectiveResPos = if (resPos != FpsCounterPosition.HIDDEN && resPos == fpsPos) {
            if (fpsPos == FpsCounterPosition.TOP_LEFT) FpsCounterPosition.TOP_RIGHT else FpsCounterPosition.TOP_LEFT
        } else {
            resPos
        }

        val showFps = fpsPos != FpsCounterPosition.HIDDEN
        val showRes = effectiveResPos != FpsCounterPosition.HIDDEN
        binding.textFps.isVisible = showFps
        binding.textResolution.isVisible = showRes
        if (!showFps && !showRes) return

        val container = binding.layoutHudContainer
        val cs = ConstraintSet()
        cs.clone(container)
        val fpsId = R.id.textFps
        val resId = R.id.textResolution
        listOf(fpsId, resId).forEach { id ->
            cs.clear(id, ConstraintSet.TOP)
            cs.clear(id, ConstraintSet.BOTTOM)
            cs.clear(id, ConstraintSet.START)
            cs.clear(id, ConstraintSet.END)
        }
        val m = (10 * resources.displayMetrics.density).toInt()
        fun connectBadge(viewId: Int, pos: FpsCounterPosition) {
            when (pos) {
                FpsCounterPosition.TOP_LEFT -> {
                    cs.connect(viewId, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP, m)
                    cs.connect(viewId, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START, m)
                }
                FpsCounterPosition.TOP_CENTER -> {
                    cs.connect(viewId, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP, m)
                    cs.connect(viewId, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START, m)
                    cs.connect(viewId, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, m)
                }
                FpsCounterPosition.TOP_RIGHT -> {
                    cs.connect(viewId, ConstraintSet.TOP, ConstraintSet.PARENT_ID, ConstraintSet.TOP, m)
                    cs.connect(viewId, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, m)
                }
                FpsCounterPosition.BOTTOM_LEFT -> {
                    cs.connect(viewId, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, m)
                    cs.connect(viewId, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START, m)
                }
                FpsCounterPosition.BOTTOM_CENTER -> {
                    cs.connect(viewId, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, m)
                    cs.connect(viewId, ConstraintSet.START, ConstraintSet.PARENT_ID, ConstraintSet.START, m)
                    cs.connect(viewId, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, m)
                }
                FpsCounterPosition.BOTTOM_RIGHT -> {
                    cs.connect(viewId, ConstraintSet.BOTTOM, ConstraintSet.PARENT_ID, ConstraintSet.BOTTOM, m)
                    cs.connect(viewId, ConstraintSet.END, ConstraintSet.PARENT_ID, ConstraintSet.END, m)
                }
                FpsCounterPosition.HIDDEN -> Unit
            }
        }
        if (showFps) connectBadge(fpsId, fpsPos)
        if (showRes) connectBadge(resId, effectiveResPos)
        cs.applyTo(container)
    }

    private fun resolveEffectiveCustomVulkanDriverPath(): String {
        val rawDriverCfg = settingsRepository.getVulkanDriverConfigurationForRom(
            nativeLibraryDir = applicationInfo.nativeLibraryDir,
            customDriverName = activeRom?.config?.customVulkanDriverName,
        )
        val driverCfg = AdrenoVulkanDriverManager(this, settingsRepository).resolveSafeDriverConfiguration(rawDriverCfg)
        if (driverCfg.mode == VulkanDriverMode.CUSTOM &&
            !driverCfg.customDriverDir.isNullOrBlank() &&
            !driverCfg.customDriverName.isNullOrBlank()
        ) {
            val soFile = File(driverCfg.customDriverDir, driverCfg.customDriverName)
            if (soFile.isFile) return soFile.absolutePath
        }
        return ""
    }

    private fun applyExtendedNativeCompilerAndConsole(
        handle: Long,
        rom: Rom,
        config: EmulatorConfiguration,
    ) {
        val overrideModel = rom.config.consoleModel ?: SaturnConsoleSystem.fromPreference(settingsRepository.getConsoleModel())
        val pathHint = listOfNotNull(
            android.net.Uri.decode(rom.uri.toString()),
            rom.parentTreeUri?.let { android.net.Uri.decode(it.toString()) },
        ).joinToString(" ")
        val resolvedConsole = SaturnConsoleSystem.detectForMetadata(
            fileName = rom.fileName,
            romName = rom.name,
            developerName = rom.developerName,
            productId = rom.productId,
            format = if (rom.fileName.endsWith(".zip", ignoreCase = true)) "STV" else rom.format,
            overrideModel = overrideModel,
            pathHint = pathHint,
        )
        runCatching {
            NativeSaturnCore.nativeSetConsoleModel(handle, resolvedConsole.toNativeConsoleModel())
        }
        val execProfileInt = when (settingsRepository.getExecProfile().trim().lowercase(Locale.ROOT)) {
            "hw_upscale" -> NativeSaturnCore.EXEC_PERFORMANCE_HW
            "max_accuracy" -> NativeSaturnCore.EXEC_ACCURACY_SW_JIT
            "storm_threaded", "ymir_threaded" -> NativeSaturnCore.EXEC_STORM_THREADED
            else -> NativeSaturnCore.EXEC_AUTO_HYBRID
        }
        val compilerModeInt = when (settingsRepository.getStormCompilerMode().trim().lowercase(Locale.ROOT)) {
            "0", "compatibility", "safe" -> NativeSaturnCore.COMPILER_COMPATIBILITY
            "1", "balanced" -> NativeSaturnCore.COMPILER_BALANCED
            "2", "performance", "turbo" -> NativeSaturnCore.COMPILER_PERFORMANCE
            "3", "ultra", "extreme" -> NativeSaturnCore.COMPILER_ULTRA
            "auto" -> NativeSaturnCore.COMPILER_AUTO
            else -> if (config.stormCompilerEnabled) NativeSaturnCore.COMPILER_AUTO else NativeSaturnCore.COMPILER_COMPATIBILITY
        }
        runCatching {
            NativeSaturnCore.nativeSetCompilerConfig(
                handle = handle,
                compilerMode = compilerModeInt,
                cacheMb = settingsRepository.getStormJitCacheMb(),
                sh2OverclockPct = config.sh2OverclockPct,
                threadedVdp = config.threadedVdp,
                threadedScsp = settingsRepository.isThreadedScspEnabled(),
                rbgCompute = settingsRepository.isRbgComputeEnabled(),
                fastCd = settingsRepository.isFastCdEnabled(),
                execProfile = execProfileInt,
            )
        }
    }

    private fun updateHudMetrics(handle: Long) {
        val showFps = binding.textFps.isVisible
        val showRes = binding.textResolution.isVisible
        if (!showFps && !showRes) return
        val w = runCatching { NativeSaturnCore.nativeGetVideoWidth(handle) }.getOrDefault(0).coerceAtLeast(1)
        val h = runCatching { NativeSaturnCore.nativeGetVideoHeight(handle) }.getOrDefault(0).coerceAtLeast(1)
        val coreFps = runCatching { NativeSaturnCore.nativeGetVideoFps(handle) }.getOrDefault(59.826f).coerceAtLeast(1f)
        val fps = if (measuredEmulatedFps > 0.1f) measuredEmulatedFps else coreFps
        if (showFps) {
            val frameMs = if (fps > 0.1f) 1000f / fps else 0f
            val speedPct = ((fps / coreFps) * 100f + 0.5f).toInt().coerceAtLeast(0)
            binding.textFps.text = String.format(Locale.US, "%.1f FPS (%d%%) | %.1f ms", fps, speedPct, frameMs)
        }
        if (showRes) {
            val backend = if (useVulkan) "Vulkan" else "GLES"
            val cfg = activeConfig
            val scale = cfg?.rendererConfiguration?.resolutionScaling ?: 1
            val telemetry = runCatching { NativeSaturnCore.nativeGetCompilerTelemetry(handle) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            val compilerTag = telemetry ?: if (cfg?.stormCompilerEnabled != false) {
                val oc = cfg?.sh2OverclockPct ?: 100
                "STORM COMPILER ${oc}%"
            } else {
                "INT"
            }
            binding.textResolution.text = "$backend | ${w}x$h (${scale}x) | $compilerTag"
        }
    }

    private fun refreshRuntimeConfigurationAfterChildReturn() {
        val currentRom = activeRom ?: return
        lifecycleScope.launch {
            val rom = viewModel.resolveRomByUri(currentRom.uri) ?: currentRom
            activeRom = rom
            reloadControllerConfiguration()
            reloadControllerConfigurationP2()
            val updated = viewModel.loadConfigForRom(rom)
            activeConfig = updated
            padTypeP1State = updated.padTypeP1
            fastForwardMultiplierState = updated.fastForwardSpeedMultiplier
            rewindSpeedMultiplierState = updated.rewindSpeedMultiplier
            soundEnabledState = updated.soundEnabled
            computeViewportRect(updated)
            applyHudPosition()
            val h = nativeHandle
            if (h != 0L) {
                val desiredLatency = toNativeAudioLatency(settingsRepository.getAudioLatency())
                if (updated.soundEnabled && (!audioStarted || desiredLatency != lastAudioLatencyMode)) {
                    lastAudioLatencyMode = desiredLatency
                    audioStarted = withContext(Dispatchers.IO) {
                        NativeSaturnCore.nativeAudioStartWithLatency(h, desiredLatency)
                    }
                }
                applyFastForwardAndAudioState(h, viewModel.fastForwardActive.value)
                val rootDir = StormSaturnApplication.resolveSaturnRootDir(this@EmulatorActivity)
                val biosDir = withContext(Dispatchers.IO) {
                    SaturnBiosDirectoryResolver.resolveReadableBiosDir(this@EmulatorActivity, settingsRepository)
                }
                val saveDir = activeSaveSession?.nativeSaveDir ?: File(rootDir, "saves").apply { mkdirs() }
                applyNativeConfiguration(h, updated, biosDir, saveDir)
                NativeSaturnCore.nativeSetCompilerOptions(
                    handle = h,
                    enabled = updated.stormCompilerEnabled,
                    perfMode = updated.performanceMode,
                    sh2OverclockPct = updated.sh2OverclockPct,
                )
                applyExtendedNativeCompilerAndConsole(h, rom, updated)
                val preset = updated.rendererConfiguration.retroArchShader.presetPath
                val resolvedShader = if (!preset.isNullOrBlank()) {
                    com.stormsaturn.emulator.ui.settings.RetroArchShaderDialogs
                        .resolvePresetFilePath(this@EmulatorActivity, preset)
                        ?: File(File(rootDir, "shaders/retroarch-shaders"), preset).takeIf { it.isFile }?.absolutePath
                } else {
                    ""
                }
                NativeSaturnCore.nativeSetRetroArchShader(resolvedShader.orEmpty())
                NativeSaturnCore.nativeSetPostProcess(
                    fsrMode = updated.fsrMode,
                    rcasSharpness = updated.fsrQualityMode.effectiveSharpnessFactor(updated.fsrSharpness),
                    fsrQuality = updated.fsrQualityMode.nativeId,
                    frameGenEnabled = isEffectiveFrameGen(updated),
                    frameGenAlpha = 0.5f,
                    depth3dMode = updated.depth3dMode.nativeId,
                    depth3dFactor = updated.depth3dStrength / 100f,
                )
                NativeSaturnCore.nativeSetDepth3dAdvanced(
                    convergence = updated.depth3dConvergence,
                    gyroSensitivity = updated.depth3dGyroSensitivity,
                )
                registerOrUnregisterGyro(updated.depth3dMode)
            }
        }
    }

    private fun toNativeAudioLatency(latency: AudioLatency?): Int = when (latency) {
        AudioLatency.ULTRA_LOW_6MS -> 3
        AudioLatency.SUPER_LOW_12MS -> 4
        AudioLatency.LOW -> 0
        AudioLatency.HIGH -> 2
        AudioLatency.MEDIUM, null -> 1
    }

    private fun toNativeFilterMode(filtering: VideoFiltering?): Int = when (filtering) {
        VideoFiltering.NONE -> 0
        VideoFiltering.LCD, VideoFiltering.SCANLINES -> 2
        VideoFiltering.XBR2, VideoFiltering.HQ2X, VideoFiltering.HQ4X, VideoFiltering.QUILEZ, VideoFiltering.SCALE2X -> 4
        VideoFiltering.LINEAR, VideoFiltering.AI_UPSCALE, VideoFiltering.RETROARCH, VideoFiltering.FSR1, VideoFiltering.FSR3, null -> 1
    }

    override fun onVulkanSurfaceReady(surface: Surface, width: Int, height: Int) {
        if (!useVulkan) return
        pendingVkDestroy.set(false)
        pendingVkInitSurface.set(Triple(surface, width.coerceAtLeast(1), height.coerceAtLeast(1)))
        presentThread?.let { LockSupport.unpark(it) }
    }

    override fun onVulkanSurfaceResized(width: Int, height: Int) {
        if (!useVulkan) return
        pendingVkResize.set(width.coerceAtLeast(1) to height.coerceAtLeast(1))
        presentThread?.let { LockSupport.unpark(it) }
    }

    override fun onVulkanSurfaceDestroyed() {
        pendingVkInitSurface.set(null)
        pendingVkResize.set(null)
        frameReadyToPresent.set(false)
        if (!useVulkan) return
        pendingVkDestroy.set(true)
        val thread = presentThread
        if (thread?.isAlive == true && vulkanInitialized) {
            val latch = CountDownLatch(1)
            vkDestroySignal.set(latch)
            LockSupport.unpark(thread)
            runCatching { latch.await(2000L, TimeUnit.MILLISECONDS) }
            vkDestroySignal.compareAndSet(latch, null)
        } else {
            synchronized(renderSurfaceLock) {
                if (vulkanInitialized) {
                    vulkanInitialized = false
                    NativeSaturnCore.nativeVkDestroy()
                }
            }
        }
    }

    private fun registerOrUnregisterGyro(mode: SaturnDepth3dMode) {
        sensorManager?.unregisterListener(this)
        if (mode == SaturnDepth3dMode.GYRO_PARALLAX) {
            gyroSensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        } else {
            NativeSaturnCore.nativeSetGyroTilt(0f, 0f)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || viewModel.depth3dMode.value != SaturnDepth3dMode.GYRO_PARALLAX) return
        val values = event.values
        if (values.size >= 2) {
            val sign = if (settingsRepository.isDepth3dInvertGyroEnabled()) -1f else 1f
            val tiltX = (values[1] * 2.2f * sign).coerceIn(-1f, 1f)
            val tiltY = (values[0] * 2.2f * sign).coerceIn(-1f, 1f)
            NativeSaturnCore.nativeSetGyroTilt(tiltX, tiltY)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit


    private fun setFastForwardDirect(enable: Boolean) {
        if (enable && rewindHoldDriver.isAnyRewindActive()) {
            val h = nativeHandle
            rewindHoldDriver.reset(
                onRewindActiveChanged = { active ->
                    if (h != 0L && !active) NativeSaturnCore.nativeSetRewindActive(h, false)
                },
            )
            rewindTapActive = false
            binding.viewLayoutControls.setRewindActive(false)
        }
        val cur = viewModel.fastForwardActive.value
        if (cur != enable) {
            val next = viewModel.toggleFastForward(nativeHandle)
            binding.viewLayoutControls.setFastForwardActive(next)
        }
    }

    private fun setRewindFromTouch(active: Boolean) {
        val h = nativeHandle
        if (active) {
            if (viewModel.hardcoreActive.value) {
                rewindHoldDriver.setToggleActive(false)
                binding.viewLayoutControls.setRewindActive(false)
                showBanner(getString(R.string.saturn_rewind_blocked_hardcore))
                return
            }
            if (h == 0L || NativeSaturnCore.nativeRewindAvailableFrames(h) <= 0) {
                rewindHoldDriver.setToggleActive(false)
                binding.viewLayoutControls.setRewindActive(false)
                showBanner(getString(R.string.saturn_rewind_empty))
                return
            }
            if (viewModel.fastForwardActive.value) {
                setFastForwardDirect(false)
            }
            rewindResumeHandler.removeCallbacks(rewindResumeRunnable)
            rewindTapActive = false
            rewindHoldDriver.setToggleActive(true)
            binding.viewLayoutControls.setRewindActive(true)
            NativeSaturnCore.nativeSetRewindActive(h, true)
        } else {
            rewindHoldDriver.setToggleActive(false)
            if (!rewindHoldDriver.isHoldActive()) {
                rewindTapActive = false
                binding.viewLayoutControls.setRewindActive(false)
                if (h != 0L) NativeSaturnCore.nativeSetRewindActive(h, false)
                val muteFf = viewModel.fastForwardActive.value && settingsRepository.isMuteOnFastForwardEnabled()
                NativeSaturnCore.nativeAudioPause(pauseMenuVisible || viewModel.isPaused.value || !soundEnabledState || muteFf || slowMotionActive)
            }
        }
    }

    private fun handlePhysicalFrontendInput(input: Input, pressed: Boolean, repeatCount: Int) {
        handlePhysicalFrontendInput(input, pressed, repeatCount, port = 0)
    }

    private fun handlePhysicalFrontendInput(input: Input, pressed: Boolean, repeatCount: Int, port: Int) {
        when (input) {
            Input.PAUSE -> if (pressed && repeatCount == 0) togglePauseMenu()
            Input.FAST_FORWARD -> {
                if (fastForwardMode == FastForwardMode.HOLD) {
                    ffHeldKeyActive = pressed
                    setFastForwardDirect(pressed)
                } else if (pressed && repeatCount == 0) {
                    val next = viewModel.toggleFastForward(nativeHandle)
                    binding.viewLayoutControls.setFastForwardActive(next)
                    showBanner(getString(if (next) R.string.saturn_fast_forward_on else R.string.saturn_fast_forward_off))
                }
            }
            Input.HOLD_FAST_FORWARD -> {
                ffHeldKeyActive = pressed
                setFastForwardDirect(pressed)
            }
            Input.TOGGLE_SOFT_INPUT -> if (pressed && repeatCount == 0) {
                val sp = PreferenceManager.getDefaultSharedPreferences(this)
                val nextDisable = !sp.getBoolean("input_disable_touch_controls", false)
                sp.edit().putBoolean("input_disable_touch_controls", nextDisable).apply()
            }
            Input.CYCLE_LAYOUT -> if (pressed && repeatCount == 0) cycleScreenLayout()
            Input.QUICK_SAVE -> if (pressed && repeatCount == 0) performQuickSave(viewModel.activeQuickSlot.value)
            Input.QUICK_LOAD -> if (pressed && repeatCount == 0) performQuickLoad(viewModel.activeQuickSlot.value)
            Input.REWIND -> {
                val h = nativeHandle
                if (pressed) {
                    if (viewModel.hardcoreActive.value) {
                        rewindHoldDriver.setHoldActive(false)
                        binding.viewLayoutControls.setRewindActive(false)
                        if (repeatCount == 0) showBanner(getString(R.string.saturn_rewind_blocked_hardcore))
                    } else {
                        if (viewModel.fastForwardActive.value) {
                            setFastForwardDirect(false)
                        }
                        rewindHoldDriver.setHoldActive(true)
                        binding.viewLayoutControls.setRewindActive(true)
                        rewindResumeHandler.removeCallbacks(rewindResumeRunnable)
                        if (h != 0L) {
                            NativeSaturnCore.nativeSetRewindActive(h, true)
                            if (repeatCount == 0 && NativeSaturnCore.nativeRewindAvailableFrames(h) <= 0) {
                                showBanner(getString(R.string.saturn_rewind_empty))
                            }
                        }
                    }
                } else {
                    val stillHeld = Input.REWIND in activeAxisInputs ||
                        Input.REWIND in heldDigitalFrontendInputs ||
                        Input.REWIND in activeAxisInputsP2 ||
                        Input.REWIND in heldDigitalFrontendInputsP2
                    if (!stillHeld) {
                        rewindHoldDriver.setHoldActive(false)
                        rewindTapActive = false
                        binding.viewLayoutControls.setRewindActive(false)
                        rewindResumeHandler.removeCallbacks(rewindResumeRunnable)
                        if (h != 0L) NativeSaturnCore.nativeSetRewindActive(h, false)
                        val muteFf = viewModel.fastForwardActive.value && settingsRepository.isMuteOnFastForwardEnabled()
                        NativeSaturnCore.nativeAudioPause(pauseMenuVisible || viewModel.isPaused.value || !soundEnabledState || muteFf || slowMotionActive)
                    }
                }
            }
            Input.TRANSLATE -> if (pressed && repeatCount == 0) {
                triggerScreenTranslation()
                binding.viewLayoutControls.setTranslateActive(translatorActiveState)
            }
            Input.LOCK_ROTATION -> if (pressed && repeatCount == 0) toggleOrientationLock()
            Input.TOGGLE_EXTRA_BUTTONS -> if (pressed && repeatCount == 0) {
                binding.viewLayoutControls.toggleExtraButtons()
            }
            Input.TOGGLE_ANALOG_STICK -> if (pressed && repeatCount == 0) toggleAnalogPadMode()
            Input.SLOW_MOTION -> if (pressed && repeatCount == 0) toggleSlowMotion()
            Input.FRAME_ADVANCE -> if (pressed && repeatCount == 0) performFrameAdvance()
            Input.TAKE_SCREENSHOT -> if (pressed && repeatCount == 0) performTakeScreenshot()
            Input.TOGGLE_HARDWARE_TURBO -> if (pressed && repeatCount == 0) toggleHardwareTurbo()
            Input.RESET -> if (pressed && repeatCount == 0) {
                val h = nativeHandle
                if (h != 0L) NativeSaturnCore.nativeReset(h)
            }
            Input.DISC_SWAP -> if (pressed && repeatCount == 0) {
                setEmulationPaused(true)
                openDiscSwapper()
            }
            Input.COMBO_1 -> {
                val isStv = activeRom?.let { resolveActiveSystem(it) } == SaturnConsoleSystem.SEGA_STV
                val comboMask = if (isStv) {
                    NativeSaturnCore.KEY_TEST
                } else {
                    NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_B or NativeSaturnCore.KEY_C
                }
                if (port == 1) {
                    physicalComboMaskP2 = if (pressed) physicalComboMaskP2 or comboMask else physicalComboMaskP2 and comboMask.inv()
                } else {
                    physicalComboMask = if (pressed) physicalComboMask or comboMask else physicalComboMask and comboMask.inv()
                }
                val h = nativeHandle
                if (h != 0L) pushCombinedNativeKeys(h)
            }
            Input.COMBO_2 -> {
                val comboMask = NativeSaturnCore.KEY_X or NativeSaturnCore.KEY_Y or NativeSaturnCore.KEY_Z
                if (port == 1) {
                    physicalComboMaskP2 = if (pressed) physicalComboMaskP2 or comboMask else physicalComboMaskP2 and comboMask.inv()
                } else {
                    physicalComboMask = if (pressed) physicalComboMask or comboMask else physicalComboMask and comboMask.inv()
                }
                val h = nativeHandle
                if (h != 0L) pushCombinedNativeKeys(h)
            }
            Input.A, Input.B, Input.C, Input.X, Input.Y, Input.Z,
            Input.L, Input.R, Input.START,
            Input.UP, Input.DOWN, Input.LEFT, Input.RIGHT -> Unit
        }
    }

    private fun reloadControllerConfiguration(): ControllerConfiguration {
        val globalCfg = settingsRepository.getControllerConfiguration()
        return (activeRom?.config?.getEffectiveControllerConfiguration(globalCfg) ?: globalCfg).also {
            cachedControllerConfig = it
        }
    }

    private fun reloadControllerConfigurationP2(): ControllerConfiguration {
        return settingsRepository.getControllerConfigurationP2().also {
            cachedControllerConfigP2 = it
        }
    }

    private fun activeControllerConfiguration(): ControllerConfiguration {
        return cachedControllerConfig ?: reloadControllerConfiguration()
    }

    private fun activeControllerConfigurationP2(): ControllerConfiguration {
        return cachedControllerConfigP2 ?: reloadControllerConfigurationP2()
    }

    private fun resolveDevicePort(deviceId: Int): Int {
        val connectedIds = connectedControllerManager.managedControllers.value.map { it.id }
        return GamepadPortRouter.resolvePortForDevice(
            deviceId = deviceId,
            connectedDeviceIds = connectedIds,
            swapPorts = settingsRepository.isPlayerPortsSwapped(),
        )
    }

    private fun isAnyOverlayOpen(): Boolean {
        return pauseMenuVisible ||
            showDiscSwapDialog ||
            showSlotsDialog ||
            showRamCheatDialog ||
            showScreenLayoutOverlay ||
            showAchievementsDialog ||
            showFastForwardWheel ||
            showRewindWheel
    }

    private fun clearPhysicalControllerStates() {
        rewindResumeHandler.removeCallbacks(rewindResumeRunnable)
        val h = nativeHandle
        rewindHoldDriver.reset(
            onRewindActiveChanged = { active ->
                if (h != 0L && !active) NativeSaturnCore.nativeSetRewindActive(h, false)
            },
        )
        rewindTapActive = false
        binding.viewLayoutControls.setRewindActive(false)
        activeAxisAssignments.clear()
        activeAxisInputs = emptySet()
        heldDigitalFrontendInputs.clear()
        heldPhysicalKeyCodes.clear()
        activeChordInputsByTrigger.clear()
        activeChordModifierByTrigger.clear()
        physicalKeyMask = 0
        physicalAxisKeyMask = 0
        physicalComboMask = 0
        physicalAnalogX = 0
        physicalAnalogY = 0
        activeAxisAssignmentsP2.clear()
        activeAxisInputsP2 = emptySet()
        heldDigitalFrontendInputsP2.clear()
        heldPhysicalKeyCodesP2.clear()
        activeChordInputsByTriggerP2.clear()
        activeChordModifierByTriggerP2.clear()
        physicalKeyMaskP2 = 0
        physicalAxisKeyMaskP2 = 0
        physicalComboMaskP2 = 0
        physicalAnalogXP2 = 0
        physicalAnalogYP2 = 0
        if (ffHeldKeyActive) {
            ffHeldKeyActive = false
            setFastForwardDirect(false)
        }
        if (h != 0L) {
            pushCombinedNativeKeys(h)
            NativeSaturnCore.nativeSetAnalog(h, 0, 0, 0, 0, 0)
            NativeSaturnCore.nativeSetAnalog(h, 1, 0, 0, 0, 0)
            NativeSaturnCore.nativeSetRewindActive(h, false)
        }
    }

    private fun readNormalizedAxisValue(ev: MotionEvent, axis: Int): Float {
        val raw = ev.getAxisValue(axis)
        if (!ControllerConfiguration.isTriggerAxis(axis)) return raw
        val range = ev.device?.getMotionRange(axis, ev.source) ?: ev.device?.getMotionRange(axis)
        return if (range != null) {
            ControllerConfiguration.normalizeTriggerValue(raw, range.min, range.max)
        } else {
            raw.coerceIn(0f, 1f)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val imeVisible = runCatching {
            androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
        }.getOrDefault(false)
        if (imeVisible && event.keyCode != KeyEvent.KEYCODE_BUTTON_B) {
            return super.dispatchKeyEvent(event)
        }
        val code = event.keyCode
        val action = event.action
        val port = resolveDevicePort(event.deviceId)
        val ctrlCfg = if (port == 1) activeControllerConfigurationP2() else activeControllerConfiguration()
        val heldKeys = if (port == 1) heldPhysicalKeyCodesP2 else heldPhysicalKeyCodes
        val heldFrontend = if (port == 1) heldDigitalFrontendInputsP2 else heldDigitalFrontendInputs
        val chordTriggers = if (port == 1) activeChordInputsByTriggerP2 else activeChordInputsByTrigger
        val chordModifiers = if (port == 1) activeChordModifierByTriggerP2 else activeChordModifierByTrigger

        fun setPortKeyBit(nativeMask: Int, add: Boolean) {
            if (port == 1) {
                physicalKeyMaskP2 = if (add) physicalKeyMaskP2 or nativeMask else physicalKeyMaskP2 and nativeMask.inv()
            } else {
                physicalKeyMask = if (add) physicalKeyMask or nativeMask else physicalKeyMask and nativeMask.inv()
            }
        }

        if (action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0 && !isAnyOverlayOpen()) {
                var chordMatched: Input? = null
                var chordMod: Int? = null
                for (modCode in heldKeys) {
                    if (modCode == code) continue
                    val cand = ctrlCfg.chordToInput(modCode, code)
                    if (cand != null) {
                        chordMatched = cand
                        chordMod = modCode
                        break
                    }
                }
                if (chordMatched != null && chordMod != null) {
                    chordTriggers[code] = chordMatched
                    chordModifiers[code] = chordMod
                    if (chordMatched.isSystemInput && chordMatched.nativeMask != 0) {
                        setPortKeyBit(chordMatched.nativeMask, add = true)
                        val h = nativeHandle
                        if (h != 0L) pushCombinedNativeKeys(h)
                    } else if (!chordMatched.isSystemInput) {
                        heldFrontend.add(chordMatched)
                        handlePhysicalFrontendInput(chordMatched, true, 0, port)
                    }
                    heldKeys.add(code)
                    return true
                }
            }
            heldKeys.add(code)
        } else if (action == KeyEvent.ACTION_UP) {
            heldKeys.remove(code)
            val releasedChord = chordTriggers.remove(code)
            chordModifiers.remove(code)
            if (releasedChord != null) {
                if (releasedChord.isSystemInput && releasedChord.nativeMask != 0) {
                    setPortKeyBit(releasedChord.nativeMask, add = false)
                    val h = nativeHandle
                    if (h != 0L) pushCombinedNativeKeys(h)
                } else if (!releasedChord.isSystemInput) {
                    heldFrontend.remove(releasedChord)
                    handlePhysicalFrontendInput(releasedChord, false, 0, port)
                }
                return true
            }
            val orphanedTriggers = chordModifiers.filterValues { it == code }.keys.toList()
            for (trig in orphanedTriggers) {
                chordModifiers.remove(trig)
                val orphanChord = chordTriggers.remove(trig) ?: continue
                if (orphanChord.isSystemInput && orphanChord.nativeMask != 0) {
                    setPortKeyBit(orphanChord.nativeMask, add = false)
                    val h = nativeHandle
                    if (h != 0L) pushCombinedNativeKeys(h)
                } else if (!orphanChord.isSystemInput) {
                    heldFrontend.remove(orphanChord)
                    handlePhysicalFrontendInput(orphanChord, false, 0, port)
                }
            }
        }

        val mapped = ctrlCfg.keyToInput(code) ?: when (code) {
            KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_F1 -> Input.PAUSE
            KeyEvent.KEYCODE_TAB -> Input.FAST_FORWARD
            else -> null
        }
        if (mapped == null && code == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                onBackPressedDispatcher.onBackPressed()
            }
            return true
        }
        if (mapped != null) {
            if (isAnyOverlayOpen()) {
                if (mapped == Input.PAUSE) {
                    if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        togglePauseMenu()
                    }
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
            val pressed = action == KeyEvent.ACTION_DOWN
            if (mapped.isSystemInput && mapped.nativeMask != 0) {
                if (pressed) setPortKeyBit(mapped.nativeMask, add = true)
                else if (action == KeyEvent.ACTION_UP) setPortKeyBit(mapped.nativeMask, add = false)
                val h = nativeHandle
                if (h != 0L) pushCombinedNativeKeys(h)
                return true
            } else if (!mapped.isSystemInput) {
                if (pressed || action == KeyEvent.ACTION_UP) {
                    if (pressed) heldFrontend.add(mapped)
                    else heldFrontend.remove(mapped)
                    handlePhysicalFrontendInput(mapped, pressed, event.repeatCount, port)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun refreshGamepadDeadzoneThreshold(
        sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(this),
    ) {
        val pct = sp.getInt("input_gamepad_analog_deadzone", 15).coerceIn(5, 40)
        gamepadDeadzoneThreshold = ((pct / 100f) * 32767f).toInt().coerceIn(1600, 14000)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (com.stormsaturn.emulator.ui.common.StormBlockFocusCycle.isSoftwareKeyboardVisible(window?.decorView)) {
            return super.dispatchGenericMotionEvent(ev)
        }
        val isControllerSource = (ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (ev.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        if (isControllerSource && ev.action == MotionEvent.ACTION_MOVE) {
            if (isAnyOverlayOpen()) {
                return super.dispatchGenericMotionEvent(ev)
            }
            val port = resolveDevicePort(ev.deviceId)
            val lx = (ev.getAxisValue(MotionEvent.AXIS_X) * 32767f).toInt().coerceIn(-32767, 32767)
            val ly = (ev.getAxisValue(MotionEvent.AXIS_Y) * 32767f).toInt().coerceIn(-32767, 32767)
            val dead = gamepadDeadzoneThreshold
            val cleanX = if (kotlin.math.abs(lx) < dead) 0 else lx
            val cleanY = if (kotlin.math.abs(ly) < dead) 0 else ly
            if (port == 1) {
                physicalAnalogXP2 = cleanX
                physicalAnalogYP2 = cleanY
            } else {
                physicalAnalogX = cleanX
                physicalAnalogY = cleanY
            }
            val lTrigF = kotlin.math.max(
                readNormalizedAxisValue(ev, MotionEvent.AXIS_LTRIGGER),
                readNormalizedAxisValue(ev, MotionEvent.AXIS_BRAKE),
            )
            val rTrigF = kotlin.math.max(
                readNormalizedAxisValue(ev, MotionEvent.AXIS_RTRIGGER),
                readNormalizedAxisValue(ev, MotionEvent.AXIS_GAS),
            )
            val lTrig = (lTrigF.coerceIn(0f, 1f) * 32767f).toInt()
            val rTrig = (rTrigF.coerceIn(0f, 1f) * 32767f).toInt()
            val h = nativeHandle
            if (h != 0L) NativeSaturnCore.nativeSetAnalog(h, port, cleanX, cleanY, lTrig, rTrig)

            val ctrlCfg = if (port == 1) activeControllerConfigurationP2() else activeControllerConfiguration()
            val axisAssigns = if (port == 1) activeAxisAssignmentsP2 else activeAxisAssignments
            val nowActive = ctrlCfg.matchingAxisInputs(
                activeAxisAssignments = axisAssigns,
                pressThreshold = ControllerConfiguration.DEFAULT_AXIS_PRESS_THRESHOLD,
                releaseThreshold = ControllerConfiguration.DEFAULT_AXIS_RELEASE_THRESHOLD,
            ) { axis -> readNormalizedAxisValue(ev, axis) }
            var nextAxisKeyMask = 0
            for (input in nowActive) {
                if (input.isSystemInput && input.nativeMask != 0) {
                    nextAxisKeyMask = nextAxisKeyMask or input.nativeMask
                }
            }
            val prevAxisMask = if (port == 1) physicalAxisKeyMaskP2 else physicalAxisKeyMask
            if (nextAxisKeyMask != prevAxisMask) {
                if (port == 1) physicalAxisKeyMaskP2 = nextAxisKeyMask else physicalAxisKeyMask = nextAxisKeyMask
                if (h != 0L) pushCombinedNativeKeys(h)
            }

            val prevActiveAxisInputs = if (port == 1) activeAxisInputsP2 else activeAxisInputs
            val newlyPressed = nowActive - prevActiveAxisInputs
            val newlyReleased = prevActiveAxisInputs - nowActive
            if (port == 1) activeAxisInputsP2 = nowActive else activeAxisInputs = nowActive
            for (input in newlyPressed) {
                if (!input.isSystemInput) {
                    handlePhysicalFrontendInput(input, true, 0, port)
                }
            }
            for (input in newlyReleased) {
                if (!input.isSystemInput) {
                    handlePhysicalFrontendInput(input, false, 0, port)
                }
            }
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun togglePauseMenu() {
        setEmulationPaused(!pauseMenuVisible)
    }

    private fun setEmulationPaused(paused: Boolean) {
        if (!paused) {
            reopenPauseAfterSubOverlay = false
            if (!rewindHoldActive.get() && !rewindTapActive) {
                val h = nativeHandle
                if (h != 0L) NativeSaturnCore.nativeSetRewindActive(h, false)
            }
        } else {
            clearPhysicalControllerStates()
        }
        pauseMenuVisible = paused
        viewModel.setPaused(paused)
        val muteFf = viewModel.fastForwardActive.value && settingsRepository.isMuteOnFastForwardEnabled()
        NativeSaturnCore.nativeAudioPause(paused || !soundEnabledState || muteFf || slowMotionActive)
        activeRom?.let {
            StormSaturnForegroundService.update(this, it.config.customName ?: it.name, paused)
        }
    }

    private fun setEmulationPausedFromTranslator(paused: Boolean) {
        viewModel.setPaused(paused)
        val muteFf = viewModel.fastForwardActive.value && settingsRepository.isMuteOnFastForwardEnabled()
        NativeSaturnCore.nativeAudioPause(paused || !soundEnabledState || muteFf)
        activeRom?.let {
            StormSaturnForegroundService.update(this, it.config.customName ?: it.name, paused)
        }
    }

    private fun triggerScreenTranslation() {
        val tm = translatorManager ?: return
        tm.triggerTranslation()
        translatorActiveState = tm.hasActiveTranslationOverlay()
    }

    private fun abgrToArgbInPlace(pixels: IntArray) {
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = (p and 0xFF00FF00.toInt()) or ((p and 0x00FF0000) ushr 16) or ((p and 0x000000FF) shl 16)
        }
    }

    private suspend fun captureActiveSaturnFrameBitmap(): Bitmap? = withContext(Dispatchers.IO) {
        val h = nativeHandle
        if (h == 0L) return@withContext null
        val info = NativeSaturnCore.nativeGetVideoInfo(h)
        val w = info.getOrNull(0)?.toInt()?.coerceIn(1, 2048) ?: 320
        val height = info.getOrNull(1)?.toInt()?.coerceIn(1, 2048) ?: 240
        val pixels = IntArray(w * height)
        if (NativeSaturnCore.nativeCopyFrameRgba(h, pixels, w) == 0) {
            abgrToArgbInPlace(pixels)
            Bitmap.createBitmap(pixels, w, height, Bitmap.Config.ARGB_8888)
        } else {
            null
        }
    }

    private fun performQuickSave(slot: Int) {
        val h = nativeHandle
        val rom = activeRom ?: return
        if (h == 0L) return
        lifecycleScope.launch(Dispatchers.IO) {
            val stateFile = viewModel.getQuickSaveFile(rom, slot)
            val rc = NativeSaturnCore.nativeSaveStateFile(h, stateFile.absolutePath)
            if (rc == 0) {
                captureScreenshotTo(h, viewModel.getQuickSaveThumbFile(rom, slot))
                withContext(Dispatchers.Main) {
                    showBanner(getString(R.string.saturn_saved_slot_fmt, slot))
                }
            }
        }
    }

    private fun performQuickLoad(slot: Int) {
        val h = nativeHandle
        val rom = activeRom ?: return
        if (h == 0L) return
        if (viewModel.hardcoreActive.value) {
            showBanner(getString(R.string.saturn_load_blocked_hardcore))
            return
        }
        val stateFile = viewModel.getQuickSaveFile(rom, slot)
        if (!stateFile.isFile) {
            showBanner(getString(R.string.saturn_slot_empty_fmt, slot))
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val rc = NativeSaturnCore.nativeLoadStateFile(h, stateFile.absolutePath)
            withContext(Dispatchers.Main) {
                if (rc == NativeSaturnCore.ERR_HARDCORE_BLOCKED) {
                    showBanner(getString(R.string.saturn_load_blocked_hardcore))
                } else if (rc == 0) {
                    showBanner(getString(R.string.saturn_loaded_slot_fmt, slot))
                }
            }
        }
    }

    private fun performRewindStep() {
        val h = nativeHandle
        if (h == 0L) return
        if (viewModel.hardcoreActive.value) {
            showBanner(getString(R.string.saturn_rewind_blocked_hardcore))
            return
        }
        val avail = NativeSaturnCore.nativeRewindAvailableFrames(h)
        if (avail <= 0) {
            showBanner(getString(R.string.saturn_rewind_empty))
            return
        }
        rewindTapActive = true
        rewindActiveState = true
        binding.viewLayoutControls.setRewindActive(true)
        rewindResumeHandler.removeCallbacks(rewindResumeRunnable)
        NativeSaturnCore.nativeSetRewindActive(h, true)
        val steps = kotlin.math.round(rewindSpeedMultiplierState.coerceIn(0.5f, 4.0f)).toInt().coerceIn(1, 4)
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                repeat(steps) {
                    if (NativeSaturnCore.nativeRewindAvailableFrames(h) > 0) {
                        NativeSaturnCore.nativeRewindStep(h)
                    }
                }
            }
        }
        if (!rewindHoldActive.get()) {
            rewindResumeHandler.postDelayed(rewindResumeRunnable, 320L)
        }
    }

    private fun performTakeScreenshot() {
        val h = nativeHandle
        val rom = activeRom ?: return
        if (h == 0L) return
        lifecycleScope.launch(Dispatchers.IO) {
            val dir = File(StormSaturnApplication.resolveSaturnRootDir(this@EmulatorActivity), "screenshots").apply { mkdirs() }
            val key = rom.fileName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_")
            val outFile = File(dir, "${key}_${System.currentTimeMillis()}.png")
            val ok = runCatching {
                captureScreenshotTo(h, outFile)
                outFile.isFile && outFile.length() > 0L
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                showBanner(
                    getString(if (ok) R.string.screenshot_saved_toast else R.string.screenshot_failed_toast),
                )
            }
        }
    }

    private fun openDiscSwapper() {
        val h = nativeHandle
        if (h != 0L) {
            discCountState = NativeSaturnCore.nativeDiscGetCount(h).coerceAtLeast(1)
            currentDiscIndexState = NativeSaturnCore.nativeDiscGetIndex(h).coerceAtLeast(0)
        }
        showDiscSwapDialog = true
    }

    private fun captureScreenshotTo(handle: Long, outFile: File) {
        val info = NativeSaturnCore.nativeGetVideoInfo(handle)
        val w = info.getOrNull(0)?.toInt()?.coerceIn(1, 2048) ?: 320
        val h = info.getOrNull(1)?.toInt()?.coerceIn(1, 2048) ?: 240
        val pixels = IntArray(w * h)
        if (NativeSaturnCore.nativeCopyFrameRgba(handle, pixels, w) == 0) {
            abgrToArgbInPlace(pixels)
            val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            FileOutputStream(outFile).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 90, fos) }
            bmp.recycle()
        }
    }

    override fun onPause() {
        activityPaused = true
        frameReadyToPresent.set(false)
        if (useVulkan) {
            synchronized(renderSurfaceLock) {
                // Ensure any in-flight nativeVkRender finishes before pause completes
            }
        }
        super.onPause()
        val h = nativeHandle
        val rom = activeRom
        if (h != 0L && rom != null) {
            val session = activeSaveSession
            val appCtx = applicationContext
            Thread({
                if (session != null) {
                    runCatching {
                        NativeSaturnCore.nativeSaveBackupRam(h, session.nativeInternalSaveFile.absolutePath)
                        com.stormsaturn.emulator.impl.SaturnSaveFileResolver.persistSession(appCtx, session)
                    }
                } else {
                    val bcrFile = SaturnBiosDirectoryResolver.resolveBackupRamFile(appCtx, rom)
                    runCatching { NativeSaturnCore.nativeSaveBackupRam(h, bcrFile.absolutePath) }
                }
            }, "SaturnBupSave").start()
        }
        getSystemService<InputManager>()?.unregisterInputDeviceListener(connectedControllerManager)
        connectedControllerManager.stopTrackingControllers()
        translatorManager?.onHostPause()
        sensorManager?.unregisterListener(this)
        if (!useVulkan) {
            if (isFinishing && glesInitialized) {
                glesInitialized = false
                val latch = CountDownLatch(1)
                binding.glSurfaceMain.queueEvent {
                    try {
                        NativeSaturnCore.nativeGlesDestroy()
                    } finally {
                        latch.countDown()
                    }
                }
                runCatching { latch.await(250L, TimeUnit.MILLISECONDS) }
            }
            binding.glSurfaceMain.onPause()
        }
        NativeSaturnCore.nativeAudioPause(true)
        clearPhysicalControllerStates()
    }

    override fun onResume() {
        activityPaused = false
        super.onResume()
        reloadControllerConfiguration()
        reloadControllerConfigurationP2()
        refreshGamepadDeadzoneThreshold()
        getSystemService<InputManager>()?.registerInputDeviceListener(connectedControllerManager, null)
        connectedControllerManager.startTrackingControllers()
        hideSystemBars()
        if (!useVulkan) binding.glSurfaceMain.onResume()
        else presentThread?.let { LockSupport.unpark(it) }
        val muteFf = viewModel.fastForwardActive.value && settingsRepository.isMuteOnFastForwardEnabled()
        if (!pauseMenuVisible && soundEnabledState && !muteFf) NativeSaturnCore.nativeAudioPause(false)
        registerOrUnregisterGyro(viewModel.depth3dMode.value)
        translatorManager?.onHostResume()
        applyHudPosition()
        activeConfig?.let { computeViewportRect(it) }
        if (!settingsRepository.isRetroAchievementsHardcoreEnabled() && viewModel.hardcoreActive.value) {
            viewModel.disableHardcoreMode(nativeHandle)
        }
        val h = nativeHandle
        if (h != 0L) {
            runCatching {
                NativeSaturnCore.nativeSetDepth3dAdvanced(
                    convergence = settingsRepository.getDepth3dConvergence(),
                    gyroSensitivity = settingsRepository.getDepth3dGyroSensitivity(),
                )
                NativeSaturnCore.nativeSetCompilerOptions(
                    handle = h,
                    enabled = settingsRepository.isStormCompilerEnabled(),
                    perfMode = settingsRepository.getPerformanceMode(),
                    sh2OverclockPct = settingsRepository.getSh2OverclockPct(),
                )
            }
        }
    }

    override fun onDestroy() {
        clearPhysicalControllerStates()
        isDestroying = true
        periodicAutoSaveJob?.cancel()
        periodicAutoSaveJob = null
        consoleSkinPrefListener?.let {
            PreferenceManager.getDefaultSharedPreferences(this).unregisterOnSharedPreferenceChangeListener(it)
            consoleSkinPrefListener = null
        }
        translatorManager?.onDestroy()
        translatorManager = null
        running.set(false)
        val pThread = presentThread
        val thread = emuThread
        presentThread = null
        emuThread = null
        LockSupport.unpark(pThread)
        LockSupport.unpark(thread)
        activeRom?.let { rom ->
            if (sessionStartMs > 0L) {
                viewModel.recordSessionPlayTime(rom, System.currentTimeMillis() - sessionStartMs)
            }
        }
        viewModel.raBridge.stopSession()
        StormSaturnForegroundService.stop(this)
        if (!useVulkan && glesInitialized) {
            glesInitialized = false
            val latch = CountDownLatch(1)
            binding.glSurfaceMain.queueEvent {
                try {
                    NativeSaturnCore.nativeGlesDestroy()
                } finally {
                    latch.countDown()
                }
            }
            runCatching { latch.await(300L, TimeUnit.MILLISECONDS) }
        }
        Thread({
            LockSupport.unpark(pThread)
            LockSupport.unpark(thread)
            runCatching { pThread?.join(1500L) }
            runCatching { thread?.join(1500L) }
            if (pThread?.isAlive == true) pThread.interrupt()
            if (thread?.isAlive == true) thread.interrupt()
            runCatching { releaseNativeResourcesIfNeeded() }
        }, "StormSaturnTeardown").start()
        super.onDestroy()
    }

    private fun releaseNativeResourcesIfNeeded() {
        val pThread = presentThread
        if (pThread != null && pThread !== Thread.currentThread() && pThread.isAlive) {
            LockSupport.unpark(pThread)
            runCatching { pThread.join(2500L) }
        }
        if (!nativeResourcesReleased.compareAndSet(false, true)) return
        NativeSaturnCore.nativeAudioStop()
        if (useVulkan) {
            synchronized(renderSurfaceLock) {
                if (vulkanInitialized) {
                    vulkanInitialized = false
                    NativeSaturnCore.nativeVkDestroy()
                }
            }
        }
        if (!useVulkan && glesInitialized) {
            glesInitialized = false
            // Never call nativeGlesDestroy off the GL thread; complete before glSurfaceMain.onPause()/super.onDestroy()
            val latch = CountDownLatch(1)
            binding.glSurfaceMain.queueEvent {
                try {
                    NativeSaturnCore.nativeGlesDestroy()
                } finally {
                    latch.countDown()
                }
            }
            runCatching { latch.await(300L, TimeUnit.MILLISECONDS) }
        }
        val h = nativeHandle
        val rom = activeRom
        val session = activeSaveSession
        activeSaveSession = null
        audioStarted = false
        nativeHandle = 0L
        SaturnRuntimeBridge.detachSession()
        if (h != 0L) {
            if (session != null) {
                runCatching {
                    NativeSaturnCore.nativeSaveBackupRam(h, session.nativeInternalSaveFile.absolutePath)
                    com.stormsaturn.emulator.impl.SaturnSaveFileResolver.persistSession(this, session)
                }
            } else if (rom != null) {
                val bcrFile = SaturnBiosDirectoryResolver.resolveBackupRamFile(this, rom)
                runCatching { NativeSaturnCore.nativeSaveBackupRam(h, bcrFile.absolutePath) }
            }
            NativeSaturnCore.nativeUnloadGame(h)
            NativeSaturnCore.nativeDestroy(h)
        }
    }
}
