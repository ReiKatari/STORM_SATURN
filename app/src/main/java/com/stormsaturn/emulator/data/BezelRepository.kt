package com.stormsaturn.emulator.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.roundToInt

data class ImageBezelDef(
    val id: String,
    val platform: String = "saturn",
    val system: String,
    val variantStyle: String,
    val title: String,
    val assetFile: String,
    val portraitAssetFile: String = "",
    val cutLeft: Int,
    val cutTop: Int,
    val cutRight: Int,
    val cutBottom: Int,
    val canvasW: Int,
    val canvasH: Int,
    val accentHex: String = "#38BDF8",
    val portraitCutLeft: Int = 0,
    val portraitCutTop: Int = 0,
    val portraitCutRight: Int = 0,
    val portraitCutBottom: Int = 0,
    val portraitCanvasW: Int = 1080,
    val portraitCanvasH: Int = 2400,
    val isCustom: Boolean = false,
) {
    val storageId: String
        get() = if (isCustom) "custom_bezel:$id" else id

    val cacheKey: String
        get() = if (isCustom) "custom_bezel:$id" else "bezel:$id"
}

private data class CustomBezelSidecar(
    val id: String,
    val title: String,
    val imageFile: String,
    val cutLeft: Int,
    val cutTop: Int,
    val cutRight: Int,
    val cutBottom: Int,
    val canvasW: Int,
    val canvasH: Int,
    val imageLastModified: Long = 0L,
)

object BezelRepository {
    const val PREF_IMAGE_BEZEL_ENABLED = "image_bezel_enabled"
    const val PREF_IMAGE_BEZEL_ID = "image_bezel_id"
    const val PREF_IMAGE_BEZEL_OPACITY = "image_bezel_opacity"
    const val BEZEL_ID_AUTO = "auto"
    const val BEZEL_ID_NONE = "none"

    private const val CATALOG_ASSET_PATH = "bezels/bezels_catalog.json"
    private const val MANIFEST_ASSET_PATH = "bezels/bezel_manifest.json"

    private val LEGACY_BEZEL_STYLE_MAP = mapOf(
        "side_saturn_jp_hw" to "hardware_art",
        "side_saturn_skeleton" to "classic_cartridge",
        "bp_saturn_classic" to "retro_magazine",
        "duimon_saturn_gray" to "super_border",
        "duimon_saturn_white" to "hardware_art",
        "duimon_saturn_gold" to "retro_magazine",
        "side_stv_titan" to "hardware_art",
        "duimon_stv_arcade" to "cyber_arcade",
        "duimon_pvm20" to "museum_dark",
        "univ_storm_carbon" to "super_border",
    )

    @Volatile
    private var catalogCache: List<ImageBezelDef>? = null

    private val bitmapCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    private val thumbCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    fun getCustomBezelsDir(context: Context): File =
        File(context.filesDir, "custom_bezels").apply { mkdirs() }

    fun platformKey(system: SaturnConsoleSystem): String = when (system) {
        SaturnConsoleSystem.V_SATURN -> "v_saturn"
        SaturnConsoleSystem.HI_SATURN -> "hi_saturn"
        SaturnConsoleSystem.SEGA_STV -> "stv"
        else -> "saturn"
    }

    fun systemCode(system: SaturnConsoleSystem): String = when (system) {
        SaturnConsoleSystem.V_SATURN -> "V_SATURN"
        SaturnConsoleSystem.HI_SATURN -> "HI_SATURN"
        SaturnConsoleSystem.SEGA_STV -> "STV"
        else -> "SATURN"
    }

    fun defaultBezelIdForSystem(system: SaturnConsoleSystem): String =
        "${platformKey(system)}__hardware_art"

