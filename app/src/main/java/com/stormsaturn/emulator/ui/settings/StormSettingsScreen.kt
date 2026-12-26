package com.stormsaturn.emulator.ui.settings

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.ui.common.StormBottomBackBar
import com.stormsaturn.emulator.ui.common.StormDsPreferenceCard
import com.stormsaturn.emulator.ui.common.StormDsPreferenceCategory
import com.stormsaturn.emulator.ui.common.StormHintTrigger
import com.stormsaturn.emulator.ui.common.StormModalDialog
import com.stormsaturn.emulator.ui.common.StormTvCalibrationBackgroundLayer
import com.stormsaturn.emulator.ui.common.TvCalibrationMode
import com.stormsaturn.emulator.ui.common.stormBottomSystemBarPadding
import com.stormsaturn.emulator.ui.common.stormHorizontalSafePadding
import com.stormsaturn.emulator.ui.common.stormTopSystemBarPadding
import com.stormsaturn.emulator.ui.common.stormTvFocusRing
import com.stormsaturn.emulator.ui.emulator.rom.PauseMenuCustomizationStore
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun StormSettingsScreen(
    currentPage: SettingsPage,
    onNavigatePage: (SettingsPage) -> Unit,
    onBack: () -> Unit,
    launchedInGame: Boolean,
    onReturnToGame: () -> Unit,
    settingsRepository: SettingsRepository,
    shaderLibraryManager: RetroArchShaderLibraryManager?,
    lockInputMapping: Boolean = false,
    lockInputLayout: Boolean = false,
    lockVideoFiltering: Boolean = false,
    onOpenMultiplayer: () -> Unit,
    onOpenInputSetup: () -> Unit,
    onOpenLayouts: () -> Unit,
    onOpenVulkanDrivers: () -> Unit,
    onOpenBiosDirectoryPicker: () -> Unit,
    onOpenRomDirectoryPicker: () -> Unit,
    onOpenSavesDirectoryPicker: () -> Unit,
    onOpenCheatsImport: () -> Unit,
    onSearchCheatsDatabase: () -> Unit = {},
    onClearCheatsDatabase: () -> Unit = {},
    onOpenExportSettings: () -> Unit,
    onOpenImportSettings: () -> Unit,
    onOpenPauseCustomizer: () -> Unit,
    onOpenRaLogin: () -> Unit,
    onOpenSearchExternal: () -> Unit,
    externalSearchTrigger: Int = 0,
) {
    val colors = watermelon
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isTabletTwoCol = configuration.screenWidthDp >= 600
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var prefsRev by remember { mutableIntStateOf(0) }
    var searchOpen by remember(externalSearchTrigger) { mutableStateOf(externalSearchTrigger > 0) }
    var searchQuery by remember { mutableStateOf("") }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            prefsRev++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val tvCalMode = TvCalibrationMode.fromId(
        if (prefsRev >= 0) prefs.getString("tv_calibration_mode", "off") else "off",
    )
    val tvCalBgActive = prefs.getBoolean("tv_calibration_background", false) && tvCalMode != TvCalibrationMode.OFF

    BackHandler(onBack = {
        when {
            searchOpen -> {
                searchOpen = false
                searchQuery = ""
            }
            else -> onBack()
        }
    })

    Box(modifier = Modifier.fillMaxSize().background(colors.bg)) {
        StormTvCalibrationBackgroundLayer(
            mode = tvCalMode,
            enabled = tvCalBgActive,
            isDarkTheme = colors.isDark,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (tvCalBgActive) Color.Transparent else colors.bg),
        ) {
            StormSettingsHeaderBar(
                currentPage = currentPage,
                launchedInGame = launchedInGame,
                onReturnToGame = onReturnToGame,
                onOpenSearch = { searchOpen = true },
                transparentBackground = tvCalBgActive,
            )

            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .stormHorizontalSafePadding()
                    .verticalScroll(scrollState)
                    .padding(bottom = 16.dp),
            ) {
                // Force recomposition when SharedPreferences updates
                val rev = prefsRev
                when (currentPage) {
                    SettingsPage.HOME -> StormSettingsHomePage(
                        prefs = prefs,
                        prefsRev = rev,
                        isTabletTwoCol = isTabletTwoCol,
                        onNavigatePage = onNavigatePage,
                        onOpenMultiplayer = onOpenMultiplayer,
                    )
                    SettingsPage.SYSTEM -> StormSettingsSystemPage(
                        prefs = prefs,
                        prefsRev = rev,
                        settingsRepository = settingsRepository,
                        onOpenMultiplayer = onOpenMultiplayer,
                        onOpenBiosDirectoryPicker = onOpenBiosDirectoryPicker,
                    )
                    SettingsPage.VIDEO -> StormSettingsVideoPage(
                        prefs = prefs,
                        prefsRev = rev,
                        lockVideoFiltering = lockVideoFiltering,
                        shaderLibraryManager = shaderLibraryManager,
                        onOpenVulkanDrivers = onOpenVulkanDrivers,
                    )
                    SettingsPage.AUDIO -> StormSettingsAudioPage(prefs = prefs, prefsRev = rev)
                    SettingsPage.CONTROLS, SettingsPage.GAMEPAD -> StormSettingsControlsPage(
                        prefs = prefs,
                        prefsRev = rev,
                        lockInputMapping = lockInputMapping,
                        lockInputLayout = lockInputLayout,
                        onOpenInputSetup = onOpenInputSetup,
                        onOpenLayouts = onOpenLayouts,
                    )
                    SettingsPage.TRANSLATOR -> StormSettingsTranslatorPage(prefs = prefs, prefsRev = rev)
                    SettingsPage.RETRO_ACHIEVEMENTS -> StormSettingsRaPage(
                        prefs = prefs,
                        prefsRev = rev,
                        onOpenRaLogin = onOpenRaLogin,
                    )
                    SettingsPage.CHEATS -> StormSettingsCheatsPage(
                        prefs = prefs,
                        prefsRev = rev,
                        onOpenCheatsImport = onOpenCheatsImport,
                        onSearchCheatsDatabase = onSearchCheatsDatabase,
                        onClearCheatsDatabase = onClearCheatsDatabase,
                    )
                    SettingsPage.LIBRARY -> StormSettingsLibraryPage(
                        prefs = prefs,
                        prefsRev = rev,
                        onOpenRomDirectoryPicker = onOpenRomDirectoryPicker,
                    )
                    SettingsPage.SAVE_FILES -> StormSettingsSaveFilesPage(
                        prefs = prefs,
                        prefsRev = rev,
                        onOpenSavesDirectoryPicker = onOpenSavesDirectoryPicker,
                    )
                    SettingsPage.GENERAL -> StormSettingsGeneralPage(
                        prefs = prefs,
                        prefsRev = rev,
                        onOpenPauseCustomizer = onOpenPauseCustomizer,
                        onOpenExportSettings = onOpenExportSettings,
                        onOpenImportSettings = onOpenImportSettings,
                    )
                    SettingsPage.ABOUT -> StormSettingsAboutPage(prefs = prefs, prefsRev = rev)
                    SettingsPage.MULTIPLAYER -> StormSettingsHomePage(
                        prefs = prefs,
                        prefsRev = rev,
                        isTabletTwoCol = isTabletTwoCol,
                        onNavigatePage = onNavigatePage,
                        onOpenMultiplayer = onOpenMultiplayer,
                    )
                }
            }

            Box(modifier = Modifier.stormBottomSystemBarPadding()) {
                StormBottomBackBar(onBack = onBack)
            }
        }

        if (searchOpen) {
            StormSettingsQuickSearchDialog(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSelectPage = { page ->
                    searchOpen = false
                    searchQuery = ""
                    if (page == SettingsPage.MULTIPLAYER) {
                        onOpenMultiplayer()
                    } else {
                        onNavigatePage(page)
                    }
                },
                onOpenFullSearch = {
                    searchOpen = false
                    searchQuery = ""
                    onOpenSearchExternal()
                },
                onDismiss = {
                    searchOpen = false
                    searchQuery = ""
                },
            )
        }
    }
}

