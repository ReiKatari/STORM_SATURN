package com.stormsaturn.emulator.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.RectF as AndroidRectF
import android.os.Environment
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.NativeCoreLoader
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.SaturnEmulator
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.ui.common.StormDropdownOption
import com.stormsaturn.emulator.ui.common.StormPlatformDropdown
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

typealias StormShaderGalleryDialog = RetroArchShaderDialogs

object ShaderPreviewRenderer {
    fun renderSaturnPreview(w: Int = 320, h: Int = 180): Bitmap = buildSaturnPreviewBitmap(w, h)
}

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
    private val INTERNAL_PASS_FILENAMES = setOf(
        "stock.slang",
        "fsr1-easu.slang",
        "fsr1-rcas.slang",
        "fsr3-temporal.slang",
        "rewind.slang",
    )
    private val ALIAS_CANONICAL_STEMS = mapOf(
        "dot" to "handheld/dot",
        "handheld/dot" to "handheld/dot",
        "crt-lottes" to "crt/crt-lottes",
        "crt/crt-lottes" to "crt/crt-lottes",
        "crt-lottes-fast" to "crt/crt-lottes-fast",
        "crt/crt-lottes-fast" to "crt/crt-lottes-fast",
        "crt-geom" to "crt/crt-geom",
        "crt/crt-geom" to "crt/crt-geom",
        "crt-easymode" to "crt/crt-easymode",
        "crt/crt-easymode" to "crt/crt-easymode",
        "zfast-crt" to "crt/zfast-crt",
        "crt/zfast-crt" to "crt/zfast-crt",
        "lcd-grid-v2" to "handheld/lcd-grid-v2",
        "handheld/lcd-grid-v2" to "handheld/lcd-grid-v2",
        "sabr-v3" to "edge-smoothing/sabr/sabr",
        "edge-smoothing/sabr/sabr" to "edge-smoothing/sabr/sabr",
        "vhs-retro" to "vhs/vhs",
        "vhs/vhs" to "vhs/vhs",
    )

    internal fun stripPackPrefix(relativePath: String): String {
        val norm = relativePath.replace('\\', '/').trim().trimStart('/')
        return when {
            norm.startsWith("saturn-presets/", ignoreCase = true) -> norm.substring("saturn-presets/".length)
            norm.startsWith("slang-pack/", ignoreCase = true) -> norm.substring("slang-pack/".length)
            norm.startsWith("glsl-pack/", ignoreCase = true) -> norm.substring("glsl-pack/".length)
            norm.startsWith("custom/", ignoreCase = true) -> norm.substring("custom/".length)
            else -> norm
        }
    }

    internal fun isInternalPassShaderPath(relativePath: String): Boolean {
        val stripped = stripPackPrefix(relativePath).lowercase(Locale.ROOT)
        if (stripped.isEmpty()) return true
        if (stripped.contains("/shaders/") || stripped.startsWith("shaders/")) return true
        val fileName = stripped.substringAfterLast('/')
        return fileName in INTERNAL_PASS_FILENAMES
    }

    internal fun canonicalShaderDedupKey(relativePath: String): String {
        val norm = relativePath.replace('\\', '/').trim().trimStart('/').lowercase(Locale.ROOT)
        if (norm.startsWith("custom/")) {
            return "custom:$norm"
        }
        val stripped = stripPackPrefix(norm).lowercase(Locale.ROOT)
        val withoutExt = stripped.substringBeforeLast('.')
        val alias = ALIAS_CANONICAL_STEMS[withoutExt]
        return if (alias != null) "canonical:$alias" else "preset:$withoutExt"
    }

    internal fun deduplicatePresetPaths(
        rawPaths: List<String>,
        catalogPresetPaths: Set<String> = emptySet(),
    ): List<String> {
        val catalogNorm = catalogPresetPaths.map { it.replace('\\', '/').lowercase(Locale.ROOT) }.toSet()
        fun rank(path: String): Int {
            val norm = path.replace('\\', '/').lowercase(Locale.ROOT)
            val stripped = stripPackPrefix(norm)
            val inCatalog = if (stripped in catalogNorm) 0 else 100
            val packRank = when {
                norm.startsWith("saturn-presets/") -> 0
                norm.startsWith("slang-pack/") -> 10
                norm.startsWith("glsl-pack/") -> 20
                norm.startsWith("custom/") -> 30
                else -> 40
            }
            val extRank = when (norm.substringAfterLast('.', "")) {
                "slangp" -> 0
                "glslp" -> 1
                "slang" -> 2
                "glsl" -> 3
                else -> 4
            }
            return inCatalog + packRank + extRank
        }

        val ordered = rawPaths
            .map { it.replace('\\', '/').trim() }
            .filter { it.isNotBlank() && !isInternalPassShaderPath(it) }
            .sortedWith(compareBy<String> { rank(it) }.thenBy { it.lowercase(Locale.ROOT) })

        val seenKeys = HashSet<String>(ordered.size)
        val out = ArrayList<String>(ordered.size)
        for (p in ordered) {
            val key = canonicalShaderDedupKey(p)
            if (seenKeys.add(key)) {
                out.add(p)
            }
        }
        return out.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    internal fun normalizePresetSelectionKey(rawPath: String?): String {
        val cleaned = rawPath
            ?.trim()
            ?.removePrefix("internal:")
            ?.removePrefix("folder:")
            ?.replace('\\', '/')
            ?.trim()
            .orEmpty()
        if (cleaned.isEmpty()) return ""
        val installedMarker = "/retroarch-shaders/installed/"
        val currentMarker = "/retroarch-shaders/current/"
        val idxInstalled = cleaned.indexOf(installedMarker, ignoreCase = true)
        if (idxInstalled >= 0) {
            return cleaned.substring(idxInstalled + installedMarker.length).trimStart('/')
        }
        val idxCurrent = cleaned.indexOf(currentMarker, ignoreCase = true)
        if (idxCurrent >= 0) {
            return cleaned.substring(idxCurrent + currentMarker.length).trimStart('/')
        }
        return cleaned.trimStart('/')
    }

    internal fun resolveSelectedRowKey(
        selection: String?,
        candidatePaths: List<String>,
        allowUseGlobal: Boolean = false,
    ): String {
        if (allowUseGlobal && selection == null) return "use_global"
        val norm = normalizePresetSelectionKey(selection)
        if (norm.isBlank() || norm.equals("none", ignoreCase = true)) {
            return if (allowUseGlobal) "use_global" else "preset_none"
        }
        val exactMatch = candidatePaths.firstOrNull {
            normalizePresetSelectionKey(it).equals(norm, ignoreCase = true)
        }
        if (exactMatch != null) return exactMatch

        val strippedNorm = stripPackPrefix(norm)
        val strippedMatch = candidatePaths.firstOrNull {
            stripPackPrefix(it).equals(strippedNorm, ignoreCase = true)
        }
        if (strippedMatch != null) return strippedMatch

        val canonNorm = canonicalShaderDedupKey(norm)
        val canonMatch = candidatePaths.firstOrNull {
            canonicalShaderDedupKey(it) == canonNorm
        }
        return canonMatch ?: ""
    }

    private fun loadCatalogPresetPaths(context: Context): Set<String> {
        return runCatching {
            val raw = context.assets.open("shaders/shaders_catalog.json").bufferedReader().use { it.readText() }
            val arr = org.json.JSONArray(raw)
            val out = HashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val p = o.optString("presetPath").trim()
                if (p.isNotEmpty()) out.add(p.lowercase(Locale.ROOT))
            }
            out
        }.getOrDefault(emptySet())
    }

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
        return deduplicatePresetPaths(found.toList(), loadCatalogPresetPaths(context))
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
        showSettingsComposeDialog(context, fullScreen = true) { dismiss ->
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
    showSettingsComposeDialog(context, fullScreen = true) { dismiss ->
        RetroArchShaderManagerContent(
            shaderLibraryManager = shaderLibraryManager,
            onImportCustomShader = onImportCustomShader,
            onDismiss = dismiss,
        )
    }
}

