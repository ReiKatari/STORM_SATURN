package com.stormsaturn.emulator.ui.emulator.skin

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Slider
import androidx.compose.material.Switch
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

object SaturnSkinPickerDialog {
    fun show(context: Context, settingsRepository: SettingsRepository) {
        showSettingsComposeDialog(context) { dismiss ->
            SaturnSkinPickerContent(
                context = context,
                settingsRepository = settingsRepository,
                onDismiss = dismiss,
            )
        }
    }
}

@Composable
private fun SaturnSkinPickerContent(
    context: Context,
    settingsRepository: SettingsRepository,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var skinEnabled by remember { mutableStateOf(prefs.getBoolean("console_skin_enabled", true)) }
    var selectedKey by remember { mutableStateOf(settingsRepository.getSelectedSkinTheme()) }
    var brightness by remember { mutableIntStateOf(settingsRepository.getSkinBrightness()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(18.dp))
            .padding(18.dp),
    ) {
        Text(
            text = stringResource(R.string.saturn_console_skin_title),
            color = colors.text,
            fontFamily = SpaceGrotesk,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.saturn_skin_enable_3d), color = colors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Switch(
                checked = skinEnabled,
                onCheckedChange = {
                    skinEnabled = it
                    prefs.edit().putBoolean("console_skin_enabled", it).apply()
                },
            )
        }

        Text(
            text = stringResource(R.string.saturn_skin_brightness_fmt, brightness),
            color = colors.text2,
            fontFamily = WatermelonMono,
            fontSize = 11.sp,
        )
        Slider(
            value = brightness.toFloat(),
            onValueChange = { v ->
                val pct = v.toInt().coerceIn(30, 100)
                brightness = pct
                settingsRepository.setSkinBrightness(pct)
            },
            valueRange = 30f..100f,
        )

        Spacer(Modifier.height(6.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(SaturnSkinTheme.entries, key = { it.key }) { theme ->
                val active = theme.key.equals(selectedKey, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.green.copy(alpha = 0.18f) else colors.surface2)
                        .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(10.dp))
                        .clickable {
                            selectedKey = theme.key
                            settingsRepository.setSelectedSkinTheme(theme.key)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = theme.displayName,
                        color = if (active) colors.green else colors.text,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    if (active) {
                        Text(
                            text = stringResource(R.string.saturn_skin_active),
                            color = colors.green,
                            fontFamily = WatermelonMono,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .align(Alignment.End)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.green)
                .clickable(onClick = onDismiss)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.ok), color = colors.bg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}