    fun localizedStyleTitle(context: Context, style: String): String = when (style.lowercase()) {
        "hardware_art" -> context.getString(R.string.saturn_bezel_style_hardware_art)
        "classic_cartridge" -> context.getString(R.string.saturn_bezel_style_classic_cartridge)
        "super_border" -> context.getString(R.string.saturn_bezel_style_super_border)
        "cyber_arcade" -> context.getString(R.string.saturn_bezel_style_cyber_arcade)
        "museum_dark" -> context.getString(R.string.saturn_bezel_style_museum_dark)
        "retro_magazine" -> context.getString(R.string.saturn_bezel_style_retro_magazine)
        else -> style.replace('_', ' ').trim()
    }

    fun platformDisplayTitle(systemCodeOrPlatform: String): String = when (systemCodeOrPlatform.uppercase()) {
        "V_SATURN" -> "Victor V-Saturn"
        "HI_SATURN" -> "Hitachi Hi-Saturn"
        "STV" -> "Sega ST-V"
        else -> "Sega Saturn"
    }

    fun localizedTitle(context: Context, def: ImageBezelDef): String {
        if (def.isCustom) return def.title
        val platTitle = platformDisplayTitle(def.system)
        val styleTitle = localizedStyleTitle(context, def.variantStyle)
        return "$platTitle - $styleTitle"
    }

    fun resolveLocalizedTitle(
        context: Context,
        rawId: String?,
        systemHint: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): String {
        val cleaned = rawId?.trim().orEmpty()
        if (cleaned.isEmpty() || cleaned.equals(BEZEL_ID_NONE, ignoreCase = true)) {
            return context.getString(R.string.saturn_image_bezel_none)
        }
        if (cleaned.equals(BEZEL_ID_AUTO, ignoreCase = true)) {
            return context.getString(R.string.saturn_image_bezel_auto)
        }
        findByIdOrKey(context, cleaned, systemHint)?.let { def ->
            return localizedTitle(context, def)
        }
        return context.getString(R.string.saturn_image_bezel_auto)
    }