@Composable
private fun rememberShaderCatalogMeta(presets: List<String>): Map<String, Pair<String, Boolean>> {
    val context = LocalContext.current
    return remember(presets) {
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
}

private val SHADER_CATEGORIES = listOf("ALL", "featured", "handheld", "crt", "pixel", "upscale_aa", "analog_fx", "custom")

@Composable
private fun shaderCategoryLabel(cat: String): String = when (cat) {
    "ALL" -> stringResource(R.string.retroarch_shader_all_categories)
    "featured" -> stringResource(R.string.shader_cat_featured)
    "handheld" -> stringResource(R.string.shader_cat_handheld)
    "crt" -> stringResource(R.string.shader_cat_crt)
    "pixel" -> stringResource(R.string.shader_cat_pixel)
    "upscale_aa" -> stringResource(R.string.shader_cat_upscale_aa)
    "analog_fx" -> stringResource(R.string.shader_cat_analog_fx)
    "custom" -> stringResource(R.string.shader_cat_custom)
    else -> cat
}

@Composable
private fun shaderCategoryIcon(cat: String) = when (cat) {
    "featured" -> Icons.Filled.Star
    "handheld" -> Icons.Filled.Gamepad
    "crt" -> Icons.Filled.Tv
    "pixel" -> Icons.Filled.GridOn
    "upscale_aa" -> Icons.Filled.HighQuality
    "analog_fx" -> Icons.Filled.BlurOn
    "custom" -> Icons.Filled.Tune
    else -> Icons.Filled.AutoAwesome
}

@Composable
private fun buildShaderCategoryDropdownOptions(
    presets: List<String>,
    catalogMeta: Map<String, Pair<String, Boolean>>,
): List<StormDropdownOption<String>> = SHADER_CATEGORIES.map { cat ->
    val count = if (presets.isEmpty()) null else filterShaderPresets(presets, "", cat, catalogMeta).size
    StormDropdownOption(
        value = cat,
        label = shaderCategoryLabel(cat),
        vectorIcon = shaderCategoryIcon(cat),
        count = count,
    )
}

private fun filterShaderPresets(
    presets: List<String>,
    searchQuery: String,
    selectedCategory: String,
    catalogMeta: Map<String, Pair<String, Boolean>>,
): List<String> {
    val q = searchQuery.trim().lowercase(Locale.ROOT)
    return presets.filter { path ->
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

private fun buildSaturnPreviewBitmap(w: Int = 320, h: Int = 180): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    // Night sky gradient bands (shows banding vs dither/blend & scanlines)
    for (y in 0 until h) {
        val t = y.toFloat() / h
        if (y < h * 58 / 100) {
            val r = (10 + (t * 36f)).toInt().coerceIn(0, 255)
            val g = (14 + (t * 48f)).toInt().coerceIn(0, 255)
            val b = (42 + (t * 95f)).toInt().coerceIn(0, 255)
            p.color = android.graphics.Color.rgb(r, g, b)
            c.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), p)
        } else {
            // VDP2 perspective checkered floor
            val fy = (y - h * 58 / 100).toFloat() / (h * 42 / 100).coerceAtLeast(1)
            for (x in 0 until w step 4) {
                val u = (x - w / 2f) / (0.28f + fy * 1.6f)
                val v = 6.0f / (fy + 0.14f)
                val checker = ((kotlin.math.floor(u / 18f).toInt() + kotlin.math.floor(v).toInt()) and 1) == 0
                p.color = if (checker) android.graphics.Color.rgb(24, 152, 224) else android.graphics.Color.rgb(12, 34, 78)
                c.drawRect(x.toFloat(), y.toFloat(), (x + 4).toFloat(), (y + 1).toFloat(), p)
            }
        }
    }
    // Crisp Saturn planet + diagonal ring
    p.style = AndroidPaint.Style.FILL
    p.color = android.graphics.Color.rgb(0, 229, 255)
    c.drawCircle(w * 0.68f, h * 0.34f, 26f, p)
    p.color = android.graphics.Color.rgb(18, 60, 128)
    c.drawCircle(w * 0.66f, h * 0.32f, 21f, p)
    p.style = AndroidPaint.Style.STROKE
    p.strokeWidth = 3.5f
    p.color = android.graphics.Color.rgb(255, 210, 63)
    c.save()
    c.rotate(-18f, w * 0.68f, h * 0.34f)
    c.drawOval(AndroidRectF(w * 0.68f - 44f, h * 0.34f - 10f, w * 0.68f + 44f, h * 0.34f + 10f), p)
    c.restore()

    // Pixel sprite block + checkerboard dither patch (for Saturn transparency/dither testing)
    p.style = AndroidPaint.Style.FILL
    val sx = 34
    val sy = 56
    for (py in 0 until 32 step 2) {
        for (px in 0 until 32 step 2) {
            if (((px + py) / 2) % 2 == 0) {
                p.color = android.graphics.Color.rgb(255, 64, 129)
                c.drawRect((sx + px).toFloat(), (sy + py).toFloat(), (sx + px + 2).toFloat(), (sy + py + 2).toFloat(), p)
            }
        }
    }
    // Crisp pixel HUD text
    p.isAntiAlias = false
    p.color = android.graphics.Color.WHITE
    p.textSize = 15f
    p.typeface = android.graphics.Typeface.MONOSPACE
    c.drawText("SATURN 32-BIT", 14f, 24f, p)
    p.color = android.graphics.Color.rgb(0, 255, 170)
    p.textSize = 12f
    c.drawText("60 FPS  VDP1+VDP2", 14f, 40f, p)
    return bmp
}

