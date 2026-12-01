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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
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
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.bios.SaturnBiosDirectoryResolver
import com.stormsaturn.emulator.bios.StormSaturnToolsDownloader
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.ui.common.WatermelonCard
import com.stormsaturn.emulator.ui.common.WatermelonRowSeparator
import com.stormsaturn.emulator.ui.common.WatermelonSectionLabel
import com.stormsaturn.emulator.ui.common.WatermelonSwitch
import com.stormsaturn.emulator.ui.common.bouncingClickable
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
    if (embeddedInSettings) {
        val colors = watermelon
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 92.dp),
        ) {
            SaturnBiosCartridgeBody(settingsRepository = settingsRepository)
        }
    } else {
        SettingsDialogScaffold(
            title = stringResource(R.string.saturn_bios_manager_title),
            subtitle = stringResource(R.string.saturn_bios_manager_summary),
            icon = Icons.Filled.Memory,
            onDismiss = { onDismiss?.invoke() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                SaturnBiosCartridgeBody(settingsRepository = settingsRepository)
            }
        }
    }
}

@Composable
private fun SaturnBiosCartridgeBody(
    settingsRepository: SettingsRepository,
) {
    val context = LocalContext.current
    val colors = watermelon
    val scope = rememberCoroutineScope()
    val biosDir = remember {
        SaturnBiosDirectoryResolver.resolveReadableBiosDir(context, settingsRepository)
    }
    val fallbackExtDir = remember {
        File(StormSaturnApplication.resolveSaturnRootDir(context), "bios").apply { mkdirs() }
    }

    var biosState by remember { mutableStateOf(intArrayOf(0, 0, 0, 0, 0, 0, 0, 0)) }
    var hasVSaturnBios by remember { mutableStateOf(false) }
    var hleFallback by remember { mutableStateOf(settingsRepository.isHleBiosFallbackEnabled()) }
    var selectedCart by remember { mutableStateOf(settingsRepository.getSaturnCartridge()) }
    var selectedRegion by remember { mutableStateOf(settingsRepository.getSaturnRegion()) }
    var isDownloadingBios by remember { mutableStateOf(false) }
    var downloadStatusText by remember { mutableStateOf<String?>(null) }
    var downloadFraction by remember { mutableStateOf(0f) }

    fun refreshBios() {
        scope.launch(Dispatchers.IO) {
            val activeDir = SaturnBiosDirectoryResolver.resolveReadableBiosDir(context, settingsRepository)
            val vsaturnPresent = StormSaturnToolsDownloader.hasVSaturnBios(activeDir) ||
                StormSaturnToolsDownloader.hasVSaturnBios(fallbackExtDir)
            if (NativeCoreLoader.load()) {
                runCatching { NativeSaturnCore.nativeSyncBiosAliases(activeDir.absolutePath) }
                val res = runCatching { NativeSaturnCore.nativeInspectBios(activeDir.absolutePath) }
                    .getOrDefault(intArrayOf(0, 0, 0, 0, 0, 0, 0, 0))
                withContext(Dispatchers.Main) {
                    biosState = res
                    hasVSaturnBios = vsaturnPresent
                }
            } else {
                withContext(Dispatchers.Main) {
                    hasVSaturnBios = vsaturnPresent
                }
            }
        }
    }

    LaunchedEffect(Unit) { refreshBios() }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val rawName = DocumentFile.fromSingleUri(context, uri)?.name ?: "saturn_bios.bin"
            val docName = rawName.ifBlank { "saturn_bios.bin" }
            val dstFile = File(fallbackExtDir, docName)
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    dstFile.outputStream().use { out -> inp.copyTo(out) }
                }
                if (NativeCoreLoader.load()) {
                    NativeSaturnCore.nativeSyncBiosAliases(fallbackExtDir.absolutePath)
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

    val vSaturnImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val rawName = DocumentFile.fromSingleUri(context, uri)?.name?.lowercase().orEmpty()
            val vSaturnKnownNames = setOf("vsaturn_bios.bin", "vsaturn.bin", "mpr-17940.bin", "jvc_vsaturn.bin")
            // Never overwrite Sega Saturn main BIOS files (sega_101.bin / mpr-17933.bin).
            val targetName = if (rawName in vSaturnKnownNames) rawName else "vsaturn_bios.bin"
            val dstFile = File(fallbackExtDir, targetName)
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    dstFile.outputStream().use { out -> inp.copyTo(out) }
                }
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    if (ok) context.getString(R.string.saturn_bios_imported_fmt, targetName)
                    else context.getString(R.string.saturn_bios_import_failed_fmt, targetName),
                    Toast.LENGTH_SHORT,
                ).show()
                refreshBios()
            }
        }
    }

    WatermelonSectionLabel(
        text = stringResource(R.string.saturn_bios_folder_label),
        modifier = Modifier.padding(top = 4.dp),
    )

    WatermelonCard {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = biosDir.absolutePath,
                color = colors.text3,
                fontFamily = WatermelonMono,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(bottom = 10.dp),
            )

            BiosRow(stringResource(R.string.saturn_bios_sega_101), biosState.getOrElse(0) { 0 } > 0, biosState.getOrElse(1) { 0 } > 0)
            BiosRow(stringResource(R.string.saturn_bios_mpr_17933), biosState.getOrElse(2) { 0 } > 0, biosState.getOrElse(3) { 0 } > 0)
            BiosRow(stringResource(R.string.saturn_bios_generic), biosState.getOrElse(4) { 0 } > 0, true)
            BiosRow(stringResource(R.string.saturn_bios_vsaturn), hasVSaturnBios, true)
            BiosRow(stringResource(R.string.saturn_bios_kof95), biosState.getOrElse(5) { 0 } > 0, true)
            BiosRow(stringResource(R.string.saturn_bios_ultraman), biosState.getOrElse(6) { 0 } > 0, true)
            BiosRow(stringResource(R.string.saturn_bios_stv), biosState.getOrElse(7) { 0 } > 0, true)

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.green.copy(alpha = 0.16f))
                    .border(1.dp, colors.green, RoundedCornerShape(12.dp))
                    .bouncingClickable(enabled = !isDownloadingBios) {
                        isDownloadingBios = true
                        downloadFraction = 0f
                        downloadStatusText = context.getString(R.string.saturn_bios_downloading_fmt, 0)
                        scope.launch {
                            val res = StormSaturnToolsDownloader.downloadAndInstall(context, fallbackExtDir) { prog ->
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = downloadStatusText ?: stringResource(R.string.saturn_bios_download_pack_btn),
                    color = colors.green,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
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
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .bouncingClickable { importLauncher.launch(arrayOf("*/*")) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.saturn_bios_import_btn),
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .bouncingClickable { vSaturnImportLauncher.launch(arrayOf("*/*")) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.green, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.saturn_bios_import_vsaturn_btn),
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }
    }

    WatermelonSectionLabel(text = stringResource(R.string.saturn_hle_bios_title))

    WatermelonCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val next = !hleFallback
                    hleFallback = next
                    settingsRepository.setHleBiosFallbackEnabled(next)
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.saturn_hle_bios_title),
                    color = colors.text,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
                Text(
                    text = stringResource(R.string.saturn_hle_bios_summary),
                    color = colors.text3,
                    fontSize = 11.5.sp,
                )
            }
            WatermelonSwitch(
                checked = hleFallback,
                onCheckedChange = {
                    hleFallback = it
                    settingsRepository.setHleBiosFallbackEnabled(it)
                },
            )
        }
    }

    WatermelonSectionLabel(text = stringResource(R.string.saturn_cartridge_title))

    WatermelonCard {
        SaturnCartridge.entries.forEachIndexed { idx, cart ->
            if (idx > 0) WatermelonRowSeparator()
            val active = cart == selectedCart
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (active) colors.green.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable {
                        selectedCart = cart
                        settingsRepository.setSaturnCartridge(cart)
                    }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = cart.localizedName(context),
                    color = if (active) colors.green else colors.text,
                    fontFamily = SpaceGrotesk,
                    fontSize = 13.5.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                if (active) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(colors.green),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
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
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (present && valid) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (present && valid) colors.green else if (present) Color(0xFFF59E0B) else colors.text3,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            color = colors.text,
            fontFamily = SpaceGrotesk,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = when {
                present && valid -> stringResource(R.string.saturn_bios_status_ok)
                present -> stringResource(R.string.saturn_bios_status_bad)
                else -> stringResource(R.string.saturn_bios_status_missing)
            },
            color = if (present && valid) colors.green else colors.text3,
            fontFamily = WatermelonMono,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
