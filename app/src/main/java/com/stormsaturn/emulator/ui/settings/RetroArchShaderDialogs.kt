package com.stormsaturn.emulator.ui.settings

import android.content.Context
import android.os.Environment
import android.text.format.Formatter
import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.SaturnEmulator
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsDialogScaffold
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.theme.LocalWatermelonColors
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

object RetroArchShaderDialogs {

    fun parseParameterMap(raw: String?): MutableMap<String, Float> {
        val out = linkedMapOf<String, Float>()
        if (raw.isNullOrBlank()) return out
        raw.split('\n', ';', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { token ->
                val parts = token.split('=', limit = 2)
                if (parts.size == 2) {
                    val key = parts[0].trim()
                    val value = parts[1].trim().toFloatOrNull()
                    if (key.isNotEmpty() && value != null && value.isFinite()) {
                        out[key] = value
                    }
                }
            }
        return out
    }

    fun serializeParameterMap(map: Map<String, Float>): String {
        if (map.isEmpty()) return ""
        return map.entries.joinToString("\n") { (key, value) ->
            "$key=${String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')}"
        }
    }

    fun resolveInstalledPresetRoots(context: Context): List<File> {
        val roots = mutableListOf<File>()
        runCatching { Environment.getExternalStorageDirectory() }.getOrNull()?.let { ext ->
            roots += File(ext, "STORM SATURN/shaders/retroarch-shaders/installed")
            roots += File(ext, "STORM SATURN/shaders/retroarch-shaders/current")
        }
        roots += File(context.filesDir, "retroarch-shaders/installed")
        roots += File(context.filesDir, "retroarch-shaders/current")
        return roots.filter { it.isDirectory }
    }

    private val SUPPORTED_SHADER_EXTENSIONS = setOf("slangp", "slang", "glslp", "glsl")

    fun listInstalledPresetRelativePaths(context: Context): List<String> {
        val roots = resolveInstalledPresetRoots(context)
        val found = linkedSetOf<String>()
        for (root in roots) {
            if (!root.isDirectory) continue
            root.walkTopDown()
                .maxDepth(5)
                .filter { it.isFile && it.extension.lowercase(Locale.ROOT) in SUPPORTED_SHADER_EXTENSIONS }
                .forEach { file ->
                    found += file.relativeTo(root).invariantSeparatorsPath
                }
        }
        return found.sorted()
    }

    fun applyConfiguredShaderToNative(context: Context, rawPreset: String?, filterOverride: String, scaleOverride: String) {
        if (!NativeCoreLoader.load()) return
        val value = rawPreset?.trim().orEmpty()
        if (value.isBlank() || value.equals("none", ignoreCase = true)) {
            runCatching {
                NativeSaturnCore.nativeClearRetroArchShaderParams()
                NativeSaturnCore.nativeSetRetroArchShader("")
            }
            return
        }
        val rawPath = resolvePresetFilePath(context, value) ?: value
        val playablePath = RetroArchGlslToSlangConverter.resolvePlayableSlangpPath(
            context = context,
            rawFilePath = rawPath,
            filterOverride = filterOverride,
            scaleOverride = scaleOverride,
        ) ?: rawPath
        runCatching {
            NativeSaturnCore.nativeSetRetroArchShader(playablePath)
            val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            val paramMap = parseParameterMap(prefs.getString("retroarch_shader_params", null))
            paramMap.forEach { (k, v) ->
                NativeSaturnCore.nativeSetRetroArchShaderParam(k, v)
            }
        }
    }

    fun resolvePresetFilePath(context: Context, rawPresetPath: String?): String? {
        val cleaned = rawPresetPath
            ?.trim()
            ?.removePrefix("internal:")
            ?.removePrefix("folder:")
            ?.trimStart('/')
            ?.takeIf { it.isNotBlank() && it != "none" }
            ?: return null

        val direct = File(rawPresetPath.trim())
        if (direct.isFile) {
            return direct.absolutePath
        }
        for (root in resolveInstalledPresetRoots(context)) {
            val candidate = File(root, cleaned)
            if (candidate.isFile) {
                return candidate.absolutePath
            }
        }
        return null
    }

    fun showPresetPickerDialog(
        context: Context,
        currentSelection: String?,
        allowUseGlobal: Boolean,
        onSelected: (String?) -> Unit,
    ) {
        showSettingsComposeDialog(context) { dismiss ->
            RetroArchPresetPickerContent(
                currentSelection = currentSelection,
                allowUseGlobal = allowUseGlobal,
                onSelect = { selected ->
                    onSelected(selected)
                    dismiss()
                },
                onDismiss = dismiss,
            )
        }
    }

    fun showShaderParametersDialog(
        context: Context,
        rawPresetPath: String?,
        currentParamsText: String?,
        onLiveChanged: ((String) -> Unit)? = null,
        onSaved: (String) -> Unit,
    ) {
        val resolvedPath = resolvePresetFilePath(context, rawPresetPath)
        if (resolvedPath == null) {
            showSettingsComposeDialog(context) { dismiss ->
                ManualTextDialogContent(
                    title = stringResource(R.string.video_retroarch_shader_parameters_title),
                    initialText = currentParamsText.orEmpty(),
                    onConfirm = { text ->
                        onSaved(text.orEmpty())
                        dismiss()
                    },
                    onDismiss = dismiss,
                )
            }
            return
        }

        showSettingsComposeDialog(context) { dismiss ->
            ShaderParametersDialogContent(
                resolvedPath = resolvedPath,
                currentParamsText = currentParamsText.orEmpty(),
                onLiveChanged = onLiveChanged,
                onSaved = { result ->
                    onSaved(result)
                    dismiss()
                },
                onDismiss = dismiss,
            )
        }
    }
}

fun showRetroArchShaderPackDialog(
    context: Context,
    shaderLibraryManager: RetroArchShaderLibraryManager,
    onImportCustomShader: (() -> Unit)? = null,
) {
    showSettingsComposeDialog(context) { dismiss ->
        RetroArchShaderManagerContent(
            shaderLibraryManager = shaderLibraryManager,
            onImportCustomShader = onImportCustomShader,
            onDismiss = dismiss,
        )
    }
}

@Composable
private fun RetroArchShaderManagerContent(
    shaderLibraryManager: RetroArchShaderLibraryManager,
    onImportCustomShader: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalWatermelonColors.current
    val scope = rememberCoroutineScope()
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }

    var selectedPreset by remember { mutableStateOf(prefs.getString("saturn_shader_preset", "").orEmpty()) }
    var shaderFilter by remember { mutableStateOf(prefs.getString("saturn_shader_filter", "default") ?: "default") }
    var shaderScale by remember { mutableStateOf(prefs.getString("saturn_shader_scale", "default") ?: "default") }
    var presets by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var isInstalled by remember { mutableStateOf(false) }
    var installedBytes by remember { mutableStateOf(0L) }
    var isInstalling by remember { mutableStateOf(false) }
    var installStatusText by remember { mutableStateOf<String?>(null) }
    var installProgress by remember { mutableFloatStateOf(0f) }
    var showManualDialog by remember { mutableStateOf(false) }

    suspend fun refreshState() {
        val loaded = withContext(Dispatchers.IO) {
            shaderLibraryManager.ensureBundledShadersExtracted()
            val list = RetroArchShaderDialogs.listInstalledPresetRelativePaths(context)
            Triple(shaderLibraryManager.isInstalled() || list.isNotEmpty(), shaderLibraryManager.installedSizeBytes(), list)
        }
        isInstalled = loaded.first
        installedBytes = loaded.second
        presets = loaded.third
    }

    LaunchedEffect(Unit) { refreshState() }

    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                RetroArchShaderLibraryManager.KEY_LIBRARY_VERSION -> {
                    scope.launch { refreshState() }
                }
                "saturn_shader_preset" -> {
                    selectedPreset = sp.getString("saturn_shader_preset", "").orEmpty()
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val catalogMeta = remember(presets) {
        runCatching {
            val raw = context.assets.open("shaders/shaders_catalog.json").bufferedReader().use { it.readText() }
            val arr = org.json.JSONArray(raw)
            val byFile = HashMap<String, Pair<String, Boolean>>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val grp = o.optString("group", o.optString("category", "pixel")).ifBlank { "pixel" }
                val feat = o.optBoolean("featured", false)
                listOf(o.optString("slangpFallback"), o.optString("presetPath")).filter { it.isNotBlank() }.forEach { rel ->
                    byFile[rel] = grp to feat
                    byFile[rel.substringAfterLast('/')] = grp to feat
                }
            }
            byFile
        }.getOrDefault(emptyMap())
    }
    val categories = remember(presets, catalogMeta) {
        listOf("ALL", "featured", "handheld", "crt", "pixel", "upscale_aa", "analog_fx", "custom")
    }