    private fun loadManifestOverrides(context: Context): Map<String, JSONObject> {
        return runCatching {
            val raw = context.assets.open(MANIFEST_ASSET_PATH).bufferedReader().use { it.readText() }
            val root = JSONObject(raw)
            val arr = root.optJSONArray("bezels") ?: return@runCatching emptyMap()
            val map = LinkedHashMap<String, JSONObject>(arr.length() * 2)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isNotEmpty()) map[id.lowercase()] = obj
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun loadCatalog(context: Context): List<ImageBezelDef> {
        catalogCache?.let { return it }
        val manifestMap = loadManifestOverrides(context)
        val parsed = runCatching {
            val raw = context.assets.open(CATALOG_ASSET_PATH).bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val variantStyle = obj.optString("variantStyle", "hardware_art")
                    val mObj = manifestMap[id.lowercase()] ?: manifestMap[variantStyle.lowercase()]
                    val canvasW = mObj?.optInt("width", obj.optInt("canvasW", 1600)) ?: obj.optInt("canvasW", 1600)
                    val canvasH = mObj?.optInt("height", obj.optInt("canvasH", 900)) ?: obj.optInt("canvasH", 900)
                    val pCanvasW = mObj?.optInt("portraitWidth", obj.optInt("portraitCanvasW", 720)) ?: obj.optInt("portraitCanvasW", 720)
                    val pCanvasH = mObj?.optInt("portraitHeight", obj.optInt("portraitCanvasH", 1600)) ?: obj.optInt("portraitCanvasH", 1600)

                    fun manifestCut(normKey: String, pxKey: String, size: Int, fallback: Int): Int {
                        if (mObj != null) {
                            if (mObj.has(normKey)) return (mObj.optDouble(normKey) * size).roundToInt()
                            if (mObj.has(pxKey)) return mObj.optInt(pxKey, fallback)
                        }
                        return obj.optInt(pxKey, fallback)
                    }

                    add(
                        ImageBezelDef(
                            id = id,
                            platform = obj.optString("platform", obj.optString("system", "saturn")).lowercase(),
                            system = obj.optString("system", "SATURN"),
                            variantStyle = variantStyle,
                            title = obj.optString("title", id),
                            assetFile = obj.optString("assetFile"),
                            portraitAssetFile = obj.optString("portraitAssetFile", ""),
                            portraitCutLeft = manifestCut("portraitCutoutLeft", "portraitCutLeft", pCanvasW, obj.optInt("portraitCutLeft", 0)),
                            portraitCutTop = manifestCut("portraitCutoutTop", "portraitCutTop", pCanvasH, obj.optInt("portraitCutTop", 0)),
                            portraitCutRight = manifestCut("portraitCutoutRight", "portraitCutRight", pCanvasW, obj.optInt("portraitCutRight", 0)),
                            portraitCutBottom = manifestCut("portraitCutoutBottom", "portraitCutBottom", pCanvasH, obj.optInt("portraitCutBottom", 0)),
                            portraitCanvasW = pCanvasW,
                            portraitCanvasH = pCanvasH,
                            cutLeft = manifestCut("cutoutLeft", "cutLeft", canvasW, obj.optInt("cutLeft", 275)),
                            cutTop = manifestCut("cutoutTop", "cutTop", canvasH, obj.optInt("cutTop", 56)),
                            cutRight = manifestCut("cutoutRight", "cutRight", canvasW, obj.optInt("cutRight", 1325)),
                            cutBottom = manifestCut("cutoutBottom", "cutBottom", canvasH, obj.optInt("cutBottom", 844)),
                            canvasW = canvasW,
                            canvasH = canvasH,
                            accentHex = obj.optString("accentHex", "#38BDF8"),
                            isCustom = false,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) {
            catalogCache = parsed
        }
        return parsed
    }

    fun listCustomBezels(context: Context): List<ImageBezelDef> {
        val dir = getCustomBezelsDir(context)
        val allFiles = dir.listFiles()?.filter { it.isFile }.orEmpty()
        if (allFiles.isEmpty()) return emptyList()

        val result = mutableListOf<ImageBezelDef>()
        val claimedImages = HashSet<String>()

        allFiles.filter { it.extension.equals("cfg", ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
            .forEach { cfgFile ->
                resolveCfgBezel(dir, cfgFile)?.let { resolved ->
                    claimedImages.add(File(resolved.assetFile).name.lowercase())
                    result.add(resolved)
                }
            }

        allFiles.filter {
            it.extension.lowercase() in setOf("png", "webp", "jpg", "jpeg") &&
                !claimedImages.contains(it.name.lowercase())
        }
            .sortedBy { it.name.lowercase() }
            .forEach { imgFile ->
                buildCustomBezelFromImage(dir, imgFile, idOverride = imgFile.nameWithoutExtension, titleOverride = null)?.let {
                    result.add(it)
                }
            }

        return result
    }

    fun listAllBezels(context: Context, system: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN): List<ImageBezelDef> {
        val catalog = loadCatalog(context)
        val sysCode = systemCode(system)
        val systemSpecific = catalog.filter { it.system.equals(sysCode, ignoreCase = true) }
        val otherSystems = catalog.filter {
            !it.system.equals(sysCode, ignoreCase = true) && !it.system.equals("ALL", ignoreCase = true)
        }
        val universal = catalog.filter { it.system.equals("ALL", ignoreCase = true) }
        val custom = listCustomBezels(context)
        return systemSpecific + otherSystems + universal + custom
    }

    fun findByIdOrKey(
        context: Context,
        rawId: String?,
        systemHint: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
    ): ImageBezelDef? {
        val cleaned = rawId?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (cleaned.equals(BEZEL_ID_NONE, ignoreCase = true) || cleaned.equals(BEZEL_ID_AUTO, ignoreCase = true)) {
            return null
        }
        return if (cleaned.startsWith("custom_bezel:", ignoreCase = true)) {
            val id = cleaned.substringAfter(':')
            listCustomBezels(context).firstOrNull { it.id.equals(id, ignoreCase = true) }
        } else {
            val id = cleaned.removePrefix("bezel:")
            val catalog = loadCatalog(context)
            val pKey = platformKey(systemHint)
            val mappedStyle = LEGACY_BEZEL_STYLE_MAP[id.lowercase()] ?: id
            catalog.firstOrNull { it.id.equals(id, ignoreCase = true) }
                ?: catalog.firstOrNull { it.id.equals("${pKey}__${mappedStyle}", ignoreCase = true) }
                ?: catalog.firstOrNull { it.variantStyle.equals(mappedStyle, ignoreCase = true) && it.platform.equals(pKey, ignoreCase = true) }
                ?: listCustomBezels(context).firstOrNull { it.id.equals(id, ignoreCase = true) }
        }
    }

    fun resolveActiveBezel(
        context: Context,
        system: SaturnConsoleSystem,
        selectedId: String?,
    ): ImageBezelDef? {
        val cleanId = selectedId?.trim().orEmpty()
        if (cleanId.equals(BEZEL_ID_NONE, ignoreCase = true)) {
            return null
        }
        if (cleanId.isNotEmpty() && !cleanId.equals(BEZEL_ID_AUTO, ignoreCase = true)) {
            findByIdOrKey(context, cleanId, system)?.let { return it }
        }
        val defaultId = defaultBezelIdForSystem(system)
        return findByIdOrKey(context, defaultId, system) ?: loadCatalog(context).firstOrNull()
    }


    private fun computeSampleSize(srcW: Int, srcH: Int, maxW: Int, maxH: Int): Int {
        var sample = 1
        while ((srcW / sample) > maxW || (srcH / sample) > maxH) {
            sample *= 2
        }
        return sample
    }

    private fun resolveTargetCap(context: Context, maxWidth: Int, maxHeight: Int): Pair<Int, Int> {
        val dm = context.resources.displayMetrics
        val capW = (if (maxWidth > 0) maxWidth else dm.widthPixels.coerceAtLeast(720)).coerceIn(256, 2400)
        val capH = (if (maxHeight > 0) maxHeight else dm.heightPixels.coerceAtLeast(720)).coerceIn(256, 2400)
        return capW to capH
    }

    fun loadBezelBitmapForOrientation(
        context: Context,
        keyOrStorageId: String,
        isPortrait: Boolean,
        maxWidth: Int = 0,
        maxHeight: Int = 0,
    ): Bitmap? {
        val (capW, capH) = resolveTargetCap(context, maxWidth, maxHeight)
        if (isPortrait) {
            val def = findByIdOrKey(context, keyOrStorageId)
            val pFile = def?.portraitAssetFile
            if (!pFile.isNullOrBlank()) {
                val ck = "port_${keyOrStorageId}@${capW}x${capH}"
                bitmapCache.get(ck)?.takeIf { !it.isRecycled }?.let { return it }
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                runCatching {
                    context.assets.open(pFile).use { BitmapFactory.decodeStream(it, null, boundsOpts) }
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
                        computeSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, capW, capH)
                    } else 1
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inMutable = false
                }
                val bmp = runCatching {
                    context.assets.open(pFile).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                }.getOrNull()
                if (bmp != null) {
                    bitmapCache.put(ck, bmp)
                    return bmp
                }
            }
        }
        return loadBezelBitmap(context, findByIdOrKey(context, keyOrStorageId), capW, capH)
    }

    fun loadBezelBitmap(
        context: Context,
        def: ImageBezelDef?,
        maxWidth: Int = 0,
        maxHeight: Int = 0,
    ): Bitmap? {
        if (def == null) return null
        val (capW, capH) = resolveTargetCap(context, maxWidth, maxHeight)
        val cacheKey = "${def.cacheKey}@${capW}x${capH}"
        bitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            if (def.isCustom) {
                FileInputStream(File(def.assetFile)).use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            } else {
                context.assets.open(def.assetFile).use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            }
        }
        val sample = if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
            computeSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, capW, capH)
        } else 1

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val bmp = runCatching {
            if (def.isCustom) {
                FileInputStream(File(def.assetFile)).use { BitmapFactory.decodeStream(it, null, opts) }
            } else {
                context.assets.open(def.assetFile).use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }.getOrNull() ?: return null
        bitmapCache.put(cacheKey, bmp)
        return bmp
    }

    fun loadBezelThumbnail(context: Context, def: ImageBezelDef?, maxWidth: Int = 360): Bitmap? {
        if (def == null) return null
        val tKey = "${def.cacheKey}@$maxWidth"
        thumbCache.get(tKey)?.takeIf { !it.isRecycled }?.let { return it }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            if (def.isCustom) {
                FileInputStream(File(def.assetFile)).use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            } else {
                context.assets.open(def.assetFile).use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            }
        }
        val srcW = boundsOpts.outWidth.coerceAtLeast(1)
        var sample = 1
        while (srcW / (sample * 2) >= maxWidth) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = runCatching {
            if (def.isCustom) {
                FileInputStream(File(def.assetFile)).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            } else {
                context.assets.open(def.assetFile).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            }
        }.getOrNull() ?: return null
        thumbCache.put(tKey, bmp)
        return bmp
    }

