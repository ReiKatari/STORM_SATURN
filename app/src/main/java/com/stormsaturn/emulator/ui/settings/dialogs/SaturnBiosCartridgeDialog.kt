package com.stormsaturn.emulator.ui.settings.dialogs

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Switch
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.NativeCoreLoader
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.icons.filled.CloudDownload
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.bios.StormSaturnToolsDownloader
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun showSaturnBiosCartridgeDialog(
    context: Context,
    settingsRepository: SettingsRepository,
) {
    showSettingsComposeDialog(context) { dismiss ->
        SaturnBiosCartridgeScreenContent(
            settingsRepository = settingsRepository,
            embeddedInSettings = false,
            onDismiss = dismiss,
        )
    }
}

@Composable
fun SaturnBiosCartridgeScreenContent(
    settingsRepository: SettingsRepository,
    embeddedInSettings: Boolean,
    onDismiss: (() -> Unit)?,
) {
    val context = LocalContext.current
    val colors = watermelon
    val scope = rememberCoroutineScope()
    val biosDir = remember { File(StormSaturnApplication.resolveSaturnRootDir(context), "bios").apply { mkdirs() } }

    var biosState by remember { mutableStateOf(intArrayOf(0, 0, 0, 0, 0, 0, 0, 0)) }
    var hleFallback by remember { mutableStateOf(settingsRepository.isHleBiosFallbackEnabled()) }
    var selectedCart by remember { mutableStateOf(settingsRepository.getSaturnCartridge()) }
    var selectedRegion by remember { mutableStateOf(settingsRepository.getSaturnRegion()) }
    var isDownloadingBios by remember { mutableStateOf(false) }
    var downloadStatusText by remember { mutableStateOf<String?>(null) }
    var downloadFraction by remember { mutableStateOf(0f) }

    fun refreshBios() {
        scope.launch(Dispatchers.IO) {
            if (NativeCoreLoader.load()) {
                runCatching { NativeSaturnCore.nativeSyncBiosAliases(biosDir.absolutePath) }
                val res = runCatching { NativeSaturnCore.nativeInspectBios(biosDir.absolutePath) }
                    .getOrDefault(intArrayOf(0, 0, 0, 0, 0, 0, 0, 0))
                withContext(Dispatchers.Main) {
                    biosState = res
                }
            }
        }
    }

    LaunchedEffect(Unit) { refreshBios() }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val docName = DocumentFile.fromSingleUri(context, uri)?.name ?: "saturn_bios.bin"
            val dstFile = File(biosDir, docName)
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    dstFile.outputStream().use { out -> inp.copyTo(out) }
                }
                if (NativeCoreLoader.load()) {
                    NativeSaturnCore.nativeSyncBiosAliases(biosDir.absolutePath)
                }
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    if (ok) context.getString(R.string.saturn_bios_imported_fmt, docName)
                    else context.getString(R.string.saturn_bios_import_failed_fmt, docName),
                    Toast.LENGTH_SHORT,
                ).show()
                refreshBios()
            }
        }
    }

    val containerModifier = if (embeddedInSettings) {
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 92.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(18.dp))
            .padding(20.dp)
            .verticalScroll(rememberScrollState())
    }

    Column(modifier = containerModifier) {
        if (!embeddedInSettings) {
            Text(
                text = stringResource(R.string.saturn_bios_manager_title),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (embeddedInSettings) colors.surface else colors.surface2.copy(alpha = 0.45f))
                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                .padding(14.dp),
        ) {
            Text(
                text = stringResource(R.string.saturn_bios_folder_label),
                color = colors.text2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = biosDir.absolutePath,
                color = colors.text3,
                fontFamily = WatermelonMono,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
            )

            BiosRow(stringResource(R.string.saturn_bios_sega_101), biosState.getOrElse(0) { 0 } > 0, biosState.getOrElse(1) { 0 } > 0)
            BiosRow(stringResource(R.string.saturn_bios_mpr_17933), biosState.getOrElse(2) { 0 } > 0, biosState.getOrElse(3) { 0 } > 0)
            BiosRow(stringResource(R.string.saturn_bios_generic), biosState.getOrElse(4) { 0 } > 0, true)
            BiosRow(stringResource(R.string.saturn_bios_kof95), biosState.getOrElse(5) { 0 } > 0, true)
            BiosRow(stringResource(R.string.saturn_bios_ultraman), biosState.getOrElse(6) { 0 } > 0, true)
            BiosRow(stringResource(R.string.saturn_bios_stv), biosState.getOrElse(7) { 0 } > 0, true)

            Spacer(Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.green.copy(alpha = 0.22f))
                    .border(1.dp, colors.green, RoundedCornerShape(10.dp))
                    .clickable(enabled = !isDownloadingBios) {
                        isDownloadingBios = true
                        downloadFraction = 0f
                        downloadStatusText = context.getString(R.string.saturn_bios_downloading_fmt, 0)
                        scope.launch {
                            val res = StormSaturnToolsDownloader.downloadAndInstall(context, biosDir) { prog ->
                                scope.launch(Dispatchers.Main) {
                                    when (prog.stage) {
                                        StormSaturnToolsDownloader.Progress.Stage.FETCHING_META -> {
                                            downloadStatusText = context.getString(R.string.saturn_bios_downloading_fmt, 0)
                                        }
                                        StormSaturnToolsDownloader.Progress.Stage.DOWNLOADING -> {
                                            val pct = if (prog.totalBytes > 0L) ((prog.downloadedBytes * 100L) / prog.totalBytes).toInt().coerceIn(0, 100) else 0
                                            downloadFraction = pct / 100f
                                            downloadStatusText = context.getString(R.string.saturn_bios_downloading_fmt, pct)
                                        }
                                        StormSaturnToolsDownloader.Progress.Stage.EXTRACTING -> {
                                            downloadFraction = 1f
                                            downloadStatusText = context.getString(R.string.saturn_bios_extracting)
                                        }
                                    }
                                }
                            }
                            isDownloadingBios = false
                            downloadStatusText = null
                            Toast.makeText(
                                context,
                                if (res.success) context.getString(R.string.saturn_bios_download_success)
                                else context.getString(R.string.saturn_bios_download_failed_fmt, res.errorMessage ?: "error"),
                                Toast.LENGTH_LONG,
                            ).show()
                            refreshBios()
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = downloadStatusText ?: stringResource(R.string.saturn_bios_download_pack_btn),
                        color = colors.green,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
            }
            if (isDownloadingBios) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = downloadFraction.coerceIn(0.05f, 1f),
                    color = colors.green,
                    backgroundColor = colors.surface2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.green.copy(alpha = 0.12f))
                    .border(1.dp, colors.green.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .clickable { importLauncher.launch(arrayOf("*/*")) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.saturn_bios_import_btn), color = colors.green, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (embeddedInSettings) colors.surface else Color.Transparent)
                .then(
                    if (embeddedInSettings) Modifier.border(1.dp, colors.line, RoundedCornerShape(14.dp)).padding(14.dp)
                    else Modifier
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.saturn_hle_bios_title), color = colors.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(stringResource(R.string.saturn_hle_bios_summary), color = colors.text3, fontSize = 11.sp)
                }
                Switch(
                    checked = hleFallback,
                    onCheckedChange = {
                        hleFallback = it
                        settingsRepository.setHleBiosFallbackEnabled(it)
                    },
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.saturn_cartridge_title), color = colors.text2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                SaturnCartridge.entries.forEach { cart ->
                    val active = cart == selectedCart
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) colors.green.copy(alpha = 0.18f) else colors.surface2)
                            .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(8.dp))
                            .clickable {
                                selectedCart = cart
                                settingsRepository.setSaturnCartridge(cart)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = cart.displayName,
                            color = if (active) colors.green else colors.text,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.saturn_region_title), color = colors.text2, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SaturnRegion.entries.forEach { reg ->
                    val active = reg == selectedRegion
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) colors.green else colors.surface2)
                            .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(8.dp))
                            .clickable {
                                selectedRegion = reg
                                settingsRepository.setSaturnRegion(reg)
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = reg.code,
                            color = if (active) colors.bg else colors.text2,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        if (!embeddedInSettings && onDismiss != null) {
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.green)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.ok), color = colors.bg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun BiosRow(name: String, present: Boolean, valid: Boolean) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface2)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (present && valid) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (present && valid) Color(0xFF10B981) else if (present) Color(0xFFF59E0B) else colors.text3,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text = name, color = colors.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(
            text = when {
                present && valid -> stringResource(R.string.saturn_bios_status_ok)
                present -> stringResource(R.string.saturn_bios_status_bad)
                else -> stringResource(R.string.saturn_bios_status_missing)
            },
            color = if (present && valid) Color(0xFF10B981) else colors.text3,
            fontFamily = WatermelonMono,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
