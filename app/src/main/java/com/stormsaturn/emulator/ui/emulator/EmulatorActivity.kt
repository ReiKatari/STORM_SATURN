package com.stormsaturn.emulator.ui.emulator

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.bios.StormSaturnToolsDownloader
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.databinding.ActivityEmulatorBinding
import com.stormsaturn.emulator.domain.model.*
import com.stormsaturn.emulator.domain.model.retroachievements.RAEvent
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.extensions.parcelable
import com.stormsaturn.emulator.parcelables.RomParcelable
import com.stormsaturn.emulator.translator.GameTranslatorManager
import com.stormsaturn.emulator.ui.emulator.composables.Saturn3DBootScreen
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinOverlayView
import com.stormsaturn.emulator.ui.emulator.skin.SaturnSkinPickerDialog
import com.stormsaturn.emulator.ui.emulator.touch.SaturnTouchOverlay
import com.stormsaturn.emulator.ui.emulator.ui.DiscSwapperDialog
import com.stormsaturn.emulator.ui.settings.SettingsActivity
import com.stormsaturn.emulator.ui.settings.dialogs.showSaturnBiosCartridgeDialog
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.StormTheme
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen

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

    private val viewModel: EmulatorViewModel by viewModels()
    private lateinit var binding: ActivityEmulatorBinding

    @Volatile private var nativeHandle: Long = 0L
    @Volatile private var running = AtomicBoolean(false)
    @Volatile private var emuThread: Thread? = null
    @Volatile private var pendingVkRender = AtomicBoolean(false)
    @Volatile private var vulkanInitialized = false
    @Volatile private var glesInitialized = false
    @Volatile private var useVulkan = true
    @Volatile private var currentKeyMask: Int = 0
    @Volatile private var currentAnalogX: Int = 0
    @Volatile private var currentAnalogY: Int = 0

    private var activeRom: Rom? = null
    private var activeConfig: EmulatorConfiguration? = null
    private var lastDiscPath: String? = null
    private var sessionStartMs: Long = 0L
    private var translatorManager: GameTranslatorManager? = null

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
                    viewModel.startRetroAchievements(h, discPath, rom, activeConfig?.coreEngine ?: SaturnCoreEngine.EMIR)
                }
                showBanner("Hardcore Mode Enabled - Saturn Reset")
            }
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        translatorManager?.onMediaProjectionResult(result.resultCode, result.data)
    }

    private var sensorManager: SensorManager? = null
    private var gyroSensor: Sensor? = null

    private var showBootScreenState by mutableStateOf(true)
    private var bootStatusText by mutableStateOf("")
    private var pauseMenuVisible by mutableStateOf(false)
    private var showDiscSwapDialog by mutableStateOf(false)
    private var showSlotsDialog by mutableStateOf(false)
    private var showRamCheatDialog by mutableStateOf(false)
    private var showDepthDialog by mutableStateOf(false)
    private var translatorActiveState by mutableStateOf(false)
    private var discCountState by mutableIntStateOf(1)
    private var currentDiscIndexState by mutableIntStateOf(0)
    private var raToastBanner by mutableStateOf<String?>(null)
    private var saturnViewportRect by mutableStateOf<Rect?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityEmulatorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        hideSystemBars()

        val rom = intent.parcelable<RomParcelable>(KEY_ROM)?.rom
        if (rom == null) {
            Toast.makeText(this, R.string.rom_launch_failed, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        activeRom = rom

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (translatorManager?.hasActiveTranslationOverlay() == true) {
                    translatorManager?.dismissTranslation()
                    translatorActiveState = false
                } else {
                    togglePauseMenu()
                }
            }
        })

        sensorManager = getSystemService(SensorManager::class.java)
        gyroSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        setupComposeLayers(rom)
        setupTranslator(rom)
        observeRaEvents()
        bootSaturnSession(rom)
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
        window.applyImmersiveFullscreen()
    }

    private fun setupComposeLayers(rom: Rom) {
        binding.composeEmulatorOverlay.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.composeEmulatorOverlay.setContent {
            StormTheme {
                val analogActive by viewModel.analogPadActive.collectAsState()
                val depthMode by viewModel.depth3dMode.collectAsState()
                val depthStrength by viewModel.depth3dStrength.collectAsState()
                val cfg = activeConfig

                Box(modifier = Modifier.fillMaxSize()) {
                    SaturnSkinOverlayView(screenRect = saturnViewportRect)

                    SaturnTouchOverlay(
                        analogPadActive = analogActive,
                        depth3dMode = depthMode,
                        depth3dStrength = depthStrength,
                        translatorActive = translatorActiveState,
                        onDepth3dStrengthChanged = { s ->
                            viewModel.updateDepth3dStrength(s, cfg?.fsrMode ?: 0, isEffectiveFrameGen(cfg))
                        },
                        onMaskChanged = { mask ->
                            currentKeyMask = mask
                            val h = nativeHandle
                            if (h != 0L) NativeSaturnCore.nativeSetKeys(h, 0, mask)
                        },
                        onAnalogChanged = { ax, ay ->
                            currentAnalogX = ax
                            currentAnalogY = ay
                            val h = nativeHandle
                            if (h != 0L) NativeSaturnCore.nativeSetAnalog(h, 0, ax, ay, 0, 0)
                        },
                        onQuickSave = { performQuickSave(viewModel.activeQuickSlot.value) },
                        onQuickLoad = { performQuickLoad(viewModel.activeQuickSlot.value) },
                        onRewind = { performRewindStep() },
                        onFastForwardToggle = {
                            val active = viewModel.toggleFastForward(nativeHandle)
                            showBanner(getString(if (active) R.string.saturn_fast_forward_on else R.string.saturn_fast_forward_off))
                        },
                        onDiscSwap = { openDiscSwapper() },
                        onTranslate = { triggerScreenTranslation() },
                        onPause = { togglePauseMenu() },
                        onToggleAnalogPad = { viewModel.toggleAnalogPad() },
                    )

                    if (showBootScreenState) {
                        val coreLabel = cfg?.coreEngine?.displayName ?: SaturnCoreEngine.EMIR.displayName
                        Saturn3DBootScreen(
                            gameTitle = rom.config.customName ?: rom.name,
                            coreLabel = coreLabel,
                            statusText = bootStatusText.ifBlank { getString(R.string.saturn_boot_initializing) },
                        )
                    }

                    raToastBanner?.let { banner ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xE60B1220))
                                .border(1.dp, Color(0xFFD4A017), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = banner,
                                color = Color(0xFFFDE68A),
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        binding.layoutPauseMenu.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.layoutPauseMenu.setContent {
            StormTheme {
                val hardcore by viewModel.hardcoreActive.collectAsState()
                val activeSlot by viewModel.activeQuickSlot.collectAsState()
                val depthMode by viewModel.depth3dMode.collectAsState()

                LaunchedEffect(pauseMenuVisible, showDiscSwapDialog, showSlotsDialog, showRamCheatDialog, showDepthDialog) {
                    val suppressed = pauseMenuVisible || showDiscSwapDialog || showSlotsDialog || showRamCheatDialog || showDepthDialog
                    translatorManager?.setTemporarilySuppressedByModal(suppressed)
                }

                if (pauseMenuVisible) {
                    PauseMenuModal(
                        rom = rom,
                        hardcore = hardcore,
                        activeSlot = activeSlot,
                        onResume = { setEmulationPaused(false) },
                        onQuickSave = { performQuickSave(activeSlot) },
                        onQuickLoad = { performQuickLoad(activeSlot) },
                        onOpenSlots = { showSlotsDialog = true },
                        onRewind = { performRewindStep() },
                        onSwapDisc = { openDiscSwapper() },
                        onTranslate = {
                            setEmulationPaused(false)
                            binding.root.post { triggerScreenTranslation() }
                        },
                        onOpenTranslatorSettings = {
                            setEmulationPaused(false)
                            binding.root.post { translatorManager?.showQuickEngineSelectorDialog() }
                        },
                        onOpenCheats = { showRamCheatDialog = true },
                        onOpenDepth3d = { showDepthDialog = true },
                        onOpenSkinPicker = { SaturnSkinPickerDialog.show(this@EmulatorActivity, settingsRepository) },
                        onOpenBios = { showSaturnBiosCartridgeDialog(this@EmulatorActivity, settingsRepository) },
                        onOpenSettings = {
                            settingsLauncher.launch(Intent(this@EmulatorActivity, SettingsActivity::class.java).apply {
                                putExtra(SettingsActivity.KEY_IN_GAME, true)
                            })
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
                        onDismiss = { showDiscSwapDialog = false },
                    )
                }

                if (showSlotsDialog) {
                    QuickSlotsDialog(
                        rom = rom,
                        activeSlot = activeSlot,
                        hardcore = hardcore,
                        onSelectSlot = { viewModel.setActiveQuickSlot(it) },
                        onSaveSlot = { slot -> performQuickSave(slot); showSlotsDialog = false },
                        onLoadSlot = { slot -> performQuickLoad(slot); showSlotsDialog = false },
                        onDismiss = { showSlotsDialog = false },
                    )
                }

                if (showRamCheatDialog) {
                    RamFinderAndCheatDialog(
                        handle = nativeHandle,
                        hardcore = hardcore,
                        onDisableHardcore = { viewModel.disableHardcoreMode(nativeHandle) },
                        onDismiss = { showRamCheatDialog = false },
                    )
                }

                if (showDepthDialog) {
                    Depth3dQuickDialog(
                        currentMode = depthMode,
                        onSelectMode = { mode ->
                            viewModel.updateDepth3dMode(mode, activeConfig?.fsrMode ?: 0, isEffectiveFrameGen(activeConfig))
                            registerOrUnregisterGyro(mode)
                        },
                        onDismiss = { showDepthDialog = false },
                    )
                }
            }
        }
    }

    private fun observeRaEvents() {
        lifecycleScope.launch {
            viewModel.raBridge.events.collect { ev ->
                when (ev) {
                    is RAEvent.OnAchievementTriggered -> showBanner("Achievement Unlocked! (#${ev.achievementId})")
                    is RAEvent.OnAchievementPrimed -> showBanner("Challenge Active (#${ev.achievementId})")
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

            val vkSupported = withContext(Dispatchers.IO) {
                NativeCoreLoader.load() && NativeSaturnCore.nativeVkProbeSupport()
            }
            useVulkan = config.rendererConfiguration.renderer == VideoRenderer.VULKAN && vkSupported

            withContext(Dispatchers.Main) {
                configureSurface(config)
                computeViewportRect(config)
            }

            val rootDir = StormSaturnApplication.resolveSaturnRootDir(this@EmulatorActivity)
            val biosDir = File(rootDir, "bios").apply { mkdirs() }
            val needsRealBios = config.coreEngine == SaturnCoreEngine.EMIR ||
                config.coreEngine == SaturnCoreEngine.BEETLE ||
                !config.hleBiosFallback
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
                    Toast.makeText(
                        this@EmulatorActivity,
                        getString(R.string.saturn_launch_err_bios_missing),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }

            bootStatusText = getString(R.string.saturn_boot_loading_core, config.coreEngine.displayName)
            val initResult = withContext(Dispatchers.IO) {
                if (!NativeCoreLoader.load()) return@withContext -3
                val handle = NativeSaturnCore.nativeCreate()
                if (handle == 0L) return@withContext -3
                nativeHandle = handle

                val saveDir = File(rootDir, "saves").apply { mkdirs() }
                NativeSaturnCore.nativeSyncBiosAliases(biosDir.absolutePath)

                val coresDir = applicationInfo.nativeLibraryDir
                NativeSaturnCore.nativeConfigure(
                    handle = handle,
                    coreId = config.coreEngine.nativeId,
                    resolutionScale = config.rendererConfiguration.resolutionScaling,
                    region = config.region.nativeId,
                    cartridge = config.cartridge.nativeId,
                    padTypeP1 = config.padTypeP1.nativeId,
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
                    masterVolume = if (config.soundEnabled) config.volume / 100f else 0f,
                    audioInterpMode = config.audioInterpolation.ordinal,
                    rewindEnabled = config.rewindEnabled,
                    rewindBufferMb = 64,
                    coresDir = coresDir,
                    systemDir = biosDir.absolutePath,
                    saveDir = saveDir.absolutePath,
                )

                NativeSaturnCore.nativeSetCompilerOptions(
                    handle = handle,
                    enabled = config.stormCompilerEnabled,
                    perfMode = config.performanceMode,
                    sh2OverclockPct = config.sh2OverclockPct,
                )

                val loadRc = NativeSaturnCore.nativeLoadGame(handle, discPath)
                if (loadRc != 0) {
                    NativeSaturnCore.nativeDestroy(handle)
                    nativeHandle = 0L
                    return@withContext loadRc
                }

                // Configure RetroArch shader & post-process
                config.rendererConfiguration.retroArchShader.presetPath?.let { preset ->
                    val shaderFile = File(File(rootDir, "shaders/retroarch-shaders"), preset)
                    if (shaderFile.isFile) {
                        NativeSaturnCore.nativeSetRetroArchShader(shaderFile.absolutePath)
                    }
                }
                NativeSaturnCore.nativeSetPostProcess(
                    fsrMode = config.fsrMode,
                    rcasSharpness = config.fsrQualityMode.effectiveSharpnessFactor(config.fsrSharpness),
                    fsrQuality = config.fsrQualityMode.nativeId,
                    frameGenEnabled = isEffectiveFrameGen(config),
                    frameGenAlpha = 0.5f,
                    depth3dMode = config.depth3dMode.nativeId,
                    depth3dFactor = config.depth3dStrength / 100f,
                )
                NativeSaturnCore.nativeSetDepth3dAdvanced(
                    convergence = config.depth3dConvergence,
                    gyroSensitivity = config.depth3dGyroSensitivity,
                )

                if (config.soundEnabled) {
                    NativeSaturnCore.nativeAudioStart(handle)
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

            registerOrUnregisterGyro(config.depth3dMode)
            viewModel.startRetroAchievements(nativeHandle, discPath, rom, config.coreEngine)
            StormSaturnForegroundService.start(this@EmulatorActivity, rom.config.customName ?: rom.name)
            sessionStartMs = System.currentTimeMillis()
            startEmulationLoop()

            if (config.showBootScreen) {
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
            binding.surfaceMain.isVisible = false
            binding.glSurfaceMain.isVisible = true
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
                    if (glesInitialized && h != 0L) {
                        NativeSaturnCore.nativeGlesRender(
                            h,
                            config.rendererConfiguration.videoFiltering.ordinal,
                            config.aspectRatio.nativeAspectMode,
                        )
                    }
                }
            })
            binding.glSurfaceMain.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }
    }

    private fun computeViewportRect(config: EmulatorConfiguration) {
        binding.root.post {
            val totalW = binding.root.width.coerceAtLeast(1)
            val totalH = binding.root.height.coerceAtLeast(1)
            val targetAspect = config.aspectRatio.ratio ?: (totalW.toFloat() / totalH.toFloat())
            val w: Int
            val h: Int
            if (totalW.toFloat() / totalH.toFloat() > targetAspect) {
                h = totalH
                w = (h * targetAspect + 0.5f).toInt().coerceAtLeast(1)
            } else {
                w = totalW
                h = (w / targetAspect + 0.5f).toInt().coerceAtLeast(1)
            }
            val x = (totalW - w) / 2
            val y = (totalH - h) / 2
            val rect = Rect(x, y, w, h)
            saturnViewportRect = rect
            translatorManager?.updateScreenRect(rect, totalW, totalH)
        }
    }

    private fun startEmulationLoop() {
        if (!running.compareAndSet(false, true)) return
        emuThread = Thread({
            while (running.get()) {
                val h = nativeHandle
                if (h == 0L || viewModel.isPaused.value) {
                    Thread.sleep(16L)
                    continue
                }
                NativeSaturnCore.nativeRunFrame(h)
                val cfg = activeConfig
                if (useVulkan && vulkanInitialized) {
                    // Render Vulkan directly from emuThread via pendingVkRender
                    pendingVkRender.set(true)
                    if (pendingVkRender.getAndSet(false)) {
                        NativeSaturnCore.nativeVkRender(
                            h,
                            cfg?.rendererConfiguration?.videoFiltering?.ordinal ?: 1,
                            cfg?.aspectRatio?.nativeAspectMode ?: 0,
                        )
                    }
                } else if (!useVulkan && glesInitialized) {
                    binding.glSurfaceMain.requestRender()
                }
            }
        }, "StormSaturnEmuThread").apply { start() }
    }

    override fun onVulkanSurfaceReady(surface: Surface, width: Int, height: Int) {
        if (!useVulkan) return
        val driverCfg = settingsRepository.getVulkanDriverConfiguration(applicationInfo.nativeLibraryDir)
        val tmpDir = cacheDir.absolutePath
        vulkanInitialized = NativeSaturnCore.nativeVkInit(
            surface,
            driverCfg.customDriverDir.orEmpty(),
            applicationInfo.nativeLibraryDir,
            tmpDir,
        )
        if (vulkanInitialized) {
            NativeSaturnCore.nativeVkResize(width, height)
        }
    }

    override fun onVulkanSurfaceResized(width: Int, height: Int) {
        if (useVulkan && vulkanInitialized) {
            NativeSaturnCore.nativeVkResize(width, height)
        }
    }

    override fun onVulkanSurfaceDestroyed() {
        if (useVulkan && vulkanInitialized) {
            vulkanInitialized = false
            NativeSaturnCore.nativeVkDestroy()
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

    private fun togglePauseMenu() {
        setEmulationPaused(!pauseMenuVisible)
    }

    private fun setEmulationPaused(paused: Boolean) {
        pauseMenuVisible = paused
        viewModel.setPaused(paused)
        NativeSaturnCore.nativeAudioPause(paused)
        activeRom?.let {
            StormSaturnForegroundService.update(this, it.config.customName ?: it.name, paused)
        }
    }

    private fun setEmulationPausedFromTranslator(paused: Boolean) {
        viewModel.setPaused(paused)
        NativeSaturnCore.nativeAudioPause(paused)
        activeRom?.let {
            StormSaturnForegroundService.update(this, it.config.customName ?: it.name, paused)
        }
    }

    private fun triggerScreenTranslation() {
        val tm = translatorManager ?: return
        tm.triggerTranslation()
        translatorActiveState = tm.hasActiveTranslationOverlay()
    }

    private suspend fun captureActiveSaturnFrameBitmap(): Bitmap? = withContext(Dispatchers.IO) {
        val h = nativeHandle
        if (h == 0L) return@withContext null
        val info = NativeSaturnCore.nativeGetVideoInfo(h)
        val w = info.getOrNull(0)?.toInt()?.coerceIn(1, 2048) ?: 320
        val height = info.getOrNull(1)?.toInt()?.coerceIn(1, 2048) ?: 240
        val pixels = IntArray(w * height)
        if (NativeSaturnCore.nativeCopyFrameRgba(h, pixels, w) == 0) {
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
                withContext(Dispatchers.Main) { showBanner("Saved Slot $slot") }
            }
        }
    }

    private fun performQuickLoad(slot: Int) {
        val h = nativeHandle
        val rom = activeRom ?: return
        if (h == 0L) return
        if (viewModel.hardcoreActive.value) {
            showBanner("Load State blocked in RA Hardcore Mode")
            return
        }
        val stateFile = viewModel.getQuickSaveFile(rom, slot)
        if (!stateFile.isFile) {
            showBanner("Slot $slot is empty")
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val rc = NativeSaturnCore.nativeLoadStateFile(h, stateFile.absolutePath)
            withContext(Dispatchers.Main) {
                if (rc == NativeSaturnCore.ERR_HARDCORE_BLOCKED) {
                    showBanner("Blocked by RA Hardcore Mode")
                } else if (rc == 0) {
                    showBanner("Loaded Slot $slot")
                }
            }
        }
    }

    private fun performRewindStep() {
        val h = nativeHandle
        if (h == 0L) return
        if (viewModel.hardcoreActive.value) {
            showBanner("Rewind blocked in RA Hardcore Mode")
            return
        }
        val avail = NativeSaturnCore.nativeRewindAvailableFrames(h)
        if (avail <= 0) {
            showBanner("No rewind frames yet")
            return
        }
        NativeSaturnCore.nativeRewindStep(h)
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
            val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            FileOutputStream(outFile).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 90, fos) }
            bmp.recycle()
        }
    }

    override fun onPause() {
        super.onPause()
        translatorManager?.onHostPause()
        sensorManager?.unregisterListener(this)
        if (!useVulkan) binding.glSurfaceMain.onPause()
        NativeSaturnCore.nativeAudioPause(true)
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        if (!useVulkan) binding.glSurfaceMain.onResume()
        if (!pauseMenuVisible) NativeSaturnCore.nativeAudioPause(false)
        registerOrUnregisterGyro(viewModel.depth3dMode.value)
        translatorManager?.onHostResume()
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
        translatorManager?.onDestroy()
        translatorManager = null
        super.onDestroy()
        running.set(false)
        runCatching { emuThread?.join(1500L) }
        emuThread = null
        activeRom?.let { rom ->
            if (sessionStartMs > 0L) {
                viewModel.recordSessionPlayTime(rom, System.currentTimeMillis() - sessionStartMs)
            }
        }
        viewModel.raBridge.stopSession()
        StormSaturnForegroundService.stop(this)
        NativeSaturnCore.nativeAudioStop()
        if (useVulkan && vulkanInitialized) {
            vulkanInitialized = false
            NativeSaturnCore.nativeVkDestroy()
        }
        if (!useVulkan && glesInitialized) {
            glesInitialized = false
            // Never call nativeGlesDestroy off the GL thread
            binding.glSurfaceMain.queueEvent {
                NativeSaturnCore.nativeGlesDestroy()
            }
        }
        val h = nativeHandle
        nativeHandle = 0L
        if (h != 0L) {
            NativeSaturnCore.nativeUnloadGame(h)
            NativeSaturnCore.nativeDestroy(h)
        }
    }
}

@Composable
private fun PauseMenuModal(
    rom: Rom,
    hardcore: Boolean,
    activeSlot: Int,
    onResume: () -> Unit,
    onQuickSave: () -> Unit,
    onQuickLoad: () -> Unit,
    onOpenSlots: () -> Unit,
    onRewind: () -> Unit,
    onSwapDisc: () -> Unit,
    onTranslate: () -> Unit,
    onOpenTranslatorSettings: () -> Unit,
    onOpenCheats: () -> Unit,
    onOpenDepth3d: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onOpenBios: () -> Unit,
    onOpenSettings: () -> Unit,
    onReset: () -> Unit,
    onExit: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB805070D))
            .clickable(onClick = onResume),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.9f)
                .heightIn(max = 580.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(20.dp))
                .clickable(enabled = false) {}
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = rom.config.customName ?: rom.name,
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            if (hardcore) {
                Text(
                    text = "RetroAchievements Hardcore Active",
                    color = Color(0xFFD4A017),
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            PauseRow(Icons.Filled.PlayArrow, "Resume Game", onResume, highlight = true)
            PauseRow(Icons.Filled.Save, "Quick Save (Slot $activeSlot)", onQuickSave)
            PauseRow(Icons.Filled.Restore, "Quick Load (Slot $activeSlot)", onQuickLoad, enabled = !hardcore)
            PauseRow(Icons.Filled.GridView, "Save / Load Slots (11 Slots)", onOpenSlots)
            PauseRow(Icons.Filled.FastRewind, "Rewind", onRewind, enabled = !hardcore)
            PauseRow(Icons.Filled.Album, stringResource(R.string.saturn_disc_swap_title), onSwapDisc)
            PauseRow(Icons.Filled.Translate, stringResource(R.string.category_translator), onTranslate)
            PauseRow(Icons.Filled.SettingsSuggest, stringResource(R.string.translator_quick_settings_title), onOpenTranslatorSettings)
            PauseRow(Icons.Filled.Code, "Action Replay Cheats & RAM Finder", onOpenCheats)
            PauseRow(Icons.Filled.ViewInAr, stringResource(R.string.saturn_depth_3d_title), onOpenDepth3d)
            PauseRow(Icons.Filled.Palette, stringResource(R.string.saturn_console_skin_title), onOpenSkinPicker)
            PauseRow(Icons.Filled.Memory, stringResource(R.string.saturn_bios_manager_title), onOpenBios)
            PauseRow(Icons.Filled.Settings, stringResource(R.string.settings), onOpenSettings)
            PauseRow(Icons.Filled.Refresh, "Reset Saturn", onReset)
            PauseRow(Icons.Filled.ExitToApp, "Exit to Library", onExit, danger = true)
        }
    }
}

