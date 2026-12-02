package com.stormsaturn.emulator.ui.common.views

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

data class ButtonStylePalette(
    val housingBg: Int,
    val housingStroke: Int,
    val labelText: Int,
    val thumbLight: Int,
    val thumbDark: Int,
    val accentGlow: Int,
    val abcColors: Triple<Int, Int, Int>? = null,
    val xyzColors: Triple<Int, Int, Int>? = null,
    val shoulderColor: Int? = null,
    val startColor: Int? = null,
) {
    fun capColorFor(label: String): Int? = when (label.uppercase()) {
        "A" -> abcColors?.first
        "B" -> abcColors?.second
        "C" -> abcColors?.third
        "X" -> xyzColors?.first
        "Y" -> xyzColors?.second
        "Z" -> xyzColors?.third
        "L", "R" -> shoulderColor
        "START", "STR" -> startColor
        else -> null
    }
}

enum class ButtonColorStyle(val key: String, val displayName: String) {
    CYBER_CYAN("cyber_cyan", "Cyber Cyan"),
    SATURN_MODEL2_JP("saturn_model2_jp", "Saturn Model 2 JP"),
    SATURN_MODEL1_GRAY("saturn_model1_gray", "Saturn Model 1 Gray"),
    SATURN_BLACK_USEU("saturn_black_useu", "Saturn Black US/EU"),
    SATURN_SKELETON("saturn_skeleton", "Saturn Skeleton Smoke"),
    V_SATURN_TEAL("v_saturn_teal", "V-Saturn Teal"),
    V_SATURN_RG_JX1("vsaturn_rg_jx1", "V-Saturn RG-JX1 (Graphite & Purple)"),
    V_SATURN_RG_JX2("vsaturn_rg_jx2", "V-Saturn RG-JX2 (Pearl Silver)"),
    HI_SATURN_GOLD("hi_saturn_gold", "Hi-Saturn Gold"),
    SAKURA_TAISEN("sakura_taisen", "Sakura Taisen"),
    NIGHTS_VIOLET("nights_violet", "NiGHTS Violet"),
    PANZER_AZURE("panzer_azure", "Panzer Dragoon Azure"),
    RADIANT_SILVER("radiant_silver", "Radiant Silvergun"),
    CASTLEVANIA_CRIMSON("castlevania_crimson", "Castlevania Nocturne"),
    SEGA_RALLY_GOLD("sega_rally_gold", "Sega Rally Gold"),
    ASTRO_CITY_LIME("astro_city_lime", "Astro City Arcade"),
    CLASSIC_WHITE("classic_white", "Classic White"),
    CLASSIC_GREY("classic_grey", "Classic Grey"),
    CRIMSON_RUBY("crimson_ruby", "Crimson Ruby"),
    MIDNIGHT_PURPLE("midnight_purple", "Midnight Purple"),
    GOLD_LUXURY("gold_luxury", "Gold Luxury"),
    EMERALD_MATRIX("emerald_matrix", "Emerald Matrix"),
    STORM_ARCADE_RETRO("arcade_retro", "STORM ARCADE RETRO"),
    STORM_AURORA_SPECTRUM("aurora_spectrum", "STORM AURORA SPECTRUM"),
    STORM_CYBERPUNK_NEON("cyberpunk_neon", "STORM CYBERPUNK NEON"),
    STORM_FROST_GLACIER("frost_glacier", "STORM FROST GLACIER"),
    STORM_SAKURA_BLOSSOM("sakura_blossom", "STORM SAKURA BLOSSOM"),
    STORM_SOLAR_FUSION("solar_fusion", "STORM SOLAR FUSION"),
    GALAXY_NEBULA("galaxy_nebula", "Galaxy Nebula"),
    VIRTUA_CARBON("virtua_carbon", "Virtua Carbon"),
    DAYTONA_RACING("daytona_racing", "Daytona Racing Blue"),
    SHINING_FORCE("shining_force", "Shining Force Amber"),
    GUARDIAN_HEROES("guardian_heroes", "Guardian Heroes"),
    DRAGON_FORCE("dragon_force", "Dragon Force Royal"),
    BURNING_RANGERS("burning_rangers", "Burning Rangers"),
    CRYSTAL_PRISM_3D("crystal_prism_3d", "Crystal Prism 3D"),
}

object ButtonThemeManager {
    var currentStyle: ButtonColorStyle = ButtonColorStyle.SATURN_MODEL2_JP
        private set

