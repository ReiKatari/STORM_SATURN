package com.stormsaturn.emulator.ui.emulator.skin

import android.content.Context
import android.graphics.RectF
import androidx.compose.ui.geometry.Rect as ComposeRect
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.ConcurrentHashMap

data class NormalizedTouchRegion(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    fun toRectF(containerWidth: Float, containerHeight: Float): RectF {
        val left = (x * containerWidth).coerceIn(0f, containerWidth)
        val top = (y * containerHeight).coerceIn(0f, containerHeight)
        val right = ((x + width) * containerWidth).coerceIn(left, containerWidth)
        val bottom = ((y + height) * containerHeight).coerceIn(top, containerHeight)
        return RectF(left, top, right, bottom)
    }

    fun toComposeRect(containerWidth: Float, containerHeight: Float): ComposeRect {
        val left = (x * containerWidth).coerceIn(0f, containerWidth)
        val top = (y * containerHeight).coerceIn(0f, containerHeight)
        val right = ((x + width) * containerWidth).coerceIn(left, containerWidth)
        val bottom = ((y + height) * containerHeight).coerceIn(top, containerHeight)
        return ComposeRect(left, top, right, bottom)
    }
}

private data class SkinTouchEntry(
    val id: String,
    val platform: String,
    val style: String,
    val assetPaths: List<String>,
    val portraitRegions: Map<String, NormalizedTouchRegion>,
    val landscapeRegions: Map<String, NormalizedTouchRegion>,
)

private data class CachedSkinTouchManifest(
    val byId: Map<String, SkinTouchEntry>,
    val byAssetPath: Map<String, SkinTouchEntry>,
    val byStyleOnly: Map<String, SkinTouchEntry>,
)

/**
 * Resolves normalized touchRegions / landscapeTouchRegions from skins3d_manifest.json
 * into container pixel coordinates when a 3D console skin is active.
 */
object Skin3DTouchAlignmentMapper {
    const val DEFAULT_MANIFEST_ASSET_PATH = "skins3d/skins3d_manifest.json"

    private val manifestCache = ConcurrentHashMap<String, CachedSkinTouchManifest>()

    fun clearCache() {
        manifestCache.clear()
    }

    fun resolveRegions(
        context: Context?,
        skinAssetPathOrId: String?,
        isLandscape: Boolean,
        containerWidth: Int,
        containerHeight: Int,
        manifestAssetPath: String = DEFAULT_MANIFEST_ASSET_PATH,
    ): Map<String, RectF> = resolveRegions(
        context = context,
        skinAssetPathOrId = skinAssetPathOrId,
        isLandscape = isLandscape,
        containerWidth = containerWidth.toFloat(),
        containerHeight = containerHeight.toFloat(),
        manifestAssetPath = manifestAssetPath,
    )

