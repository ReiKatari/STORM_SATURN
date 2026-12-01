package com.stormsaturn.emulator.ui.emulator.ui

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnDepth3dMode
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonColors
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlinx.coroutines.delay

private data class PauseMenuTile(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val tint: Color? = null,
    val badge: String? = null,
    val onClick: () -> Unit,
)

@Composable
fun SaturnPauseMenuOverlay(
    gameTitle: String,
    coreLabel: String,
    sessionStartMs: Long,
    activeQuickSlot: Int,
    hardcoreActive: Boolean,
    fastForwardActive: Boolean,
    soundEnabled: Boolean,
    depth3dMode: SaturnDepth3dMode,
    depth3dStrength: Int,
    discCount: Int,
    onResume: () -> Unit,
    onQuickSave: () -> Unit,
    onQuickLoad: () -> Unit,
    onOpenSaveSlots: () -> Unit,
    onRewindStep: () -> Unit,
    onToggleFastForward: () -> Unit,
    onOpenDiscSwap: () -> Unit,
    onOpenScreenLayout: () -> Unit,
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
) {
    val context = LocalContext.current
    val colors = watermelon
    val cfg = LocalConfiguration.current
    val isLandscape = cfg.screenWidthDp > cfg.screenHeightDp

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sessionStartMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val elapsedSec = ((nowMs - sessionStartMs).coerceAtLeast(0L) / 1000L).toInt()
    val sessionText = remember(elapsedSec) {
        val h = elapsedSec / 3600
        val m = (elapsedSec % 3600) / 60
        val s = elapsedSec % 60
        if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }
    val batteryPct = remember(nowMs / 30000L) {
        runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (level >= 0 && scale > 0) (level * 100) / scale else 100
        }.getOrDefault(100)
    }

    BackHandler(onBack = onResume)

    val quickActions = listOf(
        PauseMenuTile(
            id = "quick_save",
            title = stringResource(R.string.input_quick_save),
            icon = Icons.Filled.Save,
            tint = colors.green,
            badge = "#$activeQuickSlot",
            onClick = onQuickSave,
        ),
        PauseMenuTile(
            id = "quick_load",
            title = stringResource(R.string.input_quick_load),
            icon = Icons.Filled.Restore,
            tint = if (hardcoreActive) colors.text3 else colors.green,
            badge = "#$activeQuickSlot",
            onClick = onQuickLoad,
        ),
        PauseMenuTile(
            id = "save_slots",
            title = stringResource(R.string.quick_slot_carousel_title),
            icon = Icons.Filled.ViewCarousel,
            onClick = onOpenSaveSlots,
        ),
        PauseMenuTile(
            id = "rewind",
            title = stringResource(R.string.rewind),
            icon = Icons.Filled.FastRewind,
            tint = if (hardcoreActive) colors.text3 else null,
            onClick = onRewindStep,
        ),
        PauseMenuTile(
            id = "fast_forward",
            title = stringResource(R.string.input_fast_forward),
            icon = Icons.Filled.FastForward,
            tint = if (fastForwardActive) colors.green else null,
            badge = if (fastForwardActive) "ON" else null,
            onClick = onToggleFastForward,
        ),
        PauseMenuTile(
            id = "screenshot",
            title = stringResource(R.string.take_clean_screenshot),
            icon = Icons.Filled.CameraAlt,
            onClick = onTakeScreenshot,
        ),
    )

    val displayActions = buildList {
        add(
            PauseMenuTile(
                id = "screen_layout",
                title = stringResource(R.string.screen_layout),
                icon = Icons.Filled.AspectRatio,
                tint = colors.green,
                onClick = onOpenScreenLayout,
            ),
        )
        add(
            PauseMenuTile(
                id = "layout_editor",
                title = stringResource(R.string.layout_open_editor),
                icon = Icons.Filled.Edit,
                onClick = onOpenLayoutEditor,
            ),
        )
        add(
            PauseMenuTile(
                id = "skin",
                title = stringResource(R.string.saturn_skin_picker_title),
                icon = Icons.Filled.Palette,
                onClick = onOpenSkinPicker,
            ),
        )
        add(
            PauseMenuTile(
                id = "button_theme",
                title = stringResource(R.string.button_color_theme_title),
                icon = Icons.Filled.VideogameAsset,
                onClick = onOpenButtonThemePicker,
            ),
        )
        add(
            PauseMenuTile(
                id = "depth_mode",
                title = stringResource(R.string.saturn_depth_3d_mode),
                icon = Icons.Filled.ViewInAr,
                badge = depth3dMode.localizedName(context).take(12),
                onClick = onCycleDepth3dMode,
            ),
        )
        if (discCount > 1) {
            add(
                PauseMenuTile(
                    id = "disc_swap",
                    title = stringResource(R.string.saturn_swap_disc_title),
                    icon = Icons.Filled.Album,
                    badge = "${discCount}x",
                    onClick = onOpenDiscSwap,
                ),
            )
        }
    }

    val toolActions = listOf(
        PauseMenuTile(
            id = "cheats",
            title = stringResource(R.string.saturn_ram_finder_title),
            icon = Icons.Filled.Code,
            onClick = onOpenCheatsAndRam,
        ),
        PauseMenuTile(
            id = "translator",
            title = stringResource(R.string.saturn_translator_ai_title),
            icon = Icons.Filled.Translate,
            onClick = onToggleTranslator,
        ),
        PauseMenuTile(
            id = "translator_settings",
            title = stringResource(R.string.saturn_translator_settings_title),
            icon = Icons.Filled.Tune,
            onClick = onOpenTranslatorSettings,
        ),
        PauseMenuTile(
            id = "audio_toggle",
            title = stringResource(R.string.saturn_audio_toggle_title),
            icon = if (soundEnabled) Icons.Filled.VolumeUp else Icons.Filled.VolumeMute,
            tint = if (soundEnabled) colors.green else colors.text3,
            onClick = onToggleAudio,
        ),
        PauseMenuTile(
            id = "rom_settings",
            title = stringResource(R.string.rom_settings),
            icon = Icons.Filled.SportsEsports,
            onClick = onOpenRomSettings,
        ),
        PauseMenuTile(
            id = "settings",
            title = stringResource(R.string.settings),
            icon = Icons.Filled.Settings,
            onClick = onOpenSettings,
        ),
        PauseMenuTile(
            id = "reset",
            title = stringResource(R.string.reset),
            icon = Icons.Filled.RestartAlt,
            tint = WatermelonColors.gold,
            onClick = onReset,
        ),
        PauseMenuTile(
            id = "exit",
            title = stringResource(R.string.exit),
            icon = Icons.AutoMirrored.Filled.Logout,
            tint = colors.red,
            onClick = onExit,
        ),
    )

    val columns = if (isLandscape) 3 else 2

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onResume,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Main Pause Panel Card (STORM DS / STORM 3DS style)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(20.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(16.dp),
            ) {
                // Header Info Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = gameTitle.ifBlank { "SEGA SATURN" },
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = colors.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = coreLabel,
                                    fontFamily = WatermelonMono,
                                    fontSize = 11.sp,
                                    color = colors.text2,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (hardcoreActive) WatermelonColors.gold.copy(alpha = 0.16f) else colors.green.copy(alpha = 0.16f),
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (hardcoreActive) R.string.saturn_hardcore_badge else R.string.saturn_softcore_badge,
                                        ),
                                        fontFamily = WatermelonMono,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hardcoreActive) WatermelonColors.gold else colors.green,
                                    )
                                }
                            }
                        }

                        // Prominent Resume Pill (STORM DS style)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.green)
                                .bouncingClickable { onResume() }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF061014),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.pause_resume_button),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF061014),
                            )
                        }
                    }

                    // Session & Battery metadata bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Filled.AccessTime, contentDescription = null, tint = colors.text3, modifier = Modifier.size(13.dp))
                            Text(
                                text = stringResource(R.string.saturn_session_time_fmt, sessionText),
                                fontFamily = WatermelonMono,
                                fontSize = 11.sp,
                                color = colors.text3,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Filled.BatteryStd, contentDescription = null, tint = colors.text3, modifier = Modifier.size(13.dp))
                            Text(
                                text = stringResource(R.string.saturn_battery_fmt, batteryPct),
                                fontFamily = WatermelonMono,
                                fontSize = 11.sp,
                                color = colors.text3,
                            )
                        }
                    }

                    // 3D Depth Slider inline control
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.saturn_3d_strength_short),
                            fontFamily = SpaceGrotesk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.text2,
                        )
                        Slider(
                            value = depth3dStrength.toFloat(),
                            onValueChange = { onDepth3dStrengthChanged(it.toInt().coerceIn(0, 100)) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.green,
                                activeTrackColor = colors.green,
                                inactiveTrackColor = colors.line,
                            ),
                            modifier = Modifier.weight(1f).height(28.dp),
                        )
                        Text(
                            text = "$depth3dStrength%",
                            fontFamily = WatermelonMono,
                            fontSize = 11.sp,
                            color = colors.green,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Categorized Tile Grid (STORM DS / 3DS exact grid pattern)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    item(span = { GridItemSpan(columns) }) {
                        PauseCategoryHeader(stringResource(R.string.saturn_pause_cat_quick))
                    }
                    items(quickActions, key = { it.id }) { tile ->
                        PauseTileCard(tile)
                    }

                    item(span = { GridItemSpan(columns) }) {
                        PauseCategoryHeader(stringResource(R.string.saturn_pause_cat_display))
                    }
                    items(displayActions, key = { it.id }) { tile ->
                        PauseTileCard(tile)
                    }

                    item(span = { GridItemSpan(columns) }) {
                        PauseCategoryHeader(stringResource(R.string.saturn_pause_cat_tools))
                    }
                    items(toolActions, key = { it.id }) { tile ->
                        PauseTileCard(tile)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            UnifiedBackButton(onClick = onResume)
        }
    }
}

@Composable
private fun PauseCategoryHeader(text: String) {
    val colors = watermelon
    Text(
        text = text.uppercase(),
        fontFamily = WatermelonMono,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = colors.text3,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 2.dp),
    )
}

@Composable
private fun PauseTileCard(tile: PauseMenuTile) {
    val colors = watermelon
    val iconTint = tile.tint ?: colors.text2
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .bouncingClickable { tile.onClick() }
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tile.icon,
                contentDescription = tile.title,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tile.title,
                fontFamily = SpaceGrotesk,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!tile.badge.isNullOrBlank()) {
                Text(
                    text = tile.badge,
                    fontFamily = WatermelonMono,
                    fontSize = 10.sp,
                    color = colors.green,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
