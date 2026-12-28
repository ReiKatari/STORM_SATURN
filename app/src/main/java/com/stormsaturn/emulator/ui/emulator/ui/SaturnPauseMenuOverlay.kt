package com.stormsaturn.emulator.ui.emulator.ui

import android.content.Context
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import com.stormsaturn.emulator.ui.common.WatermelonSwitch
import com.stormsaturn.emulator.ui.common.rememberStormBlockFocusCycle
import com.stormsaturn.emulator.ui.common.stormBlockFocusCycle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.di.entrypoint.BoxArtEntryPoint
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.common.RequestInitialFocus
import com.stormsaturn.emulator.ui.common.StormHintTrigger
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.emulator.rom.PauseMenuCustomizationStore
import com.stormsaturn.emulator.ui.emulator.rom.SaturnPauseOption
import com.stormsaturn.emulator.ui.romdetails.ui.RetroAchievementsEntryPoint
import com.stormsaturn.emulator.ui.romlist.composables.WatermelonRomArt
import com.stormsaturn.emulator.ui.romlist.composables.formatHoursLabel
import com.stormsaturn.emulator.ui.romlist.composables.romDisplayName
import com.stormsaturn.emulator.ui.theme.Manrope
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration

internal fun saturnPauseOptionIcon(
    option: SaturnPauseOption,
    soundEnabled: Boolean = true,
): ImageVector = when (option) {
    SaturnPauseOption.QUICK_SAVE -> Icons.Filled.Save
    SaturnPauseOption.QUICK_LOAD -> Icons.Filled.Restore
    SaturnPauseOption.SAVE_SLOTS -> Icons.Filled.ViewCarousel
    SaturnPauseOption.REWIND -> Icons.Filled.FastRewind
    SaturnPauseOption.FAST_FORWARD -> Icons.Filled.FastForward
    SaturnPauseOption.DISC_SWAP -> Icons.Filled.Album
    SaturnPauseOption.AUTO_TRANSLATOR -> Icons.Filled.Translate
    SaturnPauseOption.CHEATS_RAM -> Icons.Filled.Code
    SaturnPauseOption.SCREEN_LAYOUT -> Icons.Filled.AspectRatio
    SaturnPauseOption.CONTROLLER_MODE -> Icons.Filled.SportsEsports
    SaturnPauseOption.RETRO_ACHIEVEMENTS -> Icons.Filled.EmojiEvents
    SaturnPauseOption.SETTINGS -> Icons.Filled.Settings
    SaturnPauseOption.RESET -> Icons.Filled.RestartAlt
    SaturnPauseOption.EXIT -> Icons.AutoMirrored.Filled.Logout
    SaturnPauseOption.DEPTH_3D_MODE -> Icons.Filled.ViewInAr
    SaturnPauseOption.SKIN_3D -> Icons.Filled.Palette
    SaturnPauseOption.BUTTON_THEME -> Icons.Filled.VideogameAsset
    SaturnPauseOption.LAYOUT_EDITOR -> Icons.Filled.Edit
    SaturnPauseOption.TRANSLATOR_SETTINGS -> Icons.Filled.Tune
    SaturnPauseOption.ROM_SETTINGS -> Icons.Filled.SportsEsports
    SaturnPauseOption.AUDIO_TOGGLE -> if (soundEnabled) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff
    SaturnPauseOption.SCREENSHOT -> Icons.Filled.CameraAlt
}

internal fun saturnPauseTileKey(option: SaturnPauseOption): String = when (option) {
    SaturnPauseOption.QUICK_SAVE -> "quick_save"
    SaturnPauseOption.QUICK_LOAD -> "quick_load"
    SaturnPauseOption.SAVE_SLOTS -> "saves"
    SaturnPauseOption.REWIND -> "rewind"
    SaturnPauseOption.FAST_FORWARD -> "fast_forward"
    SaturnPauseOption.DISC_SWAP -> "hardware"
    SaturnPauseOption.AUTO_TRANSLATOR -> "translator"
    SaturnPauseOption.CHEATS_RAM -> "cheats"
    SaturnPauseOption.SCREEN_LAYOUT -> "screen"
    SaturnPauseOption.CONTROLLER_MODE -> "overlay"
    SaturnPauseOption.RETRO_ACHIEVEMENTS -> "achievements"
    SaturnPauseOption.SETTINGS -> "settings"
    SaturnPauseOption.RESET -> "reset"
    SaturnPauseOption.EXIT -> "exit"
    SaturnPauseOption.DEPTH_3D_MODE -> "video"
    SaturnPauseOption.SKIN_3D -> "skins"
    SaturnPauseOption.BUTTON_THEME -> "bezels"
    SaturnPauseOption.LAYOUT_EDITOR -> "overlay"
    SaturnPauseOption.TRANSLATOR_SETTINGS -> "sensors"
    SaturnPauseOption.ROM_SETTINGS -> "hardware"
    SaturnPauseOption.AUDIO_TOGGLE -> "audio"
    SaturnPauseOption.SCREENSHOT -> "screenshot"
}