    suspend fun importCustomBezelUri(context: Context, uri: Uri): ImageBezelDef? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var rawName: String? = null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) rawName = cursor.getString(idx)
            }
        }
        val fileName = (rawName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "custom_bezel.png")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("png", "webp", "jpg", "jpeg", "cfg")) return@withContext null

        val dir = getCustomBezelsDir(context)
        val outFile = File(dir, fileName)
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { inp ->
                FileOutputStream(outFile).use { out -> inp.copyTo(out) }
                true
            } ?: false
        }.getOrDefault(false)
        if (!copied) return@withContext null

        val def = if (ext == "cfg") {
            resolveCfgBezel(dir, outFile, forceRescan = true)
        } else {
            buildCustomBezelFromImage(dir, outFile, idOverride = outFile.nameWithoutExtension, titleOverride = null, forceRescan = true)
        }
        if (def != null) {
            evictCache(def.cacheKey)
        }
        def
    }

    fun deleteCustomBezel(context: Context, def: ImageBezelDef): Boolean {
        if (!def.isCustom) return false
        val imgFile = File(def.assetFile)
        val dir = getCustomBezelsDir(context)
        val sidecar = File(dir, "${imgFile.name}.bezel.json")
        val cfg = File(dir, "${def.id}.cfg")
        evictCache(def.cacheKey)
        var deleted = imgFile.delete()
        if (sidecar.isFile) sidecar.delete()
        if (cfg.isFile) cfg.delete()
        return deleted
    }

    private fun evictCache(cacheKey: String) {
        bitmapCache.remove(cacheKey)
        thumbCache.remove("$cacheKey@360")
        thumbCache.remove("$cacheKey@320")
    }

    private fun resolveCfgBezel(
        dir: File,
        cfgFile: File,
        forceRescan: Boolean = false,
    ): ImageBezelDef? {
        val text = runCatching { cfgFile.readText() }.getOrNull() ?: return null
        val overlayMatch = Regex("""overlay0_overlay\s*=\s*"?([^"\r\n]+)"?""", RegexOption.IGNORE_CASE).find(text)
        val rawOverlayRef = overlayMatch?.groupValues?.getOrNull(1)?.trim()?.replace('\\', '/')
        val refName = rawOverlayRef?.substringAfterLast('/')?.trim()

        val candidates = buildList {
            if (!refName.isNullOrBlank()) {
                add(File(dir, refName))
                add(File(dir, refName.replace(Regex("[^A-Za-z0-9._-]"), "_")))
            }
            val stem = cfgFile.nameWithoutExtension
            add(File(dir, "$stem.png"))
            add(File(dir, "$stem.webp"))
            add(File(dir, "$stem.jpg"))
        }
        val imgFile = candidates.firstOrNull { it.isFile } ?: return null
        val prettyTitle = cfgFile.nameWithoutExtension.replace('_', ' ').replace('-', ' ').trim()
            .ifBlank { imgFile.nameWithoutExtension }

        val baseDef = buildCustomBezelFromImage(
            dir = dir,
            imgFile = imgFile,
            idOverride = cfgFile.nameWithoutExtension,
            titleOverride = prettyTitle,
            forceRescan = forceRescan,
        ) ?: return null

        val vpX = parseCfgFloat(text, "custom_viewport_x")
        val vpY = parseCfgFloat(text, "custom_viewport_y")
        val vpW = parseCfgFloat(text, "custom_viewport_width")
        val vpH = parseCfgFloat(text, "custom_viewport_height")
        if (vpX != null && vpY != null && vpW != null && vpH != null && vpW > 16f && vpH > 16f) {
            val l = vpX.roundToInt().coerceIn(0, baseDef.canvasW - 2)
            val t = vpY.roundToInt().coerceIn(0, baseDef.canvasH - 2)
            val r = (vpX + vpW).roundToInt().coerceIn(l + 1, baseDef.canvasW)
            val b = (vpY + vpH).roundToInt().coerceIn(t + 1, baseDef.canvasH)
            return baseDef.copy(cutLeft = l, cutTop = t, cutRight = r, cutBottom = b)
        }
        return baseDef
    }

    private fun parseCfgFloat(cfgText: String, key: String): Float? {
        val m = Regex("""$key\s*=\s*"?([0-9.+-]+)"?""", RegexOption.IGNORE_CASE).find(cfgText)
        return m?.groupValues?.getOrNull(1)?.toFloatOrNull()
    }

    private fun buildCustomBezelFromImage(
        dir: File,
        imgFile: File,
        idOverride: String,
        titleOverride: String?,
        forceRescan: Boolean = false,
    ): ImageBezelDef? {
        val sidecarFile = File(dir, "${imgFile.name}.bezel.json")
        val lastMod = imgFile.lastModified()
        if (!forceRescan && sidecarFile.isFile) {
            val cached = runCatching {
                val obj = JSONObject(sidecarFile.readText())
                CustomBezelSidecar(
                    id = obj.optString("id", idOverride),
                    title = obj.optString("title", imgFile.nameWithoutExtension),
                    imageFile = obj.optString("imageFile", imgFile.name),
                    cutLeft = obj.optInt("cutLeft", 170),
                    cutTop = obj.optInt("cutTop", 10),
                    cutRight = obj.optInt("cutRight", 1110),
                    cutBottom = obj.optInt("cutBottom", 710),
                    canvasW = obj.optInt("canvasW", 0),
                    canvasH = obj.optInt("canvasH", 0),
                    imageLastModified = obj.optLong("imageLastModified", 0L),
                )
            }.getOrNull()
            if (cached != null && cached.imageLastModified == lastMod && cached.canvasW > 0 && cached.canvasH > 0) {
                return ImageBezelDef(
                    id = idOverride,
                    system = "CUSTOM",
                    variantStyle = "custom",
                    title = titleOverride ?: cached.title,
                    assetFile = imgFile.absolutePath,
                    cutLeft = cached.cutLeft,
                    cutTop = cached.cutTop,
                    cutRight = cached.cutRight,
                    cutBottom = cached.cutBottom,
                    canvasW = cached.canvasW,
                    canvasH = cached.canvasH,
                    accentHex = "#38BDF8",
                    isCustom = true,
                )
            }
        }

        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bmp = runCatching {
            FileInputStream(imgFile).use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull() ?: return null

        val w = bmp.width.coerceAtLeast(16)
        val h = bmp.height.coerceAtLeast(16)
        val cutout = detectTransparentCutout(bmp)
        bmp.recycle()

        val title = titleOverride ?: imgFile.nameWithoutExtension.replace('_', ' ').replace('-', ' ').trim()
            .ifBlank { imgFile.name }

        runCatching {
            val obj = JSONObject().apply {
                put("id", idOverride)
                put("title", title)
                put("imageFile", imgFile.name)
                put("cutLeft", cutout[0])
                put("cutTop", cutout[1])
                put("cutRight", cutout[2])
                put("cutBottom", cutout[3])
                put("canvasW", w)
                put("canvasH", h)
                put("imageLastModified", lastMod)
            }
            sidecarFile.writeText(obj.toString())
        }

        return ImageBezelDef(
            id = idOverride,
            system = "CUSTOM",
            variantStyle = "custom",
            title = title,
            assetFile = imgFile.absolutePath,
            cutLeft = cutout[0],
            cutTop = cutout[1],
            cutRight = cutout[2],
            cutBottom = cutout[3],
            canvasW = w,
            canvasH = h,
            accentHex = "#38BDF8",
            isCustom = true,
        )
    }

    private fun detectTransparentCutout(bmp: Bitmap): IntArray {
        val w = bmp.width
        val h = bmp.height
        val row = IntArray(w)
        val col = IntArray(h)

        fun scanWithThreshold(alphaCutoff: Int): IntArray? {
            val midY = h / 2
            val midX = w / 2
            val centerAlpha = (bmp.getPixel(midX, midY) ushr 24) and 0xFF
            if (centerAlpha >= alphaCutoff) return null

            val sampleYs = listOf((h * 0.35f).toInt(), midY, (h * 0.65f).toInt()).map { it.coerceIn(0, h - 1) }
            val lefts = mutableListOf<Int>()
            val rights = mutableListOf<Int>()
            for (y in sampleYs) {
                bmp.getPixels(row, 0, w, 0, y, w, 1)
                if (((row[midX] ushr 24) and 0xFF) >= alphaCutoff) continue
                var lx = midX
                while (lx > 0 && ((row[lx - 1] ushr 24) and 0xFF) < alphaCutoff) lx--
                var rx = midX
                while (rx < w - 1 && ((row[rx + 1] ushr 24) and 0xFF) < alphaCutoff) rx++
                lefts.add(lx)
                rights.add(rx + 1)
            }

            val sampleXs = listOf((w * 0.35f).toInt(), midX, (w * 0.65f).toInt()).map { it.coerceIn(0, w - 1) }
            val tops = mutableListOf<Int>()
            val bottoms = mutableListOf<Int>()
            for (x in sampleXs) {
                bmp.getPixels(col, 0, 1, x, 0, 1, h)
                if (((col[midY] ushr 24) and 0xFF) >= alphaCutoff) continue
                var ty = midY
                while (ty > 0 && ((col[ty - 1] ushr 24) and 0xFF) < alphaCutoff) ty--
                var by = midY
                while (by < h - 1 && ((col[by + 1] ushr 24) and 0xFF) < alphaCutoff) by++
                tops.add(ty)
                bottoms.add(by + 1)
            }

            if (lefts.isEmpty() || tops.isEmpty()) return null
            val cl = lefts.sorted()[lefts.size / 2]
            val cr = rights.sorted()[rights.size / 2]
            val ct = tops.sorted()[tops.size / 2]
            val cb = bottoms.sorted()[bottoms.size / 2]
            if (cr - cl < (w * 0.20f) || cb - ct < (h * 0.20f)) return null
            return intArrayOf(cl, ct, cr, cb)
        }

        scanWithThreshold(40)?.let { return it }
        scanWithThreshold(160)?.let { return it }

        val fallbackH = (h * 0.96f).roundToInt().coerceAtLeast(16)
        val fallbackW = (fallbackH * 4f / 3f).roundToInt().coerceIn(16, w)
        val l = ((w - fallbackW) / 2).coerceAtLeast(0)
        val t = ((h - fallbackH) / 2).coerceAtLeast(0)
        return intArrayOf(l, t, (l + fallbackW).coerceAtMost(w), (t + fallbackH).coerceAtMost(h))
    }
}
