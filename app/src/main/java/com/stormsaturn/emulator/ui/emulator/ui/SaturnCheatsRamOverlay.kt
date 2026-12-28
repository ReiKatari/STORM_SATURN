package com.stormsaturn.emulator.ui.emulator.ui
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.Cheat
import com.stormsaturn.emulator.domain.model.CheatFolder
import com.stormsaturn.emulator.domain.model.Game
import com.stormsaturn.emulator.domain.model.RomInfo
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.repositories.CheatsRepository
import com.stormsaturn.emulator.ui.cheats.model.CheatSubmissionForm
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.WatermelonSwitch
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonColors
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SaturnRamBitness(val bytes: Int, val stringRes: Int) {
    BYTE(1, R.string.v790_ram_bitness_8),
    SHORT(2, R.string.v790_ram_bitness_16),
    WORD(4, R.string.v790_ram_bitness_32),
}

// Matches STORM_SEARCH_* in core/include/storm_saturn_core.h
private enum class SaturnRamSearchOp(val opCode: Int, val stringRes: Int) {
    EQ(0, R.string.v790_ram_mode_exact),
    INCREASED(6, R.string.v790_ram_mode_increased),
    DECREASED(7, R.string.v790_ram_mode_decreased),
    CHANGED(4, R.string.v790_ram_mode_changed),
    UNCHANGED(5, R.string.v790_ram_mode_unchanged),
}

private const val REGION_ALL_WORK_RAM = 2

private fun buildRomInfo(rom: Rom): RomInfo {
    val checksum = rom.retroAchievementsHash.take(8).toUIntOrNull(16) ?: rom.name.hashCode().toUInt()
    val code = rom.gameCode.ifBlank { rom.retroAchievementsHash.take(10) }
    return RomInfo(
        gameCode = code,
        headerChecksum = checksum,
        gameTitle = rom.name,
        gameName = rom.name,
    )
}

private fun regionOffsetToBusAddress(offset: Int): Int {
    val unsigned = offset.toLong() and 0xFFFFFFFFL
    return if (unsigned < 0x100000L) {
        (0x00200000L + unsigned).toInt()
    } else {
        (0x06000000L + (unsigned - 0x100000L)).toInt()
    }
}

private fun encodeBigEndian(value: Long, bytes: Int): ByteArray {
    return when (bytes) {
        1 -> byteArrayOf((value and 0xFF).toByte())
        2 -> byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())
        else -> byteArrayOf(
            ((value ushr 24) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            (value and 0xFF).toByte(),
        )
    }
}

private fun formatSaturnArCode(busAddr: Int, bitness: SaturnRamBitness, value: Long): String {
    val addrMasked = busAddr and 0x0FFFFFFF
    return when (bitness) {
        SaturnRamBitness.BYTE -> "3%07X %04X".format(addrMasked, (value and 0xFFL).toInt())
        SaturnRamBitness.SHORT -> "1%07X %04X".format(addrMasked, (value and 0xFFFFL).toInt())
        SaturnRamBitness.WORD -> {
            val hi = ((value ushr 16) and 0xFFFFL).toInt()
            val lo = (value and 0xFFFFL).toInt()
            "1%07X %04X\n1%07X %04X".format(addrMasked, hi, (addrMasked + 2) and 0x0FFFFFFF, lo)
        }
    }
}