@Composable
fun SaturnPauseMenuOverlay(
    rom: Rom?,
    gameTitle: String,
    sessionDurationMs: Long,
    activeQuickSlot: Int,
    hardcoreActive: Boolean,
    fastForwardActive: Boolean,
    soundEnabled: Boolean,
    depth3dMode: SaturnDepth3dMode,
    depth3dStrength: Int,
    discCount: Int,
    isExtendedPauseMenuEnabled: Boolean,
    onToggleExtendedPauseMenu: (Boolean) -> Unit,
    onResume: () -> Unit,
    onQuickSave: () -> Unit,
    onQuickLoad: () -> Unit,
    onOpenSaveSlots: () -> Unit,
    onRewindStep: () -> Unit,
    onToggleFastForward: () -> Unit,
    onOpenDiscSwap: () -> Unit,
    onOpenScreenLayout: () -> Unit,
    onOpenAchievements: () -> Unit = {},
    onOpenLayoutEditor: () -> Unit,
    onCycleDepth3dMode: () -> Unit,
    onDepth3dStrengthChanged: (Int) -> Unit,
    onOpenSkinPicker: () -> Unit,
    onOpenButtonThemePicker: () -> Unit,
    onOpenCheatsAndRam: () -> Unit,
    onToggleTranslator: () -> Unit,
    onOpenTranslatorSettings: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onToggleAudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRomSettings: () -> Unit,
    onReset: () -> Unit,
    onExit: () -> Unit,
    isAnalog3dPad: Boolean = false,
    fastForwardMultiplier: Float = -1f,
    onToggleControllerMode: () -> Unit = {},
) {
    val colors = watermelon
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val isLandscapePauseSplit = isLandscape
    val excludeSpeedTiles = isLandscapePauseSplit
    val leftPaneWeight = 0.42f
    val pauseFocusCycle = rememberStormBlockFocusCycle(if (isLandscapePauseSplit) 2 else 1)
    val defaultPrefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var ffSpeedPref by remember(context, fastForwardMultiplier) {
        mutableStateOf(defaultPrefs.getString("fast_forward_speed_multiplier", if (fastForwardMultiplier <= 0f) "-1" else fastForwardMultiplier.toString()) ?: "-1")
    }
    var rwSpeedPref by remember(context) {
        mutableStateOf(
            runCatching { defaultPrefs.getString("rewind_speed_multiplier", null) }.getOrNull()
                ?: runCatching { defaultPrefs.getFloat("rewind_speed_multiplier", 1.0f).toString() }.getOrDefault("1.0")
        )
    }
    var perfModePref by remember(context) {
        mutableStateOf(defaultPrefs.getString("performance_mode", "balanced") ?: "balanced")
    }

    val store = remember(context) { PauseMenuCustomizationStore(context) }
    var confirmingOption by remember { mutableStateOf<SaturnPauseOption?>(null) }
    var showCustomizer by remember { mutableStateOf(false) }
    var customizationVersion by remember { mutableIntStateOf(0) }
    val firstTileFocusRequester = remember { FocusRequester() }

    DisposableEffect(context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith("pause_menu_")) {
                customizationVersion++
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val batteryManager = remember(context) {
        context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    }
    var batteryLevelState by remember { mutableStateOf<Int?>(null) }
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var currentTimeStr by remember { mutableStateOf(timeFormatter.format(Date())) }

    LaunchedEffect(batteryManager) {
        while (true) {
            val level = withContext(Dispatchers.IO) {
                batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            }
            batteryLevelState = if (level in 0..100) level else null
            currentTimeStr = timeFormatter.format(Date())
            delay(30_000L)
        }
    }
    val batteryLevel = batteryLevelState

    var pauseBoxArtUrl by remember(rom?.uri) { mutableStateOf<String?>(null) }
    var pauseRaCoverUrl by remember(rom?.uri, rom?.retroAchievementsHash) { mutableStateOf<String?>(null) }
    LaunchedEffect(rom?.uri, rom?.retroAchievementsHash) {
        val currentRom = rom ?: return@LaunchedEffect
        val appContext = context.applicationContext ?: return@LaunchedEffect
        val boxArtRepo = runCatching {
            EntryPointAccessors.fromApplication(appContext, BoxArtEntryPoint::class.java).boxArtRepository()
        }.getOrNull()
        val raRepo = runCatching {
            EntryPointAccessors.fromApplication(appContext, RetroAchievementsEntryPoint::class.java).retroAchievementsRepository()
        }.getOrNull()

        val cachedBoxArt = withContext(Dispatchers.IO) {
            boxArtRepo?.getCachedMatchForUri(currentRom.uri.toString())
        }
        if (!cachedBoxArt.isNullOrBlank()) {
            pauseBoxArtUrl = cachedBoxArt
        }

        val raHash = currentRom.retroAchievementsHash
        if (raHash.isNotBlank() && raRepo != null) {
            val cachedRa = withContext(Dispatchers.IO) {
                raRepo.observeRomCoverIcons().firstOrNull()?.get(raHash)
                    ?: raRepo.getCachedUserGameData(raHash, false).getOrNull()?.icon?.toString()
            }
            if (!cachedRa.isNullOrBlank() &&
                !cachedRa.endsWith("/000000.png") &&
                !cachedRa.endsWith("/000001.png")
            ) {
                pauseRaCoverUrl = cachedRa
            }
        }

        if (pauseBoxArtUrl.isNullOrBlank() && boxArtRepo != null) {
            val fetchedBoxArt = withContext(Dispatchers.IO) {
                runCatching { boxArtRepo.getBoxArtUrl(currentRom) }.getOrNull()
            }
            if (!fetchedBoxArt.isNullOrBlank()) {
                pauseBoxArtUrl = fetchedBoxArt
            }
        }

        if (pauseRaCoverUrl.isNullOrBlank() && raHash.isNotBlank() && raRepo != null) {
            val fetchedRa = withContext(Dispatchers.IO) {
                runCatching {
                    raRepo.getUserGameData(raHash, false).getOrNull()?.icon?.toString()
                        ?: raRepo.observeRomCoverIcons().firstOrNull()?.get(raHash)
                }.getOrNull()
            }
            if (!fetchedRa.isNullOrBlank() &&
                !fetchedRa.endsWith("/000000.png") &&
                !fetchedRa.endsWith("/000001.png")
            ) {
                pauseRaCoverUrl = fetchedRa
            }
        }
    }

    val formattedSession = remember(sessionDurationMs) {
        val durationSec = sessionDurationMs.coerceAtLeast(0L) / 1000L
        val mins = durationSec / 60L
        val hours = mins / 60L
        val remMins = mins % 60L
        when {
            mins < 1L -> context.getString(R.string.pause_session_less_than_minute)
            hours > 0L -> context.getString(R.string.pause_session_hours_minutes, hours.toInt(), remMins.toInt())
            else -> context.getString(R.string.pause_session_minutes, mins.toInt())
        }
    }

    val allAvailableOptions = remember(discCount) {
        SaturnPauseOption.entries.filter { opt ->
            opt != SaturnPauseOption.DISC_SWAP || discCount > 1
        }
    }
    val displayedOptions = remember(allAvailableOptions, isExtendedPauseMenuEnabled, customizationVersion, excludeSpeedTiles) {
        val visible = store.getVisibleOrderedOptions(allAvailableOptions, isExtendedPauseMenuEnabled)
        if (excludeSpeedTiles) {
            visible.filterNot { it == SaturnPauseOption.FAST_FORWARD || it == SaturnPauseOption.REWIND }
        } else {
            visible
        }
    }

    val gridColumns = if (isLandscape) {
        when {
            displayedOptions.size <= 9 -> 3
            displayedOptions.size <= 12 -> 4
            else -> 5
        }
    } else {
        3
    }
    val panelMaxWidth = if (isLandscape) {
        when (gridColumns) {
            3 -> 480.dp
            4 -> 600.dp
            else -> 720.dp
        }
    } else {
        460.dp
    }

    fun dispatchOption(option: SaturnPauseOption) {
        when (option) {
            SaturnPauseOption.QUICK_SAVE -> onQuickSave()
            SaturnPauseOption.QUICK_LOAD -> onQuickLoad()
            SaturnPauseOption.SAVE_SLOTS -> onOpenSaveSlots()
            SaturnPauseOption.REWIND -> onRewindStep()
            SaturnPauseOption.FAST_FORWARD -> onToggleFastForward()
            SaturnPauseOption.DISC_SWAP -> onOpenDiscSwap()
            SaturnPauseOption.AUTO_TRANSLATOR -> onToggleTranslator()
            SaturnPauseOption.CHEATS_RAM -> onOpenCheatsAndRam()
            SaturnPauseOption.SCREEN_LAYOUT -> onOpenScreenLayout()
            SaturnPauseOption.CONTROLLER_MODE -> onToggleControllerMode()
            SaturnPauseOption.RETRO_ACHIEVEMENTS -> onOpenAchievements()
            SaturnPauseOption.SETTINGS -> onOpenSettings()
            SaturnPauseOption.RESET -> onReset()
            SaturnPauseOption.EXIT -> onExit()
            SaturnPauseOption.DEPTH_3D_MODE -> onCycleDepth3dMode()
            SaturnPauseOption.SKIN_3D -> onOpenSkinPicker()
            SaturnPauseOption.BUTTON_THEME -> onOpenButtonThemePicker()
            SaturnPauseOption.LAYOUT_EDITOR -> onOpenLayoutEditor()
            SaturnPauseOption.TRANSLATOR_SETTINGS -> onOpenTranslatorSettings()
            SaturnPauseOption.ROM_SETTINGS -> onOpenRomSettings()
            SaturnPauseOption.AUDIO_TOGGLE -> onToggleAudio()
            SaturnPauseOption.SCREENSHOT -> onTakeScreenshot()
        }
    }

    BackHandler {
        when {
            showCustomizer -> showCustomizer = false
            confirmingOption != null -> confirmingOption = null
            else -> onResume()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .stormBlockFocusCycle(pauseFocusCycle)
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                when {
                    showCustomizer -> showCustomizer = false
                    confirmingOption != null -> confirmingOption = null
                    else -> onResume()
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.ButtonB || event.key == Key.Escape)
                ) {
                    when {
                        showCustomizer -> showCustomizer = false
                        confirmingOption != null -> confirmingOption = null
                        else -> onResume()
                    }
                    true
                } else {
                    false
                }
            },
        contentAlignment = if (isLandscape) Alignment.Center else Alignment.BottomCenter,
    ) {
        if (!showCustomizer && confirmingOption == null) {
        if (isLandscapePauseSplit) {
            PauseLandscapeTwoColumn(
                leftPaneWeight = leftPaneWeight,
                leftBlockFocusRequester = pauseFocusCycle.blocks[0],
                rightBlockFocusRequester = pauseFocusCycle.blocks[1],
                headerContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (rom != null) {
                                    WatermelonRomArt(
                                        rom = rom,
                                        boxArtUrl = pauseBoxArtUrl,
                                        raCoverUrl = pauseRaCoverUrl,
                                        initialsFontSize = 12.sp,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.VideogameAsset,
                                        contentDescription = null,
                                        tint = colors.green,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = rom?.let { it.config.customName ?: romDisplayName(it) } ?: gameTitle.ifBlank { stringResource(R.string.pause) },
                                    color = colors.text,
                                    fontFamily = Manrope,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        append(currentTimeStr)
                                        if (batteryLevel != null) {
                                            append(" - ")
                                            append(stringResource(R.string.battery_format, batteryLevel))
                                        }
                                        append(" - ")
                                        append(formattedSession)
                                    },
                                    color = colors.text2,
                                    fontFamily = Manrope,
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface2)
                                    .border(1.5.dp, colors.green.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                    .bouncingClickable(onClick = onResume)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.pause_resume),
                                        tint = colors.green,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.pause_resume_button),
                                        color = colors.green,
                                        fontFamily = Manrope,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                },
                perfLockBanner = {
                    val perfLabel = when (perfModePref.lowercase()) {
                        "performance" -> "PerfLock: Turbo"
                        "battery" -> "PerfLock: Eco"
                        "auto" -> "PerfLock: Auto"
                        else -> "PerfLock: Balanced"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.green.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .clickable {
                                val next = when (perfModePref.lowercase()) {
                                    "balanced" -> "performance"
                                    "performance" -> "auto"
                                    "auto" -> "battery"
                                    else -> "balanced"
                                }
                                perfModePref = next
                                defaultPrefs.edit().putString("performance_mode", next).apply()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = perfLabel,
                            color = colors.text,
                            fontFamily = Manrope,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                },
                multiplayerCard = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                            .clickable { onOpenSettings() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Wifi,
                            contentDescription = null,
                            tint = Color(0xFF6366F1),
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.multiplayer),
                            color = colors.text,
                            fontFamily = Manrope,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.settings),
                            color = colors.text2,
                            fontFamily = Manrope,
                            fontSize = 10.sp,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                            .clickable {
                                com.stormsaturn.emulator.ui.settings.dialogs.showUnifiedSkinBezelDialog(context)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = null,
                            tint = Color(0xFF14B8A6),
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.skin_bezel_unified_title),
                            color = colors.text,
                            fontFamily = Manrope,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                },
                speedBarsContent = {
                    SaturnPauseSpeedBarRow(
                        title = stringResource(R.string.fast_forward_max_speed),
                        icon = Icons.Filled.FastForward,
                        accent = Color(0xFFEF4444),
                        active = fastForwardActive,
                        options = listOf(
                            "0.5" to "0.5x",
                            "1.0" to "1x",
                            "2.0" to "2x",
                            "3.0" to "3x",
                            "4.0" to "4x",
                            "5.0" to "5x",
                            "6.0" to "6x",
                            "-1" to "MAX",
                        ),
                        selectedValue = ffSpeedPref,
                        onSelect = { valStr ->
                            ffSpeedPref = valStr
                            defaultPrefs.edit().putString("fast_forward_speed_multiplier", valStr).apply()
                        },
                        onToggleRun = onToggleFastForward,
                    )
                    SaturnPauseSpeedBarRow(
                        title = stringResource(R.string.rewind_speed_title),
                        icon = Icons.Filled.FastRewind,
                        accent = Color(0xFFA855F7),
                        active = false,
                        options = listOf("0.5" to "0.5x", "1.0" to "1x", "2.0" to "2x", "4.0" to "4x"),
                        selectedValue = rwSpeedPref,
                        onSelect = { valStr ->
                            rwSpeedPref = valStr
                            defaultPrefs.edit().putString("rewind_speed_multiplier", valStr).apply()
                        },
                        onToggleRun = onRewindStep,
                    )
                },
                bottomControls = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UnifiedBackButton(onClick = onResume, size = 36.dp, iconSize = 18.dp)
                        if (rom != null) {
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                    .clickable { onOpenSaveSlots() }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "#${activeQuickSlot.coerceIn(1, 11)}",
                                    color = colors.green,
                                    fontFamily = Manrope,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface2)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .clickable { onToggleExtendedPauseMenu(!isExtendedPauseMenuEnabled) }
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = stringResource(R.string.extended_pause_menu_toggle),
                                    color = colors.text,
                                    fontFamily = Manrope,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                StormHintTrigger(
                                    title = stringResource(R.string.pref_extended_pause_menu_title),
                                    message = stringResource(R.string.pref_extended_pause_menu_summary),
                                    iconSize = 14.dp,
                                )
                            }
                            WatermelonSwitch(
                                checked = isExtendedPauseMenuEnabled,
                                onCheckedChange = { onToggleExtendedPauseMenu(it) },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface2)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .bouncingClickable { showCustomizer = true }
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = stringResource(R.string.v792_pause_customizer_btn),
                                tint = colors.green,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                },
                rightPaneContent = {
                    val compactHeight = displayedOptions.size > 12
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(displayedOptions, key = { it.name }) { option ->
                            val badge = when (option) {
                                SaturnPauseOption.CONTROLLER_MODE -> if (isAnalog3dPad) "3D" else "6B"
                                SaturnPauseOption.QUICK_SAVE,
                                SaturnPauseOption.QUICK_LOAD -> "#${activeQuickSlot.coerceIn(1, 11)}"
                                SaturnPauseOption.FAST_FORWARD -> if (fastForwardActive) {
                                    when {
                                        fastForwardMultiplier <= 0f -> "MAX"
                                        fastForwardMultiplier == 0.5f -> "0.5x"
                                        fastForwardMultiplier == 1.5f -> "1.5x"
                                        else -> "${fastForwardMultiplier.toInt()}x"
                                    }
                                } else null
                                SaturnPauseOption.DEPTH_3D_MODE -> if (depth3dMode != SaturnDepth3dMode.OFF) stringResource(R.string.on).uppercase() else null
                                SaturnPauseOption.DISC_SWAP -> if (discCount > 1) "${discCount}x" else null
                                SaturnPauseOption.REWIND -> if (hardcoreActive) "HC" else null
                                else -> null
                            }
                            val destructive = option == SaturnPauseOption.RESET || option == SaturnPauseOption.EXIT
                            val locked = hardcoreActive && (option == SaturnPauseOption.QUICK_LOAD || option == SaturnPauseOption.REWIND || option == SaturnPauseOption.CHEATS_RAM)
                            PauseOptionTile(
                                tileKey = saturnPauseTileKey(option),
                                label = stringResource(option.textResource),
                                icon = saturnPauseOptionIcon(option, soundEnabled),
                                badge = badge,
                                isLandscape = true,
                                compactHeight = compactHeight,
                                destructive = destructive,
                                locked = locked,
                                focusRequester = if (option == displayedOptions.firstOrNull()) firstTileFocusRequester else null,
                                onClick = {
                                    if (destructive) confirmingOption = option else dispatchOption(option)
                                },
                            )
                        }
                    }
                },
            )
        } else {
        Column(
            modifier = Modifier
                .widthIn(max = panelMaxWidth)
                .fillMaxWidth()
                .then(if (isLandscape) Modifier.fillMaxHeight() else Modifier)
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(vertical = if (isLandscape) 4.dp else 6.dp)
                .focusProperties { canFocus = false }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val horizontalEdge = if (isLandscape) 16.dp else 12.dp

            // Top Information Bar (1:1 STORM DS style)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalEdge, vertical = if (isLandscape) 3.dp else 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                    .padding(horizontal = 11.dp, vertical = if (isLandscape) 6.dp else 7.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isLandscape) 34.dp else 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface2)
                                .border(1.dp, colors.line, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (rom != null) {
                                WatermelonRomArt(
                                    rom = rom,
                                    boxArtUrl = pauseBoxArtUrl,
                                    raCoverUrl = pauseRaCoverUrl,
                                    initialsFontSize = 12.sp,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.VideogameAsset,
                                    contentDescription = null,
                                    tint = colors.green,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Spacer(Modifier.width(9.dp))

                        Column(Modifier.weight(1f)) {
                            Text(
                                text = rom?.let { it.config.customName ?: romDisplayName(it) } ?: gameTitle.ifBlank { stringResource(R.string.pause) },
                                color = colors.text,
                                fontFamily = Manrope,
                                fontSize = if (isLandscape) 13.5.sp else 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 1.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colors.red.copy(alpha = 0.15f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.pause_paused_label),
                                        color = colors.red,
                                        fontFamily = Manrope,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.5.sp,
                                    )
                                }
                                val hours = rom?.totalPlayTime?.takeIf { it != Duration.ZERO }?.let { formatHoursLabel(context, it) }
                                if (hours != null) {
                                    Text(
                                        text = hours,
                                        color = colors.text2,
                                        fontFamily = Manrope,
                                        fontSize = 9.sp,
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                                if (isLandscape) {
                                    Text(
                                        text = buildString {
                                            append(" • ")
                                            append(currentTimeStr)
                                            if (batteryLevel != null) {
                                                append(" • ")
                                                append(stringResource(R.string.battery_format, batteryLevel))
                                            }
                                            append(" • ")
                                            append(formattedSession)
                                        },
                                        color = colors.text2,
                                        fontFamily = Manrope,
                                        fontSize = 9.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface2)
                                .border(1.5.dp, colors.green.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                .bouncingClickable(onClick = onResume)
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.pause_resume),
                                    tint = colors.green,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.pause_resume_button),
                                    color = colors.green,
                                    fontFamily = Manrope,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    if (!isLandscape) {
                        Spacer(Modifier.height(5.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface2.copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.AccessTime,
                                    contentDescription = null,
                                    tint = colors.text2,
                                    modifier = Modifier.size(12.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = currentTimeStr,
                                    color = colors.text,
                                    fontFamily = Manrope,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }

                            if (batteryLevel != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.BatteryStd,
                                        contentDescription = null,
                                        tint = if (batteryLevel <= 20) colors.red else colors.green,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = stringResource(R.string.battery_format, batteryLevel),
                                        color = colors.text,
                                        fontFamily = Manrope,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.HourglassTop,
                                    contentDescription = null,
                                    tint = colors.text2,
                                    modifier = Modifier.size(12.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.pause_session_duration_format, formattedSession),
                                    color = colors.text2,
                                    fontFamily = Manrope,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (rom != null && !isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalEdge, vertical = 3.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(11.dp))
                        .clickable { onOpenSaveSlots() }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.quick_slot_carousel_title),
                            color = colors.text,
                            fontFamily = Manrope,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    Text(
                        text = stringResource(R.string.quick_slot_active_slot_header, activeQuickSlot.coerceIn(1, 11)),
                        color = colors.green,
                        fontFamily = Manrope,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }

            val compactHeight = displayedOptions.size > 12

            // Flat Tile Grid (1:1 STORM DS parity: zero section headers, zero outer scroll box)
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 7.dp),
                verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 7.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = isLandscape)
                    .padding(horizontal = horizontalEdge, vertical = if (isLandscape) 2.dp else 4.dp),
            ) {
                items(displayedOptions, key = { it.name }) { option ->
                    val badge = when (option) {
                        SaturnPauseOption.CONTROLLER_MODE -> if (isAnalog3dPad) "3D" else "6B"
                        SaturnPauseOption.QUICK_SAVE,
                        SaturnPauseOption.QUICK_LOAD -> "#${activeQuickSlot.coerceIn(1, 11)}"
                        SaturnPauseOption.FAST_FORWARD -> if (fastForwardActive) {
                            if (fastForwardMultiplier <= 0f) "MAX" else "${fastForwardMultiplier.toInt()}x"
                        } else null
                        SaturnPauseOption.DEPTH_3D_MODE -> if (depth3dMode != SaturnDepth3dMode.OFF) stringResource(R.string.on).uppercase() else null
                        SaturnPauseOption.DISC_SWAP -> if (discCount > 1) "${discCount}x" else null
                        SaturnPauseOption.REWIND -> if (hardcoreActive) "HC" else null
                        else -> null
                    }
                    val destructive = option == SaturnPauseOption.RESET || option == SaturnPauseOption.EXIT
                    val locked = hardcoreActive && (option == SaturnPauseOption.QUICK_LOAD || option == SaturnPauseOption.REWIND || option == SaturnPauseOption.CHEATS_RAM)

                    PauseOptionTile(
                        tileKey = saturnPauseTileKey(option),
                        label = stringResource(option.textResource),
                        icon = saturnPauseOptionIcon(option, soundEnabled),
                        badge = badge,
                        isLandscape = isLandscape,
                        compactHeight = compactHeight,
                        destructive = destructive,
                        locked = locked,
                        focusRequester = if (option == displayedOptions.firstOrNull()) firstTileFocusRequester else null,
                        onClick = {
                            if (destructive) {
                                confirmingOption = option
                            } else {
                                dispatchOption(option)
                            }
                        },
                    )
                }
            }

            // Bottom Controls: Back Button (Landscape) + Quick Slot (Landscape) + Extended Menu Switch + Customizer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalEdge, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isLandscape) {
                    UnifiedBackButton(
                        onClick = onResume,
                        size = 38.dp,
                        iconSize = 19.dp,
                    )
                }
                if (rom != null && isLandscape) {
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(11.dp))
                            .clickable { onOpenSaveSlots() }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Layers,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.quick_slot_active_slot_header, activeQuickSlot.coerceIn(1, 11)),
                            color = colors.green,
                            fontFamily = Manrope,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(if (isLandscape) 38.dp else 40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(11.dp))
                        .clickable { onToggleExtendedPauseMenu(!isExtendedPauseMenuEnabled) }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DashboardCustomize,
                            contentDescription = null,
                            tint = if (isExtendedPauseMenuEnabled) colors.green else colors.text2,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.extended_pause_menu_toggle),
                            color = colors.text,
                            fontFamily = Manrope,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        StormHintTrigger(
                            title = stringResource(R.string.pref_extended_pause_menu_title),
                            message = stringResource(R.string.pref_extended_pause_menu_summary),
                            iconSize = 15.dp,
                        )
                    }

                    WatermelonSwitch(
                        checked = isExtendedPauseMenuEnabled,
                        onCheckedChange = { onToggleExtendedPauseMenu(it) },
                    )
                }

                Box(
                    modifier = Modifier
                        .height(if (isLandscape) 38.dp else 40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(11.dp))
                        .bouncingClickable { showCustomizer = true }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.v792_pause_customizer_btn),
                            color = colors.text,
                            fontFamily = Manrope,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (!isLandscape) {
                Spacer(Modifier.height(4.dp))
                UnifiedBackButton(
                    onClick = onResume,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
        }
        }

        if (showCustomizer) {
            PauseMenuCustomizerDialog(
                availableOptions = allAvailableOptions,
                store = store,
                isExtendedEnabled = isExtendedPauseMenuEnabled,
                onDismiss = { showCustomizer = false },
                onApplied = { customizationVersion++ },
            )
        }

        val currentConfirm = confirmingOption
        if (currentConfirm != null) {
            PauseConfirmationModal(
                option = currentConfirm,
                onCancel = { confirmingOption = null },
                onConfirm = {
                    confirmingOption = null
                    dispatchOption(currentConfirm)
                },
            )
        }

        RequestInitialFocus(firstTileFocusRequester)
    }
}

