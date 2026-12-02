package com.stormsaturn.emulator.ui.emulator.skin

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Tv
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.data.BezelRepository
import com.stormsaturn.emulator.data.ImageBezelDef
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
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
    VSATURN,
    STV,
    UNIVERSAL,
    CUSTOM,
}

object SaturnBezelPickerDialog {
    fun show(
        context: Context,
        activeSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
        onImportBezel: (() -> Unit)? = null,
    ): Dialog {
        return showSettingsComposeDialog(context) { dismiss ->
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
    var selectedTab by remember { mutableStateOf(BezelFilterTab.ALL) }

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
            BezelFilterTab.VSATURN -> allBezels.filter { it.system.equals("VSATURN", ignoreCase = true) }
            BezelFilterTab.STV -> allBezels.filter { it.system.equals("STV", ignoreCase = true) }
            BezelFilterTab.UNIVERSAL -> allBezels.filter { it.system.equals("ALL", ignoreCase = true) }
            BezelFilterTab.CUSTOM -> allBezels.filter { it.isCustom }
        }
    }

    fun selectBezel(id: String) {
        bezelEnabled = true
        selectedBezelId = id
        prefs.edit()
            .putBoolean(BezelRepository.PREF_IMAGE_BEZEL_ENABLED, true)
            .putString(BezelRepository.PREF_IMAGE_BEZEL_ID, id)
            .apply()
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.saturn_image_bezel_picker_title),
        subtitle = stringResource(R.string.saturn_image_bezel_enable_summary),
        icon = Icons.Filled.Tv,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                            prefs.edit().putBoolean(BezelRepository.PREF_IMAGE_BEZEL_ENABLED, enabled).apply()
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

            // System Filter Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tabs = listOf(
                    BezelFilterTab.ALL to stringResource(R.string.saturn_image_bezel_tab_all),
                    BezelFilterTab.SATURN to stringResource(R.string.saturn_skin_tab_saturn),
                    BezelFilterTab.VSATURN to stringResource(R.string.saturn_skin_tab_vsaturn),
                    BezelFilterTab.STV to stringResource(R.string.saturn_skin_tab_stv),
                    BezelFilterTab.UNIVERSAL to stringResource(R.string.saturn_image_bezel_tab_universal),
                    BezelFilterTab.CUSTOM to stringResource(R.string.saturn_image_bezel_tab_custom),
                )
                tabs.forEach { (tab, title) ->
                    val tabSelected = selectedTab == tab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (tabSelected) colors.green.copy(alpha = 0.20f) else colors.surface2)
                            .border(
                                width = if (tabSelected) 1.5.dp else 1.dp,
                                color = if (tabSelected) colors.green else colors.line,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { selectedTab = tab }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = title,
                            color = if (tabSelected) colors.green else colors.text2,
                            fontFamily = SpaceGrotesk,
                            fontSize = 11.5.sp,
                            fontWeight = if (tabSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // 2-Column Bezel Cards Grid
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 380.dp)
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(bottom = 14.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                                fontWeight = if (isAutoSelected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                minLines = 2,
                                overflow = TextOverflow.Ellipsis,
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
            .padding(8.dp),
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
            text = bezel.title,
            color = if (selected) colors.green else colors.text,
            fontFamily = SpaceGrotesk,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