    fun resolveRegions(
        context: Context?,
        skinAssetPathOrId: String?,
        isLandscape: Boolean,
        containerWidth: Float,
        containerHeight: Float,
        manifestAssetPath: String = DEFAULT_MANIFEST_ASSET_PATH,
    ): Map<String, RectF> {
        if (containerWidth <= 0f || containerHeight <= 0f) return emptyMap()
        val normalized = resolveNormalizedRegions(context, skinAssetPathOrId, isLandscape, manifestAssetPath)
        if (normalized.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, RectF>(normalized.size)
        for ((key, reg) in normalized) {
            out[key] = reg.toRectF(containerWidth, containerHeight)
        }
        return out
    }

    fun resolveComposeRegions(
        context: Context?,
        skinAssetPathOrId: String?,
        isLandscape: Boolean,
        containerWidth: Float,
        containerHeight: Float,
        manifestAssetPath: String = DEFAULT_MANIFEST_ASSET_PATH,
    ): Map<String, ComposeRect> {
        if (containerWidth <= 0f || containerHeight <= 0f) return emptyMap()
        val normalized = resolveNormalizedRegions(context, skinAssetPathOrId, isLandscape, manifestAssetPath)
        if (normalized.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, ComposeRect>(normalized.size)
        for ((key, reg) in normalized) {
            out[key] = reg.toComposeRect(containerWidth, containerHeight)
        }
        return out
    }

    fun resolveNormalizedRegions(
        context: Context?,
        skinAssetPathOrId: String?,
        isLandscape: Boolean,
        manifestAssetPath: String = DEFAULT_MANIFEST_ASSET_PATH,
    ): Map<String, NormalizedTouchRegion> {
        if (context == null || skinAssetPathOrId.isNullOrBlank()) return emptyMap()
        val manifest = getOrLoadManifest(context, manifestAssetPath)
        val entry = findEntry(manifest, skinAssetPathOrId) ?: return emptyMap()
        return if (isLandscape) {
            entry.landscapeRegions.ifEmpty { entry.portraitRegions }
        } else {
            entry.portraitRegions.ifEmpty { entry.landscapeRegions }
        }
    }

    private fun getOrLoadManifest(
        context: Context,
        manifestAssetPath: String,
    ): CachedSkinTouchManifest {
        val normalizedPath = normalizeAssetKey(manifestAssetPath).ifEmpty { DEFAULT_MANIFEST_ASSET_PATH }
        manifestCache[normalizedPath]?.let { return it }
        val loaded = loadManifestFromAssets(context.applicationContext ?: context, normalizedPath)
        val existing = manifestCache.putIfAbsent(normalizedPath, loaded)
        return existing ?: loaded
    }

    private fun loadManifestFromAssets(
        context: Context,
        manifestAssetPath: String,
    ): CachedSkinTouchManifest {
        val raw = runCatching {
            context.assets.open(manifestAssetPath).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return CachedSkinTouchManifest(emptyMap(), emptyMap(), emptyMap())

        val entries = ArrayList<SkinTouchEntry>(64)
        runCatching {
            val token = JSONTokener(raw).nextValue()
            when (token) {
                is JSONObject -> {
                    val skinsArr = token.optJSONArray("skins") ?: token.optJSONArray("entries")
                    if (skinsArr != null) {
                        parseSkinArray(skinsArr, entries)
                    } else {
                        val keys = token.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val obj = token.optJSONObject(k) ?: continue
                            parseSkinObject(obj, fallbackId = k)?.let { entries.add(it) }
                        }
                    }
                }
                is JSONArray -> parseSkinArray(token, entries)
            }
        }

        val byId = LinkedHashMap<String, SkinTouchEntry>(entries.size * 2)
        val byAssetPath = LinkedHashMap<String, SkinTouchEntry>(entries.size * 4)
        val byStyleOnly = LinkedHashMap<String, SkinTouchEntry>(entries.size)
        for (entry in entries) {
            if (entry.id.isNotEmpty()) {
                byId[entry.id] = entry
            }
            if (entry.platform.isNotEmpty() && entry.style.isNotEmpty()) {
                byId.putIfAbsent("${entry.platform}__${entry.style}", entry)
                byAssetPath.putIfAbsent("${entry.platform}/${entry.style}", entry)
            }
            if (entry.style.isNotEmpty()) {
                byStyleOnly.putIfAbsent(entry.style, entry)
            }
            for (path in entry.assetPaths) {
                if (path.isNotEmpty()) {
                    byAssetPath.putIfAbsent(path, entry)
                    val noExt = stripImageSuffix(path)
                    if (noExt.isNotEmpty()) byAssetPath.putIfAbsent(noExt, entry)
                    val base = stripOrientationSuffix(noExt)
                    if (base.isNotEmpty()) byAssetPath.putIfAbsent(base, entry)
                }
            }
        }
        return CachedSkinTouchManifest(byId, byAssetPath, byStyleOnly)
    }

    private fun parseSkinArray(arr: JSONArray, out: MutableList<SkinTouchEntry>) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseSkinObject(obj, fallbackId = "")?.let { out.add(it) }
        }
    }

    private fun parseSkinObject(obj: JSONObject, fallbackId: String): SkinTouchEntry? {
        val rawPlatform = obj.optString("platform").trim().lowercase()
        val rawStyle = obj.optString("style").trim().lowercase()
        val rawId = obj.optString("id", fallbackId).trim().lowercase()
            .ifEmpty { if (rawPlatform.isNotEmpty() && rawStyle.isNotEmpty()) "${rawPlatform}__${rawStyle}" else "" }

        val portrait = parseRegionsNode(obj.opt("touchRegions") ?: obj.opt("portraitTouchRegions"))
        val landscape = parseRegionsNode(obj.opt("landscapeTouchRegions"))
        if (portrait.isEmpty() && landscape.isEmpty()) return null

        val candidatePaths = listOf(
            obj.optString("assetFile"),
            obj.optString("portraitAssetFile"),
            obj.optString("landscapeAssetFile"),
            obj.optString("file"),
            obj.optString("portraitFile"),
        ).mapNotNull { raw ->
            val norm = normalizeAssetKey(raw)
            norm.takeIf { it.isNotEmpty() }
        }.distinct()

        return SkinTouchEntry(
            id = rawId,
            platform = rawPlatform,
            style = rawStyle,
            assetPaths = candidatePaths,
            portraitRegions = portrait,
            landscapeRegions = landscape,
        )
    }

