package com.stormsaturn.emulator.impl.profiles

import android.content.Context
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import org.json.JSONObject

data class GameProfile(
    val productIdPrefix: String,
    val title: String,
    val coreEngine: SaturnCoreEngine = SaturnCoreEngine.UNIFIED,
    val renderer: String = "VULKAN",
    val resolutionScale: Int = 2,
    val deinterlace: Boolean = true,
    val transparentMesh: Boolean = true,
    val sh2Cache: Boolean = true,
    val threadedVdp: Boolean = true,
    val depth3d: Int = 0,
    val notes: String = "",
)

object GameProfilesRepository {
    private var cachedProfiles: List<GameProfile>? = null

    fun loadAll(context: Context): List<GameProfile> {
        cachedProfiles?.let { return it }
        val parsed = runCatching {
            val raw = context.assets.open("profiles/game_profiles.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(raw).optJSONArray("profiles") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        GameProfile(
                            productIdPrefix = o.optString("productIdPrefix", o.optString("titleIdPrefix", "")).uppercase(),
                            title = o.optString("title", ""),
                            coreEngine = SaturnCoreEngine.fromPreference(o.optString("coreEngine", "unified")),
                            renderer = o.optString("renderer", "VULKAN"),
                            resolutionScale = o.optInt("resolutionScale", 2),
                            deinterlace = o.optBoolean("deinterlace", true),
                            transparentMesh = o.optBoolean("transparentMesh", true),
                            sh2Cache = o.optBoolean("sh2Cache", true),
                            threadedVdp = o.optBoolean("threadedVdp", true),
                            depth3d = o.optInt("depth3d", 0),
                            notes = o.optString("notes", ""),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
        cachedProfiles = parsed
        return parsed
    }

    fun findForProductId(context: Context, productId: String): GameProfile? {
        val norm = productId.trim().uppercase()
        if (norm.isEmpty()) return null
        return loadAll(context).firstOrNull { profile ->
            profile.productIdPrefix.isNotEmpty() && norm.startsWith(profile.productIdPrefix)
        }
    }
}