@Composable
fun SaturnCheatsRamOverlay(
    rom: Rom,
    nativeHandle: Long,
    hardcoreActive: Boolean,
    cheatsRepository: CheatsRepository,
    onCheatsUpdated: () -> Unit,
    onSwitchToSoftcore: () -> Unit,
    onDismiss: () -> Unit,
    onResumeGame: (() -> Unit)? = null,
) {
    val colors = watermelon
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val onAccent = if (colors.isDark) Color.Black else Color.White
    val coroutineScope = rememberCoroutineScope()
    val romInfo = remember(rom) { buildRomInfo(rom) }

    var game by remember { mutableStateOf<Game?>(null) }
    var folders by remember { mutableStateOf<List<CheatFolder>>(emptyList()) }
    val folderCheatsMap = remember { mutableStateMapOf<Long, List<Cheat>>() }
    val expandedFolders = remember { mutableStateMapOf<Long, Boolean>() }
    var isLoading by remember { mutableStateOf(true) }
    var activeTab by remember { mutableIntStateOf(0) }

    suspend fun reloadCurrentCheats() {
        isLoading = true
        val (resolvedGame, loadedFolders, loadedFolderCheats) = withContext(Dispatchers.IO) {
            val foundGame = cheatsRepository.findGameForRom(romInfo)
            if (foundGame != null) {
                val gameFolders = cheatsRepository.getAllGameCheats(foundGame).firstOrNull().orEmpty()
                val folderCheats = coroutineScope {
                    gameFolders.map { folder ->
                        async {
                            val fid = folder.id ?: 0L
                            val list = cheatsRepository.getFolderCheats(folder).firstOrNull().orEmpty()
                            fid to list
                        }
                    }.awaitAll().toMap()
                }
                Triple(foundGame, gameFolders, folderCheats)
            } else {
                Triple(null, emptyList(), emptyMap())
            }
        }
        game = resolvedGame
        folders = loadedFolders
        folderCheatsMap.clear()
        loadedFolders.forEach { f ->
            val fid = f.id ?: 0L
            if (!expandedFolders.containsKey(fid)) {
                expandedFolders[fid] = true
            }
            folderCheatsMap[fid] = loadedFolderCheats[fid].orEmpty()
        }
        isLoading = false
    }

    LaunchedEffect(romInfo) {
        reloadCurrentCheats()
    }

    val enabledCheatsCount = folderCheatsMap.values.sumOf { list -> list.count { it.enabled } }

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.ButtonB || event.key == Key.Back || event.key == Key.Escape)
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        contentAlignment = if (isLandscape) Alignment.Center else Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .then(if (isLandscape) Modifier.fillMaxHeight() else Modifier)
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(vertical = if (isLandscape) 4.dp else 6.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isLandscape) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f, fill = false).fillMaxHeight(0.85f))
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header Bar (STORM DS CheatsOverlay parity)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_cheat),
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.cheats),
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                 maxLines = 1, overflow = TextOverflow.Ellipsis,)
                                if (enabledCheatsCount > 0) {
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(colors.green.copy(alpha = 0.2f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = "$enabledCheatsCount",
                                            color = colors.green,
                                            fontFamily = WatermelonMono,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                         maxLines = 1, overflow = TextOverflow.Ellipsis,)
                                    }
                                }
                            }
                            Text(
                                text = rom.name,
                                color = colors.text3,
                                fontFamily = WatermelonMono,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (onResumeGame != null) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .clickable(onClick = onResumeGame)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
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
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }

                    // 2-Tab Selector (Game Cheats | RAM Cheat Finder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val tabs = listOf(
                            0 to stringResource(R.string.cheats),
                            1 to stringResource(R.string.v790_ram_cheat_finder_tab),
                        )
                        tabs.forEach { (tabIdx, tabTitle) ->
                            val isSelected = activeTab == tabIdx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) colors.green else colors.surface2)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) colors.green else colors.line,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { activeTab = tabIdx }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tabTitle,
                                    color = if (isSelected) onAccent else colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

                    if (hardcoreActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(WatermelonColors.gold.copy(alpha = 0.14f))
                                .border(1.dp, WatermelonColors.gold.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = WatermelonColors.gold, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.saturn_ram_hardcore_blocked),
                                fontFamily = SpaceGrotesk,
                                fontSize = 12.5.sp,
                                color = WatermelonColors.gold,
                                modifier = Modifier.weight(1f),
                                softWrap = true,
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.green)
                                    .bouncingClickable { onSwitchToSoftcore() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.saturn_ram_switch_softcore),
                                    fontFamily = SpaceGrotesk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = Color(0xFF061014),
                                )
                            }
                        }
                    }

                    if (activeTab == 0) {
                        GameCheatsTabContent(
                            isLoading = isLoading,
                            folders = folders,
                            folderCheatsMap = folderCheatsMap,
                            expandedFolders = expandedFolders,
                            hardcoreActive = hardcoreActive,
                            onToggleFolder = { fid ->
                                expandedFolders[fid] = !(expandedFolders[fid] ?: false)
                            },
                            onToggleCheat = { fid, cheat, enabled ->
                                if (hardcoreActive) return@GameCheatsTabContent
                                val updated = cheat.copy(enabled = enabled)
                                val list = folderCheatsMap[fid].orEmpty().map {
                                    if (it.id == cheat.id && it.name == cheat.name) updated else it
                                }
                                folderCheatsMap[fid] = list
                                coroutineScope.launch {
                                    withContext(Dispatchers.IO) {
                                        cheatsRepository.updateCheatsStatus(listOf(updated))
                                    }
                                    onCheatsUpdated()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    } else {
                        SaturnRamCheatFinderTab(
                            rom = rom,
                            romInfo = romInfo,
                            existingGame = game,
                            nativeHandle = nativeHandle,
                            hardcoreActive = hardcoreActive,
                            cheatsRepository = cheatsRepository,
                            onCheatCreated = {
                                coroutineScope.launch {
                                    reloadCurrentCheats()
                                    onCheatsUpdated()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (isLandscape) 4.dp else 6.dp))
            UnifiedBackButton(onClick = onDismiss)
        }
    }
}

@Composable
private fun GameCheatsTabContent(
    isLoading: Boolean,
    folders: List<CheatFolder>,
    folderCheatsMap: Map<Long, List<Cheat>>,
    expandedFolders: Map<Long, Boolean>,
    hardcoreActive: Boolean,
    onToggleFolder: (Long) -> Unit,
    onToggleCheat: (Long, Cheat, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    Box(modifier = modifier) {
        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.green)
                }
            }
            folders.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.no_cheats_found),
                        color = colors.text3,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(folders, key = { it.id ?: it.name.hashCode().toLong() }) { folder ->
                        val fid = folder.id ?: 0L
                        val cheats = folderCheatsMap[fid].orEmpty()
                        val expanded = expandedFolders[fid] ?: false
                        val enabledCount = cheats.count { it.enabled }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface2)
                                .border(1.dp, colors.line, RoundedCornerShape(12.dp)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleFolder(fid) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = folder.name,
                                    color = colors.text,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    softWrap = true,
                                )
                                if (enabledCount > 0) {
                                    Text(
                                        text = "$enabledCount/${cheats.size}",
                                        color = colors.green,
                                        fontFamily = WatermelonMono,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Icon(
                                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = colors.text2,
                                )
                            }

                            AnimatedVisibility(visible = expanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    cheats.forEach { cheat ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(colors.bg)
                                                .border(
                                                    width = 1.dp,
                                                    color = if (cheat.enabled) colors.green.copy(alpha = 0.5f) else colors.line,
                                                    shape = RoundedCornerShape(10.dp),
                                                )
                                                .clickable(enabled = !hardcoreActive) {
                                                    onToggleCheat(fid, cheat, !cheat.enabled)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = cheat.name,
                                                    color = colors.text,
                                                    fontFamily = SpaceGrotesk,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    softWrap = true,
                                                )
                                                if (!cheat.description.isNullOrBlank()) {
                                                    Text(
                                                        text = cheat.description,
                                                        color = colors.text3,
                                                        fontFamily = SpaceGrotesk,
                                                        fontSize = 11.sp,
                                                        softWrap = true,
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            WatermelonSwitch(
                                                checked = cheat.enabled,
                                                onCheckedChange = { checked ->
                                                    onToggleCheat(fid, cheat, checked)
                                                },
                                                enabled = !hardcoreActive,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SaturnRamCheatFinderTab(
    rom: Rom,
    romInfo: RomInfo,
    existingGame: Game?,
    nativeHandle: Long,
    hardcoreActive: Boolean,
    cheatsRepository: CheatsRepository,
    onCheatCreated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val onAccent = if (colors.isDark) Color.Black else Color.White
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var bitness by remember { mutableStateOf(SaturnRamBitness.SHORT) }
    var searchOp by remember { mutableStateOf(SaturnRamSearchOp.EQ) }
    var isHexInput by remember { mutableStateOf(false) }
    var valueInputText by remember { mutableStateOf("") }
    var searchInitiated by remember { mutableStateOf(false) }
    var totalCount by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }
    var prevValues by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    val testValuesMap = remember { mutableStateMapOf<Int, String>() }
    val testStatusMap = remember { mutableStateMapOf<Int, String>() }

    fun parseNumber(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            if (isHexInput || trimmed.startsWith("0x", ignoreCase = true)) {
                trimmed.removePrefix("0x").removePrefix("0X").toLong(16)
            } else {
                trimmed.toLong()
            }
        }.getOrNull()
    }

    fun formatValue(v: Int): String {
        val u = v.toLong() and 0xFFFFFFFFL
        return if (isHexInput) {
            when (bitness) {
                SaturnRamBitness.BYTE -> "0x%02X".format((u and 0xFFL).toInt())
                SaturnRamBitness.SHORT -> "0x%04X".format((u and 0xFFFFL).toInt())
                SaturnRamBitness.WORD -> "0x%08X".format(u.toInt())
            }
        } else {
            u.toString()
        }
    }

    fun refreshResults() {
        val raw = if (nativeHandle != 0L) NativeSaturnCore.nativeMemSearchGetResults(nativeHandle, 100) else IntArray(0)
        val parsed = ArrayList<Pair<Int, Int>>(raw.size / 2)
        var i = 0
        while (i + 1 < raw.size) {
            parsed += raw[i] to raw[i + 1]
            i += 2
        }
        results = parsed
    }

    fun startNewSearch() {
        if (hardcoreActive) return
        if (nativeHandle == 0L) {
            Toast.makeText(context, R.string.v790_ram_not_ready, Toast.LENGTH_SHORT).show()
            return
        }
        val target = parseNumber(valueInputText)
        if (searchOp == SaturnRamSearchOp.EQ && target == null) {
            Toast.makeText(context, R.string.v790_ram_value_required, Toast.LENGTH_SHORT).show()
            return
        }
        testValuesMap.clear()
        testStatusMap.clear()
        prevValues = emptyMap()
        val resetCount = NativeSaturnCore.nativeMemSearchReset(nativeHandle, REGION_ALL_WORK_RAM, bitness.bytes)
        if (searchOp == SaturnRamSearchOp.EQ && target != null) {
            totalCount = NativeSaturnCore.nativeMemSearchFilter(nativeHandle, SaturnRamSearchOp.EQ.opCode, target.toInt())
            refreshResults()
        } else {
            totalCount = resetCount.coerceAtLeast(0)
            results = emptyList()
        }
        searchInitiated = true
    }

    fun refineSearch() {
        if (hardcoreActive || nativeHandle == 0L) return
        val target = parseNumber(valueInputText)
        if (searchOp == SaturnRamSearchOp.EQ && target == null) {
            Toast.makeText(context, R.string.v790_ram_value_required, Toast.LENGTH_SHORT).show()
            return
        }
        prevValues = results.toMap()
        totalCount = NativeSaturnCore.nativeMemSearchFilter(
            nativeHandle,
            searchOp.opCode,
            target?.toInt() ?: 0,
        )
        refreshResults()
        searchInitiated = true
    }

    fun pokeValue(offset: Int, value: Long) {
        if (hardcoreActive || nativeHandle == 0L) return
        val bytes = encodeBigEndian(value, bitness.bytes)
        val rc = NativeSaturnCore.nativeWriteMemory(nativeHandle, REGION_ALL_WORK_RAM, offset, bytes)
        if (rc == 0) {
            testStatusMap[offset] = "OK"
            refreshResults()
        } else {
            testStatusMap[offset] = "ERR"
        }
    }

    fun createAndSaveCheat(offset: Int, value: Long) {
        val busAddr = regionOffsetToBusAddress(offset)
        val code = formatSaturnArCode(busAddr, bitness, value)
        val cheatName = context.getString(R.string.v790_ram_cheat_name, "0x%08X".format(busAddr))
        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                val targetGame = existingGame ?: cheatsRepository.findGameForRom(romInfo) ?: run {
                    val db = cheatsRepository.addCheatDatabase("Custom Cheats")
                    val stubGame = Game(
                        id = null,
                        name = rom.name,
                        gameCode = romInfo.cheatGameCode,
                        gameChecksum = romInfo.headerChecksumString(),
                        cheats = listOf(CheatFolder(id = null, name = "Custom", cheats = emptyList())),
                    )
                    cheatsRepository.addGameCheats(stubGame)
                }
                var gameFolders = cheatsRepository.getAllGameCheats(targetGame).firstOrNull().orEmpty()
                if (gameFolders.isEmpty()) {
                    cheatsRepository.addCheatFolder("Custom", targetGame)
                    gameFolders = cheatsRepository.getAllGameCheats(targetGame).firstOrNull().orEmpty()
                }
                val folder = gameFolders.firstOrNull()
                if (folder != null) {
                    cheatsRepository.addCustomCheat(
                        folder,
                        CheatSubmissionForm(
                            name = cheatName,
                            description = "",
                            code = code,
                        ),
                    )
                }
            }
            onCheatCreated()
            Toast.makeText(context, context.getString(R.string.v790_ram_cheat_created, cheatName), Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = modifier
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        // Bitness selector + Hex/Dec toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SaturnRamBitness.entries.forEach { b ->
                    val sel = b == bitness
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) colors.green else colors.surface2)
                            .border(1.dp, if (sel) colors.green else colors.line, RoundedCornerShape(8.dp))
                            .clickable(enabled = !hardcoreActive) { bitness = b }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = stringResource(b.stringRes),
                            color = if (sel) onAccent else colors.text,
                            fontFamily = WatermelonMono,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isHexInput) colors.greenDim else colors.surface2)
                    .border(1.dp, if (isHexInput) colors.green else colors.line, RoundedCornerShape(8.dp))
                    .clickable(enabled = !hardcoreActive) { isHexInput = !isHexInput }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = stringResource(if (isHexInput) R.string.v790_ram_hex_input else R.string.v790_ram_dec_input),
                    color = if (isHexInput) colors.green else colors.text2,
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Comparison operator chips
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SaturnRamSearchOp.entries.forEach { op ->
                val sel = op == searchOp
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (sel) colors.greenDim else colors.surface2)
                        .border(1.dp, if (sel) colors.green else colors.line, RoundedCornerShape(8.dp))
                        .clickable(enabled = !hardcoreActive) { searchOp = op }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = stringResource(op.stringRes),
                        color = if (sel) colors.green else colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Value input + New Search / Filter buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.bg)
                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                if (valueInputText.isEmpty()) {
                    Text(
                        text = stringResource(R.string.v790_ram_enter_value),
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 12.5.sp,
                    )
                }
                BasicTextField(
                    value = valueInputText,
                    onValueChange = { s ->
                        valueInputText = if (isHexInput) {
                            s.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == 'x' || it == 'X' }
                        } else {
                            s.filter { it.isDigit() || it == '-' }
                        }
                    },
                    enabled = !hardcoreActive,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isHexInput) KeyboardType.Ascii else KeyboardType.Number,
                    ),
                    textStyle = TextStyle(color = colors.text, fontFamily = WatermelonMono, fontSize = 12.5.sp),
                    cursorBrush = SolidColor(colors.green),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                    .bouncingClickable(enabled = !hardcoreActive) { startNewSearch() }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = colors.text, modifier = Modifier.size(14.dp))
                    Text(
                        text = stringResource(R.string.v790_ram_new_search),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (!hardcoreActive) colors.green else colors.surface3)
                    .bouncingClickable(enabled = !hardcoreActive) {
                        if (!searchInitiated) startNewSearch() else refineSearch()
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = onAccent, modifier = Modifier.size(14.dp))
                    Text(
                        text = stringResource(R.string.v790_ram_filter),
                        color = onAccent,
                        fontFamily = SpaceGrotesk,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        if (searchInitiated) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface2)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.v790_ram_results_count, totalCount),
                    color = colors.green,
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (totalCount > 100) {
                    Text(
                        text = stringResource(R.string.v790_ram_results_showing_top, 100),
                        color = colors.text3,
                        fontFamily = SpaceGrotesk,
                        fontSize = 10.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (searchInitiated && results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.v790_ram_no_results),
                    color = colors.text3,
                    fontFamily = SpaceGrotesk,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(results, key = { it.first }) { (offset, curVal) ->
                    val busAddr = regionOffsetToBusAddress(offset)
                    val addrHex = "0x%08X".format(busAddr)
                    val prevVal = prevValues[offset] ?: curVal
                    var itemTestValue by remember(offset, curVal) {
                        mutableStateOf(testValuesMap[offset] ?: (curVal.toLong() and 0xFFFFFFFFL).toString())
                    }
                    val statusText = testStatusMap[offset]

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = addrHex,
                                    color = colors.green,
                                    fontFamily = WatermelonMono,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.v790_ram_current_val, formatValue(curVal)),
                                        color = colors.text,
                                        fontFamily = WatermelonMono,
                                        fontSize = 10.5.sp,
                                    )
                                    Text(
                                        text = stringResource(R.string.v790_ram_prev_val, formatValue(prevVal)),
                                        color = colors.text3,
                                        fontFamily = WatermelonMono,
                                        fontSize = 10.5.sp,
                                    )
                                }
                            }

                            Spacer(Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.bg)
                                        .border(1.dp, colors.line, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = itemTestValue,
                                        onValueChange = {
                                            itemTestValue = it
                                            testValuesMap[offset] = it
                                        },
                                        enabled = !hardcoreActive,
                                        textStyle = TextStyle(
                                            color = colors.text,
                                            fontFamily = WatermelonMono,
                                            fontSize = 11.sp,
                                        ),
                                        cursorBrush = SolidColor(colors.green),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.surface)
                                        .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                        .clickable(enabled = !hardcoreActive) {
                                            val parsed = parseNumber(itemTestValue)
                                            if (parsed == null) {
                                                Toast.makeText(context, R.string.ram_finder_invalid_number, Toast.LENGTH_SHORT).show()
                                                return@clickable
                                            }
                                            pokeValue(offset, parsed)
                                        }
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (statusText != null) "$statusText" else stringResource(R.string.v790_ram_btn_test),
                                        color = colors.green,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.green)
                                        .clickable(enabled = !hardcoreActive) {
                                            val parsed = parseNumber(itemTestValue)
                                            if (parsed == null) {
                                                Toast.makeText(context, R.string.ram_finder_invalid_number, Toast.LENGTH_SHORT).show()
                                                return@clickable
                                            }
                                            createAndSaveCheat(offset, parsed)
                                        }
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Add, contentDescription = null, tint = onAccent, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = stringResource(R.string.v790_ram_btn_create_cheat),
                                            color = onAccent,
                                            fontFamily = SpaceGrotesk,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