@Composable
private fun StormSettingsHeaderBar(
    currentPage: SettingsPage,
    launchedInGame: Boolean,
    onReturnToGame: () -> Unit,
    onOpenSearch: () -> Unit,
    transparentBackground: Boolean,
) {
    val colors = watermelon
    val (titleRes, subRes, icon) = when (currentPage) {
        SettingsPage.HOME -> Triple(R.string.settings, R.string.settings_sub_main, Icons.Filled.Settings)
        SettingsPage.SYSTEM -> Triple(R.string.category_system, R.string.settings_sub_firmware, Icons.Filled.Memory)
        SettingsPage.VIDEO -> Triple(R.string.category_video, R.string.settings_sub_video, Icons.Filled.Videocam)
        SettingsPage.AUDIO -> Triple(R.string.category_audio, R.string.settings_sub_audio, Icons.Filled.GraphicEq)
        SettingsPage.CONTROLS, SettingsPage.GAMEPAD -> Triple(R.string.input, R.string.settings_sub_input, Icons.Filled.Gamepad)
        SettingsPage.TRANSLATOR -> Triple(R.string.category_translator, R.string.settings_sub_translator, Icons.Filled.Translate)
        SettingsPage.RETRO_ACHIEVEMENTS -> Triple(R.string.retroachievements, R.string.settings_sub_ra, Icons.Filled.EmojiEvents)
        SettingsPage.MULTIPLAYER -> Triple(R.string.multiplayer, R.string.mp_settings_open_hub_summary, Icons.Filled.Cable)
        SettingsPage.CHEATS -> Triple(R.string.cheats, R.string.settings_sub_cheats, Icons.Filled.Code)
        SettingsPage.LIBRARY -> Triple(R.string.category_roms, R.string.settings_sub_roms, Icons.Filled.Folder)
        SettingsPage.SAVE_FILES -> Triple(R.string.category_save_files, R.string.settings_sub_save, Icons.Filled.Description)
        SettingsPage.GENERAL -> Triple(R.string.category_general, R.string.settings_sub_general, Icons.Filled.Settings)
        SettingsPage.ABOUT -> Triple(R.string.about_app_title, R.string.settings_sub_about, Icons.Filled.Info)
    }
    val pageTitle = stringResource(titleRes)
    val pageSub = stringResource(subRes)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (transparentBackground) Color.Transparent else colors.bg)
            .stormTopSystemBarPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .stormHorizontalSafePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = colors.green, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = pageTitle,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pageSub,
                    color = colors.text2,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            StormHintTrigger(
                title = pageTitle,
                message = pageSub,
                tint = colors.text2,
            )
            if (launchedInGame) {
                Spacer(Modifier.width(8.dp))
                val returnSrc = remember { MutableInteractionSource() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.greenDim)
                        .border(1.dp, colors.green, RoundedCornerShape(8.dp))
                        .stormTvFocusRing(returnSrc, shape = RoundedCornerShape(8.dp))
                        .clickable(interactionSource = returnSrc, indication = LocalIndication.current, onClick = onReturnToGame)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = colors.green, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.pause_resume_button),
                        color = colors.green,
                        fontFamily = SpaceGrotesk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            if (currentPage == SettingsPage.HOME) {
                Spacer(Modifier.width(4.dp))
                val searchSrc = remember { MutableInteractionSource() }
                IconButton(
                    onClick = onOpenSearch,
                    interactionSource = searchSrc,
                    modifier = Modifier.size(36.dp).stormTvFocusRing(searchSrc, shape = RoundedCornerShape(10.dp)),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.cheats_search_hint),
                        tint = colors.text2,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

@Composable
private fun lookupEntryLabel(value: String, valuesRes: Int, optionsRes: Int): String {
    val vals = stringArrayResource(valuesRes)
    val opts = stringArrayResource(optionsRes)
    val idx = vals.indexOfFirst { it.equals(value, ignoreCase = true) }
    return if (idx in opts.indices) opts[idx] else value
}

@Composable
private fun StormSettingsHomePage(
    prefs: SharedPreferences,
    prefsRev: Int,
    isTabletTwoCol: Boolean,
    onNavigatePage: (SettingsPage) -> Unit,
    onOpenMultiplayer: () -> Unit,
) {
    val context = LocalContext.current
    val onLabel = stringResource(R.string.on)
    val offLabel = stringResource(R.string.off)

    val coreName = stringResource(R.string.storm_unified_core_title)
    val region = SaturnRegion.fromNativeId(prefs.getString("saturn_region", "0")?.toIntOrNull())
    val rawCart = prefs.getString("saturn_cartridge", "0")
    val cart = rawCart?.toIntOrNull()?.let { SaturnCartridge.fromNativeId(it) } ?: SaturnCartridge.fromStringCode(rawCart)
    val systemSub = "$coreName - ${region.code} - ${cart.localizedName(context)}"

    val renderer = prefs.getString("video_renderer", "vulkan") ?: "vulkan"
    val resScale = prefs.getString("video_internal_resolution", "1") ?: "1"
    val filter = prefs.getString("video_filtering", "linear") ?: "linear"
    val rendererName = lookupEntryLabel(renderer, R.array.saturn_video_renderer_values, R.array.saturn_video_renderer_options)
    val filterName = lookupEntryLabel(filter, R.array.saturn_video_filtering_values, R.array.saturn_video_filtering_options)
    val videoSub = "$rendererName - ${resScale}x - $filterName"

    val audioOn = prefs.getBoolean("sound_enabled", true)
    val audioSub = if (!audioOn) offLabel else {
        val vol = prefs.getInt("audio_volume", 100).coerceIn(0, 200)
        val interp = prefs.getString("audio_interpolation", "linear") ?: "linear"
        val interpName = lookupEntryLabel(interp, R.array.audio_interpolation_values, R.array.audio_interpolation_options)
        "${stringResource(R.string.volume)}: $vol% - $interpName"
    }

    val opacity = prefs.getInt("input_opacity", 75)
    val haptic = prefs.getBoolean("input_touch_haptic_feedback_enabled", true)
    val inputSub = "${stringResource(R.string.v793_summary_touch)}: $opacity% - ${stringResource(R.string.v793_summary_vibration)}: ${if (haptic) onLabel else offLabel}"

    val translatorOn = prefs.getBoolean("translator_enabled", false)
    val targetLang = prefs.getString("translator_target_lang", "ru")?.uppercase() ?: "RU"
    val translatorSub = if (translatorOn) "${stringResource(R.string.v793_status_enabled)} (-> $targetLang)" else stringResource(R.string.retro_achievements_disabled)

    val raOn = prefs.getBoolean("ra_enabled", true)
    val raUser = prefs.getString("ra_username", "").orEmpty()
    val raHardcore = prefs.getBoolean("ra_hardcore_enabled", false)
    val raSub = when {
        raOn && raUser.isNotBlank() -> "$raUser - ${stringResource(if (raHardcore) R.string.ra_mode_hardcore else R.string.ra_mode_softcore)}"
        raOn -> stringResource(R.string.v793_ra_login_required)
        else -> stringResource(R.string.v793_ra_not_connected)
    }

    val cheatsOn = prefs.getBoolean("cheats_enabled", true)
    val cheatsSub = "${stringResource(R.string.v793_summary_cheat_engine)}: ${if (cheatsOn) onLabel else offLabel}"

    val romDirs = prefs.getStringSet("rom_search_dirs", emptySet()) ?: emptySet()
    val viewMode = prefs.getString("rom_view_mode", "grid") ?: "grid"
    val modeStr = stringResource(if (viewMode == "grid") R.string.v793_view_mode_grid else R.string.v793_view_mode_list)
    val romsSub = if (romDirs.isNotEmpty()) "${romDirs.size} - $modeStr" else modeStr

    val autoSave = prefs.getBoolean("auto_save_state_on_exit", false)
    val autoLoad = prefs.getBoolean("auto_load_state_on_launch", false)
    val saveSub = buildList {
        if (autoSave) add(context.getString(R.string.v793_summary_autosave))
        if (autoLoad) add(context.getString(R.string.v793_summary_autoload))
        if (isEmpty()) add(context.getString(R.string.v793_summary_standard_mode))
    }.joinToString(" - ")

    val themeName = lookupEntryLabel(prefs.getString("theme", "dark") ?: "dark", R.array.theme_values, R.array.theme_options)
    val store = remember(context, prefsRev) { PauseMenuCustomizationStore(context) }
    val pauseTag = stringResource(
        if (store.getCustomOrder().isNotEmpty() || store.getHiddenItems().isNotEmpty()) {
            R.string.v793_summary_submenu_custom
        } else {
            R.string.v793_summary_submenu_default
        },
    )
    val generalSub = "$themeName - $pauseTag"

    val appVer = remember {
        (runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "2.4.17")
            .removePrefix("v").removePrefix("V")
    }
    val aboutSub = "STORM SATURN $appVer - Android ${android.os.Build.VERSION.RELEASE}"

    data class HomeCard(val icon: ImageVector, val title: String, val sub: String, val hint: String, val onClick: () -> Unit)

    val renderGroup: @Composable (String, List<HomeCard>) -> Unit = { catTitle, items ->
        StormDsPreferenceCategory(catTitle)
        if (isTabletTwoCol) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                items.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        pair.forEach { card ->
                            Box(modifier = Modifier.weight(1f)) {
                                StormDsPreferenceCard(
                                    title = card.title,
                                    summary = card.sub,
                                    icon = card.icon,
                                    horizontalPadding = 0.dp,
                                    hintMessage = card.hint,
                                    onClick = card.onClick,
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            items.forEach { card ->
                StormDsPreferenceCard(
                    title = card.title,
                    summary = card.sub,
                    icon = card.icon,
                    hintMessage = card.hint,
                    onClick = card.onClick,
                )
            }
        }
    }

    renderGroup(
        stringResource(R.string.v794_cat_main_emulation_hardware),
        listOf(
            HomeCard(Icons.Filled.Memory, stringResource(R.string.category_system), systemSub, stringResource(R.string.saturn_category_system_summary)) { onNavigatePage(SettingsPage.SYSTEM) },
            HomeCard(Icons.Filled.Videocam, stringResource(R.string.category_video), videoSub, stringResource(R.string.category_video_summary)) { onNavigatePage(SettingsPage.VIDEO) },
            HomeCard(Icons.Filled.GraphicEq, stringResource(R.string.category_audio), audioSub, stringResource(R.string.category_audio_summary)) { onNavigatePage(SettingsPage.AUDIO) },
            HomeCard(Icons.Filled.Gamepad, stringResource(R.string.input), inputSub, stringResource(R.string.input_summary)) { onNavigatePage(SettingsPage.CONTROLS) },
        ),
    )
    renderGroup(
        stringResource(R.string.v794_cat_main_features_tools),
        listOf(
            HomeCard(Icons.Filled.Translate, stringResource(R.string.category_translator), translatorSub, stringResource(R.string.category_translator_summary)) { onNavigatePage(SettingsPage.TRANSLATOR) },
            HomeCard(Icons.Filled.EmojiEvents, stringResource(R.string.retroachievements), raSub, stringResource(R.string.retroachievements_summary)) { onNavigatePage(SettingsPage.RETRO_ACHIEVEMENTS) },
            HomeCard(Icons.Filled.Cable, stringResource(R.string.multiplayer), stringResource(R.string.mp_settings_open_hub_summary), stringResource(R.string.mp_settings_open_hub_summary), onOpenMultiplayer),
            HomeCard(Icons.Filled.Code, stringResource(R.string.cheats), cheatsSub, stringResource(R.string.cheats_summary)) { onNavigatePage(SettingsPage.CHEATS) },
        ),
    )
    renderGroup(
        stringResource(R.string.v794_cat_main_library_data),
        listOf(
            HomeCard(Icons.Filled.Folder, stringResource(R.string.category_roms), romsSub, stringResource(R.string.category_roms_summary)) { onNavigatePage(SettingsPage.LIBRARY) },
            HomeCard(Icons.Filled.Description, stringResource(R.string.category_save_files), saveSub, stringResource(R.string.category_save_files_summary)) { onNavigatePage(SettingsPage.SAVE_FILES) },
        ),
    )
    renderGroup(
        stringResource(R.string.v794_cat_main_app_system),
        listOf(
            HomeCard(Icons.Filled.Settings, stringResource(R.string.category_general), generalSub, stringResource(R.string.category_general_summary)) { onNavigatePage(SettingsPage.GENERAL) },
            HomeCard(Icons.Filled.Info, stringResource(R.string.about_app_title), aboutSub, stringResource(R.string.about_app_summary)) { onNavigatePage(SettingsPage.ABOUT) },
        ),
    )
}

@Composable
private fun StormSettingsQuickSearchDialog(
    query: String,
    onQueryChange: (String) -> Unit,
    onSelectPage: (SettingsPage) -> Unit,
    onOpenFullSearch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    val allEntries = listOf(
        Triple(SettingsPage.SYSTEM, stringResource(R.string.category_system), stringResource(R.string.settings_sub_firmware)),
        Triple(SettingsPage.VIDEO, stringResource(R.string.category_video), stringResource(R.string.settings_sub_video)),
        Triple(SettingsPage.AUDIO, stringResource(R.string.category_audio), stringResource(R.string.settings_sub_audio)),
        Triple(SettingsPage.CONTROLS, stringResource(R.string.input), stringResource(R.string.settings_sub_input)),
        Triple(SettingsPage.TRANSLATOR, stringResource(R.string.category_translator), stringResource(R.string.settings_sub_translator)),
        Triple(SettingsPage.RETRO_ACHIEVEMENTS, stringResource(R.string.retroachievements), stringResource(R.string.settings_sub_ra)),
        Triple(SettingsPage.MULTIPLAYER, stringResource(R.string.multiplayer), stringResource(R.string.mp_settings_open_hub_summary)),
        Triple(SettingsPage.CHEATS, stringResource(R.string.cheats), stringResource(R.string.settings_sub_cheats)),
        Triple(SettingsPage.LIBRARY, stringResource(R.string.category_roms), stringResource(R.string.settings_sub_roms)),
        Triple(SettingsPage.SAVE_FILES, stringResource(R.string.category_save_files), stringResource(R.string.settings_sub_save)),
        Triple(SettingsPage.GENERAL, stringResource(R.string.category_general), stringResource(R.string.settings_sub_general)),
        Triple(SettingsPage.ABOUT, stringResource(R.string.about_app_title), stringResource(R.string.settings_sub_about)),
    )
    val q = query.trim().lowercase()
    val filtered = if (q.isEmpty()) allEntries else allEntries.filter { (_, t, s) ->
        t.lowercase().contains(q) || s.lowercase().contains(q)
    }

    StormModalDialog(
        onDismissRequest = onDismiss,
        backgroundColor = colors.surface2,
        contentColor = colors.text,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.cheats_search_hint), color = colors.text3, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = colors.text, fontFamily = SpaceGrotesk, fontSize = 14.sp),
                        cursorBrush = SolidColor(colors.green),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close), tint = colors.text2, modifier = Modifier.size(18.dp))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                filtered.forEach { (page, title, sub) ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface3)
                            .clickable { onSelectPage(page) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(title, color = colors.text, fontFamily = SpaceGrotesk, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(sub, color = colors.text2, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.greenDim)
                        .clickable { onOpenFullSearch() }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.settings),
                        color = colors.green,
                        fontFamily = SpaceGrotesk,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        confirmButton = {},
    )
}
