package com.stormsaturn.emulator.ui.emulator

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.common.romprocessors.RomFileProcessorFactory
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.EmulatorConfiguration
import com.stormsaturn.emulator.domain.model.RomInfo
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.domain.model.retroachievements.RAUserAchievement
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.CheatsRepository
import com.stormsaturn.emulator.domain.repositories.RetroAchievementsRepository
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.retroachievements.offline.OfflineLedgerIntegrity
import com.stormsaturn.emulator.impl.retroachievements.offline.OfflineLedgerRepository
import com.stormsaturn.emulator.ui.common.achievements.ui.model.AchievementUiModel
import com.stormsaturn.emulator.ui.emulator.component.SaturnRaRuntimeBridge
import com.stormsaturn.emulator.ui.emulator.model.RAEventUi
import com.stormsaturn.emulator.ui.emulator.model.RAIntegrationEvent
import com.stormsaturn.emulator.ui.emulator.savestate.SaveStateUndoManager
import com.stormsaturn.emulator.ui.romdetails.model.AchievementBucketUiModel
import com.stormsaturn.emulator.ui.romdetails.model.AchievementSetUiModel
import com.stormsaturn.emulator.ui.romdetails.model.RomAchievementsSummary
import com.stormsaturn.emulator.ui.romdetails.model.RomRetroAchievementsUiState
import me.magnum.rcheevosapi.model.RALeaderboard
import me.magnum.rcheevosapi.model.RALeaderboardRanking
import me.magnum.rcheevosapi.model.RAUserAuth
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
    private val offlineLedgerRepository: OfflineLedgerRepository,
    @param:Named("ra-api-client") private val raHttpClient: OkHttpClient,
) : ViewModel() {

    private val _achievementsUiState = MutableStateFlow<RomRetroAchievementsUiState>(RomRetroAchievementsUiState.Loading)
    val achievementsUiState: StateFlow<RomRetroAchievementsUiState> = _achievementsUiState.asStateFlow()

    val cheatsRepo: CheatsRepository
        get() = cheatsRepository

    suspend fun syncCheatsToNative(handle: Long, rom: Rom) {
        if (handle == 0L) return
        NativeSaturnCore.nativeCheatsClear(handle)
        if (_hardcoreActive.value) return
        val checksum = rom.retroAchievementsHash.take(8).toUIntOrNull(16) ?: rom.name.hashCode().toUInt()
        val code = rom.gameCode.ifBlank { rom.retroAchievementsHash.take(10) }
        val romInfo = RomInfo(
            gameCode = code,
            headerChecksum = checksum,
            gameTitle = rom.name,
            gameName = rom.name,
        )
        val enabled = withContext(Dispatchers.IO) {
            runCatching { cheatsRepository.getRomEnabledCheats(romInfo) }.getOrDefault(emptyList())
        }
        for (cheat in enabled) {
            if (cheat.enabled) {
                NativeSaturnCore.nativeCheatAdd(handle, cheat.name, cheat.code, true)
            }
        }
    }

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
            if (cfg <= 0f) 8f else cfg.coerceIn(0.25f, 16f)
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

    fun loadAchievementsForRom(rom: Rom) {
        viewModelScope.launch {
            if (_achievementsUiState.value !is RomRetroAchievementsUiState.Ready) {
                _achievementsUiState.value = RomRetroAchievementsUiState.Loading
            }
            val auth = retroAchievementsRepository.getUserAuthentication()
            if (auth !is RAUserAuth.Authenticated) {
                val expiredUser = (auth as? RAUserAuth.AuthenticationExpired)?.username
                _achievementsUiState.value = RomRetroAchievementsUiState.LoggedOut(expiredUser)
                return@launch
            }
            val forHardcore = settingsRepository.isRetroAchievementsHardcoreEnabled()
            val runtimeBuckets = withContext(Dispatchers.Default) {
                runCatching { retroAchievementsRepository.getRuntimeAchievementBuckets() }.getOrDefault(emptyList())
                    .associate { it.achievementId to mapRuntimeBucket(it.bucketType) }
            }
            val subsetOrder = withContext(Dispatchers.Default) {
                runCatching { retroAchievementsRepository.getRuntimeSubsetIds() }.getOrDefault(emptyList())
                    .withIndex().associate { it.value to it.index }
            }
            val pendingLedger = withContext(Dispatchers.IO) {
                runCatching {
                    val status = offlineLedgerRepository.getStatus(auth.username, rom.retroAchievementsHash)
                    if (status.integrity == OfflineLedgerIntegrity.OK) status.pendingUnlocks.map { it.achievementId }.toSet() else emptySet()
                }.getOrDefault(emptySet())
            }
            val gameDataResult = withContext(Dispatchers.IO) {
                val live = retroAchievementsRepository.getUserGameData(rom.retroAchievementsHash, forHardcore)
                if (live.isSuccess) live else retroAchievementsRepository.getCachedUserGameData(rom.retroAchievementsHash, forHardcore)
            }
            gameDataResult.fold(
                onSuccess = { data ->
                    val sets = data?.sets.orEmpty().map { set ->
                        val clean = set.achievements.filterNot {
                            it.achievement.title.startsWith("Warning:", ignoreCase = true) ||
                                it.achievement.title.contains("Unknown Emulator", ignoreCase = true)
                        }
                        val buckets = buildAchievementBuckets(clean, runtimeBuckets)
                        AchievementSetUiModel(
                            setId = set.id.id,
                            setTitle = set.title,
                            setType = set.type,
                            setIcon = set.iconUrl,
                            setSummary = RomAchievementsSummary(
                                forHardcoreMode = forHardcore,
                                totalAchievements = clean.size,
                                completedAchievements = clean.count { it.isUnlocked },
                                totalPoints = clean.sumOf { it.userPointsWorth() },
                            ),
                            buckets = buckets,
                            leaderboards = set.leaderboards,
                        )
                    }.let { list ->
                        if (subsetOrder.isNotEmpty()) {
                            list.sortedWith(compareBy<AchievementSetUiModel> { subsetOrder[it.setId] ?: Int.MAX_VALUE }.thenBy { it.setId })
                        } else list
                    }
                    _achievementsUiState.value = RomRetroAchievementsUiState.Ready(
                        sets = sets,
                        pendingLedgerAchievementIds = pendingLedger,
                        gameTitle = data?.title?.takeIf { it.isNotBlank() } ?: rom.name,
                        gameCode = rom.gameCode,
                        romHash = rom.retroAchievementsHash,
                        raGameId = data?.id?.id?.takeIf { it > 0L },
                    )
                },
                onFailure = {
                    if (_achievementsUiState.value !is RomRetroAchievementsUiState.Ready) {
                        _achievementsUiState.value = RomRetroAchievementsUiState.AchievementLoadError
                    }
                },
            )
        }
    }

    suspend fun getLeaderboardRanking(leaderboard: RALeaderboard): Result<RALeaderboardRanking> {
        return retroAchievementsRepository.getLeaderboardRanking(leaderboard.id)
    }

    private suspend fun buildAchievementBuckets(
        achievements: List<RAUserAchievement>,
        runtimeBucketById: Map<Long, AchievementBucketUiModel.Bucket>,
    ): List<AchievementBucketUiModel> {
        return retroAchievementsRepository.getRuntimeUserAchievements(achievements).groupingBy { rt ->
            runtimeBucketById[rt.userAchievement.achievement.id] ?: if (rt.userAchievement.isUnlocked) {
                AchievementBucketUiModel.Bucket.Unlocked
            } else {
                AchievementBucketUiModel.Bucket.Locked
            }
        }.aggregate { _, acc: MutableList<AchievementUiModel>?, elem, _ ->
            val ui = AchievementUiModel.RuntimeAchievementUiModel(elem)
            acc?.apply { add(ui) } ?: mutableListOf(ui)
        }.map {
            AchievementBucketUiModel(it.key, it.value)
        }.sortedBy { it.bucket.displayOrder }
    }

    private fun mapRuntimeBucket(type: Int): AchievementBucketUiModel.Bucket = when (type) {
        1 -> AchievementBucketUiModel.Bucket.Locked
        2 -> AchievementBucketUiModel.Bucket.Unlocked
        3 -> AchievementBucketUiModel.Bucket.Unsupported
        4 -> AchievementBucketUiModel.Bucket.Unofficial
        5 -> AchievementBucketUiModel.Bucket.RecentlyUnlocked
        6 -> AchievementBucketUiModel.Bucket.ActiveChallenges
        7 -> AchievementBucketUiModel.Bucket.AlmostThere
        8 -> AchievementBucketUiModel.Bucket.Unsynced
        else -> AchievementBucketUiModel.Bucket.Locked
    }

    override fun onCleared() {
        super.onCleared()
        raBridge.stopSession()
    }
}