@Composable
private fun PauseOptionTile(
    tileKey: String,
    label: String,
    icon: ImageVector,
    badge: String? = null,
    isLandscape: Boolean = false,
    compactHeight: Boolean = false,
    destructive: Boolean = false,
    locked: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val colors = watermelon
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)

    val bg = when {
        isFocused -> colors.surface3
        destructive -> lerp(colors.surface2, colors.red, if (colors.isDark) 0.16f else 0.12f)
        else -> colors.surface2
    }
    val border = when {
        isFocused -> colors.green
        destructive -> colors.red.copy(alpha = if (colors.isDark) 0.45f else 0.55f)
        else -> colors.line
    }
    val textColor = if (destructive) colors.red else colors.text
    val tileHeight = when {
        isLandscape && compactHeight -> 56.dp
        isLandscape -> 62.dp
        compactHeight -> 68.dp
        else -> 72.dp
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = tileHeight)
            .clip(shape)
            .background(bg)
            .border(if (isFocused) 1.5.dp else 1.dp, border, shape)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .bouncingClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            StormPauseTileIcon(
                tileKey = tileKey,
                fallback = icon,
                destructive = destructive,
                locked = locked,
                badgeSize = if (isLandscape) 26.dp else if (compactHeight) 28.dp else 32.dp,
                iconSize = if (isLandscape) 15.dp else if (compactHeight) 16.dp else 18.dp,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                color = textColor,
                fontFamily = Manrope,
                fontSize = 10.sp,
                lineHeight = 11.5.sp,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                softWrap = true,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (badge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(5.dp))
                    .background(colors.greenDim)
                    .border(1.dp, colors.green.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badge,
                    color = colors.green,
                    fontFamily = WatermelonMono,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun PauseConfirmationModal(
    option: SaturnPauseOption,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = watermelon
    val isReset = option == SaturnPauseOption.RESET
    val title = stringResource(if (isReset) R.string.pause_confirm_reset_title else R.string.pause_confirm_exit_title)
    val message = stringResource(if (isReset) R.string.pause_confirm_reset_message else R.string.pause_confirm_exit_message)
    val cta = stringResource(if (isReset) R.string.reset else R.string.exit)
    val confirmFocusRequester = remember { FocusRequester() }

    BackHandler { onCancel() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onCancel() }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Escape || event.key == Key.ButtonB)
                ) {
                    onCancel()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(28.dp)
                .widthIn(max = 330.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(20.dp))
                .focusProperties { canFocus = false }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { }
                .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 16.dp),
        ) {
            Icon(
                imageVector = if (isReset) Icons.Filled.RestartAlt else Icons.AutoMirrored.Filled.Logout,
                contentDescription = null,
                tint = colors.red,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = title,
                color = colors.text,
                fontFamily = Manrope,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = message,
                color = colors.text3,
                fontFamily = Manrope,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                PauseConfirmButton(
                    label = stringResource(R.string.cancel),
                    background = colors.surface2,
                    textColor = colors.text,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(9.dp))
                PauseConfirmButton(
                    label = cta,
                    background = colors.red,
                    textColor = Color.White,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f).focusRequester(confirmFocusRequester),
                )
            }
        }
    }

    RequestInitialFocus(confirmFocusRequester)
}

