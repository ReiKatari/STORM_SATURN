package com.stormsaturn.emulator.ui.emulator.skin

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.data.BezelRepository
import com.stormsaturn.emulator.data.ImageBezelDef
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.ui.common.StormDropdownOption
import com.stormsaturn.emulator.ui.common.StormPlatformDropdown
import com.stormsaturn.emulator.ui.common.WatermelonSwitch
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsDialogScaffold
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.theme.LocalWatermelonColors
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class BezelFilterTab {
    ALL,
    SATURN,
    V_SATURN,
    HI_SATURN,
    STV,
    CUSTOM,
}

private fun defaultTabForSystem(system: SaturnConsoleSystem): BezelFilterTab = when (system) {
    SaturnConsoleSystem.SEGA_SATURN -> BezelFilterTab.SATURN
    SaturnConsoleSystem.V_SATURN -> BezelFilterTab.V_SATURN
    SaturnConsoleSystem.HI_SATURN -> BezelFilterTab.HI_SATURN
    SaturnConsoleSystem.SEGA_STV -> BezelFilterTab.STV
    SaturnConsoleSystem.AUTO -> BezelFilterTab.ALL
}

object SaturnBezelPickerDialog {
    fun show(
        context: Context,
        activeSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
        onImportBezel: (() -> Unit)? = null,
    ): Dialog {
        return showSettingsComposeDialog(context, fullScreen = true) { dismiss ->
            SaturnBezelPickerContent(
                activeSystem = activeSystem,
                onImportBezel = onImportBezel,
                onDismiss = dismiss,
            )
        }
    }
}