    val filteredPresets = remember(presets, searchQuery, selectedCategory, catalogMeta) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        presets.filter { path ->
            val relName = path.substringAfter("saturn-presets/")
            val fileName = relName.substringAfterLast('/')
            val meta = catalogMeta[relName] ?: catalogMeta[fileName]
            val catOk = when (selectedCategory) {
                "ALL" -> true
                "featured" -> meta?.second == true
                "custom" -> meta == null
                else -> meta?.first == selectedCategory || path.startsWith("$selectedCategory/")
            }
            val qOk = q.isEmpty() || path.lowercase(Locale.ROOT).contains(q)
            catOk && qOk
        }
    }

    fun applySelection(
        preset: String? = selectedPreset,
        filter: String = shaderFilter,
        scale: String = shaderScale,
    ) {
        val value = preset.orEmpty()
        selectedPreset = value
        shaderFilter = filter
        shaderScale = scale
        prefs.edit()
            .putString("saturn_shader_preset", value)
            .putString("saturn_shader_filter", filter)
            .putString("saturn_shader_scale", scale)
            .apply()
        RetroArchShaderDialogs.applyConfiguredShaderToNative(context, value, filter, scale)
    }

    if (showManualDialog) {
        ManualTextDialogContent(
            title = stringResource(R.string.video_retroarch_shader_preset_title),
            initialText = selectedPreset,
            onConfirm = { entered ->
                applySelection(entered)
                showManualDialog = false
            },
            onDismiss = { showManualDialog = false },
        )
        return
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.retroarch_shader_pack_title),
        subtitle = stringResource(R.string.retroarch_shader_pack_summary),
        icon = Icons.Filled.AutoAwesome,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Pack status + Download / Uninstall controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isInstalled) {
                            stringResource(R.string.retroarch_shader_pack_installed, presets.size)
                        } else {
                            stringResource(R.string.retroarch_shader_pack_not_installed)
                        },
                        color = if (isInstalled) colors.green else colors.text2,
                        fontFamily = SpaceGrotesk,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    if (installedBytes > 0L) {
                        Text(
                            text = Formatter.formatShortFileSize(context, installedBytes),
                            color = colors.text3,
                            fontFamily = WatermelonMono,
                            fontSize = 10.5.sp,
                        )
                    }
                }

                fun runInstall(fetcher: suspend (onProg: (RetroArchShaderLibraryManager.InstallProgress) -> Unit) -> Unit) {
                    isInstalling = true
                    installProgress = 0.05f
                    installStatusText = context.getString(R.string.video_retroarch_shader_downloading)
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                fetcher { prog ->
                                    scope.launch(Dispatchers.Main) {
                                        when (prog) {
                                            is RetroArchShaderLibraryManager.InstallProgress.Downloading -> {
                                                val upd = prog.update
                                                if (upd.totalSize > 0L) {
                                                    installProgress = (upd.downloadedBytes.toFloat() / upd.totalSize.toFloat()).coerceIn(0.05f, 1f)
                                                }
                                                installStatusText = context.getString(R.string.video_retroarch_shader_downloading)
                                            }
                                            is RetroArchShaderLibraryManager.InstallProgress.Extracting -> {
                                                val tot = prog.entriesTotal.coerceAtLeast(1)
                                                installProgress = (prog.entriesDone.toFloat() / tot.toFloat()).coerceIn(0.05f, 1f)
                                                installStatusText = context.getString(R.string.video_retroarch_shader_extracting)
                                            }
                                            RetroArchShaderLibraryManager.InstallProgress.Finalizing -> {
                                                installProgress = 1f
                                                installStatusText = context.getString(R.string.video_retroarch_shader_finalizing)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        isInstalling = false
                        installStatusText = null
                        if (result.isFailure) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.video_retroarch_shader_error_network),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        refreshState()
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.green.copy(alpha = 0.16f))
                            .border(1.dp, colors.green.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .clickable(enabled = !isInstalling) { runInstall { p -> shaderLibraryManager.install(p) } }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = colors.green, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = installStatusText ?: stringResource(R.string.retroarch_shader_download_slang),
                            color = colors.green,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.green.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .clickable(enabled = !isInstalling) { runInstall { p -> shaderLibraryManager.installGlslPack(p) } }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = colors.text, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.retroarch_shader_download_glsl),
                            color = colors.text,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (onImportCustomShader != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.bg)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .clickable(enabled = !isInstalling) { onImportCustomShader() }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, tint = colors.text, modifier = Modifier.size(16.dp))
                        }
                    }

                    if (isInstalled) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.bg)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .clickable(enabled = !isInstalling) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            shaderLibraryManager.uninstall()
                                        }
                                        applySelection(null)
                                        refreshState()
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = colors.text2, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (isInstalling) {
                    LinearProgressIndicator(
                        progress = installProgress.coerceIn(0.05f, 1f),
                        color = colors.green,
                        backgroundColor = colors.bg,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Pass #0 Filter, Scale & Parameters (RetroArch Shader #0 Parity)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.retroarch_shader_filter_title),
                        color = colors.text2,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val filterOptions = listOf(
                        "default" to stringResource(R.string.retroarch_shader_filter_default),
                        "nearest" to stringResource(R.string.retroarch_shader_filter_nearest),
                        "linear" to stringResource(R.string.retroarch_shader_filter_linear),
                    )
                    filterOptions.forEach { (key, label) ->
                        val active = shaderFilter == key
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) colors.green.copy(alpha = 0.2f) else colors.bg)
                                .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(10.dp))
                                .clickable { applySelection(selectedPreset, key, shaderScale) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) colors.green else colors.text2,
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.retroarch_shader_scale_title),
                        color = colors.text2,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val scaleOptions = listOf(
                        "default" to stringResource(R.string.retroarch_shader_scale_default),
                        "1x" to "1x",
                        "2x" to "2x",
                        "3x" to "3x",
                        "4x" to "4x",
                        "5x" to "5x",
                    )
                    scaleOptions.forEach { (key, label) ->
                        val active = shaderScale == key
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) colors.green.copy(alpha = 0.2f) else colors.bg)
                                .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(10.dp))
                                .clickable { applySelection(selectedPreset, shaderFilter, key) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) colors.green else colors.text2,
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                    if (selectedPreset.isNotBlank() && selectedPreset != "none") {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.bg)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .clickable {
                                    val savedParams = prefs.getString("retroarch_shader_params", null)
                                    RetroArchShaderDialogs.showShaderParametersDialog(
                                        context = context,
                                        rawPresetPath = selectedPreset,
                                        currentParamsText = savedParams,
                                        onLiveChanged = { serialized ->
                                            prefs.edit().putString("retroarch_shader_params", serialized).apply()
                                            if (NativeCoreLoader.load()) {
                                                RetroArchShaderDialogs.parseParameterMap(serialized).forEach { (k, v) ->
                                                    runCatching { NativeSaturnCore.nativeSetRetroArchShaderParam(k, v) }
                                                }
                                            }
                                        },
                                        onSaved = { serialized ->
                                            prefs.edit().putString("retroarch_shader_params", serialized).apply()
                                            applySelection(selectedPreset, shaderFilter, shaderScale)
                                        },
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = colors.text, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.retroarch_shader_params_btn),
                                color = colors.text,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Search & manual path bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.bg)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = colors.text3, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.retroarch_shader_search_hint),
                                color = colors.text3,
                                fontSize = 12.5.sp,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            cursorBrush = SolidColor(colors.green),
                            textStyle = TextStyle(color = colors.text, fontSize = 12.5.sp, fontFamily = SpaceGrotesk),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = colors.text3,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { searchQuery = "" },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .clickable { showManualDialog = true }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, tint = colors.text2, modifier = Modifier.size(16.dp))
                }
            }

            // Category filter pills
            if (categories.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(categories) { cat ->
                        val active = cat == selectedCategory
                        val label = if (cat == "ALL") stringResource(R.string.retroarch_shader_all_categories) else cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) colors.green.copy(alpha = 0.2f) else colors.surface2)
                                .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(14.dp))
                                .clickable { selectedCategory = cat }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) colors.green else colors.text2,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Preset list (always includes None/Off at top)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                contentPadding = PaddingValues(bottom = 6.dp),
            ) {
                item(key = "preset_none") {
                    val active = selectedPreset.isBlank() || selectedPreset == "none"
                    ShaderPresetRow(
                        label = stringResource(R.string.saturn_shader_none),
                        selected = active,
                        onClick = { applySelection(null) },
                    )
                }

                items(filteredPresets, key = { it }) { relPath ->
                    val active = relPath.equals(selectedPreset, ignoreCase = true)
                    ShaderPresetRow(
                        label = relPath,
                        selected = active,
                        onClick = { applySelection(relPath) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RetroArchPresetPickerContent(
    currentSelection: String?,
    allowUseGlobal: Boolean,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalWatermelonColors.current
    var presets by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var showManualDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        presets = withContext(Dispatchers.IO) {
            RetroArchShaderDialogs.listInstalledPresetRelativePaths(context)
        }
    }

    if (showManualDialog) {
        ManualTextDialogContent(
            title = stringResource(R.string.video_retroarch_shader_preset_title),
            initialText = currentSelection.orEmpty(),
            onConfirm = { entered -> onSelect(entered) },
            onDismiss = { showManualDialog = false },
        )
        return
    }

    val filtered = remember(presets, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) presets else presets.filter { it.lowercase(Locale.ROOT).contains(q) }
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.video_retroarch_shader_preset_title),
        icon = Icons.Filled.AutoAwesome,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.bg)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = colors.text3, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(stringResource(R.string.retroarch_shader_search_hint), color = colors.text3, fontSize = 12.5.sp)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            cursorBrush = SolidColor(colors.green),
                            textStyle = TextStyle(color = colors.text, fontSize = 12.5.sp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .clickable { showManualDialog = true }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, tint = colors.text2, modifier = Modifier.size(16.dp))
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (allowUseGlobal) {
                    item(key = "use_global") {
                        ShaderPresetRow(
                            label = stringResource(R.string.use_global_preference),
                            selected = currentSelection == null,
                            onClick = { onSelect(null) },
                        )
                    }
                } else {
                    item(key = "preset_none") {
                        ShaderPresetRow(
                            label = stringResource(R.string.saturn_shader_none),
                            selected = currentSelection.isNullOrBlank() || currentSelection == "none",
                            onClick = { onSelect(null) },
                        )
                    }
                }
                items(filtered, key = { it }) { rel ->
                    ShaderPresetRow(
                        label = rel,
                        selected = rel.equals(currentSelection, ignoreCase = true),
                        onClick = { onSelect(rel) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShaderPresetRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    val ext = label.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val badge = when (ext) {
        "glsl", "glslp", "slang", "slangp" -> ext.uppercase(Locale.ROOT)
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.green.copy(alpha = 0.16f) else colors.surface2)
            .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (selected) colors.green else colors.text,
            fontFamily = SpaceGrotesk,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (badge != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (badge.startsWith("GLSL")) colors.green.copy(alpha = 0.14f) else colors.bg)
                    .border(1.dp, colors.line, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = badge,
                    color = if (badge.startsWith("GLSL")) colors.green else colors.text2,
                    fontFamily = WatermelonMono,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.green, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ShaderParametersDialogContent(
    resolvedPath: String,
    currentParamsText: String,
    onLiveChanged: ((String) -> Unit)?,
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var loadedParams by remember { mutableStateOf<List<SaturnEmulator.RetroArchShaderParam>?>(null) }
    val valuesMap = remember { mutableStateMapOf<String, Float>() }
    var showTextEditor by remember { mutableStateOf(false) }

    LaunchedEffect(resolvedPath) {
        val parsed = RetroArchShaderDialogs.parseParameterMap(currentParamsText)
        val params = withContext(Dispatchers.IO) {
            SaturnEmulator.queryRetroArchShaderParameters(resolvedPath)
        }
        valuesMap.clear()
        for (p in params) {
            valuesMap[p.name] = parsed[p.name] ?: p.initial
        }
        loadedParams = params
    }

    if (showTextEditor) {
        ManualTextDialogContent(
            title = stringResource(R.string.video_retroarch_shader_parameters_title),
            initialText = RetroArchShaderDialogs.serializeParameterMap(valuesMap),
            onConfirm = { text -> onSaved(text.orEmpty()) },
            onDismiss = { showTextEditor = false },
        )
        return
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.video_retroarch_shader_parameters_title),
        icon = Icons.Filled.Tune,
        onDismiss = onDismiss,
    ) {
        val params = loadedParams
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (params == null) {
                LinearProgressIndicator(color = colors.green, modifier = Modifier.fillMaxWidth())
            } else if (params.isEmpty()) {
                Text(
                    text = stringResource(R.string.retroarch_shader_no_params),
                    color = colors.text2,
                    fontSize = 12.5.sp,
                )
            } else {
                for (p in params) {
                    val step = if (p.step > 0f) p.step else 0.01f
                    val cur = (valuesMap[p.name] ?: p.initial).coerceIn(p.minimum, p.maximum)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = p.description.ifBlank { p.name },
                                color = colors.text,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = String.format(Locale.US, "%.2f", cur),
                                color = colors.green,
                                fontFamily = WatermelonMono,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Slider(
                            value = cur,
                            onValueChange = { raw ->
                                val snapped = (p.minimum + ((raw - p.minimum) / step).roundToInt() * step)
                                    .coerceIn(p.minimum, p.maximum)
                                valuesMap[p.name] = snapped
                                onLiveChanged?.invoke(RetroArchShaderDialogs.serializeParameterMap(valuesMap))
                            },
                            valueRange = p.minimum..p.maximum.coerceAtLeast(p.minimum + 0.001f),
                            colors = SliderDefaults.colors(
                                thumbColor = colors.green,
                                activeTrackColor = colors.green,
                            ),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .clickable {
                            params?.forEach { p -> valuesMap[p.name] = p.initial }
                            onLiveChanged?.invoke("")
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = colors.text2, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(stringResource(R.string.retroarch_shader_reset_params), color = colors.text2, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.green)
                        .clickable { onSaved(RetroArchShaderDialogs.serializeParameterMap(valuesMap)) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.ok), color = colors.bg, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ManualTextDialogContent(
    title: String,
    initialText: String,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current
    var text by remember { mutableStateOf(initialText) }

    SettingsDialogScaffold(
        title = title,
        icon = Icons.Filled.Edit,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp, max = 160.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.bg)
                    .border(1.dp, colors.line, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    cursorBrush = SolidColor(colors.green),
                    textStyle = TextStyle(color = colors.text, fontFamily = WatermelonMono, fontSize = 12.5.sp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.green)
                    .clickable { onConfirm(text.trim().ifBlank { null }) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.ok), color = colors.bg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