    private var registeredPrefs: SharedPreferences? = null
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        if (key == "button_color_theme") {
            currentStyle = parseStyle(sp.getString("button_color_theme", "saturn_model2_jp") ?: "saturn_model2_jp")
        }
    }

    fun init(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        currentStyle = parseStyle(prefs.getString("button_color_theme", "saturn_model2_jp") ?: "saturn_model2_jp")
        if (registeredPrefs !== prefs) {
            registeredPrefs?.unregisterOnSharedPreferenceChangeListener(prefListener)
            prefs.registerOnSharedPreferenceChangeListener(prefListener)
            registeredPrefs = prefs
        }
    }

    fun paletteFor(style: ButtonColorStyle): ButtonStylePalette = when (style) {
        ButtonColorStyle.SATURN_MODEL2_JP -> ButtonStylePalette(
            0xE6283142.toInt(), 0x8060A5FA.toInt(), 0xFFF8FAFC.toInt(), 0xFF3B82F6.toInt(), 0xFF1D4ED8.toInt(), 0xFF60A5FA.toInt(),
            abcColors = Triple(0xFF22C55E.toInt(), 0xFFFACC15.toInt(), 0xFF3B82F6.toInt()),
            xyzColors = Triple(0xFF64748B.toInt(), 0xFF475569.toInt(), 0xFF334155.toInt()),
            shoulderColor = 0xFF64748B.toInt(),
            startColor = 0xFF60A5FA.toInt(),
        )
        ButtonColorStyle.SATURN_MODEL1_GRAY -> ButtonStylePalette(
            0xE64B5563.toInt(), 0x8093C5FD.toInt(), 0xFFF1F5F9.toInt(), 0xFF3B82F6.toInt(), 0xFF1E3A8A.toInt(), 0xFF3B82F6.toInt(),
            abcColors = Triple(0xFF3B82F6.toInt(), 0xFF2563EB.toInt(), 0xFF1D4ED8.toInt()),
            xyzColors = Triple(0xFF94A3B8.toInt(), 0xFF64748B.toInt(), 0xFF475569.toInt()),
            shoulderColor = 0xFF475569.toInt(),
            startColor = 0xFF3B82F6.toInt(),
        )
        ButtonColorStyle.SATURN_BLACK_USEU -> ButtonStylePalette(0xE6151820.toInt(), 0x8064748B.toInt(), 0xFFF8FAFC.toInt(), 0xFF475569.toInt(), 0xFF1E293B.toInt(), 0xFF94A3B8.toInt())
        ButtonColorStyle.SATURN_SKELETON -> ButtonStylePalette(0xB8262D38.toInt(), 0x8038BDF8.toInt(), 0xFFE0F2FE.toInt(), 0xFF38BDF8.toInt(), 0xFF0369A1.toInt(), 0xFF38BDF8.toInt())
        ButtonColorStyle.V_SATURN_TEAL -> ButtonStylePalette(
            0xE61F2933.toInt(), 0x8014B8A6.toInt(), 0xFFCCFBF1.toInt(), 0xFF14B8A6.toInt(), 0xFF0F766E.toInt(), 0xFF2DD4BF.toInt(),
            abcColors = Triple(0xFF8B5CF6.toInt(), 0xFFA855F7.toInt(), 0xFFC084FC.toInt()),
            xyzColors = Triple(0xFF14B8A6.toInt(), 0xFF0D9488.toInt(), 0xFF2DD4BF.toInt()),
            shoulderColor = 0xFF0F766E.toInt(),
            startColor = 0xFF2DD4BF.toInt(),
        )
        ButtonColorStyle.V_SATURN_RG_JX1 -> ButtonStylePalette(
            0xE81C1E26.toInt(), 0x992DD4BF.toInt(), 0xFFF5F3FF.toInt(), 0xFFA855F7.toInt(), 0xFF0F766E.toInt(), 0xFF2DD4BF.toInt(),
            abcColors = Triple(0xFF9333EA.toInt(), 0xFFA855F7.toInt(), 0xFFC084FC.toInt()),
            xyzColors = Triple(0xFF14B8A6.toInt(), 0xFF0D9488.toInt(), 0xFF2DD4BF.toInt()),
            shoulderColor = 0xFF334155.toInt(),
            startColor = 0xFF14B8A6.toInt(),
        )
        ButtonColorStyle.V_SATURN_RG_JX2 -> ButtonStylePalette(
            0xE8D8DEE9.toInt(), 0x990284C7.toInt(), 0xFF0F172A.toInt(), 0xFF38BDF8.toInt(), 0xFF0369A1.toInt(), 0xFF0284C7.toInt(),
            abcColors = Triple(0xFF0284C7.toInt(), 0xFF2563EB.toInt(), 0xFF38BDF8.toInt()),
            xyzColors = Triple(0xFF64748B.toInt(), 0xFF475569.toInt(), 0xFF94A3B8.toInt()),
            shoulderColor = 0xFF94A3B8.toInt(),
            startColor = 0xFF0284C7.toInt(),
        )
        ButtonColorStyle.HI_SATURN_GOLD -> ButtonStylePalette(0xE622242D.toInt(), 0x80FBBF24.toInt(), 0xFFFEF3C7.toInt(), 0xFFF59E0B.toInt(), 0xFF92400E.toInt(), 0xFFFBBF24.toInt())
        ButtonColorStyle.SAKURA_TAISEN -> ButtonStylePalette(0xE64A152B.toInt(), 0x80F472B6.toInt(), 0xFFFCE7F3.toInt(), 0xFFF472B6.toInt(), 0xFF9D174D.toInt(), 0xFFF472B6.toInt())
        ButtonColorStyle.NIGHTS_VIOLET -> ButtonStylePalette(0xE62E1065.toInt(), 0x80E879F9.toInt(), 0xFFF5D0FE.toInt(), 0xFFC084FC.toInt(), 0xFF581C87.toInt(), 0xFFE879F9.toInt())
        ButtonColorStyle.PANZER_AZURE -> ButtonStylePalette(0xE60C2340.toInt(), 0x8038BDF8.toInt(), 0xFFE0F2FE.toInt(), 0xFF38BDF8.toInt(), 0xFF0369A1.toInt(), 0xFF38BDF8.toInt())
        ButtonColorStyle.RADIANT_SILVER -> ButtonStylePalette(0xE6334155.toInt(), 0x80BAE6FD.toInt(), 0xFFF8FAFC.toInt(), 0xFF94A3B8.toInt(), 0xFF334155.toInt(), 0xFF38BDF8.toInt())
        ButtonColorStyle.CASTLEVANIA_CRIMSON -> ButtonStylePalette(0xE62D0608.toInt(), 0x80FF1744.toInt(), 0xFFFFCDD2.toInt(), 0xFFEF4444.toInt(), 0xFF7F1D1D.toInt(), 0xFFFF1744.toInt())
        ButtonColorStyle.SEGA_RALLY_GOLD -> ButtonStylePalette(0xE61E293B.toInt(), 0x80FACC15.toInt(), 0xFFFEF08A.toInt(), 0xFFFACC15.toInt(), 0xFF854D0E.toInt(), 0xFFFACC15.toInt())
        ButtonColorStyle.ASTRO_CITY_LIME -> ButtonStylePalette(0xE6E2E8F0.toInt(), 0x8065A30D.toInt(), 0xFF14532D.toInt(), 0xFF84CC16.toInt(), 0xFF4D7C0F.toInt(), 0xFF84CC16.toInt())
        ButtonColorStyle.CYBER_CYAN -> ButtonStylePalette(0xE6151E2B.toInt(), 0x8000E5FF.toInt(), 0xFFA5F3FC.toInt(), 0xFF67E8F9.toInt(), 0xFF0E7490.toInt(), 0xFF00E5FF.toInt())
        ButtonColorStyle.CLASSIC_WHITE -> ButtonStylePalette(0xE6F1F5F9.toInt(), 0x8094A3B8.toInt(), 0xFF0F172A.toInt(), 0xFFFFFFFF.toInt(), 0xFFCBD5E1.toInt(), 0xFF0284C7.toInt())
        ButtonColorStyle.CLASSIC_GREY -> ButtonStylePalette(0xE6334155.toInt(), 0x8094A3B8.toInt(), 0xFFF1F5F9.toInt(), 0xFFCBD5E1.toInt(), 0xFF475569.toInt(), 0xFF94A3B8.toInt())
        ButtonColorStyle.CRIMSON_RUBY -> ButtonStylePalette(0xE62D0608.toInt(), 0x80FF1744.toInt(), 0xFFFFCDD2.toInt(), 0xFFEF4444.toInt(), 0xFF7F1D1D.toInt(), 0xFFFF1744.toInt())
        ButtonColorStyle.MIDNIGHT_PURPLE -> ButtonStylePalette(0xE61F1738.toInt(), 0x80C084FC.toInt(), 0xFFE9D5FF.toInt(), 0xFFC084FC.toInt(), 0xFF581C87.toInt(), 0xFFC084FC.toInt())
        ButtonColorStyle.GOLD_LUXURY -> ButtonStylePalette(0xE62A200B.toInt(), 0x80FFD700.toInt(), 0xFFFEF08A.toInt(), 0xFFFACC15.toInt(), 0xFF854D0E.toInt(), 0xFFFFD700.toInt())
        ButtonColorStyle.EMERALD_MATRIX -> ButtonStylePalette(0xE6052614.toInt(), 0x8000E676.toInt(), 0xFFA7F3D0.toInt(), 0xFF34D399.toInt(), 0xFF065F46.toInt(), 0xFF00E676.toInt())
        ButtonColorStyle.STORM_ARCADE_RETRO -> ButtonStylePalette(0xE61C1917.toInt(), 0x80F59E0B.toInt(), 0xFFFEF3C7.toInt(), 0xFFF59E0B.toInt(), 0xFF78350F.toInt(), 0xFFF97316.toInt())
        ButtonColorStyle.STORM_AURORA_SPECTRUM -> ButtonStylePalette(0xE60F172A.toInt(), 0x802DD4BF.toInt(), 0xFFCCFBF1.toInt(), 0xFF2DD4BF.toInt(), 0xFF6D28D9.toInt(), 0xFF2DD4BF.toInt())
        ButtonColorStyle.STORM_CYBERPUNK_NEON -> ButtonStylePalette(0xE61A0B2E.toInt(), 0x80F472B6.toInt(), 0xFFFBCFE8.toInt(), 0xFFF472B6.toInt(), 0xFF4C1D95.toInt(), 0xFF00F5D4.toInt())
        ButtonColorStyle.STORM_FROST_GLACIER -> ButtonStylePalette(0xE60C2336.toInt(), 0x807DD3FC.toInt(), 0xFFE0F2FE.toInt(), 0xFFBAE6FD.toInt(), 0xFF0369A1.toInt(), 0xFF38BDF8.toInt())
        ButtonColorStyle.STORM_SAKURA_BLOSSOM -> ButtonStylePalette(0xE63B1325.toInt(), 0x80F9A8D4.toInt(), 0xFFFCE7F3.toInt(), 0xFFF9A8D4.toInt(), 0xFF9D174D.toInt(), 0xFFF472B6.toInt())
        ButtonColorStyle.STORM_SOLAR_FUSION -> ButtonStylePalette(0xE63B1406.toInt(), 0x80FB923C.toInt(), 0xFFFFEDD5.toInt(), 0xFFFBBF24.toInt(), 0xFF9A3412.toInt(), 0xFFFB923C.toInt())
        ButtonColorStyle.GALAXY_NEBULA -> ButtonStylePalette(0xE62E1065.toInt(), 0x80E879F9.toInt(), 0xFFE9D5FF.toInt(), 0xFFC084FC.toInt(), 0xFF4C1D95.toInt(), 0xFFF0ABFC.toInt())
        ButtonColorStyle.VIRTUA_CARBON -> ButtonStylePalette(0xE618181B.toInt(), 0x80EF4444.toInt(), 0xFFF4F4F5.toInt(), 0xFFEF4444.toInt(), 0xFF3F3F46.toInt(), 0xFFEF4444.toInt())
        ButtonColorStyle.DAYTONA_RACING -> ButtonStylePalette(0xE60F172A.toInt(), 0x803B82F6.toInt(), 0xFFF8FAFC.toInt(), 0xFFEF4444.toInt(), 0xFF1D4ED8.toInt(), 0xFF3B82F6.toInt())
        ButtonColorStyle.SHINING_FORCE -> ButtonStylePalette(0xE61E1B4B.toInt(), 0x80F59E0B.toInt(), 0xFFFEF3C7.toInt(), 0xFFF59E0B.toInt(), 0xFF312E81.toInt(), 0xFFFBBF24.toInt())
        ButtonColorStyle.GUARDIAN_HEROES -> ButtonStylePalette(0xE617255A.toInt(), 0x80F97316.toInt(), 0xFFFFEDD5.toInt(), 0xFFF97316.toInt(), 0xFF1E3A8A.toInt(), 0xFFF97316.toInt())
        ButtonColorStyle.DRAGON_FORCE -> ButtonStylePalette(0xE61E293B.toInt(), 0x80A855F7.toInt(), 0xFFF3E8FF.toInt(), 0xFFA855F7.toInt(), 0xFF4C1D95.toInt(), 0xFFA855F7.toInt())
        ButtonColorStyle.BURNING_RANGERS -> ButtonStylePalette(0xE6450A0A.toInt(), 0x80FB923C.toInt(), 0xFFFFEDD5.toInt(), 0xFFFB923C.toInt(), 0xFF991B1B.toInt(), 0xFFF97316.toInt())
        ButtonColorStyle.CRYSTAL_PRISM_3D -> ButtonStylePalette(0xCC1E293B.toInt(), 0x80BAE6FD.toInt(), 0xFFE0F2FE.toInt(), 0xFF7DD3FC.toInt(), 0xFF0F172A.toInt(), 0xFF7DD3FC.toInt())
    }

    private fun parseStyle(key: String): ButtonColorStyle {
        return ButtonColorStyle.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?: ButtonColorStyle.SATURN_MODEL2_JP
    }
}
