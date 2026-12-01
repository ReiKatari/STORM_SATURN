package com.stormsaturn.emulator.ui.emulator

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.EmulatorConfiguration
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.CheatsRepository
import com.stormsaturn.emulator.domain.repositories.RetroAchievementsRepository
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.emulator.component.SaturnRaRuntimeBridge
import com.stormsaturn.emulator.ui.emulator.model.RAEventUi
import com.stormsaturn.emulator.ui.emulator.model.RAIntegrationEvent
import com.stormsaturn.emulator.ui.emulator.savestate.SaveStateUndoManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Inject
import javax.inject.Named
import kotlin.time.Duration.Companion.milliseconds

@HiltViewModel
class EmulatorViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val romsRepository: RomsRepository,
    private val cheatsRepository: CheatsRepository,
    private val romFileProcessorFactory: RomFileProcessorFactory,
    private val retroAchievementsRepository: RetroAchievementsRepository,
    @param:Named("ra-api-client") private val raHttpClient: OkHttpClient,
) : ViewModel() {

    val raBridge = SaturnRaRuntimeBridge(context, retroAchievementsRepository, settingsRepository, raHttpClient)

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _fastForwardActive = MutableStateFlow(false)
    val fastForwardActive: StateFlow<Boolean> = _fastForwardActive.asStateFlow()

    private val _analogPadActive = MutableStateFlow(settingsRepository.isSaturn3dAnalogOverlayEnabled())
    val analogPadActive: StateFlow<Boolean> = _analogPadActive.asStateFlow()

    private val _depth3dMode = MutableStateFlow(settingsRepository.getDepth3dMode())
    val depth3dMode: StateFlow<SaturnDepth3dMode> = _depth3dMode.asStateFlow()

    private val _depth3dStrength = MutableStateFlow(settingsRepository.getDepth3dStrength())
    val depth3dStrength: StateFlow<Int> = _depth3dStrength.asStateFlow()

    private val _hardcoreActive = MutableStateFlow(
        settingsRepository.isRetroAchievementsEnabled() && settingsRepository.isRetroAchievementsHardcoreEnabled(),
    )
    val hardcoreActive: StateFlow<Boolean> = _hardcoreActive.asStateFlow()

    private val _activeQuickSlot = MutableStateFlow(settingsRepository.getActiveQuickSlot())
    val activeQuickSlot: StateFlow<Int> = _activeQuickSlot.asStateFlow()

    val raNotificationPosition: StateFlow<String> = settingsRepository.observeRetroAchievementsNotificationPosition()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.getRetroAchievementsNotificationPosition())
    val raNotificationStyle: StateFlow<String> = settingsRepository.observeRetroAchievementsNotificationStyle()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.getRetroAchievementsNotificationStyle())
    val raNotificationSound: StateFlow<String> = settingsRepository.observeRetroAchievementsNotificationSound()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.getRetroAchievementsNotificationSound())

    private val _achievementsEvent = MutableSharedFlow<RAEventUi>(extraBufferCapacity = 64)
    val achievementsEvent: Flow<RAEventUi> = _achievementsEvent.asSharedFlow()

    private val _integrationEvent = MutableSharedFlow<RAIntegrationEvent>(extraBufferCapacity = 32)
    val integrationEvent: Flow<RAIntegrationEvent> = _integrationEvent.asSharedFlow()

    suspend fun resolveRomByUri(uri: android.net.Uri): Rom? = withContext(Dispatchers.IO) {
        runCatching { romsRepository.getRomAtUri(uri) }.getOrNull()
    }

    suspend fun resolveDiscLocalPath(rom: Rom): String? = withContext(Dispatchers.IO) {
        val proc = romFileProcessorFactory.getRomFileProcessorForDocument(rom.uri) ?: return@withContext null
        val realUri = proc.getRealRomUri(rom) ?: return@withContext null
        realUri.path
    }

    suspend fun loadConfigForRom(rom: Rom): EmulatorConfiguration =
        settingsRepository.getEmulatorConfiguration(rom.config)

    fun setPaused(paused: Boolean) {
        _isPaused.value = paused
    }

    fun toggleFastForward(handle: Long): Boolean {
        val next = !_fastForwardActive.value
        _fastForwardActive.value = next
        val mult = if (next) {
            val cfg = settingsRepository.getFastForwardSpeedMultiplier()
            if (cfg <= 1f) 3f else cfg
        } else {
            1f
        }
        if (handle != 0L) {
            runCatching { NativeSaturnCore.nativeSetFastForward(handle, mult) }
        }
        return next
    }

    fun toggleAnalogPad() {
        val next = !_analogPadActive.value
        _analogPadActive.value = next
        settingsRepository.setSaturn3dAnalogOverlayEnabled(next)
    }

    fun updateDepth3dStrength(strength: Int, fsrMode: Int, frameGen: Boolean) {
        val clamped = strength.coerceIn(0, 100)
        _depth3dStrength.value = clamped
        settingsRepository.setDepth3dStrength(clamped)
        val fsrQualityMode = settingsRepository.getFsrQualityMode()
        val fsrSharpness = settingsRepository.getFsrSharpness()
        NativeSaturnCore.nativeSetPostProcess(
            fsrMode = fsrMode,
            rcasSharpness = fsrQualityMode.effectiveSharpnessFactor(fsrSharpness),
            fsrQuality = fsrQualityMode.nativeId,
            frameGenEnabled = frameGen,
            frameGenAlpha = 0.5f,
            depth3dMode = _depth3dMode.value.nativeId,
            depth3dFactor = clamped / 100f,
        )
    }

    fun updateDepth3dMode(mode: SaturnDepth3dMode, fsrMode: Int, frameGen: Boolean) {
        _depth3dMode.value = mode
        settingsRepository.setDepth3dMode(mode)
        val fsrQualityMode = settingsRepository.getFsrQualityMode()
        val fsrSharpness = settingsRepository.getFsrSharpness()
        NativeSaturnCore.nativeSetPostProcess(
            fsrMode = fsrMode,
            rcasSharpness = fsrQualityMode.effectiveSharpnessFactor(fsrSharpness),
            fsrQuality = fsrQualityMode.nativeId,
            frameGenEnabled = frameGen,
            frameGenAlpha = 0.5f,
            depth3dMode = mode.nativeId,
            depth3dFactor = _depth3dStrength.value / 100f,
        )
    }

    fun getQuickSaveFile(rom: Rom, slot: Int): File {
        val dir = File(StormSaturnApplication.resolveSaturnRootDir(context), "quicksaves").apply { mkdirs() }
        val key = rom.fileName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(dir, "${key}_slot${slot.coerceIn(1, 11)}.sst")
    }

    fun getQuickSaveThumbFile(rom: Rom, slot: Int): File {
        val dir = File(StormSaturnApplication.resolveSaturnRootDir(context), "screenshots/savestates").apply { mkdirs() }
        val key = rom.fileName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(dir, "${key}_slot${slot.coerceIn(1, 11)}.png")
    }

    fun setActiveQuickSlot(slot: Int) {
        val clamped = slot.coerceIn(1, 11)
        _activeQuickSlot.value = clamped
        settingsRepository.setActiveQuickSlot(clamped)
    }

    fun recordSessionPlayTime(rom: Rom, elapsedMs: Long) {
        if (elapsedMs <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { romsRepository.addRomPlayTime(rom, elapsedMs.milliseconds) }
        }
    }

    fun startRetroAchievements(
        handle: Long,
        discPath: String,
        rom: Rom,
        coreEngine: SaturnCoreEngine,
    ) {
        val enabled = rom.config.retroAchievementsEnabled ?: settingsRepository.isRetroAchievementsEnabled()
        if (!enabled) return
        val hardcore = settingsRepository.isRetroAchievementsHardcoreEnabled()
        _hardcoreActive.value = hardcore
        raBridge.startSession(
            scope = viewModelScope,
            handle = handle,
            discPath = discPath,
            fallbackHash = rom.retroAchievementsHash,
            hardcore = hardcore,
            coreEngine = coreEngine,
        )
    }

    fun disableHardcoreMode(handle: Long) {
        _hardcoreActive.value = false
        settingsRepository.setRetroAchievementsHardcoreEnabled(false)
        raBridge.setHardcoreMode(false)
        if (handle != 0L) {
            runCatching { NativeSaturnCore.nativeSetHardcoreMode(handle, false) }
        }
    }

    fun enableHardcoreMode(handle: Long) {
        _hardcoreActive.value = true
        settingsRepository.setRetroAchievementsHardcoreEnabled(true)
        raBridge.setHardcoreMode(true)
        if (handle != 0L) {
            runCatching { NativeSaturnCore.nativeSetHardcoreMode(handle, true) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        raBridge.stopSession()
    }
}
