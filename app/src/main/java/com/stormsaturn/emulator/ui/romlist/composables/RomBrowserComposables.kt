package com.stormsaturn.emulator.ui.romlist.composables

import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.TextButton
import android.os.Process
import android.app.Activity
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.style.TextAlign
import com.stormsaturn.emulator.ui.theme.WatermelonColors
import com.stormsaturn.emulator.extensions.StormPopupImmersiveEffect
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewList
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.RomFilter
import com.stormsaturn.emulator.domain.model.RomModFilter
import com.stormsaturn.emulator.domain.model.RomModFilterOption
import com.stormsaturn.emulator.domain.model.RomViewMode
import com.stormsaturn.emulator.domain.model.SortingMode
import com.stormsaturn.emulator.domain.model.SortingOrder
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.RomModTagExtractor
import com.stormsaturn.emulator.ui.common.StormCoverModPill
import com.stormsaturn.emulator.ui.common.StormDropdownOption
import com.stormsaturn.emulator.ui.common.StormIconDropdown
import com.stormsaturn.emulator.ui.common.StormPlatformDropdown
import com.stormsaturn.emulator.ui.common.WatermelonMark
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlin.time.Duration

@Composable
fun WatermelonLibraryHeader(
    isSearchActive: Boolean,
    searchQuery: String,
    onSearchQueryChanged: (String?) -> Unit,
    onOpenSingleRom: () -> Unit = {},
    onRandomRom: () -> Unit = {},
    onRefresh: () -> Unit,
    onCheckUpdates: () -> Unit = {},
    sgwUpdateCount: Int = 0,
    onOpenSgwStore: (openUpdatesTab: Boolean) -> Unit = {},
    onOpenMultiplayer: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenPlayerStats: () -> Unit = {},
    onReportProblem: () -> Unit = {},
    transparentBackground: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    var searchOpen by remember { mutableStateOf(isSearchActive) }
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) searchOpen = true
    }
    BackHandler(enabled = searchOpen) {
        searchOpen = false
        onSearchQueryChanged(null)
    }
    var overflowOpen by remember { mutableStateOf(false) }
    var showFullExitConfirm by remember { mutableStateOf(false) }
    val hostActivity = LocalContext.current as? Activity
    val searchFocusRequester = remember { FocusRequester() }

    Column(modifier = modifier.fillMaxWidth().background(if (transparentBackground) Color.Transparent else colors.bg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searchOpen) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = accentColorForSearch(colors),
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp).size(19.dp),
                )
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { onSearchQueryChanged(it) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(colors.red),
                    decorationBox = { innerTextField ->
                        Box {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.hint_search_roms),
                                    color = colors.text3,
                                    fontSize = 15.sp,
                                )
                            }
                            innerTextField()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                        .focusRequester(searchFocusRequester),
                )
                LaunchedEffect(Unit) {
                    runCatching { searchFocusRequester.requestFocus() }
                }
                IconButton(
                    onClick = {
                        if (searchQuery.isNotEmpty()) {
                            onSearchQueryChanged("")
                        } else {
                            searchOpen = false
                            onSearchQueryChanged(null)
                        }
                    },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = colors.text2,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    WatermelonMark(height = 22.dp)
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.Bold)) {
                                append("STORM ")
                            }
                            withStyle(SpanStyle(color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)) {
                                append("SATURN")
                            }
                        },
                        fontFamily = SpaceGrotesk,
                        fontSize = 15.5.sp,
                        letterSpacing = (-0.3).sp,
                        softWrap = false,
                        maxLines = 1,
                    )
                }

                Spacer(Modifier.weight(1f))

                IconButton(onClick = onOpenMultiplayer, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Groups,
                        contentDescription = stringResource(R.string.multiplayer),
                        tint = colors.text2,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    IconButton(onClick = { onOpenSgwStore(sgwUpdateCount > 0) }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Filled.CloudDownload,
                            contentDescription = stringResource(R.string.sgw_store_title),
                            tint = if (sgwUpdateCount > 0) colors.green else colors.text2,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    if (sgwUpdateCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 4.dp, end = 3.dp)
                                .clip(CircleShape)
                                .background(colors.red)
                                .padding(horizontal = 4.dp, vertical = 0.5.dp),
                        ) {
                            Text(
                                text = sgwUpdateCount.coerceAtMost(99).toString(),
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                IconButton(onClick = { searchOpen = true; onSearchQueryChanged("") }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.action_search_roms), tint = colors.text2, modifier = Modifier.size(19.dp))
                }
                Box {
                    IconButton(onClick = { overflowOpen = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.options), tint = colors.text2, modifier = Modifier.size(19.dp))
                    }
                    DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                        StormPopupImmersiveEffect()
                        DropdownMenuItem(onClick = { overflowOpen = false; onOpenSingleRom() }) {
                            Text(stringResource(R.string.action_open_single_rom))
                        }
                        DropdownMenuItem(onClick = { overflowOpen = false; onRandomRom() }) {
                            Text(stringResource(R.string.rom_list_random_rom))
                        }
                        DropdownMenuItem(onClick = { overflowOpen = false; onRefresh() }) {
                            Text(stringResource(R.string.action_refresh_rom_list))
                        }
                        DropdownMenuItem(onClick = { overflowOpen = false; onCheckUpdates() }) {
                            Text(stringResource(R.string.rom_list_check_updates))
                        }
                        DropdownMenuItem(onClick = { overflowOpen = false; onOpenSgwStore(false) }) {
                            Text(stringResource(R.string.sgw_store_title))
                        }
                        DropdownMenuItem(onClick = { overflowOpen = false; onOpenPlayerStats() }) {
                            Text(stringResource(R.string.feature_stats_menu_title))
                        }
                        DropdownMenuItem(onClick = { overflowOpen = false; onReportProblem() }) {
                            Text(stringResource(R.string.feature_problem_report_menu_title))
                        }
                    }
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.settings), tint = colors.text2, modifier = Modifier.size(19.dp))
                }
                val tvContext = LocalContext.current
                val isTvDevice = remember(tvContext) {
                    (tvContext.getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager)
                        ?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
                }
                if (isTvDevice) {
                    IconButton(onClick = { showFullExitConfirm = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = stringResource(R.string.exit), tint = colors.red, modifier = Modifier.size(19.dp))
                    }
                }
                if (showFullExitConfirm) {
                    Dialog(
                        onDismissRequest = { showFullExitConfirm = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false),
                    ) {
        com.stormsaturn.emulator.extensions.ApplyImmersiveDialogWindow()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.line, RoundedCornerShape(18.dp))
                                .padding(20.dp),
                        ) {
                            Text(stringResource(R.string.exit), color = colors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(R.string.exit) + "?", color = colors.text2, fontSize = 14.sp)
                            Spacer(Modifier.height(16.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { showFullExitConfirm = false }) {
                                    Text(stringResource(R.string.cancel), color = colors.text)
                                }
                                TextButton(onClick = { showFullExitConfirm = false; hostActivity?.finishAffinity(); Process.killProcess(Process.myPid()) }) {
                                    Text(stringResource(R.string.exit), color = colors.red, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    }
}

@Composable
fun WatermelonChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedBg: Color = watermelon.red,
    unselectedBorderColor: Color? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 10.5.sp,
    cornerRadius: androidx.compose.ui.unit.Dp = 20.dp,
    horizontalPadding: androidx.compose.ui.unit.Dp = 13.dp,
    verticalPadding: androidx.compose.ui.unit.Dp = 7.dp,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
        ),
        label = "chip_press",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) selectedBg else if (colors.isDark) colors.surface2 else colors.surface3,
        label = "chip_bg",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(bgColor)
            .let {
                when {
                    isFocused -> it.border(1.dp, colors.red, shape)
                    !selected && unselectedBorderColor != null -> it.border(0.8.dp, unselectedBorderColor, shape)
                    else -> it
                }
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else colors.text2,
            fontFamily = SpaceGrotesk,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
        )
    }
}

