package com.stormsaturn.emulator.ui.romlist.composables

import com.stormsaturn.emulator.extensions.ApplyImmersiveDialogWindow

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.common.WatermelonRowSeparator
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun RomTechnicalInfoDialog(
    rom: Rom,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    var fileSizeBytes by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(rom.uri) {
        val size = withContext(Dispatchers.IO) {
            if (rom.isCloudSgw && rom.sgwFileSizeBytes > 0L) {
                rom.sgwFileSizeBytes
            } else {
                runCatching {
                    if (rom.uri.scheme == "file") {
                        rom.uri.path?.let { File(it).length() } ?: 0L
                    } else {
                        context.contentResolver.openFileDescriptor(rom.uri, "r")?.use {
                            it.statSize
                        } ?: 0L
                    }
                }.getOrDefault(0L)
            }
        }
        fileSizeBytes = size
    }

    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }
    val lastPlayedStr = remember(rom.lastPlayed) {
        rom.lastPlayed?.let { dateFormat.format(it) } ?: context.getString(R.string.rom_info_never_played)
    }

    val platformStr = remember(rom.discCount, rom.format) {
        val fmt = rom.format.ifBlank { rom.fileName.substringAfterLast('.', "CHD").uppercase(Locale.US) }
        if (rom.isMultiDisc) "Sega Saturn ($fmt, ${rom.discNumber}/${rom.discCount})" else "Sega Saturn ($fmt)"
    }

    val playTimeStr = remember(rom.totalPlayTime, context) {
        val hours = rom.totalPlayTime.inWholeHours
        val minutes = (rom.totalPlayTime.inWholeMinutes % 60)
        val seconds = (rom.totalPlayTime.inWholeSeconds % 60)
        if (hours > 0) {
            context.getString(R.string.v870_rom_info_time_hm, hours, minutes)
        } else if (minutes > 0) {
            context.getString(R.string.v870_rom_info_time_ms, minutes, seconds)
        } else {
            context.getString(R.string.v870_rom_info_time_s, seconds)
        }
    }

    val productCodeStr = remember(rom.productId, rom.gameCode) {
        rom.productId.ifBlank { rom.gameCode }.ifBlank { "SAT-XXXX" }
    }
    val discFormatStr = remember(rom.format, rom.discNumber, rom.discCount, rom.fileName) {
        val fmt = rom.format.ifBlank { rom.fileName.substringAfterLast('.', "CHD").uppercase(Locale.US) }
        if (rom.isMultiDisc) "$fmt (${rom.discNumber}/${rom.discCount})" else fmt
    }
    val regionStr = remember(rom.regionCode, rom.region) {
        when (rom.regionCode.trim().uppercase(Locale.US)) {
            "WW", "WORLD", "WLD", "GLOBAL" -> "World (WW)"
            "" -> rom.region.displayName
            else -> rom.regionCode
        }
    }
    val pad3dStr = if (rom.supports3dPad) {
        stringResource(R.string.saturn_tech_3d_pad_supported)
    } else {
        stringResource(R.string.saturn_tech_3d_pad_standard)
    }

    val formattedSize = remember(fileSizeBytes) {
        fileSizeBytes?.let { bytes ->
            if (bytes <= 0L) "-"
            else {
                val mb = bytes / (1024.0 * 1024.0)
                if (mb >= 1.0) {
                    String.format(Locale.US, "%.2f MB (%d B)", mb, bytes)
                } else {
                    val kb = bytes / 1024.0
                    String.format(Locale.US, "%.1f KB (%d B)", kb, bytes)
                }
            }
        } ?: "..."
    }

    val copyToClipboard = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val textBuilder = StringBuilder()
        textBuilder.appendLine(context.getString(R.string.v870_rom_info_clipboard_header))
        textBuilder.appendLine("========================================")
        textBuilder.appendLine("${context.getString(R.string.rom_info_title_label)}: ${romDisplayName(rom)}")
        if (rom.name != romDisplayName(rom)) {
            textBuilder.appendLine("Internal Title: ${rom.name}")
        }
        textBuilder.appendLine("${context.getString(R.string.rom_info_file_name_label)}: ${rom.fileName}")
        textBuilder.appendLine("URI: ${rom.uri}")
        textBuilder.appendLine("${context.getString(R.string.rom_info_file_size_label)}: $formattedSize")
        textBuilder.appendLine("${context.getString(R.string.rom_info_platform_label)}: $platformStr")
        textBuilder.appendLine("${context.getString(R.string.saturn_tech_product_id)}: $productCodeStr")
        textBuilder.appendLine("${context.getString(R.string.saturn_tech_region)}: $regionStr")
        textBuilder.appendLine("${context.getString(R.string.saturn_tech_publisher)}: ${rom.developerName.ifBlank { "Sega" }}")
        textBuilder.appendLine("${context.getString(R.string.saturn_tech_recommended_cart)}: ${rom.recommendedCartridge.displayName}")
        textBuilder.appendLine("${context.getString(R.string.saturn_tech_3d_pad)}: $pad3dStr")
        val hashStr = if (rom.retroAchievementsHash.isNotBlank()) rom.retroAchievementsHash.uppercase(Locale.US) else "-"
        textBuilder.appendLine("CRC32 / RA Hash: $hashStr")
        textBuilder.appendLine("${context.getString(R.string.rom_info_play_time_label)}: $playTimeStr")
        textBuilder.appendLine("${context.getString(R.string.rom_info_last_played_label)}: $lastPlayedStr")
        textBuilder.appendLine("========================================")

        val clip = ClipData.newPlainText("ROM Technical Info", textBuilder.toString())
        clipboard?.setPrimaryClip(clip)
        Toast.makeText(context, context.getString(R.string.rom_technical_info_copied), Toast.LENGTH_SHORT).show()
    }

    Dialog(onDismissRequest = onDismiss) {
        ApplyImmersiveDialogWindow()
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material.LocalElevationOverlay provides null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                elevation = 22.dp,
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(colors.green),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.rom_technical_info_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // 2-Column Hardware Badges Grid (STORM DS layout)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HardwareBadge(
                                label = stringResource(R.string.saturn_tech_product_id),
                                value = productCodeStr,
                                isAccent = true,
                            )
                            HardwareBadge(
                                label = stringResource(R.string.v870_rom_header_size),
                                value = formattedSize.split(" (").first(),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HardwareBadge(
                                label = stringResource(R.string.saturn_tech_format),
                                value = discFormatStr,
                            )
                            HardwareBadge(
                                label = stringResource(R.string.rom_info_crc32_label),
                                value = if (rom.retroAchievementsHash.isNotBlank()) rom.retroAchievementsHash.take(10).uppercase(Locale.US) else "-",
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    WatermelonRowSeparator()
                    Spacer(Modifier.height(10.dp))

                    TechInfoRow(stringResource(R.string.rom_info_title_label), romDisplayName(rom))
                    if (rom.name != romDisplayName(rom)) {
                        TechInfoRow("Internal Name", rom.name)
                    }
                    TechInfoRow(stringResource(R.string.rom_info_file_name_label), rom.fileName)
                    TechInfoRow(stringResource(R.string.rom_info_platform_label), platformStr)
                    TechInfoRow(stringResource(R.string.saturn_tech_region), regionStr)
                    TechInfoRow(stringResource(R.string.saturn_tech_publisher), rom.developerName.ifBlank { "Sega" })
                    TechInfoRow(stringResource(R.string.saturn_tech_recommended_cart), rom.recommendedCartridge.displayName)
                    TechInfoRow(stringResource(R.string.saturn_tech_3d_pad), pad3dStr)
                    TechInfoRow(stringResource(R.string.rom_info_play_time_label), playTimeStr)
                    TechInfoRow(stringResource(R.string.rom_info_last_played_label), lastPlayedStr)
                    TechInfoRow("URI", rom.uri.toString(), isMono = true)

                    Spacer(Modifier.height(16.dp))
                    WatermelonRowSeparator()
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = copyToClipboard,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                backgroundColor = colors.surface2,
                                contentColor = colors.text,
                            ),
                            border = BorderStroke(1.dp, colors.green.copy(alpha = 0.5f)),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = null,
                                tint = colors.green,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                            Text(
                                text = stringResource(R.string.rom_technical_info_copy),
                                fontSize = 12.5.sp,
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.text,
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        TextButton(onClick = onDismiss) {
                            Text(
                                text = stringResource(android.R.string.ok),
                                color = colors.text2,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareBadge(
    label: String,
    value: String,
    isAccent: Boolean = false,
) {
    val colors = watermelon
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isAccent) colors.green.copy(alpha = 0.12f) else colors.surface2)
            .border(
                width = 1.dp,
                color = if (isAccent) colors.green.copy(alpha = 0.5f) else colors.line,
                shape = RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (isAccent) colors.green else colors.text3,
            fontFamily = WatermelonMono,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = colors.text,
            fontFamily = WatermelonMono,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TechInfoRow(label: String, value: String, isMono: Boolean = false) {
    val colors = watermelon
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = label,
            color = colors.text3,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = value,
            color = colors.text,
            fontFamily = if (isMono) WatermelonMono else null,
            fontSize = 12.5.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.padding(top = 1.dp),
        )
    }
}