@Composable
private fun PauseConfirmButton(
    label: String,
    background: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .height(42.dp)
            .clip(shape)
            .background(background)
            .let { if (isFocused) it.border(2.dp, colors.green, shape) else it }
            .bouncingClickable(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontFamily = Manrope,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun PauseLandscapeTwoColumn(
    leftPaneWeight: Float,
    leftBlockFocusRequester: FocusRequester,
    rightBlockFocusRequester: FocusRequester,
    headerContent: @Composable () -> Unit,
    perfLockBanner: @Composable () -> Unit,
    multiplayerCard: @Composable () -> Unit,
    speedBarsContent: @Composable () -> Unit,
    bottomControls: @Composable () -> Unit,
    rightPaneContent: @Composable () -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(leftPaneWeight)
                .fillMaxHeight()
                .focusRequester(leftBlockFocusRequester)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.pause_landscape_panels_header),
                color = colors.text2,
                fontFamily = Manrope,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            headerContent()
            perfLockBanner()
            multiplayerCard()
            speedBarsContent()
            Spacer(Modifier.weight(1f, fill = false))
            bottomControls()
        }
        Column(
            modifier = Modifier
                .weight(1f - leftPaneWeight)
                .fillMaxHeight()
                .focusRequester(rightBlockFocusRequester),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.pause_landscape_actions_header),
                    color = colors.text2,
                    fontFamily = Manrope,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.gamepad_block_switch_hint),
                    color = colors.text3,
                    fontFamily = Manrope,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                rightPaneContent()
            }
        }
    }
}

@Composable
private fun SaturnPauseSpeedBarRow(
    title: String,
    icon: ImageVector,
    accent: Color,
    active: Boolean,
    options: List<Pair<String, String>>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    onToggleRun: () -> Unit,
) {
    val colors = watermelon
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface2)
            .border(1.dp, if (active) accent.copy(alpha = 0.65f) else colors.line, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleRun() },
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Text(
                text = title,
                color = colors.text,
                fontFamily = Manrope,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        val rows = options.chunked(4)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            rows.forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    rowOptions.forEach { (valueKey, chipLabel) ->
                        val isSelected = selectedValue == valueKey || selectedValue.toFloatOrNull() == valueKey.toFloatOrNull()
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) accent.copy(alpha = 0.24f) else colors.surface)
                                .border(
                                    1.dp,
                                    if (isSelected) accent else colors.line,
                                    RoundedCornerShape(6.dp),
                                )
                                .clickable { onSelect(valueKey) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = chipLabel,
                                color = if (isSelected) accent else colors.text2,
                                fontFamily = WatermelonMono,
                                fontSize = 9.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