@Composable
private fun accentColorForSearch(colors: WatermelonColors): Color = colors.green

@Composable
fun FilterChipsRow(
    selected: RomFilter,
    hasActiveModFilter: Boolean = false,
    onFilterSelected: (RomFilter) -> Unit,
    selectedModFilter: RomModFilter = RomModFilter.NONE,
    totalModCount: Int = 0,
    modOptions: List<RomModFilterOption> = emptyList(),
    onModFilterSelected: ((RomModFilter) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val categoryItems = remember {
        listOf(
            Triple(RomFilter.ALL, R.string.rom_filter_all, R.drawable.ic_cat_all_games),
            Triple(RomFilter.FAVORITES, R.string.rom_filter_favorites, R.drawable.ic_cat_favorites),
            Triple(RomFilter.RECENTLY_PLAYED, R.string.rom_filter_recently_played, R.drawable.ic_cat_recent),
            Triple(RomFilter.UNPLAYED, R.string.rom_filter_unplayed, R.drawable.ic_cat_unplayed),
            Triple(RomFilter.HAS_SAVES, R.string.rom_filter_has_saves, R.drawable.ic_cat_saves),
            Triple(RomFilter.TRANSLATED_RUS, R.string.saturn_filter_translated_rus, R.drawable.ic_cat_translations),
            Triple(RomFilter.WITH_RETRO_ACHIEVEMENTS, R.string.rom_filter_retro_achievements, R.drawable.ic_cat_achievements),
        )
    }
    val platformItems = remember {
        listOf(
            Triple(RomFilter.ALL, R.string.saturn_platform_filter_all, R.drawable.ic_plat_all),
            Triple(RomFilter.SATURN_ONLY, R.string.saturn_filter_saturn, R.drawable.ic_plat_saturn),
            Triple(RomFilter.VSATURN_ONLY, R.string.saturn_filter_vsaturn, R.drawable.ic_plat_vsaturn),
            Triple(RomFilter.HISATURN_ONLY, R.string.saturn_filter_hisaturn, R.drawable.ic_plat_hisaturn),
            Triple(RomFilter.STV_ONLY, R.string.saturn_filter_stv, R.drawable.ic_plat_stv),
        )
    }

    val isPlatformFilter = selected == RomFilter.SATURN_ONLY ||
        selected == RomFilter.VSATURN_ONLY ||
        selected == RomFilter.HISATURN_ONLY ||
        selected == RomFilter.STV_ONLY

    val selectedCategory = if (isPlatformFilter) RomFilter.ALL else selected
    val selectedPlatform = if (isPlatformFilter) selected else RomFilter.ALL

    val categoryOptions = categoryItems.map { (flt, labelRes, iconRes) ->
        StormDropdownOption(
            value = flt,
            label = stringResource(labelRes),
            iconRes = iconRes,
        )
    }
    val platformOptions = platformItems.map { (flt, labelRes, iconRes) ->
        StormDropdownOption(
            value = flt,
            label = stringResource(labelRes),
            iconRes = iconRes,
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StormIconDropdown(
            selectedValue = selectedCategory,
            options = categoryOptions,
            onSelected = onFilterSelected,
            isActive = !isPlatformFilter && selected != RomFilter.ALL,
            iconOnlyTrigger = true,
            modifier = Modifier.weight(1f),
        )
        StormIconDropdown(
            selectedValue = selectedPlatform,
            options = platformOptions,
            onSelected = onFilterSelected,
            isActive = isPlatformFilter,
            iconOnlyTrigger = true,
            modifier = Modifier.weight(1f),
        )
        val allModsLabel = stringResource(R.string.rom_filter_mods_all)
        val modDropdownOptions = buildList {
            add(StormDropdownOption<RomModFilter>(RomModFilter.NONE, "$allModsLabel ($totalModCount)", iconRes = R.drawable.ic_mod_all))
            modOptions.forEach { opt ->
                add(StormDropdownOption<RomModFilter>(RomModFilter.SPECIFIC(opt.tag), "${opt.tag} (${opt.count})", iconRes = modTagIconRes(opt.tag)))
            }
        }
        val activeModKey: RomModFilter = when (selectedModFilter) {
            is RomModFilter.SPECIFIC -> modOptions.firstOrNull { it.tag.equals(selectedModFilter.tag, ignoreCase = true) }?.let { RomModFilter.SPECIFIC(it.tag) } ?: RomModFilter.NONE
            else -> RomModFilter.NONE
        }
        StormIconDropdown(
            selectedValue = activeModKey,
            options = modDropdownOptions,
            onSelected = { chosen ->
                if (chosen == RomModFilter.NONE) {
                    if (selectedModFilter != RomModFilter.NONE) onModFilterSelected?.invoke(selectedModFilter)
                } else {
                    onModFilterSelected?.invoke(chosen)
                }
            },
            isActive = activeModKey != RomModFilter.NONE || hasActiveModFilter,
            accentColor = colors.green,
            iconOnlyTrigger = true,
            modifier = Modifier.weight(1f),
        )
    }
}


@androidx.annotation.DrawableRes
internal fun modTagIconRes(tag: String?): Int {
    val norm = tag?.trim()?.uppercase(java.util.Locale.ROOT)?.replace(Regex("""[\s_\-]+"""), " ").orEmpty()
    if (norm.isEmpty()) return R.drawable.ic_mod_all
    val isMachine = Regex("""\bM\.?(?:\s|$)""").containsMatchIn(norm) || "MACHINE" in norm || "AUTO" in norm
    val isVoice = "VOICE" in norm || ("DUB" in norm && "UNDUB" !in norm)
    return when {
        "UNDUB" in norm -> R.drawable.ic_mod_undub
        "60FPS" in norm || "60 FPS" in norm || "WIDESCREEN" in norm || "16:9" in norm || "FPS" in norm -> R.drawable.ic_mod_60fps
        ("RUS" in norm || "RU " in norm || norm.endsWith(" RU")) && isVoice -> R.drawable.ic_mod_rus_voice
        ("ENG" in norm || "EN " in norm || norm.endsWith(" EN")) && isVoice -> R.drawable.ic_mod_eng_voice
        ("RUS" in norm || "RU " in norm || norm.endsWith(" RU")) && isMachine -> R.drawable.ic_mod_m_rus
        ("RUS" in norm || "RU " in norm || norm.endsWith(" RU")) -> R.drawable.ic_mod_rus
        ("ENG" in norm || "EN " in norm || norm.endsWith(" EN")) && isMachine -> R.drawable.ic_mod_m_eng
        ("ENG" in norm || "EN " in norm || norm.endsWith(" EN")) -> R.drawable.ic_mod_eng
        else -> R.drawable.ic_mod_other
    }
}


@Composable
fun LibrarySectionHeader(
    title: String,
    inFolder: Boolean,
    sortingMode: SortingMode,
    sortingOrder: SortingOrder,
    gamesCount: Int,
    viewMode: RomViewMode? = null,
    onToggleViewMode: (() -> Unit)? = null,
    onNavigateUp: () -> Unit,
    onSortSelected: (SortingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (inFolder) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = 148.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onNavigateUp),
            ) {
                Icon(Icons.Filled.Folder, contentDescription = stringResource(R.string.rom_browser_navigate_up), tint = colors.green, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = title,
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Text(
                text = stringResource(R.string.library_sort_label),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 104.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        val arrow = if (sortingOrder == SortingOrder.ASCENDING) " ↑" else " ↓"
        val sortOptions = listOf(
            StormDropdownOption(
                value = SortingMode.ALPHABETICALLY,
                label = "A-Z" + if (sortingMode == SortingMode.ALPHABETICALLY) arrow else "",
                iconRes = R.drawable.ic_sort_az,
            ),
            StormDropdownOption(
                value = SortingMode.RECENTLY_PLAYED,
                label = stringResource(R.string.rom_sort_recent_chip) + if (sortingMode == SortingMode.RECENTLY_PLAYED) arrow else "",
                iconRes = R.drawable.ic_sort_recent,
            ),
            StormDropdownOption(
                value = SortingMode.MOST_PLAYED,
                label = stringResource(R.string.rom_sort_most_played_chip) + if (sortingMode == SortingMode.MOST_PLAYED) arrow else "",
                iconRes = R.drawable.ic_sort_most_played,
            ),
            StormDropdownOption(
                value = SortingMode.PLATFORM,
                label = stringResource(R.string.library_sort_platform_chip) + if (sortingMode == SortingMode.PLATFORM) arrow else "",
                iconRes = R.drawable.ic_sort_platform,
            ),
        )
        StormIconDropdown(
            selectedValue = sortingMode,
            options = sortOptions,
            onSelected = onSortSelected,
            modifier = Modifier.weight(1f),
            accentColor = colors.green,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.rom_games_count, gamesCount),
            color = colors.text3,
            fontFamily = WatermelonMono,
            fontSize = 10.sp,
            maxLines = 1,
        )
        if (viewMode != null && onToggleViewMode != null) {
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleViewMode),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (viewMode == RomViewMode.GRID) Icons.Filled.ViewList else Icons.Filled.GridView,
                    contentDescription = stringResource(R.string.rom_view_toggle),
                    tint = colors.green,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
fun ContinuePlayingShelf(
    roms: List<Rom>,
    coverByHash: Map<String, String>,
    boxArtByUri: Map<String, String> = emptyMap(),
    quickResumeHasSaveState: Boolean = false,
    quickResumeSaveTimestamp: Long? = null,
    onRomClicked: (Rom) -> Unit,
    onQuickResumeRom: (Rom) -> Unit = onRomClicked,
    onRomLongPressed: (Rom) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    onRomFocused: (Rom) -> Unit = {},
    onRomVisible: (Rom) -> Unit = {},
) {
    if (roms.isEmpty()) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    var isLibretroEnabled by remember { mutableStateOf(prefs.getBoolean("rom_libretro_covers_enabled", true)) }
    var isRaCoversEnabled by remember { mutableStateOf(prefs.getBoolean("rom_ra_covers_enabled", true)) }

    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "rom_libretro_covers_enabled" -> isLibretroEnabled = sp.getBoolean(key, true)
                "rom_ra_covers_enabled" -> isRaCoversEnabled = sp.getBoolean(key, true)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val anyCoversEnabled = isLibretroEnabled || isRaCoversEnabled
    var isCollapsed by remember { mutableStateOf(prefs.getBoolean("continue_playing_shelf_collapsed", false)) }
    val colors = watermelon

    Column(modifier = modifier.padding(top = 14.dp, bottom = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    val next = !isCollapsed
                    isCollapsed = next
                    prefs.edit().putBoolean("continue_playing_shelf_collapsed", next).apply()
                }
                .padding(start = horizontalPadding, end = horizontalPadding, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.rom_continue_playing),
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                 maxLines = 1, overflow = TextOverflow.Ellipsis,)
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = roms.size.toString(),
                        color = colors.text3,
                        fontSize = 11.sp,
                        fontFamily = WatermelonMono,
                        fontWeight = FontWeight.Bold,
                     maxLines = 1, overflow = TextOverflow.Ellipsis,)
                }
            }
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isCollapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                    contentDescription = stringResource(if (isCollapsed) R.string.ui_rom_browser_expand else R.string.ui_rom_browser_collapse),
                    tint = colors.text2,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = !isCollapsed,
            enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val topRom = roms.firstOrNull()
                if (topRom != null) {
                    LaunchedEffect(topRom.uri) {
                        onRomVisible(topRom)
                    }
                    QuickResumeBannerCard(
                        rom = topRom,
                        coverUrl = coverByHash[topRom.retroAchievementsHash] ?: coverByHash[topRom.uri.toString()],
                        boxArtUrl = boxArtByUri[topRom.uri.toString()]?.takeIf { it.isNotEmpty() },
                        boxArtLoading = anyCoversEnabled && (boxArtByUri[topRom.uri.toString()] == null),
                        hasQuickSave = quickResumeHasSaveState,
                        quickSaveTimestampMs = quickResumeSaveTimestamp,
                        onQuickResume = { onQuickResumeRom(topRom) },
                        onLongPress = { onRomLongPressed(topRom) },
                        onFocused = onRomFocused,
                        modifier = Modifier.padding(horizontal = horizontalPadding),
                    )
                }
                // storm:media-carousel (Continue Playing game-art covers)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(roms, key = { it.uri.toString() }, contentType = { "continue_rom" }) { rom ->
                        LaunchedEffect(rom.uri) {
                            onRomVisible(rom)
                        }
                        ContinuePlayingCard(
                            rom = rom,
                            coverUrl = coverByHash[rom.retroAchievementsHash] ?: coverByHash[rom.uri.toString()],
                            boxArtUrl = boxArtByUri[rom.uri.toString()]?.takeIf { it.isNotEmpty() },
                            boxArtLoading = anyCoversEnabled && (boxArtByUri[rom.uri.toString()] == null),
                            onClick = { onRomClicked(rom) },
                            onLongPress = { onRomLongPressed(rom) },
                            onFocused = onRomFocused,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinuePlayingCard(
    rom: Rom,
    coverUrl: String?,
    boxArtUrl: String?,
    boxArtLoading: Boolean = false,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onFocused: (Rom) -> Unit = {},
) {
    val colors = watermelon
    val shape = RoundedCornerShape(8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    androidx.compose.runtime.LaunchedEffect(isFocused) {
        if (isFocused) onFocused(rom)
    }
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
        ),
        label = "press",
    )

    Column(
        modifier = Modifier
            .width(116.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(SaturnBoxArtAspectRatio)
                .shadow(6.dp, shape)
                .clip(shape)
                .then(if (isFocused) Modifier.border(3.dp, colors.red, shape) else Modifier),
        ) {
            WatermelonRomArt(
                rom = rom,
                boxArtUrl = boxArtUrl,
                raCoverUrl = coverUrl,
                initialsFontSize = 26.sp,
                boxArtLoading = boxArtLoading,
                modifier = Modifier.fillMaxWidth().aspectRatio(SaturnBoxArtAspectRatio),
            )
            val continueModLabel = remember(rom.fileName, rom.name, rom.config.customName) {
                RomModTagExtractor.primaryModTag(rom)
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 6.dp, top = 6.dp, end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                PlatformBadge(
                    text = romPlatformLabel(rom, androidx.compose.ui.platform.LocalContext.current),
                    fontSize = 8.sp,
                )
                if (continueModLabel != null) {
                    StormCoverModPill(
                        text = continueModLabel,
                        compact = false,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                    .padding(start = 8.dp, end = 8.dp, top = 9.dp, bottom = 7.dp),
            ) {
                Text(
                    text = romDisplayName(rom),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 7.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
        val lastPlayedLabel = rom.lastPlayed?.let {
            DateUtils.getRelativeTimeSpanString(it.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        }
        if (lastPlayedLabel != null) {
            Text(
                text = stringResource(R.string.rom_last_played_format, lastPlayedLabel),
                color = watermelon.text3,
                fontFamily = WatermelonMono,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 1.dp, top = 5.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickResumeBannerCard(
    rom: Rom,
    coverUrl: String?,
    boxArtUrl: String?,
    boxArtLoading: Boolean = false,
    hasQuickSave: Boolean = false,
    quickSaveTimestampMs: Long? = null,
    onQuickResume: () -> Unit,
    onLongPress: () -> Unit,
    onFocused: (Rom) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val accentColor = Color(com.stormsaturn.emulator.ui.theme.AppThemeManager.getAccentColor())
    val shape = RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    LaunchedEffect(isFocused) {
        if (isFocused) onFocused(rom)
    }
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        label = "quick_resume_press",
    )
    val saveDateFormat = remember { java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()) }

    val subtitleText = if (hasQuickSave) {
        if (quickSaveTimestampMs != null && quickSaveTimestampMs > 0L) {
            stringResource(
                R.string.feature_quick_resume_from_save,
                saveDateFormat.format(java.util.Date(quickSaveTimestampMs)),
            )
        } else {
            stringResource(R.string.feature_quick_resume_from_save_ready)
        }
    } else {
        val lastPlayedLabel = rom.lastPlayed?.let {
            DateUtils.getRelativeTimeSpanString(it.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        }
        if (lastPlayedLabel != null) {
            stringResource(R.string.feature_quick_resume_last_played, lastPlayedLabel)
        } else {
            stringResource(R.string.feature_quick_resume_no_save_hint)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        colors.surface2,
                        colors.surface,
                    )
                )
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) accentColor else accentColor.copy(alpha = 0.45f),
                shape = shape,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onQuickResume,
                onLongClick = onLongPress,
            )
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .aspectRatio(SaturnBoxArtAspectRatio)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            WatermelonRomArt(
                rom = rom,
                boxArtUrl = boxArtUrl,
                raCoverUrl = coverUrl,
                initialsFontSize = 15.sp,
                boxArtLoading = boxArtLoading,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(
                    text = romPlatformLabel(rom, androidx.compose.ui.platform.LocalContext.current),
                    fontSize = 8.sp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.feature_quick_resume_continue),
                    color = accentColor,
                    fontFamily = WatermelonMono,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = romDisplayName(rom),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitleText,
                color = if (hasQuickSave) colors.green else colors.text3,
                fontFamily = WatermelonMono,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(accentColor)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.feature_quick_resume_continue),
                color = Color.Black,
                fontFamily = SpaceGrotesk,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContinuePlayingLandscapeColumn(
    roms: List<Rom>,
    coverByHash: Map<String, String>,
    boxArtByUri: Map<String, String> = emptyMap(),
    quickResumeHasSaveState: Boolean = false,
    quickResumeSaveTimestamp: Long? = null,
    onRomClicked: (Rom) -> Unit,
    onQuickResumeRom: (Rom) -> Unit = onRomClicked,
    onRomLongPressed: (Rom) -> Unit,
    modifier: Modifier = Modifier,
    onRomFocused: (Rom) -> Unit = {},
    onRomVisible: (Rom) -> Unit = {},
) {
    val colors = watermelon
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    var isLibretroEnabled by remember { mutableStateOf(prefs.getBoolean("rom_libretro_covers_enabled", true)) }
    var isRaCoversEnabled by remember { mutableStateOf(prefs.getBoolean("rom_ra_covers_enabled", true)) }

    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "rom_libretro_covers_enabled" -> isLibretroEnabled = sp.getBoolean(key, true)
                "rom_ra_covers_enabled" -> isRaCoversEnabled = sp.getBoolean(key, true)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val anyCoversEnabled = isLibretroEnabled || isRaCoversEnabled
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = colors.red,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.rom_continue_playing),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (roms.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surface2)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = roms.size.toString(),
                        color = WatermelonColors.gold,
                        fontFamily = WatermelonMono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        if (roms.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.no_roms_found),
                    color = colors.text2,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            val topRom = roms.firstOrNull()
            if (topRom != null) {
                LaunchedEffect(topRom.uri) {
                    onRomVisible(topRom)
                }
                QuickResumeBannerCard(
                    rom = topRom,
                    coverUrl = coverByHash[topRom.retroAchievementsHash] ?: coverByHash[topRom.uri.toString()],
                    boxArtUrl = boxArtByUri[topRom.uri.toString()]?.takeIf { it.isNotEmpty() },
                    boxArtLoading = anyCoversEnabled && (boxArtByUri[topRom.uri.toString()] == null),
                    hasQuickSave = quickResumeHasSaveState,
                    quickSaveTimestampMs = quickResumeSaveTimestamp,
                    onQuickResume = { onQuickResumeRom(topRom) },
                    onLongPress = { onRomLongPressed(topRom) },
                    onFocused = onRomFocused,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                items(roms, key = { it.uri.toString() }) { rom ->
                    LaunchedEffect(rom.uri) {
                        onRomVisible(rom)
                    }
                    ContinuePlayingLandscapeCard(
                        rom = rom,
                        coverUrl = coverByHash[rom.retroAchievementsHash] ?: coverByHash[rom.uri.toString()],
                        boxArtUrl = boxArtByUri[rom.uri.toString()]?.takeIf { it.isNotEmpty() },
                        boxArtLoading = anyCoversEnabled && (boxArtByUri[rom.uri.toString()] == null),
                        onClick = { onRomClicked(rom) },
                        onLongPress = { onRomLongPressed(rom) },
                        onFocused = onRomFocused,
                    )
                }
            }
        }
    }
}

@Composable
fun CompactLandscapeSidebar(
    totalRoms: Int,
    filter: RomFilter,
    onFilterSelected: (RomFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(colors.surface2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.SportsEsports,
                contentDescription = null,
                tint = colors.red,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "STORM SATURN",
            color = colors.text,
            fontFamily = SpaceGrotesk,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.ui_rom_browser_total_fmt, totalRoms),
            color = colors.text2,
            fontFamily = WatermelonMono,
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (filter == RomFilter.FAVORITES) colors.red else colors.surface2)
                .clickable { onFilterSelected(if (filter == RomFilter.FAVORITES) RomFilter.ALL else RomFilter.FAVORITES) }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_rom_browser_favorites),
                color = if (filter == RomFilter.FAVORITES) Color.White else colors.text2,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinuePlayingLandscapeCard(
    rom: Rom,
    coverUrl: String?,
    boxArtUrl: String?,
    boxArtLoading: Boolean = false,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onFocused: (Rom) -> Unit = {},
) {
    val colors = watermelon
    val shape = RoundedCornerShape(10.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused(rom)
    }

    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        label = "press",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(if (isFocused) colors.surface2 else colors.surface)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) colors.red else colors.line,
                shape = shape,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .padding(8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .aspectRatio(SaturnBoxArtAspectRatio)
                .clip(RoundedCornerShape(6.dp)),
        ) {
            WatermelonRomArt(
                rom = rom,
                boxArtUrl = boxArtUrl,
                raCoverUrl = coverUrl,
                initialsFontSize = 14.sp,
                boxArtLoading = boxArtLoading,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = romDisplayName(rom),
                color = colors.text,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(
                    text = romPlatformLabel(rom, androidx.compose.ui.platform.LocalContext.current),
                    fontSize = 8.sp,
                )
                val lastPlayedLabel = rom.lastPlayed?.let {
                    DateUtils.getRelativeTimeSpanString(it.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                }
                if (lastPlayedLabel != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = lastPlayedLabel,
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 8.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (isFocused) colors.red else Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun BreadcrumbBar(
    breadcrumbs: List<String>,
    canNavigateUp: Boolean,
    isAtVirtualRoot: Boolean,
    isSearchActive: Boolean,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isSearchActive) return
    val colors = watermelon
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canNavigateUp && !isSearchActive) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onNavigateUp)
                    .padding(end = 8.dp),
            ) {
                Icon(Icons.Filled.Folder, contentDescription = stringResource(R.string.rom_browser_navigate_up), tint = colors.green, modifier = Modifier.size(17.dp))
            }
        }
        val text = when {
            isSearchActive -> stringResource(R.string.rom_browser_search_results)
            breadcrumbs.isEmpty() -> stringResource(R.string.rom_browser_virtual_root)
            else -> breadcrumbs.joinToString(" / ")
        }
        Text(
            text = text,
            color = colors.text,
            fontFamily = SpaceGrotesk,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun AlphabetIndexBar(
    alphabetIndex: Map<Char, Int>,
    activeLetter: Char?,
    hasFolders: Boolean,
    isInFolderSection: Boolean,
    onFoldersClicked: () -> Unit,
    onLetterTouched: (entriesIdx: Int, letter: Char) -> Unit,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
) {
    if (alphabetIndex.isEmpty() && !hasFolders) return
    val colors = watermelon
    val letters = remember(alphabetIndex) { alphabetIndex.keys.toList() }
    val totalItems = letters.size + (if (hasFolders) 1 else 0)

    var hoverChar by remember { mutableStateOf<Char?>(null) }
    var isHoverFolder by remember { mutableStateOf(false) }
    var isTouching by remember { mutableStateOf(false) }
    var barHeightPx by remember { mutableStateOf(0) }

    fun handleDrag(yPx: Float) {
        if (!isInteractive || barHeightPx <= 0 || totalItems == 0) return
        val itemHeight = barHeightPx.toFloat() / totalItems
        val rawIndex = (yPx / itemHeight).toInt()
        val clamped = rawIndex.coerceIn(0, totalItems - 1)

        if (hasFolders && clamped == 0) {
            if (!isHoverFolder) {
                isHoverFolder = true
                hoverChar = null
                onFoldersClicked()
            }
        } else {
            if (isHoverFolder) isHoverFolder = false
            val letterIdx = clamped - (if (hasFolders) 1 else 0)
            val ch = letters.getOrNull(letterIdx) ?: return
            if (ch != hoverChar) {
                hoverChar = ch
                if (ch == '#' || letterIdx <= 0) {
                    onLetterTouched(0, '#')
                } else {
                    alphabetIndex[ch]?.let { idx -> onLetterTouched(idx, ch) }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .width(28.dp)
            .fillMaxHeight(),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            modifier = Modifier
                .width(28.dp)
                .fillMaxHeight()
                .focusProperties { canFocus = false }
                .onSizeChanged { barHeightPx = it.height }
                .pointerInput(letters, hasFolders, isInteractive) {
                    if (!isInteractive) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        isTouching = true
                        handleDrag(down.position.y)
                        val pointerId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            handleDrag(change.position.y)
                            change.consume()
                        }
                        isTouching = false
                        hoverChar = null
                        isHoverFolder = false
                    }
                },
        ) {
            Column(
                modifier = Modifier.fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (hasFolders) {
                    val highlighted = isHoverFolder || (hoverChar == null && !isTouching && isInFolderSection)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusProperties { canFocus = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Folder,
                            contentDescription = null,
                            tint = if (highlighted) colors.green else colors.text3,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                letters.forEach { ch ->
                    val highlighted = hoverChar == ch ||
                        (hoverChar == null && !isTouching && !isInFolderSection && activeLetter == ch)
                    val isHovered = hoverChar == ch
                    val scale by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (isHovered) 1.7f else if (highlighted) 1.15f else 1f,
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
                        ),
                        label = "letter_scale",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusProperties { canFocus = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = ch.toString(),
                            modifier = Modifier.graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            },
                            fontFamily = WatermelonMono,
                            fontSize = 8.5.sp,
                            lineHeight = 11.sp,
                            color = if (highlighted) colors.green else colors.text3,
                            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.SemiBold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }

        if (isTouching && (hoverChar != null || isHoverFolder)) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(96.dp)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(colors.red),
                contentAlignment = Alignment.Center,
            ) {
                if (isHoverFolder) {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(48.dp),
                    )
                } else {
                    hoverChar?.let { ch ->
                        Text(
                            text = ch.toString(),
                            color = Color.White,
                            fontFamily = SpaceGrotesk,
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

internal fun formatPlayTime(context: android.content.Context, duration: Duration): String {
    if (duration == Duration.ZERO) return ""
    val hours = duration.inWholeHours
    val minutes = (duration.inWholeMinutes % 60)
    return when {
        hours >= 1 -> context.getString(R.string.play_time_hours_minutes_short, hours, minutes)
        minutes >= 1 -> context.getString(R.string.play_time_minutes_short, minutes)
        else -> context.getString(R.string.play_time_less_than_minute)
    }
}