private fun simulateShaderPreviewBitmap(
    src: Bitmap,
    presetPath: String?,
    filterMode: String,
    scaleMode: String,
): Bitmap {
    val w = src.width
    val h = src.height
    val key = presetPath.orEmpty().lowercase(Locale.ROOT)
    val isNone = key.isBlank() || key == "none"

    val inPx = IntArray(w * h)
    src.getPixels(inPx, 0, w, 0, 0, w, h)
    val outPx = IntArray(w * h)

    val isCrt = !isNone && (key.contains("crt") || key.contains("scanline") || key.contains("geom") ||
        key.contains("lottes") || key.contains("easymode") || key.contains("aperture") || key.contains("hyllian") ||
        key.contains("fakelottes") || key.contains("caligari") || key.contains("mattias") || key.contains("consumer"))
    val isLcd = !isNone && (key.contains("lcd") || key.contains("dot") || key.contains("handheld") ||
        key.contains("dmg") || key.contains("olive") || key.contains("3ds"))
    val isOlive = !isNone && (key.contains("dmg") || key.contains("olive"))
    val isSubpixel = !isNone && (key.contains("subpixel") || key.contains("rgb") || key.contains("lcd-grid") || key.contains("lcd3x"))
    val isSmooth = !isNone && (key.contains("xbr") || key.contains("hq") || key.contains("sabr") ||
        key.contains("scalefx") || key.contains("scale2x") || key.contains("omniscale") ||
        key.contains("smaa") || key.contains("fxaa") || (key.contains("bilinear") && !key.contains("sharp")))
    val isPixellate = !isNone && (key.contains("pixellate") || key.contains("nearest") || key.contains("sharp-bilinear"))
    val isSharpFsr = !isNone && (key.contains("fsr") || key.contains("rcas") || key.contains("sharp") ||
        key.contains("cas") || key.contains("bicubic") || key.contains("lanczos"))
    val isNtsc = !isNone && (key.contains("ntsc") || key.contains("vhs") || key.contains("composite") || key.contains("analog"))
    val isDither = !isNone && key.contains("dither")
    val isVibrant = !isNone && (key.contains("vibrant") || key.contains("hd") || key.contains("ags101") || key.contains("gbc-color"))
    val isGray = !isNone && (key.contains("gray") || key.contains("pocket") || key.contains("mono"))

    val scaleBoost = when (scaleMode) {
        "2x" -> 1.05f
        "3x", "4x", "5x" -> 1.12f
        else -> 1.0f
    }

    for (y in 0 until h) {
        val ny = (y.toFloat() / h) * 2f - 1f
        for (x in 0 until w) {
            val nx = (x.toFloat() / w) * 2f - 1f
            var sx = x
            var sy = y

            if (isCrt) {
                val r2 = nx * nx + ny * ny
                val k = 0.08f
                val cx = (nx * (1f + k * r2) * 0.5f + 0.5f) * w
                val cy = (ny * (1f + k * r2) * 0.5f + 0.5f) * h
                if (cx < 0f || cx >= w - 1 || cy < 0f || cy >= h - 1) {
                    outPx[y * w + x] = android.graphics.Color.BLACK
                    continue
                }
                sx = cx.toInt().coerceIn(0, w - 1)
                sy = cy.toInt().coerceIn(0, h - 1)
            }

            val c = inPx[sy * w + sx]
            var r = ((c shr 16) and 0xFF).toFloat()
            var g = ((c shr 8) and 0xFF).toFloat()
            var b = (c and 0xFF).toFloat()

            if (isSmooth || filterMode == "linear") {
                val cL = inPx[sy * w + (sx - 1).coerceAtLeast(0)]
                val cR = inPx[sy * w + (sx + 1).coerceAtMost(w - 1)]
                val cU = inPx[(sy - 1).coerceAtLeast(0) * w + sx]
                val cD = inPx[(sy + 1).coerceAtMost(h - 1) * w + sx]
                val wAvg = if (isSmooth) 0.42f else 0.20f
                val avgR = (((cL shr 16) and 0xFF) + ((cR shr 16) and 0xFF) + ((cU shr 16) and 0xFF) + ((cD shr 16) and 0xFF)) * 0.25f
                val avgG = (((cL shr 8) and 0xFF) + ((cR shr 8) and 0xFF) + ((cU shr 8) and 0xFF) + ((cD shr 8) and 0xFF)) * 0.25f
                val avgB = ((cL and 0xFF) + (cR and 0xFF) + (cU and 0xFF) + (cD and 0xFF)) * 0.25f
                r = r * (1f - wAvg) + avgR * wAvg
                g = g * (1f - wAvg) + avgG * wAvg
                b = b * (1f - wAvg) + avgB * wAvg
            }

            if (isDither) {
                val cR = inPx[sy * w + (sx + 1).coerceAtMost(w - 1)]
                r = (r + ((cR shr 16) and 0xFF)) * 0.5f
                g = (g + ((cR shr 8) and 0xFF)) * 0.5f
                b = (b + (cR and 0xFF)) * 0.5f
            }

            if (isSharpFsr) {
                val cL = inPx[sy * w + (sx - 1).coerceAtLeast(0)]
                val cR = inPx[sy * w + (sx + 1).coerceAtMost(w - 1)]
                val cU = inPx[(sy - 1).coerceAtLeast(0) * w + sx]
                val cD = inPx[(sy + 1).coerceAtMost(h - 1) * w + sx]
                val sharp = 0.62f * scaleBoost
                val avgR = (((cL shr 16) and 0xFF) + ((cR shr 16) and 0xFF) + ((cU shr 16) and 0xFF) + ((cD shr 16) and 0xFF)) * 0.25f
                val avgG = (((cL shr 8) and 0xFF) + ((cR shr 8) and 0xFF) + ((cU shr 8) and 0xFF) + ((cD shr 8) and 0xFF)) * 0.25f
                val avgB = ((cL and 0xFF) + (cR and 0xFF) + (cU and 0xFF) + (cD and 0xFF)) * 0.25f
                r = r + (r - avgR) * sharp
                g = g + (g - avgG) * sharp
                b = b + (b - avgB) * sharp
            }

            if (isNtsc) {
                val shift = if (y % 2 == 0) 2 else -2
                val cBleedR = inPx[sy * w + (sx + shift).coerceIn(0, w - 1)]
                val cBleedB = inPx[sy * w + (sx - shift).coerceIn(0, w - 1)]
                r = r * 0.65f + ((cBleedR shr 16) and 0xFF) * 0.35f
                b = b * 0.65f + (cBleedB and 0xFF) * 0.35f
                if (y % 2 == 1) {
                    r *= 0.88f; g *= 0.88f; b *= 0.88f
                }
            }

            if (isCrt) {
                val scan = if (y % 2 == 0) 1.08f else 0.56f
                val triad = when (x % 3) {
                    0 -> floatArrayOf(1.12f, 0.86f, 0.86f)
                    1 -> floatArrayOf(0.86f, 1.12f, 0.86f)
                    else -> floatArrayOf(0.86f, 0.86f, 1.12f)
                }
                val vig = (1f - 0.16f * (nx * nx + ny * ny)).coerceIn(0.4f, 1f)
                r *= scan * triad[0] * vig
                g *= scan * triad[1] * vig
                b *= scan * triad[2] * vig
            }

            if (isLcd) {
                val grid = if (x % 3 == 0 || y % 3 == 0) 0.72f else 1.06f
                r *= grid; g *= grid; b *= grid
                if (isSubpixel) {
                    when (x % 3) {
                        0 -> { r *= 1.14f; g *= 0.9f; b *= 0.9f }
                        1 -> { r *= 0.9f; g *= 1.14f; b *= 0.9f }
                        else -> { r *= 0.9f; g *= 0.9f; b *= 1.14f }
                    }
                }
                if (isOlive) {
                    val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                    r = 42f + lum * 130f
                    g = 68f + lum * 155f
                    b = 18f + lum * 48f
                }
            }

            if (isPixellate && x % 4 == 0 && y % 4 == 0) {
                r *= 1.04f; g *= 1.04f; b *= 1.04f
            }

            if (isVibrant) {
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                r = lum + (r - lum) * 1.35f
                g = lum + (g - lum) * 1.35f
                b = lum + (b - lum) * 1.35f
            }

            if (isGray) {
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                r = lum; g = lum; b = lum
            }

            outPx[y * w + x] = (0xFF shl 24) or
                (r.toInt().coerceIn(0, 255) shl 16) or
                (g.toInt().coerceIn(0, 255) shl 8) or
                b.toInt().coerceIn(0, 255)
        }
    }

    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(outPx, 0, w, 0, 0, w, h)
    return out
}

