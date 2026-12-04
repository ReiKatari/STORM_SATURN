package com.stormsaturn.emulator.impl.emulator

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.PerfStatsSnapshot
import com.stormsaturn.emulator.SaturnEmulator
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.bios.SaturnBiosDirectoryResolver
import com.stormsaturn.emulator.common.PermissionHandler
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.common.runtime.ScreenshotFrameBufferProvider
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.Cheat
import com.stormsaturn.emulator.domain.model.ConsoleType
import com.stormsaturn.emulator.domain.model.EmulatorConfiguration
import com.stormsaturn.emulator.domain.model.emulator.EmulatorEvent
import com.stormsaturn.emulator.domain.model.emulator.FirmwareLaunchResult
import com.stormsaturn.emulator.domain.model.emulator.RomLaunchResult
import com.stormsaturn.emulator.domain.model.retroachievements.GameAchievementData
import com.stormsaturn.emulator.domain.model.retroachievements.RAEvent
import com.stormsaturn.emulator.domain.model.retroachievements.RARuntimeBridgeConfig
import com.stormsaturn.emulator.domain.model.retroachievements.RaNativePendingRetryResult
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.domain.services.ConfigurationDirectoryVerifier
import com.stormsaturn.emulator.domain.services.EmulatorManager
import com.stormsaturn.emulator.impl.ShaderCompileTimeStore
import com.stormsaturn.emulator.ui.emulator.rewind.model.RewindSaveState
import com.stormsaturn.emulator.ui.emulator.rewind.model.RewindWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class AndroidEmulatorManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val sramProvider: SramProvider,
    private val screenshotFrameBufferProvider: ScreenshotFrameBufferProvider,
    private val romFileProcessorFactory: RomFileProcessorFactory,
    private val permissionHandler: PermissionHandler,
    private val emulatorSession: EmulatorSession,
    private val shaderCompileTimeStore: ShaderCompileTimeStore,
    private val configurationDirectoryVerifier: ConfigurationDirectoryVerifier,
) : EmulatorManager {

    private val mutex = Mutex()
    private val _emulatorEvents = MutableSharedFlow<EmulatorEvent>(extraBufferCapacity = 64)
    override val emulatorEvents: Flow<EmulatorEvent> = _emulatorEvents.asSharedFlow()
    private val raEvents = MutableSharedFlow<RAEvent>(extraBufferCapacity = 128)

    @Volatile
    private var paused = false
    @Volatile
    private var currentRom: Rom? = null
    @Volatile
    private var activeHandle: Long = 0L
    @Volatile
    private var activeSaveSession: com.stormsaturn.emulator.impl.SaturnSaveFileResolver.SaveSession? = null

    override suspend fun loadRom(rom: Rom, cheats: List<Cheat>): RomLaunchResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!NativeCoreLoader.load()) {
                return@withContext RomLaunchResult.LaunchFailed(SaturnEmulator.LoadResult.ERROR_NATIVE_FAILED)
            }
            val processor = romFileProcessorFactory.getRomFileProcessorForDocument(rom.uri)
                ?: return@withContext RomLaunchResult.LaunchFailedRomNotSupported
            val localUri = processor.getRealRomUri(rom)
                ?: return@withContext RomLaunchResult.LaunchFailedRomNotFound
            val discPath = localUri.path
                ?: return@withContext RomLaunchResult.LaunchFailedRomNotFound

            val config = settingsRepository.getEmulatorConfiguration(rom.config)
            val systemDir = SaturnBiosDirectoryResolver.resolveReadableBiosDir(context, settingsRepository)
            val saveSession = com.stormsaturn.emulator.impl.SaturnSaveFileResolver.prepareSession(
                context = context,
                settingsRepository = settingsRepository,
                rom = rom,
                localDiscPath = discPath,
            )

            val handle = NativeSaturnCore.nativeCreate()
            if (handle == 0L) {
                return@withContext RomLaunchResult.LaunchFailed(SaturnEmulator.LoadResult.ERROR_NATIVE_FAILED)
            }

            NativeSaturnCore.nativeConfigure(
                handle = handle,
                coreId = config.coreEngine.nativeId,
                resolutionScale = config.rendererConfiguration.internalResolutionScaling,
                region = config.region.nativeId,
                cartridge = config.cartridge.nativeId,
                padTypeP1 = config.padTypeP1.nativeId,
                hleBiosFallback = config.hleBiosFallback,
                deinterlace = config.deinterlace,
                transparentMesh = config.transparentMesh,
                sh2Cache = config.sh2Cache,
                threadedVdp = config.threadedVdp,
                overscanCrop = config.overscanCrop,
                firstScanline = config.overscanCrop,
                lastScanline = 239 - config.overscanCrop,
                widescreen169 = config.widescreen169,
                frameSkip = 0,
                videoFilter = config.rendererConfiguration.videoFiltering.ordinal,
                depth3dMode = config.depth3dMode.nativeId,
                depth3dStrength = config.depth3dStrength,
                masterVolume = config.volume / 100f,
                audioInterpMode = config.audioInterpolation.ordinal,
                rewindEnabled = config.rewindEnabled,
                rewindBufferMb = 32,
                coresDir = context.applicationInfo.nativeLibraryDir,
                systemDir = systemDir.absolutePath,
                saveDir = saveSession.nativeSaveDir.absolutePath,
            )

            val rc = NativeSaturnCore.nativeLoadGame(handle, discPath)
            if (rc < 0) {
                NativeSaturnCore.nativeDestroy(handle)
                return@withContext RomLaunchResult.LaunchFailed(SaturnEmulator.LoadResult.ERROR_NATIVE_FAILED)
            }

            if (saveSession.nativeInternalSaveFile.isFile) {
                runCatching { NativeSaturnCore.nativeLoadBackupRam(handle, saveSession.nativeInternalSaveFile.absolutePath) }
            }
            activeSaveSession = saveSession
            activeHandle = handle
            currentRom = rom
            SaturnRuntimeBridge.attachSession(handle, 0L, emptyList())
            applyCheatsLocked(handle, cheats, config)
            RomLaunchResult.LaunchSuccessful(false)
        }
    }

    override suspend fun loadFirmware(consoleType: ConsoleType): FirmwareLaunchResult {
        return FirmwareLaunchResult.LaunchSuccessful
    }

    override suspend fun updateRomEmulatorConfiguration(rom: Rom) {
        currentRom = rom
    }

    override suspend fun updateFirmwareEmulatorConfiguration(consoleType: ConsoleType) = Unit

    override suspend fun getRewindWindow(): RewindWindow {
        val h = activeHandle
        val frames = if (h != 0L) runCatching { NativeSaturnCore.nativeRewindAvailableFrames(h) }.getOrDefault(0) else 0
        return RewindWindow(
            currentEmulationFrame = frames,
            rewindStates = ArrayList(),
        )
    }

    override fun getFps(): Float {
        val h = activeHandle
        if (h == 0L) return 0f
        val info = runCatching { NativeSaturnCore.nativeGetVideoInfo(h) }.getOrNull() ?: return 0f
        return info.getOrNull(2) ?: 0f
    }

    override fun pollPerfStatsSnapshot(): PerfStatsSnapshot {
        val fps = getFps()
        return PerfStatsSnapshot(
            fps = fps,
            speedPercent = if (fps > 0f) (fps / 60f) * 100f else 100f,
            frameTimeMs = if (fps > 0f) 1000f / fps else 16.67f,
        )
    }

    override suspend fun pauseEmulator() {
        paused = true
        runCatching { NativeSaturnCore.nativeAudioPause(true) }
    }

    override suspend fun resumeEmulator() {
        paused = false
        runCatching { NativeSaturnCore.nativeAudioPause(false) }
    }

    override fun isEmulatorPaused(): Boolean = paused

    override suspend fun debugStepFrame(): Boolean {
        val h = activeHandle
        if (h == 0L) return false
        return runCatching { NativeSaturnCore.nativeRunFrame(h) >= 0 }.getOrDefault(false)
    }

    override suspend fun resetEmulator() {
        val h = activeHandle
        if (h != 0L) runCatching { NativeSaturnCore.nativeReset(h) }
    }

    override suspend fun updateCheats(cheats: List<Cheat>) {
        val h = activeHandle
        if (h == 0L) return
        val romCfg = currentRom?.config
        val config = if (romCfg != null) {
            settingsRepository.getEmulatorConfiguration(romCfg)
        } else {
            settingsRepository.getEmulatorConfiguration()
        }
        applyCheatsLocked(h, cheats, config)
    }

    private fun applyCheatsLocked(handle: Long, cheats: List<Cheat>, config: EmulatorConfiguration) {
        NativeSaturnCore.nativeCheatsClear(handle)
        if (SaturnRuntimeBridge.isHardcoreActive()) return
        for (cheat in cheats) {
            if (cheat.enabled) {
                NativeSaturnCore.nativeCheatAdd(handle, cheat.name, cheat.code, true)
            }
        }
    }

    override suspend fun setupRetroAchievements(
        achievementData: GameAchievementData,
        runtimeConfig: RARuntimeBridgeConfig?,
    ) {
        val h = activeHandle
        if (h == 0L) return
        val ids = achievementData.lockedAchievements.map { it.id }
        SaturnRuntimeBridge.attachSession(h, 0L, ids)
    }

    override suspend fun retryPendingRetroAchievementsSubmissions(
        expectedNativeSubmissionIds: List<Long>,
    ): RaNativePendingRetryResult = RaNativePendingRetryResult(
        submissionSessionId = 0L,
        forcedRetryCount = 0,
        resolutions = emptyList(),
    )

    override suspend fun refreshPendingRetroAchievementsSubmissions(): Long = 0L

    override suspend fun discardPendingRetroAchievementsSubmissions(
        expectedNativeSubmissionIds: List<Long>,
    ): Int = 0

    override suspend fun setRetroAchievementsSubmissionTransportSuspended(suspended: Boolean) = Unit

    override fun unloadRetroAchievementsData() {
        val h = activeHandle
        if (h != 0L) runCatching { NativeSaturnCore.nativeRaClearAll(h) }
    }

    override suspend fun loadRewindState(rewindSaveState: RewindSaveState): Boolean {
        val h = activeHandle
        if (h == 0L || SaturnRuntimeBridge.isHardcoreActive()) return false
        return runCatching { NativeSaturnCore.nativeRewindStep(h) >= 0 }.getOrDefault(false)
    }

    override suspend fun saveState(saveStateFileUri: Uri): Boolean {
        val h = activeHandle
        val path = saveStateFileUri.path ?: return false
        if (h == 0L) return false
        return runCatching { NativeSaturnCore.nativeSaveStateFile(h, path) >= 0 }.getOrDefault(false)
    }

    override suspend fun loadState(saveStateFileUri: Uri): Boolean {
        val h = activeHandle
        val path = saveStateFileUri.path ?: return false
        if (h == 0L || SaturnRuntimeBridge.isHardcoreActive()) return false
        return runCatching { NativeSaturnCore.nativeLoadStateFile(h, path) >= 0 }.getOrDefault(false)
    }

    override suspend fun takeScreenshot(): Boolean {
        return SaturnEmulator.consumeLatestScreenshotBitmap() != null
    }

    override fun stopEmulator() {
        val h = activeHandle
        val session = activeSaveSession
        if (h != 0L) {
            runCatching { NativeSaturnCore.nativeAudioStop() }
            if (session != null) {
                runCatching {
                    NativeSaturnCore.nativeSaveBackupRam(h, session.nativeInternalSaveFile.absolutePath)
                    com.stormsaturn.emulator.impl.SaturnSaveFileResolver.persistSession(context, session)
                }
            }
            runCatching { NativeSaturnCore.nativeUnloadGame(h) }
            runCatching { NativeSaturnCore.nativeDestroy(h) }
            activeHandle = 0L
        }
        activeSaveSession = null
        SaturnRuntimeBridge.detachSession()
    }

    override fun cleanEmulator() {
        stopEmulator()
        currentRom = null
    }

    override fun observeRetroAchievementEvents(): Flow<RAEvent> = raEvents.asSharedFlow()

    @Suppress("unused")
    fun currentTimestampMs(): Long = SystemClock.elapsedRealtime()
}