@Composable
private fun PauseRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    highlight: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = watermelon
    val fg = when {
        !enabled -> colors.text3
        highlight -> colors.bg
        danger -> Color(0xFFFF4D6D)
        else -> colors.text
    }
    val bg = if (highlight) colors.green else colors.surface2
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, if (highlight) colors.green else colors.line, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text = label, color = fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QuickSlotsDialog(
    rom: Rom,
    activeSlot: Int,
    hardcore: Boolean,
    onSelectSlot: (Int) -> Unit,
    onSaveSlot: (Int) -> Unit,
    onLoadSlot: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xB8000000)).clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.9f)
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(18.dp))
                .clickable(enabled = false) {}
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Save States (11 Slots)", color = colors.text, fontFamily = SpaceGrotesk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            for (slot in 1..11) {
                val selected = slot == activeSlot
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) colors.green.copy(alpha = 0.14f) else colors.surface2)
                        .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(10.dp))
                        .clickable { onSelectSlot(slot) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Slot $slot", color = colors.text, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(
                        "SAVE",
                        color = colors.green,
                        fontFamily = WatermelonMono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onSaveSlot(slot) }.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    if (!hardcore) {
                        Text(
                            "LOAD",
                            color = Color(0xFF38BDF8),
                            fontFamily = WatermelonMono,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onLoadSlot(slot) }.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RamFinderAndCheatDialog(
    handle: Long,
    hardcore: Boolean,
    onDisableHardcore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    var searchValText by remember { mutableStateOf("0") }
    var resultsCount by remember { mutableIntStateOf(0) }
    var resultsPreview by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xB8000000)).clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.9f)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(18.dp))
                .clickable(enabled = false) {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("RAM Cheat Finder", color = colors.text, fontFamily = SpaceGrotesk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (hardcore) {
                Text("Disabled while RA Hardcore Mode is active.", color = Color(0xFFF59E0B), fontSize = 12.sp)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFEF4444))
                        .clickable { onDisableHardcore() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text("Switch to Softcore", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            } else if (handle != 0L) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surface2)
                            .clickable {
                                resultsCount = NativeSaturnCore.nativeMemSearchReset(handle, 0, 2)
                                resultsPreview = emptyList()
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Reset Search", color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.green)
                            .clickable {
                                val target = searchValText.toIntOrNull() ?: 0
                                resultsCount = NativeSaturnCore.nativeMemSearchFilter(handle, 0, target)
                                val raw = NativeSaturnCore.nativeMemSearchGetResults(handle, 10)
                                val list = mutableListOf<Pair<Int, Int>>()
                                var i = 0
                                while (i + 1 < raw.size) {
                                    list.add(raw[i] to raw[i + 1])
                                    i += 2
                                }
                                resultsPreview = list
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Scan == 0", color = colors.bg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text("Matches: $resultsCount", color = colors.text2, fontFamily = WatermelonMono, fontSize = 11.sp)
                resultsPreview.forEach { (addr, value) ->
                    Text(
                        text = "0x%08X = %d".format(addr, value),
                        color = colors.text,
                        fontFamily = WatermelonMono,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Depth3dQuickDialog(
    currentMode: SaturnDepth3dMode,
    onSelectMode: (SaturnDepth3dMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xB8000000)).clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(18.dp))
                .clickable(enabled = false) {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(R.string.saturn_depth_3d_title), color = colors.text, fontFamily = SpaceGrotesk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            SaturnDepth3dMode.entries.forEach { mode ->
                val active = mode == currentMode
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.green.copy(alpha = 0.16f) else colors.surface2)
                        .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(10.dp))
                        .clickable {
                            onSelectMode(mode)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = stringResource(mode.labelResId),
                        color = if (active) colors.green else colors.text,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}