    private fun parseRegionsNode(node: Any?): Map<String, NormalizedTouchRegion> {
        if (node == null || node == JSONObject.NULL) return emptyMap()
        val out = LinkedHashMap<String, NormalizedTouchRegion>()
        when (node) {
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next().trim().lowercase()
                    if (key.isEmpty()) continue
                    val regObj = node.optJSONObject(key) ?: continue
                    parseSingleRegion(regObj)?.let { out[key] = it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val regObj = node.optJSONObject(i) ?: continue
                    val key = (regObj.optString("id")
                        .ifEmpty { regObj.optString("key") }
                        .ifEmpty { regObj.optString("name") })
                        .trim()
                        .lowercase()
                    if (key.isEmpty()) continue
                    parseSingleRegion(regObj)?.let { out[key] = it }
                }
            }
        }
        return out
    }

    private fun parseSingleRegion(obj: JSONObject): NormalizedTouchRegion? {
        val xRaw: Double
        val yRaw: Double
        val wRaw: Double
        val hRaw: Double
        if (obj.has("x") && obj.has("y")) {
            xRaw = obj.optDouble("x", Double.NaN)
            yRaw = obj.optDouble("y", Double.NaN)
            wRaw = when {
                obj.has("w") -> obj.optDouble("w", Double.NaN)
                obj.has("width") -> obj.optDouble("width", Double.NaN)
                else -> Double.NaN
            }
            hRaw = when {
                obj.has("h") -> obj.optDouble("h", Double.NaN)
                obj.has("height") -> obj.optDouble("height", Double.NaN)
                else -> Double.NaN
            }
        } else {
            val l = obj.optDouble("left", Double.NaN)
            val t = obj.optDouble("top", Double.NaN)
            val r = obj.optDouble("right", Double.NaN)
            val b = obj.optDouble("bottom", Double.NaN)
            xRaw = l
            yRaw = t
            wRaw = r - l
            hRaw = b - t
        }
        if (xRaw.isNaN() || yRaw.isNaN() || wRaw.isNaN() || hRaw.isNaN()) return null
        if (wRaw <= 0.0 || hRaw <= 0.0) return null
        val x = xRaw.toFloat().coerceIn(0f, 1f)
        val y = yRaw.toFloat().coerceIn(0f, 1f)
        val w = wRaw.toFloat().coerceIn(0.001f, (1f - x).coerceAtLeast(0.001f))
        val h = hRaw.toFloat().coerceIn(0.001f, (1f - y).coerceAtLeast(0.001f))
        return NormalizedTouchRegion(x = x, y = y, width = w, height = h)
    }

    private fun findEntry(
        manifest: CachedSkinTouchManifest,
        rawQuery: String,
    ): SkinTouchEntry? {
        val norm = normalizeAssetKey(rawQuery)
        if (norm.isEmpty()) return null

        manifest.byId[norm]?.let { return it }
        manifest.byAssetPath[norm]?.let { return it }

        val noExt = stripImageSuffix(norm)
        manifest.byId[noExt]?.let { return it }
        manifest.byAssetPath[noExt]?.let { return it }

        val base = stripOrientationSuffix(noExt)
        manifest.byId[base]?.let { return it }
        manifest.byAssetPath[base]?.let { return it }

        if ('/' in base) {
            val parts = base.split('/').filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                val pair = "${parts[parts.size - 2]}__${parts[parts.size - 1]}"
                manifest.byId[pair]?.let { return it }
            }
        } else if ("__" !in base) {
            manifest.byStyleOnly[base]?.let { return it }
        }
        return null
    }

    private fun normalizeAssetKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.trim().lowercase().replace('\\', '/')
        if (s.startsWith("file:///android_asset/")) {
            s = s.removePrefix("file:///android_asset/")
        }
        while (s.startsWith("./")) s = s.removePrefix("./")
        s = s.trimStart('/')
        if (s.startsWith("skins3d/")) {
            s = s.removePrefix("skins3d/")
        }
        return s
    }

    private fun stripImageSuffix(path: String): String {
        val idx = path.lastIndexOf('.')
        return if (idx > path.lastIndexOf('/')) path.substring(0, idx) else path
    }

    private fun stripOrientationSuffix(path: String): String = when {
        path.endsWith("_landscape") -> path.removeSuffix("_landscape")
        path.endsWith("_portrait") -> path.removeSuffix("_portrait")
        else -> path
    }
}
