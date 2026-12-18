package com.stormsaturn.emulator.ui.emulator.skin

import android.app.Dialog
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import com.stormsaturn.emulator.ui.common.StormDropdownOption
import com.stormsaturn.emulator.ui.common.StormPlatformDropdown
import com.stormsaturn.emulator.ui.common.WatermelonSwitch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Devices
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsDialogScaffold
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.theme.LocalWatermelonColors
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono

object SaturnSkinPickerDialog {
    fun show(context: Context, settingsRepository: SettingsRepository): Dialog {
        return showSettingsComposeDialog(context, fullScreen = true) { dismiss ->
            SaturnSkinPickerContent(settingsRepository = settingsRepository, onDismiss = dismiss)
        }
    }
}

@Composable
private fun SaturnSkinPickerContent(
    settingsRepository: SettingsRepository,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalWatermelonColors.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var autoSkinBezel by remember { mutableStateOf(prefs.getBoolean("auto_skin_bezel_orientation", false)) }
    var skinEnabled by remember { mutableStateOf(prefs.getBoolean("console_skin_enabled", false)) }
    var selectedKey by remember { mutableStateOf(settingsRepository.getSelectedSkinTheme()) }
    var brightness by remember { mutableIntStateOf(settingsRepository.getSkinBrightness().coerceIn(30, 100)) }
    var selectedCategory by remember { mutableStateOf(SaturnSkinCategory.ALL) }
    val filteredThemes = remember(selectedCategory) {
        if (selectedCategory == SaturnSkinCategory.ALL) {
            SaturnSkinTheme.entries
        } else {
            SaturnSkinTheme.entries.filter { it == SaturnSkinTheme.NONE || it.category == selectedCategory }
        }
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.saturn_console_skin_title),
        subtitle = stringResource(R.string.video_console_skin_summary),
        icon = Icons.Filled.Devices,
        onDismiss = onDismiss,
        fullScreen = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
            // Enable toggle & brightness header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.saturn_skin_enable_3d),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    WatermelonSwitch(
                        checked = skinEnabled,
                        onCheckedChange = {
                            skinEnabled = it
                            prefs.edit().apply {
                                putBoolean("console_skin_enabled", it)
                                if (it && !autoSkinBezel) {
                                    putBoolean(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED, false)
                                }
                            }.apply()
                        },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.auto_skin_bezel_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.auto_skin_bezel_sub),
                            color = colors.text2,
                            fontSize = 10.5.sp,
                            lineHeight = 13.sp,
                        )
                    }
                    WatermelonSwitch(
                        checked = autoSkinBezel,
                        onCheckedChange = { enabled ->
                            autoSkinBezel = enabled
                            settingsRepository.setAutoSkinBezelOrientationEnabled(enabled)
                            if (enabled) {
                                skinEnabled = true
                                if (selectedKey.equals("none", ignoreCase = true)) {
                                    selectedKey = SaturnSkinTheme.AURORA_AUTO_THEME.key
                                }
                            }
                        },
                    )
                }

                Text(
                    text = stringResource(R.string.saturn_skin_brightness_fmt, brightness),
                    color = colors.text2,
                    fontFamily = WatermelonMono,
                    fontSize = 10.5.sp,
                )
                Slider(
                    value = brightness.toFloat(),
                    onValueChange = { v ->
                        val pct = v.toInt().coerceIn(30, 100)
                        brightness = pct
                        settingsRepository.setSkinBrightness(pct)
                    },
                    valueRange = 30f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.green,
                        activeTrackColor = colors.green,
                    ),
                )
            }

            // Category Dropdown: All / Saturn / ST-V (Nano Banana 3 Icons, Zero Horizontal Scroll Strips)
            val categoryOptions = listOf(
                StormDropdownOption(
                    value = SaturnSkinCategory.ALL,
                    label = stringResource(R.string.saturn_skin_tab_all),
                    iconRes = R.drawable.ic_plat_all,
                    count = SaturnSkinTheme.entries.size,
                ),
                StormDropdownOption(
                    value = SaturnSkinCategory.SATURN,
                    label = stringResource(R.string.saturn_skin_tab_saturn),
                    iconRes = R.drawable.ic_plat_saturn,
                    count = SaturnSkinTheme.entries.count { it.category == SaturnSkinCategory.SATURN },
                ),
                StormDropdownOption(
                    value = SaturnSkinCategory.STV,
                    label = stringResource(R.string.saturn_skin_tab_stv),
                    iconRes = R.drawable.ic_plat_stv,
                    count = SaturnSkinTheme.entries.count { it.category == SaturnSkinCategory.STV },
                ),
            )
            StormPlatformDropdown(
                selectedValue = selectedCategory,
                options = categoryOptions,
                onSelected = { selectedCategory = it },
                isActive = selectedCategory != SaturnSkinCategory.ALL,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
            )

            // 2-column 3D live preview skin grid (STORM DS ConsoleSkinPickerDialog parity)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filteredThemes, key = { it.key }) { theme ->
                    val isSelected = theme.key.equals(selectedKey, ignoreCase = true)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) colors.green.copy(alpha = 0.14f) else colors.surface2)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) colors.green else colors.line,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable {
                                selectedKey = theme.key
                                settingsRepository.setSelectedSkinTheme(theme.key)
                                val enable = theme != SaturnSkinTheme.NONE
                                skinEnabled = enable
                                prefs.edit().apply {
                                    putBoolean("console_skin_enabled", enable)
                                    if (enable && !autoSkinBezel) {
                                        putBoolean(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED, false)
                                    }
                                }.apply()
                            }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.84f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(0.8.dp, colors.line.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                        ) {
                            SaturnSkinMiniPreviewCanvas(
                                theme = theme,
                                brightnessPercent = brightness,
                                modifier = Modifier.fillMaxSize(),
                            )

                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(colors.green),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        Text(
                            text = theme.localizedName(context),
                            color = if (isSelected) colors.green else colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            minLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 14.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SaturnSkinMiniPreviewCanvas(
    theme: SaturnSkinTheme,
    brightnessPercent: Int,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val wPx = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(1)
        val hPx = with(density) { maxHeight.toPx() }.toInt().coerceAtLeast(1)

        // Authentic upper 4:3 Saturn viewport cutout with bottom Saturn console deck below
        val screenW = (wPx * 0.72f).toInt().coerceAtLeast(24)
        val screenH = (screenW * 0.75f).toInt().coerceAtLeast(18).coerceAtMost((hPx * 0.44f).toInt().coerceAtLeast(18))
        val screenX = ((wPx - screenW) / 2).coerceAtLeast(4)
        val screenY = (hPx * 0.12f).toInt().coerceAtLeast(6)
        val viewportRect = remember(wPx, hPx) { Rect(screenX, screenY, screenW, screenH) }

        // Lit Saturn screen background visible cleanly inside the viewport cutout
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E2954), Color(0xFF1E56A0), Color(0xFF38BDF8)),
                    startY = viewportRect.y.toFloat(),
                    endY = (viewportRect.y + viewportRect.height).toFloat(),
                ),
                topLeft = Offset(viewportRect.x.toFloat(), viewportRect.y.toFloat()),
                size = Size(viewportRect.width.toFloat(), viewportRect.height.toFloat()),
            )
        }

        SaturnSkinOverlayView(
            screenRect = viewportRect,
            overrideTheme = theme,
            brightnessOverride = brightnessPercent,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