@Composable
private fun SaturnBezelPickerContent(
    activeSystem: SaturnConsoleSystem,
    onImportBezel: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalWatermelonColors.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }

    var bezelEnabled by remember {
        mutableStateOf(prefs.getBoolean(BezelRepository.PREF_IMAGE_BEZEL_ENABLED, false))
    }
    var selectedBezelId by remember {
        mutableStateOf(prefs.getString(BezelRepository.PREF_IMAGE_BEZEL_ID, BezelRepository.BEZEL_ID_AUTO) ?: BezelRepository.BEZEL_ID_AUTO)
    }
    var opacity by remember {
        mutableIntStateOf(prefs.getInt(BezelRepository.PREF_IMAGE_BEZEL_OPACITY, 100).coerceIn(30, 100))
    }
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedTab by remember(activeSystem) { mutableStateOf(defaultTabForSystem(activeSystem)) }

    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                BezelRepository.PREF_IMAGE_BEZEL_ENABLED ->
                    bezelEnabled = sp.getBoolean(key, false)
                BezelRepository.PREF_IMAGE_BEZEL_ID -> {
                    selectedBezelId = sp.getString(key, BezelRepository.BEZEL_ID_AUTO) ?: BezelRepository.BEZEL_ID_AUTO
                    refreshTick++
                }
                BezelRepository.PREF_IMAGE_BEZEL_OPACITY ->
                    opacity = sp.getInt(key, 100).coerceIn(30, 100)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val allBezels = remember(refreshTick, activeSystem) {
        BezelRepository.listAllBezels(context, activeSystem)
    }
    val filteredBezels = remember(allBezels, selectedTab) {
        when (selectedTab) {
            BezelFilterTab.ALL -> allBezels
            BezelFilterTab.SATURN -> allBezels.filter { it.system.equals("SATURN", ignoreCase = true) }
            BezelFilterTab.V_SATURN -> allBezels.filter { it.system.equals("V_SATURN", ignoreCase = true) }
            BezelFilterTab.HI_SATURN -> allBezels.filter { it.system.equals("HI_SATURN", ignoreCase = true) }
            BezelFilterTab.STV -> allBezels.filter { it.system.equals("STV", ignoreCase = true) }
            BezelFilterTab.CUSTOM -> allBezels.filter { it.isCustom }
        }
    }

    fun selectBezel(id: String) {
        bezelEnabled = true
        selectedBezelId = id
        val autoOrient = prefs.getBoolean("auto_skin_bezel_orientation", false)
        prefs.edit().apply {
            putBoolean(BezelRepository.PREF_IMAGE_BEZEL_ENABLED, true)
            putString(BezelRepository.PREF_IMAGE_BEZEL_ID, id)
            if (!autoOrient) putBoolean("console_skin_enabled", false)
        }.apply()
    }

    fun clearBezel() {
        bezelEnabled = false
        selectedBezelId = BezelRepository.BEZEL_ID_NONE
        prefs.edit()
            .putBoolean(BezelRepository.PREF_IMAGE_BEZEL_ENABLED, false)
            .putString(BezelRepository.PREF_IMAGE_BEZEL_ID, BezelRepository.BEZEL_ID_NONE)
            .apply()
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.saturn_image_bezel_picker_title),
        subtitle = stringResource(R.string.saturn_image_bezel_enable_summary),
        icon = Icons.Filled.Tv,
        onDismiss = onDismiss,
        fullScreen = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
            // Enable toggle, opacity slider, import action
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
                        text = stringResource(R.string.saturn_image_bezel_enable),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    WatermelonSwitch(
                        checked = bezelEnabled,
                        onCheckedChange = { enabled ->
                            bezelEnabled = enabled
                            val autoOrient = prefs.getBoolean("auto_skin_bezel_orientation", false)
                            prefs.edit().apply {
                                putBoolean(BezelRepository.PREF_IMAGE_BEZEL_ENABLED, enabled)
                                if (enabled && !autoOrient) putBoolean("console_skin_enabled", false)
                            }.apply()
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.saturn_image_bezel_opacity_fmt, opacity),
                        color = colors.text2,
                        fontFamily = WatermelonMono,
                        fontSize = 10.5.sp,
                    )
                    if (onImportBezel != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.bg)
                                .border(1.dp, colors.green.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .clickable { onImportBezel() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, tint = colors.green, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.saturn_image_bezel_import),
                                color = colors.green,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Slider(
                    value = opacity.toFloat(),
                    onValueChange = { v ->
                        val pct = v.toInt().coerceIn(30, 100)
                        opacity = pct
                        prefs.edit().putInt(BezelRepository.PREF_IMAGE_BEZEL_OPACITY, pct).apply()
                    },
                    valueRange = 30f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.green,
                        activeTrackColor = colors.green,
                    ),
                )
            }

            // System Filter Dropdown (Nano Banana 3 Icons, Zero Horizontal Scroll Strips)
            val platformCounts = remember(allBezels) {
                mapOf(
                    BezelFilterTab.ALL to allBezels.size,
                    BezelFilterTab.SATURN to allBezels.count { it.system.equals("SATURN", ignoreCase = true) },
                    BezelFilterTab.V_SATURN to allBezels.count { it.system.equals("V_SATURN", ignoreCase = true) },
                    BezelFilterTab.HI_SATURN to allBezels.count { it.system.equals("HI_SATURN", ignoreCase = true) },
                    BezelFilterTab.STV to allBezels.count { it.system.equals("STV", ignoreCase = true) },
                    BezelFilterTab.CUSTOM to allBezels.count { it.isCustom },
                )
            }
            val dropdownOptions = listOf(
                StormDropdownOption(
                    value = BezelFilterTab.ALL,
                    label = stringResource(R.string.saturn_image_bezel_tab_all),
                    iconRes = R.drawable.ic_plat_all,
                    count = platformCounts[BezelFilterTab.ALL],
                ),
                StormDropdownOption(
                    value = BezelFilterTab.SATURN,
                    label = stringResource(R.string.saturn_skin_tab_saturn),
                    iconRes = R.drawable.ic_plat_saturn,
                    count = platformCounts[BezelFilterTab.SATURN],
                ),
                StormDropdownOption(
                    value = BezelFilterTab.V_SATURN,
                    label = stringResource(R.string.saturn_skin_tab_vsaturn),
                    iconRes = R.drawable.ic_plat_vsaturn,
                    count = platformCounts[BezelFilterTab.V_SATURN],
                ),
                StormDropdownOption(
                    value = BezelFilterTab.HI_SATURN,
                    label = stringResource(R.string.saturn_skin_tab_hisaturn),
                    iconRes = R.drawable.ic_plat_hisaturn,
                    count = platformCounts[BezelFilterTab.HI_SATURN],
                ),
                StormDropdownOption(
                    value = BezelFilterTab.STV,
                    label = stringResource(R.string.saturn_skin_tab_stv),
                    iconRes = R.drawable.ic_plat_stv,
                    count = platformCounts[BezelFilterTab.STV],
                ),
                StormDropdownOption(
                    value = BezelFilterTab.CUSTOM,
                    label = stringResource(R.string.saturn_image_bezel_tab_custom),
                    vectorIcon = Icons.Filled.Tune,
                    count = platformCounts[BezelFilterTab.CUSTOM],
                ),
            )
            StormPlatformDropdown(
                selectedValue = selectedTab,
                options = dropdownOptions,
                onSelected = { selectedTab = it },
                isActive = selectedTab != BezelFilterTab.ALL,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
            )

            Spacer(Modifier.height(6.dp))

            // 2-Column Bezel Cards Grid (unclipped top/bottom items inside full-screen scrollable grid)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "none_bezel") {
                    val isNoneSelected = !bezelEnabled || selectedBezelId.equals(BezelRepository.BEZEL_ID_NONE, ignoreCase = true)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isNoneSelected) colors.green.copy(alpha = 0.14f) else colors.surface2)
                            .border(
                                width = if (isNoneSelected) 2.dp else 1.dp,
                                color = if (isNoneSelected) colors.green else colors.line,
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { clearBezel() }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.bg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Block,
                                contentDescription = null,
                                tint = if (isNoneSelected) colors.green else colors.text2,
                                modifier = Modifier.size(26.dp),
                            )
                            if (isNoneSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(colors.green),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = colors.bg, modifier = Modifier.size(13.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.saturn_image_bezel_none),
                            color = if (isNoneSelected) colors.green else colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            fontWeight = if (isNoneSelected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            softWrap = true,
                            minLines = 2,
                        )
                    }
                }

                if (selectedTab == BezelFilterTab.ALL) {
                    item(key = "auto_bezel") {
                        val isAutoSelected = bezelEnabled && selectedBezelId.equals(BezelRepository.BEZEL_ID_AUTO, ignoreCase = true)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isAutoSelected) colors.green.copy(alpha = 0.14f) else colors.surface2)
                                .border(
                                    width = if (isAutoSelected) 2.dp else 1.dp,
                                    color = if (isAutoSelected) colors.green else colors.line,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { selectBezel(BezelRepository.BEZEL_ID_AUTO) }
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(colors.bg, colors.green.copy(alpha = 0.25f), colors.bg),
                                        ),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = colors.green,
                                    modifier = Modifier.size(28.dp),
                                )
                                if (isAutoSelected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(colors.green),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = colors.bg, modifier = Modifier.size(13.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.saturn_image_bezel_auto),
                                color = if (isAutoSelected) colors.green else colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                fontWeight = if (isAutoSelected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                softWrap = true,
                                minLines = 2,
                            )
                        }
                    }
                }

                items(filteredBezels, key = { it.storageId }) { bezel ->
                    val selected = bezelEnabled && (
                        selectedBezelId.equals(bezel.storageId, ignoreCase = true) ||
                            selectedBezelId.equals(bezel.id, ignoreCase = true)
                        )
                    BezelPreviewCard(
                        bezel = bezel,
                        selected = selected,
                        onSelect = { selectBezel(bezel.storageId) },
                        onDelete = if (bezel.isCustom) {
                            {
                                BezelRepository.deleteCustomBezel(context, bezel)
                                if (selected) {
                                    prefs.edit().putString(BezelRepository.PREF_IMAGE_BEZEL_ID, BezelRepository.BEZEL_ID_AUTO).apply()
                                }
                                refreshTick++
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BezelPreviewCard(
    bezel: ImageBezelDef,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val colors = LocalWatermelonColors.current
    var thumb by remember(bezel.storageId) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(bezel.storageId) {
        thumb = withContext(Dispatchers.IO) {
            BezelRepository.loadBezelThumbnail(context, bezel, maxWidth = 360)
        }
    }

    val accent = runCatching { Color(android.graphics.Color.parseColor(bezel.accentHex)) }.getOrDefault(colors.green)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.green.copy(alpha = 0.14f) else colors.surface2)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.green else colors.line,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF0A0D14)),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = thumb
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = bezel.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC0A0D14))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text(
                    text = bezel.system,
                    color = accent,
                    fontFamily = WatermelonMono,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colors.green),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = colors.bg, modifier = Modifier.size(13.dp))
                }
            } else if (onDelete != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC0A0D14))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(13.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = BezelRepository.localizedTitle(context, bezel),
            color = if (selected) colors.green else colors.text,
            fontFamily = SpaceGrotesk,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            softWrap = true,
            minLines = 2,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
        )
    }
}