@Composable
private fun ShaderLiveBeforeAfterPreview(
    presetPath: String?,
    filterMode: String,
    scaleMode: String,
) {
    val colors = LocalWatermelonColors.current
    var baseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var previewMode by remember { mutableIntStateOf(0) } // 0=Split, 1=After, 2=Before
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }

    LaunchedEffect(Unit) {
        baseBitmap = withContext(Dispatchers.IO) {
            runCatching { SaturnEmulator.consumeLatestScreenshotBitmap() }
                .getOrNull()
                ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                ?: buildSaturnPreviewBitmap(320, 180)
        }
    }

    LaunchedEffect(baseBitmap, presetPath, filterMode, scaleMode) {
        val src = baseBitmap ?: return@LaunchedEffect
        processedBitmap = withContext(Dispatchers.Default) {
            simulateShaderPreviewBitmap(src, presetPath, filterMode, scaleMode)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface2)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.shader_preview_preview),
                color = colors.text2,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val tabs = listOf(
                    0 to stringResource(R.string.shader_preview_split),
                    1 to stringResource(R.string.shader_preview_after),
                    2 to stringResource(R.string.shader_preview_before),
                )
                tabs.forEach { (idx, label) ->
                    val active = previewMode == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) colors.green.copy(alpha = 0.2f) else colors.bg)
                            .border(1.dp, if (active) colors.green else colors.line, RoundedCornerShape(8.dp))
                            .clickable { previewMode = idx }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = label,
                            color = if (active) colors.green else colors.text2,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                .onSizeChanged { boxSize = it }
                .pointerInput(previewMode) {
                    if (previewMode == 0) {
                        detectTapGestures { pos ->
                            if (boxSize.width > 0) {
                                splitFraction = (pos.x / boxSize.width.toFloat()).coerceIn(0.02f, 0.98f)
                            }
                        }
                    }
                }
                .pointerInput(previewMode) {
                    if (previewMode == 0) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            if (boxSize.width > 0) {
                                splitFraction = (change.position.x / boxSize.width.toFloat()).coerceIn(0.02f, 0.98f)
                            }
                        }
                    }
                },
        ) {
            val baseImg = remember(baseBitmap) { baseBitmap?.asImageBitmap() }
            val procImg = remember(processedBitmap) { processedBitmap?.asImageBitmap() }
            val fq = if (filterMode == "linear") FilterQuality.Low else FilterQuality.None

            if (baseImg != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dstSz = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
                    when (previewMode) {
                        2 -> drawImage(baseImg, dstSize = dstSz, filterQuality = FilterQuality.None)
                        1 -> drawImage(procImg ?: baseImg, dstSize = dstSz, filterQuality = fq)
                        else -> {
                            val splitPx = (size.width * splitFraction).roundToInt().coerceIn(1, dstSz.width)
                            val srcW = baseImg.width
                            val srcH = baseImg.height
                            val splitSrcX = (srcW * splitFraction).roundToInt().coerceIn(1, srcW)

                            // Left: Original
                            drawImage(
                                image = baseImg,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(splitSrcX, srcH),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(splitPx, dstSz.height),
                                filterQuality = FilterQuality.None,
                            )
                            // Right: Processed shader preview
                            val rightSrcW = (srcW - splitSrcX).coerceAtLeast(1)
                            val rightDstW = (dstSz.width - splitPx).coerceAtLeast(1)
                            drawImage(
                                image = procImg ?: baseImg,
                                srcOffset = IntOffset(splitSrcX.coerceAtMost(srcW - 1), 0),
                                srcSize = IntSize(rightSrcW, srcH),
                                dstOffset = IntOffset(splitPx, 0),
                                dstSize = IntSize(rightDstW, dstSz.height),
                                filterQuality = fq,
                            )
                            // Divider line
                            val xPos = size.width * splitFraction
                            drawLine(
                                color = colors.green,
                                start = Offset(xPos, 0f),
                                end = Offset(xPos, size.height),
                                strokeWidth = 3f,
                            )
                        }
                    }
                }
            }

            if (previewMode == 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(stringResource(R.string.shader_preview_original), color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(stringResource(R.string.shader_preview_preview), color = colors.green, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
                val offsetX = ((boxSize.width * splitFraction).roundToInt() - 12).coerceIn(0, (boxSize.width - 24).coerceAtLeast(0))
                Box(
                    modifier = Modifier
                        .offset { IntOffset(offsetX, (boxSize.height / 2 - 12).coerceAtLeast(0)) }
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(colors.green)
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("<>", color = Color.Black, fontSize = 8.5.sp, fontWeight = FontWeight.Black)
                }
            }
        }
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

    val catalogMeta = rememberShaderCatalogMeta(presets)
    val categories = SHADER_CATEGORIES

    val filteredPresets = remember(presets, searchQuery, selectedCategory, catalogMeta) {
        filterShaderPresets(presets, searchQuery, selectedCategory, catalogMeta)
    }

    fun commitAndApply(
        preset: String? = selectedPreset,
        filter: String = shaderFilter,
        scale: String = shaderScale,
    ) {
        val value = preset.orEmpty()
        prefs.edit()
            .putString("saturn_shader_preset", value)
            .putString("saturn_shader_filter", filter)
            .putString("saturn_shader_scale", scale)
            .apply()
        RetroArchShaderDialogs.applyConfiguredShaderToNative(context, value, filter, scale)
        onDismiss()
    }

    if (showManualDialog) {
        ManualTextDialogContent(
            title = stringResource(R.string.video_retroarch_shader_preset_title),
            initialText = selectedPreset,
            onConfirm = { entered ->
                selectedPreset = entered.orEmpty()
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
        fullScreen = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShaderLiveBeforeAfterPreview(
                presetPath = selectedPreset,
                filterMode = shaderFilter,
                scaleMode = shaderScale,
            )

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
                                        selectedPreset = ""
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

            // Pass #0 Filter, Scale & Parameters (Dropdown Selectors, Zero Horizontal Scroll Strips)
            val filterOptions = listOf(
                StormDropdownOption("default", "${stringResource(R.string.retroarch_shader_filter_title)}: ${stringResource(R.string.retroarch_shader_filter_default)}"),
                StormDropdownOption("nearest", "${stringResource(R.string.retroarch_shader_filter_title)}: ${stringResource(R.string.retroarch_shader_filter_nearest)}"),
                StormDropdownOption("linear", "${stringResource(R.string.retroarch_shader_filter_title)}: ${stringResource(R.string.retroarch_shader_filter_linear)}"),
            )
            val scaleOptions = listOf(
                StormDropdownOption("default", "${stringResource(R.string.retroarch_shader_scale_title)}: ${stringResource(R.string.retroarch_shader_scale_default)}"),
                StormDropdownOption("1x", "${stringResource(R.string.retroarch_shader_scale_title)}: 1x"),
                StormDropdownOption("2x", "${stringResource(R.string.retroarch_shader_scale_title)}: 2x"),
                StormDropdownOption("3x", "${stringResource(R.string.retroarch_shader_scale_title)}: 3x"),
                StormDropdownOption("4x", "${stringResource(R.string.retroarch_shader_scale_title)}: 4x"),
                StormDropdownOption("5x", "${stringResource(R.string.retroarch_shader_scale_title)}: 5x"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StormPlatformDropdown(
                    selectedValue = shaderFilter,
                    options = filterOptions,
                    onSelected = { shaderFilter = it },
                    isActive = shaderFilter != "default",
                    modifier = Modifier.weight(1f),
                )
                StormPlatformDropdown(
                    selectedValue = shaderScale,
                    options = scaleOptions,
                    onSelected = { shaderScale = it },
                    isActive = shaderScale != "default",
                    modifier = Modifier.weight(1f),
                )
                if (selectedPreset.isNotBlank() && selectedPreset != "none") {
                    Row(
                        modifier = Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface2)
                            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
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
                                    },
                                )
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = colors.text, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.retroarch_shader_params_btn),
                            color = colors.text,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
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

            // Category filter dropdown (Zero Horizontal Scroll Strips)
            if (categories.size > 1) {
                StormPlatformDropdown(
                    selectedValue = selectedCategory,
                    options = buildShaderCategoryDropdownOptions(presets, catalogMeta),
                    onSelected = { selectedCategory = it },
                    isActive = selectedCategory != "ALL",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Preset list (always includes None/Off at top; strictly single-row selection by unique key)
            val resolvedSelectedKey = remember(selectedPreset, filteredPresets) {
                RetroArchShaderDialogs.resolveSelectedRowKey(
                    selection = selectedPreset,
                    candidatePaths = filteredPresets,
                    allowUseGlobal = false,
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                item(key = "preset_none") {
                    ShaderPresetRow(
                        label = stringResource(R.string.saturn_shader_none),
                        selected = resolvedSelectedKey == "preset_none",
                        onClick = { selectedPreset = "" },
                    )
                }

                items(filteredPresets, key = { it }) { relPath ->
                    ShaderPresetRow(
                        label = relPath,
                        selected = resolvedSelectedKey == relPath,
                        onClick = { selectedPreset = relPath },
                    )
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
                        .clickable { onDismiss() }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.text2,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.green)
                        .clickable { commitAndApply(selectedPreset, shaderFilter, shaderScale) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.slow_motion_apply),
                        color = colors.bg,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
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
    val prefs = remember { androidx.preference.PreferenceManager.getDefaultSharedPreferences(context) }
    var shaderFilter by remember { mutableStateOf(prefs.getString("saturn_shader_filter", "default") ?: "default") }
    var shaderScale by remember { mutableStateOf(prefs.getString("saturn_shader_scale", "default") ?: "default") }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "saturn_shader_filter" -> shaderFilter = sp.getString("saturn_shader_filter", "default") ?: "default"
                "saturn_shader_scale" -> shaderScale = sp.getString("saturn_shader_scale", "default") ?: "default"
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var presets by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var pendingSelection by remember { mutableStateOf(currentSelection) }
    var showManualDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        presets = withContext(Dispatchers.IO) {
            RetroArchShaderDialogs.listInstalledPresetRelativePaths(context)
        }
    }

    if (showManualDialog) {
        ManualTextDialogContent(
            title = stringResource(R.string.video_retroarch_shader_preset_title),
            initialText = pendingSelection.orEmpty(),
            onConfirm = { entered ->
                pendingSelection = entered
                showManualDialog = false
            },
            onDismiss = { showManualDialog = false },
        )
        return
    }

    val catalogMeta = rememberShaderCatalogMeta(presets)
    val filtered = remember(presets, searchQuery, selectedCategory, catalogMeta) {
        filterShaderPresets(presets, searchQuery, selectedCategory, catalogMeta)
    }

    SettingsDialogScaffold(
        title = stringResource(R.string.video_retroarch_shader_preset_title),
        icon = Icons.Filled.AutoAwesome,
        onDismiss = onDismiss,
        fullScreen = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShaderLiveBeforeAfterPreview(
                presetPath = pendingSelection,
                filterMode = shaderFilter,
                scaleMode = shaderScale,
            )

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

            StormPlatformDropdown(
                selectedValue = selectedCategory,
                options = buildShaderCategoryDropdownOptions(presets, catalogMeta),
                onSelected = { selectedCategory = it },
                isActive = selectedCategory != "ALL",
                modifier = Modifier.fillMaxWidth(),
            )

            val resolvedSelectedKey = remember(pendingSelection, filtered, allowUseGlobal) {
                RetroArchShaderDialogs.resolveSelectedRowKey(
                    selection = pendingSelection,
                    candidatePaths = filtered,
                    allowUseGlobal = allowUseGlobal,
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                if (allowUseGlobal) {
                    item(key = "use_global") {
                        ShaderPresetRow(
                            label = stringResource(R.string.use_global_preference),
                            selected = resolvedSelectedKey == "use_global",
                            onClick = { pendingSelection = null },
                        )
                    }
                } else {
                    item(key = "preset_none") {
                        ShaderPresetRow(
                            label = stringResource(R.string.saturn_shader_none),
                            selected = resolvedSelectedKey == "preset_none",
                            onClick = { pendingSelection = null },
                        )
                    }
                }
                items(filtered, key = { it }) { rel ->
                    ShaderPresetRow(
                        label = rel,
                        selected = resolvedSelectedKey == rel,
                        onClick = { pendingSelection = rel },
                    )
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
                        .clickable { onDismiss() }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = colors.text2,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.green)
                        .clickable { onSelect(pendingSelection) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.slow_motion_apply),
                        color = colors.bg,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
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
