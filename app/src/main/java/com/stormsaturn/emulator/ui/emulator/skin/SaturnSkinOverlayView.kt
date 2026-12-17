package com.stormsaturn.emulator.ui.emulator.skin

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import android.graphics.RectF as AndroidRectF
import android.graphics.Typeface
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import com.stormsaturn.emulator.data.BezelRepository
import com.stormsaturn.emulator.data.ImageBezelDef
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlin.math.min

enum class SaturnSkinCategory {
    ALL,
    SATURN,
    STV,
}

enum class SaturnSkinTheme(
    val key: String,
    val labelResId: Int,
    val fallbackName: String,
    val category: SaturnSkinCategory = SaturnSkinCategory.SATURN,
) {
    NONE("none", R.string.saturn_skin_name_none, "No Skin (Clean Screen)", SaturnSkinCategory.ALL),
    AURORA_AUTO_THEME("aurora_auto_theme", R.string.saturn_skin_name_aurora_auto, "STORM AURORA (AUTO THEME)"),
    SATURN_MODEL1_JP_GRAY("saturn_model1_jp_gray", R.string.saturn_skin_name_m1_jp_gray, "Sega Saturn Model 1 (JP Gray)"),
    SATURN_MODEL1_BLACK("saturn_model1_black", R.string.saturn_skin_name_m1_black, "Sega Saturn Model 1 (US/EU Black)"),
    SATURN_MODEL2_JP_WHITE("saturn_model2_jp_white", R.string.saturn_skin_name_m2_jp_white, "Sega Saturn Model 2 (JP White)"),
    SATURN_MODEL2_BLACK("saturn_model2_black", R.string.saturn_skin_name_m2_black, "Sega Saturn Model 2 (Black)"),
    SATURN_THIS_IS_COOL_SMOKE("saturn_skeleton_smoke", R.string.saturn_skin_name_skeleton, "Saturn This Is Cool (Skeleton)"),
    SATURN_DERBY_STALLION_CLEAR("saturn_derby_clear", R.string.saturn_skin_name_derby, "Saturn Derby Stallion (Clear)"),
    HI_SATURN_MMP1("hi_saturn_mmp1", R.string.saturn_skin_name_hi_mmp1, "Hitachi Hi-Saturn MMP-1"),
    HI_SATURN_NAVI("hi_saturn_navi", R.string.saturn_skin_name_hi_navi, "Hitachi Hi-Saturn Navi Gold"),
    STV_ARCADE_CAB("stv_arcade_cab", R.string.saturn_skin_name_stv_cab, "Sega ST-V Titan Arcade Cabinet", SaturnSkinCategory.STV),
    SATURN_3D_CONTROL_PAD("saturn_3d_pad", R.string.saturn_skin_name_3d_pad, "Saturn 3D Control Pad Frame"),
    SATURN_VIRTUA_STICK_PRO("saturn_virtua_stick", R.string.saturn_skin_name_virtua_stick, "Virtua Stick Pro Arcade", SaturnSkinCategory.STV),
    SATURN_SAKURA_TAISEN("saturn_sakura_taisen", R.string.saturn_skin_name_sakura, "Sakura Taisen Special Edition"),
    SATURN_DEV_KIT_BLUE("saturn_devkit_blue", R.string.saturn_skin_name_devkit, "Saturn Sophia DevKit Blue"),
    STORM_OBSIDIAN_PRO("storm_obsidian_pro", R.string.saturn_skin_name_obsidian, "STORM OBSIDIAN PRO"),
    STORM_AURORA_MIDNIGHT("storm_aurora_midnight", R.string.saturn_skin_name_midnight, "STORM AURORA MIDNIGHT"),
    STORM_CYBER_NEON("storm_cyber_neon", R.string.saturn_skin_name_cyber, "STORM CYBER NEON"),
    STORM_SOLAR_GOLD("storm_solar_gold", R.string.saturn_skin_name_solar, "STORM SOLAR GOLD"),
    STORM_MATRIX_EMERALD("storm_matrix_emerald", R.string.saturn_skin_name_matrix, "STORM MATRIX EMERALD"),
    PANZER_DRAGOON_AZURE("panzer_dragoon_azure", R.string.saturn_skin_name_panzer, "Panzer Dragoon Azure"),
    NIGHTS_PURPLE_DREAM("nights_purple_dream", R.string.saturn_skin_name_nights, "NiGHTS Purple Dream"),
    RADIANT_SILVERGUN("radiant_silvergun", R.string.saturn_skin_name_silvergun, "Radiant Silvergun Metallic"),
    CASTLEVANIA_NOCTURNE("castlevania_nocturne", R.string.saturn_skin_name_nocturne, "Castlevania Nocturne Crimson"),
    SEGA_RALLY_GOLD("sega_rally_gold", R.string.saturn_skin_name_rally, "Sega Rally Championship Gold"),
    VIRTUA_FIGHTER_CARBON("virtua_fighter_carbon", R.string.saturn_skin_name_vf, "Virtua Fighter Carbon"),
    CRT_TRINITRON_PVM("crt_trinitron_pvm", R.string.saturn_skin_name_pvm, "Trinitron PVM Studio Monitor"),
    ASTRO_CITY_ARCADE("astro_city_arcade", R.string.saturn_skin_name_astro, "Sega Astro City Cabinet", SaturnSkinCategory.STV),
    NEW_ASTRO_CITY_LIME("new_astro_city_lime", R.string.saturn_skin_name_new_astro, "Sega New Astro City Lime", SaturnSkinCategory.STV),
    STV_VERSUS_CITY("stv_versus_city", R.string.saturn_skin_name_stv_versus, "Sega Versus City Cabinet", SaturnSkinCategory.STV),
    STV_BLAST_CITY("stv_blast_city", R.string.saturn_skin_name_stv_blast, "Sega Blast City Cabinet", SaturnSkinCategory.STV),
    STV_AERO_CITY("stv_aero_city", R.string.saturn_skin_name_stv_aero, "Sega Aero City Classic", SaturnSkinCategory.STV),
    STV_RADIANT_SHMUP("stv_radiant_shmup", R.string.saturn_skin_name_stv_radiant, "ST-V Radiant Arcade Edition", SaturnSkinCategory.STV),
    STV_DIE_HARD_CAB("stv_die_hard_cab", R.string.saturn_skin_name_stv_diehard, "ST-V Die Hard Arcade Cabinet", SaturnSkinCategory.STV),
    STV_TITAN_MOTHERBOARD("stv_titan_pcb", R.string.saturn_skin_name_stv_pcb, "Sega ST-V Titan Clear PCB", SaturnSkinCategory.STV),
    STV_STORM_CYBER_CAB("stv_storm_cyber_cab", R.string.saturn_skin_name_stv_cyber, "STORM ST-V CYBER CAB", SaturnSkinCategory.STV),
    MINIMAL_GLASS("minimal_glass", R.string.saturn_skin_name_glass, "Minimal Frosted Glass");

    fun localizedName(context: Context): String =
        runCatching { context.getString(labelResId) }.getOrDefault(fallbackName)

    companion object {
        fun fromKey(key: String?): SaturnSkinTheme {
            return entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) }
                ?: AURORA_AUTO_THEME
        }
    }
}

private enum class SaturnHardwareStyle {
    MODEL1_OVAL,
    MODEL2_ROUND,
    SKELETON_CLEAR,
    HI_SATURN_METAL,
    ARCADE_CAB,
    AURORA_PRO,
}

private data class SaturnSkinPalette(
    val bodyPrimary: Color,
    val bodySecondary: Color,
    val bezelAccent: Color,
    val trimHighlight: Color,
    val powerLed: Color,
    val accessLed: Color,
    val ovalButtonColor: Color,
    val style: SaturnHardwareStyle,
    val screenRim: Color = Color(0xFF07090E),
    val innerBevelDark: Color = Color(0xAA020617),
    val translucentAlpha: Float = 1f,
    val brandText: String = "SEGA SATURN",
)

private fun resolveBrandText(theme: SaturnSkinTheme): String = when (theme) {
    SaturnSkinTheme.HI_SATURN_MMP1,
    SaturnSkinTheme.HI_SATURN_NAVI -> "Hi-SATURN"
    SaturnSkinTheme.SATURN_THIS_IS_COOL_SMOKE -> "THIS IS COOL"
    SaturnSkinTheme.STV_ARCADE_CAB -> "ST-V TITAN"
    SaturnSkinTheme.ASTRO_CITY_ARCADE,
    SaturnSkinTheme.NEW_ASTRO_CITY_LIME -> "ASTRO CITY"
    SaturnSkinTheme.STV_VERSUS_CITY -> "VERSUS CITY"
    SaturnSkinTheme.STV_BLAST_CITY -> "BLAST CITY"
    SaturnSkinTheme.STV_AERO_CITY -> "AERO CITY"
    SaturnSkinTheme.STV_RADIANT_SHMUP -> "ST-V SHMUP"
    SaturnSkinTheme.STV_DIE_HARD_CAB -> "ST-V ARCADE"
    SaturnSkinTheme.STV_TITAN_MOTHERBOARD -> "ST-V TITAN PCB"
    SaturnSkinTheme.STV_STORM_CYBER_CAB -> "STORM ST-V"
    SaturnSkinTheme.AURORA_AUTO_THEME -> "STORM SATURN"
    else -> "SEGA SATURN"
}

private fun paletteFor(
    theme: SaturnSkinTheme,
    accentColor: Color,
    surfaceBg: Color,
    surfaceCard: Color,
    lineColor: Color,
): SaturnSkinPalette {
    val base = when (theme) {
        SaturnSkinTheme.NONE -> SaturnSkinPalette(
            Color.Transparent, Color.Transparent, accentColor, Color.White,
            accentColor, Color(0xFFF59E0B), accentColor, SaturnHardwareStyle.AURORA_PRO,
        )
        SaturnSkinTheme.STV_ARCADE_CAB -> SaturnSkinPalette(
            Color(0xFF242832), Color(0xFF111319), Color(0xFFF59E0B), Color(0xFFFDE68A),
            Color(0xFF22C55E), Color(0xFFF59E0B), Color(0xFFB45309), SaturnHardwareStyle.ARCADE_CAB,
        )
        SaturnSkinTheme.AURORA_AUTO_THEME -> {
        val isLight = surfaceBg.luminance() > 0.5f
        SaturnSkinPalette(
            bodyPrimary = surfaceCard,
            bodySecondary = surfaceBg,
            bezelAccent = accentColor,
            trimHighlight = if (isLight) Color.White else accentColor.copy(alpha = 0.78f),
            powerLed = accentColor,
            accessLed = Color(0xFFF59E0B),
            ovalButtonColor = lineColor,
            style = SaturnHardwareStyle.AURORA_PRO,
            screenRim = lineColor,
        )
    }
    SaturnSkinTheme.SATURN_MODEL1_JP_GRAY -> SaturnSkinPalette(
        Color(0xFF818A99), Color(0xFF565E6D), Color(0xFF2563EB), Color(0xFFCBD5E1),
        Color(0xFF22C55E), Color(0xFFF59E0B), Color(0xFF1D4ED8), SaturnHardwareStyle.MODEL1_OVAL,
    )
    SaturnSkinTheme.SATURN_MODEL1_BLACK -> SaturnSkinPalette(
        Color(0xFF242933), Color(0xFF12151C), Color(0xFF64748B), Color(0xFFCBD5E1),
        Color(0xFF22C55E), Color(0xFFF97316), Color(0xFF334155), SaturnHardwareStyle.MODEL1_OVAL,
    )
    SaturnSkinTheme.SATURN_MODEL2_JP_WHITE -> SaturnSkinPalette(
        Color(0xFFECEFF4), Color(0xFFCBD2DC), Color(0xFF0284C7), Color(0xFFFFFFFF),
        Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFF94A3B8), SaturnHardwareStyle.MODEL2_ROUND,
        screenRim = Color(0xFF64748B),
        innerBevelDark = Color(0x44475569),
    )
    SaturnSkinTheme.SATURN_MODEL2_BLACK -> SaturnSkinPalette(
        Color(0xFF1B1F27), Color(0xFF0D1016), Color(0xFF38BDF8), Color(0xFF94A3B8),
        Color(0xFF10B981), Color(0xFFEF4444), Color(0xFF334155), SaturnHardwareStyle.MODEL2_ROUND,
    )
    SaturnSkinTheme.SATURN_THIS_IS_COOL_SMOKE -> SaturnSkinPalette(
        Color(0xFF3E4959), Color(0xFF242B36), Color(0xFF38BDF8), Color(0xFFE2E8F0),
        Color(0xFF22C55E), Color(0xFF38BDF8), Color(0xFF64748B), SaturnHardwareStyle.SKELETON_CLEAR,
        translucentAlpha = 0.84f,
    )
    SaturnSkinTheme.SATURN_DERBY_STALLION_CLEAR -> SaturnSkinPalette(
        Color(0xFF264973), Color(0xFF142A47), Color(0xFF60A5FA), Color(0xFFDBEAFE),
        Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFF3B82F6), SaturnHardwareStyle.SKELETON_CLEAR,
        translucentAlpha = 0.84f,
    )
    SaturnSkinTheme.HI_SATURN_MMP1 -> SaturnSkinPalette(
        Color(0xFF373D47), Color(0xFF1F232A), Color(0xFFEC4899), Color(0xFFF9A8D4),
        Color(0xFF22C55E), Color(0xFFEC4899), Color(0xFF52525B), SaturnHardwareStyle.HI_SATURN_METAL,
    )
    SaturnSkinTheme.HI_SATURN_NAVI -> SaturnSkinPalette(
        Color(0xFF383024), Color(0xFF1F1A12), Color(0xFFF59E0B), Color(0xFFFDE68A),
        Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFF78350F), SaturnHardwareStyle.HI_SATURN_METAL,
    )
    SaturnSkinTheme.SATURN_3D_CONTROL_PAD -> SaturnSkinPalette(
        Color(0xFF1E242E), Color(0xFF0F1319), Color(0xFF10B981), Color(0xFF6EE7B7),
        Color(0xFF10B981), Color(0xFF34D399), Color(0xFF334155), SaturnHardwareStyle.MODEL2_ROUND,
    )
    SaturnSkinTheme.SATURN_VIRTUA_STICK_PRO -> SaturnSkinPalette(
        Color(0xFFCBD5E1), Color(0xFF94A3B8), Color(0xFF2563EB), Color(0xFFFFFFFF),
        Color(0xFF22C55E), Color(0xFFEF4444), Color(0xFF1D4ED8), SaturnHardwareStyle.ARCADE_CAB,
        screenRim = Color(0xFF1E293B),
        innerBevelDark = Color(0x55334155),
    )
    SaturnSkinTheme.SATURN_SAKURA_TAISEN -> SaturnSkinPalette(
        Color(0xFF831843), Color(0xFF500724), Color(0xFFF472B6), Color(0xFFFCE7F3),
        Color(0xFFF472B6), Color(0xFFFBCFE8), Color(0xFF9D174D), SaturnHardwareStyle.MODEL2_ROUND,
    )
    SaturnSkinTheme.SATURN_DEV_KIT_BLUE -> SaturnSkinPalette(
        Color(0xFF1E3A8A), Color(0xFF0F172A), Color(0xFF38BDF8), Color(0xFFBAE6FD),
        Color(0xFF38BDF8), Color(0xFFF59E0B), Color(0xFF1D4ED8), SaturnHardwareStyle.MODEL1_OVAL,
    )
    SaturnSkinTheme.STORM_OBSIDIAN_PRO -> SaturnSkinPalette(
        Color(0xFF151921), Color(0xFF080A0F), Color(0xFFE11D48), Color(0xFFFDA4AF),
        Color(0xFFE11D48), Color(0xFFF59E0B), Color(0xFF27272A), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.STORM_AURORA_MIDNIGHT -> SaturnSkinPalette(
        Color(0xFF111C38), Color(0xFF070C1B), Color(0xFF38BDF8), Color(0xFF7DD3FC),
        Color(0xFF38BDF8), Color(0xFF34D399), Color(0xFF1E3A8A), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.STORM_CYBER_NEON -> SaturnSkinPalette(
        Color(0xFF210F33), Color(0xFF0E0617), Color(0xFF00E5FF), Color(0xFFF472B6),
        Color(0xFF00E5FF), Color(0xFFEC4899), Color(0xFF4C1D95), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.STORM_SOLAR_GOLD -> SaturnSkinPalette(
        Color(0xFF332612), Color(0xFF1A1207), Color(0xFFF59E0B), Color(0xFFFDE68A),
        Color(0xFFFBBF24), Color(0xFFF97316), Color(0xFF78350F), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.STORM_MATRIX_EMERALD -> SaturnSkinPalette(
        Color(0xFF09241B), Color(0xFF04120D), Color(0xFF10B981), Color(0xFF6EE7B7),
        Color(0xFF10B981), Color(0xFF34D399), Color(0xFF065F46), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.PANZER_DRAGOON_AZURE -> SaturnSkinPalette(
        Color(0xFF0F294A), Color(0xFF07162B), Color(0xFF60A5FA), Color(0xFFDBEAFE),
        Color(0xFF60A5FA), Color(0xFFFDE047), Color(0xFF1E40AF), SaturnHardwareStyle.HI_SATURN_METAL,
    )
    SaturnSkinTheme.NIGHTS_PURPLE_DREAM -> SaturnSkinPalette(
        Color(0xFF32135E), Color(0xFF190833), Color(0xFFC084FC), Color(0xFFF3E8FF),
        Color(0xFFC084FC), Color(0xFFFBBF24), Color(0xFF6D28D9), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.RADIANT_SILVERGUN -> SaturnSkinPalette(
        Color(0xFF6B7280), Color(0xFF374151), Color(0xFF93C5FD), Color(0xFFF3F4F6),
        Color(0xFF60A5FA), Color(0xFFF97316), Color(0xFF4B5563), SaturnHardwareStyle.HI_SATURN_METAL,
    )
    SaturnSkinTheme.CASTLEVANIA_NOCTURNE -> SaturnSkinPalette(
        Color(0xFF3B0E18), Color(0xFF1C050A), Color(0xFFF43F5E), Color(0xFFFECDD3),
        Color(0xFFF43F5E), Color(0xFFFBBF24), Color(0xFF881337), SaturnHardwareStyle.MODEL1_OVAL,
    )
    SaturnSkinTheme.SEGA_RALLY_GOLD -> SaturnSkinPalette(
        Color(0xFF473712), Color(0xFF261C07), Color(0xFFFACC15), Color(0xFFFEF08A),
        Color(0xFFFACC15), Color(0xFFEF4444), Color(0xFF854D0E), SaturnHardwareStyle.ARCADE_CAB,
    )
    SaturnSkinTheme.VIRTUA_FIGHTER_CARBON -> SaturnSkinPalette(
        Color(0xFF1F242C), Color(0xFF0D1014), Color(0xFFEAB308), Color(0xFFCBD5E1),
        Color(0xFF22C55E), Color(0xFFEAB308), Color(0xFF334155), SaturnHardwareStyle.MODEL1_OVAL,
    )
    SaturnSkinTheme.CRT_TRINITRON_PVM -> SaturnSkinPalette(
        Color(0xFF42464D), Color(0xFF23262B), Color(0xFF9CA3AF), Color(0xFFE5E7EB),
        Color(0xFF22C55E), Color(0xFFEF4444), Color(0xFF374151), SaturnHardwareStyle.ARCADE_CAB,
    )
    SaturnSkinTheme.ASTRO_CITY_ARCADE -> SaturnSkinPalette(
        Color(0xFFE5E9F0), Color(0xFFC2CAD6), Color(0xFF10B981), Color(0xFFFFFFFF),
        Color(0xFF10B981), Color(0xFFEF4444), Color(0xFF059669), SaturnHardwareStyle.ARCADE_CAB,
        screenRim = Color(0xFF1E293B),
        innerBevelDark = Color(0x55334155),
    )
    SaturnSkinTheme.NEW_ASTRO_CITY_LIME -> SaturnSkinPalette(
        Color(0xFFEAF0EB), Color(0xFFC2CEC5), Color(0xFF84CC16), Color(0xFFFFFFFF),
        Color(0xFF84CC16), Color(0xFFEC4899), Color(0xFF65A30D), SaturnHardwareStyle.ARCADE_CAB,
        screenRim = Color(0xFF1E293B),
        innerBevelDark = Color(0x55334155),
    )
    SaturnSkinTheme.STV_VERSUS_CITY -> SaturnSkinPalette(
        Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF2563EB), Color(0xFFFFFFFF),
        Color(0xFF2563EB), Color(0xFFF59E0B), Color(0xFF1D4ED8), SaturnHardwareStyle.ARCADE_CAB,
        screenRim = Color(0xFF1E293B),
        innerBevelDark = Color(0x55334155),
    )
    SaturnSkinTheme.STV_BLAST_CITY -> SaturnSkinPalette(
        Color(0xFFF1F5F9), Color(0xFFCBD5E1), Color(0xFF06B6D4), Color(0xFFFFFFFF),
        Color(0xFF06B6D4), Color(0xFFEC4899), Color(0xFF0891B2), SaturnHardwareStyle.ARCADE_CAB,
        screenRim = Color(0xFF0F172A),
        innerBevelDark = Color(0x55334155),
    )
    SaturnSkinTheme.STV_AERO_CITY -> SaturnSkinPalette(
        Color(0xFF94A3B8), Color(0xFF475569), Color(0xFF3B82F6), Color(0xFFE2E8F0),
        Color(0xFF38BDF8), Color(0xFFFACC15), Color(0xFF1E40AF), SaturnHardwareStyle.ARCADE_CAB,
    )
    SaturnSkinTheme.STV_RADIANT_SHMUP -> SaturnSkinPalette(
        Color(0xFF27272A), Color(0xFF111114), Color(0xFFEF4444), Color(0xFFFCA5A5),
        Color(0xFFEF4444), Color(0xFFFACC15), Color(0xFF991B1B), SaturnHardwareStyle.ARCADE_CAB,
    )
    SaturnSkinTheme.STV_DIE_HARD_CAB -> SaturnSkinPalette(
        Color(0xFF1E293B), Color(0xFF0B1120), Color(0xFFF59E0B), Color(0xFFFDE68A),
        Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFFB45309), SaturnHardwareStyle.ARCADE_CAB,
    )
    SaturnSkinTheme.STV_TITAN_MOTHERBOARD -> SaturnSkinPalette(
        Color(0xFF0F4C3A), Color(0xFF06291F), Color(0xFF10B981), Color(0xFFD1FAE5),
        Color(0xFF34D399), Color(0xFFFACC15), Color(0xFF047857), SaturnHardwareStyle.SKELETON_CLEAR,
        translucentAlpha = 0.84f,
    )
    SaturnSkinTheme.STV_STORM_CYBER_CAB -> SaturnSkinPalette(
        Color(0xFF1B1035), Color(0xFF090514), Color(0xFF00E5FF), Color(0xFFF472B6),
        Color(0xFF00E5FF), Color(0xFFEC4899), Color(0xFF6D28D9), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.MINIMAL_GLASS -> SaturnSkinPalette(
        Color(0xFF1E293B), Color(0xFF0B1120), Color(0xFF38BDF8), Color(0xFFE2E8F0),
        Color(0xFF38BDF8), Color(0xFF34D399), Color(0xFF334155), SaturnHardwareStyle.SKELETON_CLEAR,
        translucentAlpha = 0.68f,
    )
    }
    return base.copy(brandText = resolveBrandText(theme))
}

@Composable
fun SaturnSkinOverlayView(
    screenRect: Rect?,
    modifier: Modifier = Modifier,
    overrideTheme: SaturnSkinTheme? = null,
    brightnessOverride: Int? = null,
    consoleSystem: SaturnConsoleSystem = SaturnConsoleSystem.SEGA_SATURN,
) {
    val context = LocalContext.current
    val appColors = watermelon
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var skinEnabled by remember { mutableStateOf(prefs.getBoolean("console_skin_enabled", false)) }
    var skinThemeKey by remember {
        mutableStateOf(prefs.getString("console_skin_theme", "aurora_auto_theme") ?: "aurora_auto_theme")
    }
    var skinBrightness by remember {
        mutableIntStateOf(prefs.getInt("console_skin_brightness", 85).coerceIn(30, 100))
    }
    var imageBezelEnabled by remember {
        mutableStateOf(prefs.getBoolean(BezelRepository.PREF_IMAGE_BEZEL_ENABLED, false))
    }
    var imageBezelId by remember {
        mutableStateOf(
            prefs.getString(BezelRepository.PREF_IMAGE_BEZEL_ID, BezelRepository.BEZEL_ID_AUTO)
                ?: BezelRepository.BEZEL_ID_AUTO,
        )
    }
    var imageBezelOpacity by remember {
        mutableIntStateOf(prefs.getInt(BezelRepository.PREF_IMAGE_BEZEL_OPACITY, 100).coerceIn(30, 100))
    }

    if (overrideTheme == null) {
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                when (key) {
                    "console_skin_enabled" -> skinEnabled = sp.getBoolean(key, false)
                    "console_skin_theme" -> skinThemeKey = sp.getString(key, "aurora_auto_theme") ?: "aurora_auto_theme"
                    "console_skin_brightness" -> skinBrightness = sp.getInt(key, 85).coerceIn(30, 100)
                    BezelRepository.PREF_IMAGE_BEZEL_ENABLED -> imageBezelEnabled = sp.getBoolean(key, false)
                    BezelRepository.PREF_IMAGE_BEZEL_ID -> imageBezelId =
                        sp.getString(key, BezelRepository.BEZEL_ID_AUTO) ?: BezelRepository.BEZEL_ID_AUTO
                    BezelRepository.PREF_IMAGE_BEZEL_OPACITY ->
                        imageBezelOpacity = sp.getInt(key, 100).coerceIn(30, 100)
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
    }

    if (screenRect == null || screenRect.width <= 0 || screenRect.height <= 0) return
    val rect = screenRect

    val useImageBezel = overrideTheme == null && imageBezelEnabled
    val use3dSkin = overrideTheme != null || (!useImageBezel && skinEnabled)
    if (!useImageBezel && !use3dSkin) return

    val activeBezel = remember(useImageBezel, consoleSystem, imageBezelId) {
        if (useImageBezel) BezelRepository.resolveActiveBezel(context, consoleSystem, imageBezelId) else null
    }
    val isPortraitBezel = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenHeightDp >= it.screenWidthDp }
    var bezelBmp by remember(activeBezel?.cacheKey, isPortraitBezel) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(useImageBezel, activeBezel?.cacheKey, isPortraitBezel) {
        bezelBmp = if (useImageBezel && activeBezel != null) {
            withContext(Dispatchers.IO) {
                BezelRepository.loadBezelBitmapForOrientation(context, activeBezel.cacheKey, isPortraitBezel)
            }
        } else {
            null
        }
    }

    val theme = overrideTheme ?: SaturnSkinTheme.fromKey(skinThemeKey)
    if (!useImageBezel && theme == SaturnSkinTheme.NONE) return

    val accent = Color(AppThemeManager.getAccentColor(context))
    val palette = paletteFor(theme, accent, appColors.bg, appColors.surface, appColors.line)
    val brightnessFactor = (brightnessOverride ?: skinBrightness).coerceIn(30, 100) / 100f
    val bezelAlpha = imageBezelOpacity.coerceIn(30, 100) / 100f
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wInt = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(1)
        val hInt = with(density) { maxHeight.toPx() }.toInt().coerceAtLeast(1)

        val loadedBmp = bezelBmp?.takeIf { !it.isRecycled }
        val loadedDef = activeBezel

        val cachedBitmap = remember(
            wInt,
            hInt,
            useImageBezel,
            loadedDef?.cacheKey,
            loadedBmp,
            bezelAlpha,
            theme,
            rect.x,
            rect.y,
            rect.width,
            rect.height,
            brightnessFactor,
            accent,
            appColors.bg,
            appColors.surface,
            appColors.line,
        ) {
            ImageBitmap(wInt, hInt).also { bmp ->
                val drawScope = CanvasDrawScope()
                drawScope.draw(
                    density = density,
                    layoutDirection = layoutDirection,
                    canvas = ComposeCanvas(bmp),
                    size = Size(wInt.toFloat(), hInt.toFloat()),
                ) {
                    if (useImageBezel && loadedDef != null && loadedBmp != null) {
                        drawArtisticImageBezelFrame(
                            w = wInt.toFloat(),
                            h = hInt.toFloat(),
                            viewport = rect,
                            bezel = loadedDef,
                            bezelTitle = BezelRepository.localizedTitle(context, loadedDef),
                            bmp = loadedBmp,
                            alphaFactor = bezelAlpha,
                        )
                    } else if (use3dSkin && theme != SaturnSkinTheme.NONE) {
                        drawSaturn3dConsoleFrame(
                            viewport = rect,
                            palette = palette,
                            brightness = brightnessFactor,
                        )
                    }
                }
            }
        }

        val pulseAlpha = if (use3dSkin && theme != SaturnSkinTheme.NONE) {
            val inf = rememberInfiniteTransition(label = "saturn_skin_led")
            inf.animateFloat(
                initialValue = 0.25f,
                targetValue = 0.92f,
                animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
                label = "led_pulse",
            ).value
        } else {
            0f
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawImage(cachedBitmap)
            if (pulseAlpha > 0f) {
                val ledR = (size.minDimension * 0.008f).coerceIn(3f, 7f)
                val lx = (rect.x + rect.width * 0.12f).coerceIn(ledR * 2f, size.width - ledR * 2f)
                val ly = (rect.y + rect.height + ledR * 3f).coerceAtMost(size.height - ledR * 2f)
                drawCircle(color = palette.powerLed.copy(alpha = pulseAlpha), radius = ledR, center = Offset(lx, ly))
                drawCircle(color = palette.powerLed.copy(alpha = pulseAlpha * 0.35f), radius = ledR * 2.2f, center = Offset(lx, ly))
            }
        }
    }
}

private fun Color.scaleRgb(factor: Float): Color = Color(
    red = (red * factor).coerceIn(0f, 1f),
    green = (green * factor).coerceIn(0f, 1f),
    blue = (blue * factor).coerceIn(0f, 1f),
    alpha = alpha,
)

private fun parseBezelAccent(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF38BDF8))

private fun DrawScope.drawArtisticImageBezelFrame(
    w: Float,
    h: Float,
    viewport: Rect,
    bezel: ImageBezelDef,
    bezelTitle: String,
    bmp: Bitmap,
    alphaFactor: Float,
) {
    val vx = viewport.x.toFloat()
    val vy = viewport.y.toFloat()
    val vw = viewport.width.toFloat()
    val vh = viewport.height.toFloat()
    val vRight = vx + vw
    val vBottom = vy + vh

    val bw = bmp.width.coerceAtLeast(4)
    val bh = bmp.height.coerceAtLeast(4)
    val usePortraitMetrics = (w < h) &&
        bezel.portraitAssetFile.isNotBlank() &&
        bezel.portraitCutRight > bezel.portraitCutLeft &&
        bezel.portraitCutBottom > bezel.portraitCutTop
    val refW = if (usePortraitMetrics) bezel.portraitCanvasW.coerceAtLeast(1) else bezel.canvasW.coerceAtLeast(1)
    val refH = if (usePortraitMetrics) bezel.portraitCanvasH.coerceAtLeast(1) else bezel.canvasH.coerceAtLeast(1)
    val rawCutL = if (usePortraitMetrics) bezel.portraitCutLeft else bezel.cutLeft
    val rawCutT = if (usePortraitMetrics) bezel.portraitCutTop else bezel.cutTop
    val rawCutR = if (usePortraitMetrics) bezel.portraitCutRight else bezel.cutRight
    val rawCutB = if (usePortraitMetrics) bezel.portraitCutBottom else bezel.cutBottom
    val sx = bw.toFloat() / refW
    val sy = bh.toFloat() / refH
    val cLeft = (rawCutL * sx).roundToInt().coerceIn(1, bw - 2)
    val cTop = (rawCutT * sy).roundToInt().coerceIn(0, bh - 2)
    val cRight = (rawCutR * sx).roundToInt().coerceIn(cLeft + 1, bw - 1)
    val cBottom = (rawCutB * sy).roundToInt().coerceIn(cTop + 1, bh)

    val accent = parseBezelAccent(bezel.accentHex)
    val dim = 1.0f
    val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = (alphaFactor * 255f).roundToInt().coerceIn(40, 255)
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(dim, dim, dim, 1f) })
    }

    val cutoutPath = Path().apply {
        addRoundRect(
            RoundRect(
                left = vx,
                top = vy,
                right = vRight,
                bottom = vBottom,
                cornerRadius = CornerRadius(4f, 4f),
            ),
        )
    }

    clipPath(path = cutoutPath, clipOp = ClipOp.Difference) {
        if (w >= h) {
            // Landscape / Ultrawide: full-height proportional artwork pillars + smooth studio outer rails
            val pillarScale = h / bh.toFloat().coerceAtLeast(1f)
            val leftPillarW = (cLeft * pillarScale).coerceAtLeast(1f)
            val rightPillarW = ((bw - cRight) * pillarScale).coerceAtLeast(1f)
            val pillarLeft = vx - leftPillarW
            val pillarRight = vRight + rightPillarW

            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF070A10).copy(alpha = alphaFactor),
                        Color(0xFF0E131D).copy(alpha = alphaFactor),
                        Color(0xFF070A10).copy(alpha = alphaFactor),
                    ),
                ),
                size = Size(w, h),
            )

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas

                // Left hardware artwork pillar at full height h, clipped cleanly inside [0 .. vx]
                if (vx > 0.5f && cLeft > 0) {
                    nc.save()
                    nc.clipRect(0f, 0f, vx, h)
                    nc.drawBitmap(bmp, AndroidRect(0, 0, cLeft, bh), AndroidRectF(pillarLeft, 0f, vx, h), bezelPaint)
                    nc.restore()
                }

                // Right hardware artwork pillar at full height h, clipped cleanly inside [vRight .. w]
                if (vRight < w - 0.5f && bw - cRight > 0) {
                    nc.save()
                    nc.clipRect(vRight, 0f, w, h)
                    nc.drawBitmap(bmp, AndroidRect(cRight, 0, bw, bh), AndroidRectF(vRight, 0f, pillarRight, h), bezelPaint)
                    nc.restore()
                }

                // Top and bottom frame bars between [vx .. vRight]
                if (vy > 0.5f) {
                    if (cTop >= 4 && vy <= cTop * pillarScale * 1.8f) {
                        nc.drawBitmap(bmp, AndroidRect(cLeft, 0, cRight, cTop), AndroidRectF(vx, 0f, vRight, vy), bezelPaint)
                    } else {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF070A11).copy(alpha = alphaFactor),
                                    Color(0xFF101622).copy(alpha = alphaFactor),
                                ),
                                startY = 0f,
                                endY = vy,
                            ),
                            topLeft = Offset(vx, 0f),
                            size = Size(vw, vy),
                        )
                        drawLine(
                            color = accent.copy(alpha = 0.55f * alphaFactor),
                            start = Offset(vx, vy - 1f),
                            end = Offset(vRight, vy - 1f),
                            strokeWidth = 1.5f,
                        )
                    }
                }
                if (vBottom < h - 0.5f) {
                    val botH = h - vBottom
                    val srcBotH = bh - cBottom
                    if (srcBotH >= 4 && botH <= srcBotH * pillarScale * 1.8f) {
                        nc.drawBitmap(bmp, AndroidRect(cLeft, cBottom, cRight, bh), AndroidRectF(vx, vBottom, vRight, h), bezelPaint)
                    } else {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF101622).copy(alpha = alphaFactor),
                                    Color(0xFF070A11).copy(alpha = alphaFactor),
                                ),
                                startY = vBottom,
                                endY = h,
                            ),
                            topLeft = Offset(vx, vBottom),
                            size = Size(vw, botH),
                        )
                        drawLine(
                            color = accent.copy(alpha = 0.55f * alphaFactor),
                            start = Offset(vx, vBottom + 1f),
                            end = Offset(vRight, vBottom + 1f),
                            strokeWidth = 1.5f,
                        )
                    }
                }
            }

            // Ultrawide outer studio rails with smooth 28% outer-edge feather (no mirrored seam)
            if (pillarLeft > 2f) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF06090F).copy(alpha = alphaFactor),
                            Color(0xFF0C111B).copy(alpha = alphaFactor),
                        ),
                        startX = 0f,
                        endX = pillarLeft,
                    ),
                    topLeft = Offset(0f, 0f),
                    size = Size(pillarLeft, h),
                )
                drawLine(
                    color = accent.copy(alpha = 0.28f * alphaFactor),
                    start = Offset(0f, 6f),
                    end = Offset(pillarLeft, 6f),
                    strokeWidth = 1.5f,
                )
                drawLine(
                    color = accent.copy(alpha = 0.28f * alphaFactor),
                    start = Offset(0f, h - 6f),
                    end = Offset(pillarLeft, h - 6f),
                    strokeWidth = 1.5f,
                )
                val featherEnd = (pillarLeft + leftPillarW * 0.28f).coerceAtMost(vx)
                if (featherEnd > pillarLeft + 1f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF0C111B).copy(alpha = alphaFactor),
                                Color.Transparent,
                            ),
                            startX = pillarLeft,
                            endX = featherEnd,
                        ),
                        topLeft = Offset(pillarLeft, 0f),
                        size = Size(featherEnd - pillarLeft, h),
                    )
                }
            }
            if (pillarRight < w - 2f) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF0C111B).copy(alpha = alphaFactor),
                            Color(0xFF06090F).copy(alpha = alphaFactor),
                        ),
                        startX = pillarRight,
                        endX = w,
                    ),
                    topLeft = Offset(pillarRight, 0f),
                    size = Size(w - pillarRight, h),
                )
                drawLine(
                    color = accent.copy(alpha = 0.28f * alphaFactor),
                    start = Offset(pillarRight, 6f),
                    end = Offset(w, 6f),
                    strokeWidth = 1.5f,
                )
                drawLine(
                    color = accent.copy(alpha = 0.28f * alphaFactor),
                    start = Offset(pillarRight, h - 6f),
                    end = Offset(w, h - 6f),
                    strokeWidth = 1.5f,
                )
                val featherStart = (pillarRight - rightPillarW * 0.28f).coerceAtLeast(vRight)
                if (pillarRight > featherStart + 1f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF0C111B).copy(alpha = alphaFactor),
                            ),
                            startX = featherStart,
                            endX = pillarRight,
                        ),
                        topLeft = Offset(featherStart, 0f),
                        size = Size(pillarRight - featherStart, h),
                    )
                }
            }
        } else {
            // Portrait: Top Marquee Header + slim Left/Right rails + compact Chin strictly above touch deck
            val marqueeH = vy.coerceAtLeast(1f)
            val chinH = (vh * 0.068f).coerceIn(18f, 36f)
            val chinBottom = (vBottom + chinH).coerceAtMost(h)
            val darkMetalTop = Color(0xFF1B202C).copy(alpha = alphaFactor)
            val darkMetalBot = Color(0xFF0D1018).copy(alpha = alphaFactor)

            drawRect(
                brush = Brush.verticalGradient(listOf(darkMetalBot, darkMetalTop)),
                topLeft = Offset(0f, 0f),
                size = Size(w, marqueeH),
            )
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val wingW = (w * 0.30f).coerceAtLeast(24f)
                val wingPaint = Paint(bezelPaint).apply { alpha = (alphaFactor * 175f).roundToInt().coerceIn(30, 220) }
                nc.drawBitmap(bmp, AndroidRect(0, (bh * 0.12f).toInt(), cLeft, (bh * 0.88f).toInt().coerceAtLeast(2)), AndroidRectF(0f, 0f, wingW, marqueeH), wingPaint)
                nc.drawBitmap(bmp, AndroidRect(cRight, (bh * 0.12f).toInt(), bw, (bh * 0.88f).toInt().coerceAtLeast(2)), AndroidRectF(w - wingW, 0f, w, marqueeH), wingPaint)
            }
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(Color.Black.copy(alpha = 0.15f * alphaFactor), Color(0xFF0D111A).copy(alpha = 0.88f * alphaFactor), Color.Black.copy(alpha = 0.15f * alphaFactor)),
                ),
                topLeft = Offset(0f, 0f),
                size = Size(w, marqueeH),
            )
            drawLine(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.85f * alphaFactor), Color.Transparent)),
                start = Offset(0f, marqueeH - 1.5f),
                end = Offset(w, marqueeH - 1.5f),
                strokeWidth = 2.2f,
            )

            if (marqueeH >= 28f) {
                val badgeH = (marqueeH * 0.36f).coerceIn(18f, 26f)
                val badgeW = (w * 0.72f).coerceAtMost(420f)
                val badgeLeft = (w - badgeW) * 0.5f
                val badgeTop = (marqueeH - badgeH - 7f).coerceAtLeast(2f)
                drawRoundRect(
                    color = Color(0xFF0A0E16).copy(alpha = 0.88f * alphaFactor),
                    topLeft = Offset(badgeLeft, badgeTop),
                    size = Size(badgeW, badgeH),
                    cornerRadius = CornerRadius(badgeH * 0.45f, badgeH * 0.45f),
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.62f * alphaFactor),
                    topLeft = Offset(badgeLeft, badgeTop),
                    size = Size(badgeW, badgeH),
                    cornerRadius = CornerRadius(badgeH * 0.45f, badgeH * 0.45f),
                    style = Stroke(width = 1.3f),
                )
                drawIntoCanvas { canvas ->
                    val fontSize = (badgeH * 0.50f).coerceIn(9.5f, 14f)
                    val paint = Paint().apply {
                        isAntiAlias = true
                        color = Color(0xFFF8FAFC).copy(alpha = 0.94f * alphaFactor).toArgb()
                        textAlign = Paint.Align.CENTER
                        textSize = fontSize
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        letterSpacing = 0.04f
                    }
                    val baseline = badgeTop + badgeH * 0.5f - (paint.descent() + paint.ascent()) * 0.5f
                    canvas.nativeCanvas.drawText(bezelTitle, w * 0.5f, baseline, paint)
                }
            }

            if (vx > 0.5f) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(darkMetalBot, darkMetalTop), startX = 0f, endX = vx),
                    topLeft = Offset(0f, vy),
                    size = Size(vx, vh),
                )
                drawLine(accent.copy(alpha = 0.65f * alphaFactor), Offset(1.5f, vy), Offset(1.5f, vBottom), strokeWidth = 2f)
            }
            if (vRight < w - 0.5f) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(darkMetalTop, darkMetalBot), startX = vRight, endX = w),
                    topLeft = Offset(vRight, vy),
                    size = Size(w - vRight, vh),
                )
                drawLine(accent.copy(alpha = 0.65f * alphaFactor), Offset(w - 1.5f, vy), Offset(w - 1.5f, vBottom), strokeWidth = 2f)
            }

            val actualChinH = (chinBottom - vBottom).coerceAtLeast(1f)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(darkMetalTop, darkMetalBot), startY = vBottom, endY = chinBottom),
                topLeft = Offset(0f, vBottom),
                size = Size(w, actualChinH),
                cornerRadius = CornerRadius(12f, 12f),
            )
            drawLine(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.85f * alphaFactor), Color.Transparent)),
                start = Offset(12f, chinBottom - 1.5f),
                end = Offset(w - 12f, chinBottom - 1.5f),
                strokeWidth = 2.0f,
            )
        }
    }

    drawRoundRect(
        color = accent.copy(alpha = 0.42f * alphaFactor),
        topLeft = Offset(vx - 1f, vy - 1f),
        size = Size(vw + 2f, vh + 2f),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 2.0f),
    )
}

private fun DrawScope.drawSaturn3dConsoleFrame(
    viewport: Rect,
    palette: SaturnSkinPalette,
    brightness: Float,
) {
    val vx = viewport.x.toFloat()
    val vy = viewport.y.toFloat()
    val vw = viewport.width.toFloat()
    val vh = viewport.height.toFloat()
    val isTranslucentShell = palette.translucentAlpha < 0.99f
    val alpha = if (isTranslucentShell) palette.translucentAlpha.coerceIn(0.45f, 0.96f) else 1f
    val dimAlpha = ((1f - brightness).coerceIn(0f, 0.70f)) * 0.85f
    val isPortrait = size.height >= size.width

    val cutoutPath = Path().apply {
        addRoundRect(
            RoundRect(
                left = vx,
                top = vy,
                right = vx + vw,
                bottom = vy + vh,
                cornerRadius = CornerRadius(6f, 6f),
            ),
        )
    }

    // Render all shell body and hardware details strictly OUTSIDE rounded screen cutout
    clipPath(path = cutoutPath, clipOp = ClipOp.Difference) {
        // 1. Chassis gradient shell (full hue fidelity)
        val shellBrush = Brush.linearGradient(
            colors = listOf(
                palette.bodyPrimary.copy(alpha = alpha),
                palette.bodySecondary.copy(alpha = alpha),
                palette.bodyPrimary.copy(alpha = alpha * 0.94f),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        drawRect(brush = shellBrush)

        // 2. Family-specific micro-texture / skeleton motherboard layer
        when (palette.style) {
            SaturnHardwareStyle.SKELETON_CLEAR -> drawSkeletonMotherboard(palette, alpha)
            SaturnHardwareStyle.HI_SATURN_METAL -> drawBrushedMetalGrain(palette, alpha)
            SaturnHardwareStyle.AURORA_PRO -> drawCarbonMicroWeave(palette, alpha)
            else -> Unit
        }

        // 3. Ambient curved top specular sheen
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    palette.trimHighlight.copy(alpha = 0.16f * alpha),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = size.height * 0.24f,
            ),
        )

        // 4. Outer chassis perimeter bevel
        drawRect(
            color = palette.innerBevelDark.copy(alpha = 0.65f * alpha),
            topLeft = Offset(1f, 1f),
            size = Size((size.width - 2f).coerceAtLeast(1f), (size.height - 2f).coerceAtLeast(1f)),
            style = Stroke(width = 2.5f),
        )

        // 5. Top bay / hood hardware details
        if (vy > 22f) {
            drawSaturnTopBayDetails(vx, vy, vw, palette, alpha)
        }

        // 6. Portrait Console Deck or Landscape Side Wings
        if (isPortrait) {
            drawPortraitConsoleDeck(
                deckTopY = vy + vh,
                palette = palette,
                alpha = alpha,
            )
        } else {
            drawLandscapeWingDetails(
                vx = vx,
                vy = vy,
                vw = vw,
                vh = vh,
                palette = palette,
                alpha = alpha,
            )
        }

        // 7. Hue-preserving brightness veil outside game viewport
        if (dimAlpha > 0.01f) {
            drawRect(color = Color.Black.copy(alpha = dimAlpha))
        }
    }

    // 8. Multi-layer 3D beveled recessed display bezel around game cutout + screen glass glint
    drawScreenWellBezel(vx, vy, vw, vh, palette, alpha)
    val glintPath = Path().apply {
        moveTo(vx + 3f, vy + 3f)
        lineTo(vx + min(vw * 0.24f, 64f), vy + 3f)
        lineTo(vx + 3f, vy + min(vh * 0.22f, 48f))
        close()
    }
    drawPath(glintPath, color = Color.White.copy(alpha = 0.08f * alpha))
}

private fun DrawScope.drawSkeletonMotherboard(
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    val pcbAlpha = (alpha * 0.42f).coerceIn(0.18f, 0.55f)
    val traceColor = Color(0xFFD9A441).copy(alpha = 0.34f * alpha)
    val icColor = Color(0xFF0A0E14).copy(alpha = 0.72f * alpha)
    val pinColor = Color(0xFFCBD5E1).copy(alpha = 0.55f * alpha)

    // Exposed emerald/slate PCB backing layer
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFF0F3D2E).copy(alpha = pcbAlpha),
                Color(0xFF091B18).copy(alpha = pcbAlpha * 0.9f),
            ),
            center = Offset(size.width * 0.5f, size.height * 0.55f),
            radius = size.maxDimension * 0.65f,
        ),
    )

    // Bus trace bundles (vertical + angled 45-deg PCB tracks)
    val cols = 6
    val stepX = (size.width / (cols + 1)).coerceAtLeast(24f)
    for (i in 1..cols) {
        val bx = stepX * i
        drawLine(
            color = traceColor,
            start = Offset(bx, 8f),
            end = Offset(bx, size.height * 0.48f),
            strokeWidth = 1.4f,
        )
        drawLine(
            color = traceColor,
            start = Offset(bx, size.height * 0.48f),
            end = Offset(bx + 18f, size.height * 0.54f),
            strokeWidth = 1.4f,
        )
        drawLine(
            color = traceColor,
            start = Offset(bx + 18f, size.height * 0.54f),
            end = Offset(bx + 18f, size.height - 12f),
            strokeWidth = 1.4f,
        )
        // Gold test vias
        drawCircle(color = traceColor, radius = 2.6f, center = Offset(bx, size.height * 0.48f))
    }

    // Saturn dual SH-2 CPUs & VDP1/VDP2/SCSP IC packages in lower corners
    val chipSize = min(size.width * 0.14f, 44f).coerceAtLeast(18f)
    val chips = listOf(
        Offset(size.width * 0.12f, size.height * 0.66f),
        Offset(size.width * 0.74f, size.height * 0.66f),
        Offset(size.width * 0.16f, size.height * 0.84f),
        Offset(size.width * 0.70f, size.height * 0.84f),
    )
    for (pos in chips) {
        drawRect(color = icColor, topLeft = pos, size = Size(chipSize, chipSize))
        drawRect(
            color = palette.trimHighlight.copy(alpha = 0.25f * alpha),
            topLeft = pos,
            size = Size(chipSize, chipSize),
            style = Stroke(1.1f),
        )
        val pins = 5
        val gap = chipSize / (pins + 1)
        for (p in 1..pins) {
            val d = p * gap
            drawLine(pinColor, Offset(pos.x + d, pos.y - 3f), Offset(pos.x + d, pos.y), strokeWidth = 1.3f)
            drawLine(pinColor, Offset(pos.x + d, pos.y + chipSize), Offset(pos.x + d, pos.y + chipSize + 3f), strokeWidth = 1.3f)
            drawLine(pinColor, Offset(pos.x - 3f, pos.y + d), Offset(pos.x, pos.y + d), strokeWidth = 1.3f)
            drawLine(pinColor, Offset(pos.x + chipSize, pos.y + d), Offset(pos.x + chipSize + 3f, pos.y + d), strokeWidth = 1.3f)
        }
    }

    // Corner brass acrylic screw bosses + translucent CD optical laser head sled
    val laserCenter = Offset(size.width * 0.5f, size.height * 0.72f)
    drawLine(
        color = pinColor,
        start = Offset(laserCenter.x - 16f, laserCenter.y - 12f),
        end = Offset(laserCenter.x - 16f, laserCenter.y + 12f),
        strokeWidth = 2.2f,
    )
    drawLine(
        color = pinColor,
        start = Offset(laserCenter.x + 16f, laserCenter.y - 12f),
        end = Offset(laserCenter.x + 16f, laserCenter.y + 12f),
        strokeWidth = 2.2f,
    )
    drawCircle(color = Color(0xFF1F2937).copy(alpha = 0.65f * alpha), radius = 9f, center = laserCenter)
    drawCircle(color = Color(0xFFEF4444).copy(alpha = 0.75f * alpha), radius = 4f, center = laserCenter)
    drawCircle(color = Color.White.copy(alpha = 0.70f * alpha), radius = 1.5f, center = laserCenter)

    val bossInset = 14f
    val bosses = listOf(
        Offset(bossInset, bossInset),
        Offset(size.width - bossInset, bossInset),
        Offset(bossInset, size.height - bossInset),
        Offset(size.width - bossInset, size.height - bossInset),
    )
    for (b in bosses) {
        drawCircle(color = Color(0xFF94A3B8).copy(alpha = 0.55f * alpha), radius = 5f, center = b)
        drawCircle(color = Color.Black.copy(alpha = 0.45f * alpha), radius = 2.5f, center = b)
    }
}

private fun DrawScope.drawBrushedMetalGrain(
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    val lineColor = palette.trimHighlight.copy(alpha = 0.055f * alpha)
    val darkColor = Color.Black.copy(alpha = 0.07f * alpha)
    var y = 6f
    var idx = 0
    while (y < size.height) {
        drawLine(
            color = if ((idx and 1) == 0) lineColor else darkColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1f,
        )
        y += 6f
        idx++
    }
}

private fun DrawScope.drawCarbonMicroWeave(
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    val rib = palette.trimHighlight.copy(alpha = 0.045f * alpha)
    val step = 18f
    var x = -size.height
    while (x < size.width + size.height) {
        drawLine(
            color = rib,
            start = Offset(x, 0f),
            end = Offset(x + size.height * 0.55f, size.height),
            strokeWidth = 1.2f,
        )
        x += step
    }
}

private fun DrawScope.drawScreenWellBezel(
    vx: Float,
    vy: Float,
    vw: Float,
    vh: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    val outerPad = (min(size.minDimension * 0.022f, 11f)).coerceAtLeast(4f)
    val frameStroke = (outerPad * 0.68f).coerceAtLeast(2.5f)
    val frameOff = outerPad - frameStroke * 0.5f

    // 1. Deep outer chassis shadow bevel
    drawRoundRect(
        color = palette.screenRim.copy(alpha = 0.94f * alpha),
        topLeft = Offset((vx - frameOff).coerceAtLeast(0f), (vy - frameOff).coerceAtLeast(0f)),
        size = Size(vw + frameOff * 2f, vh + frameOff * 2f),
        cornerRadius = CornerRadius(outerPad * 1.1f, outerPad * 1.1f),
        style = Stroke(width = frameStroke),
    )

    // 2. Top-left shadow / bottom-right specular bevel catch
    val bevelInset = outerPad
    drawLine(
        color = palette.innerBevelDark.copy(alpha = 0.78f * alpha),
        start = Offset((vx - bevelInset).coerceAtLeast(0f), (vy - bevelInset).coerceAtLeast(0f)),
        end = Offset((vx + vw + bevelInset).coerceAtMost(size.width), (vy - bevelInset).coerceAtLeast(0f)),
        strokeWidth = 1.5f,
    )
    drawLine(
        color = palette.innerBevelDark.copy(alpha = 0.78f * alpha),
        start = Offset((vx - bevelInset).coerceAtLeast(0f), (vy - bevelInset).coerceAtLeast(0f)),
        end = Offset((vx - bevelInset).coerceAtLeast(0f), (vy + vh + bevelInset).coerceAtMost(size.height)),
        strokeWidth = 1.5f,
    )
    drawLine(
        color = palette.trimHighlight.copy(alpha = 0.45f * alpha),
        start = Offset((vx - bevelInset).coerceAtLeast(0f), (vy + vh + bevelInset).coerceAtMost(size.height)),
        end = Offset((vx + vw + bevelInset).coerceAtMost(size.width), (vy + vh + bevelInset).coerceAtMost(size.height)),
        strokeWidth = 1.4f,
    )
    drawLine(
        color = palette.trimHighlight.copy(alpha = 0.45f * alpha),
        start = Offset((vx + vw + bevelInset).coerceAtMost(size.width), (vy - bevelInset).coerceAtLeast(0f)),
        end = Offset((vx + vw + bevelInset).coerceAtMost(size.width), (vy + vh + bevelInset).coerceAtMost(size.height)),
        strokeWidth = 1.4f,
    )

    // 3. Inner metallic/neon hairline framing the actual video pixels
    if (palette.style == SaturnHardwareStyle.AURORA_PRO) {
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    palette.bezelAccent.copy(alpha = 0.92f * alpha),
                    palette.trimHighlight.copy(alpha = 0.85f * alpha),
                    palette.bezelAccent.copy(alpha = 0.92f * alpha),
                ),
                start = Offset(vx, vy),
                end = Offset(vx + vw, vy + vh),
            ),
            topLeft = Offset(vx - 1.2f, vy - 1.2f),
            size = Size(vw + 2.4f, vh + 2.4f),
            cornerRadius = CornerRadius(4f, 4f),
            style = Stroke(width = 2.0f),
        )
    } else {
        drawRoundRect(
            color = palette.bezelAccent.copy(alpha = 0.62f * alpha),
            topLeft = Offset(vx - 1.2f, vy - 1.2f),
            size = Size(vw + 2.4f, vh + 2.4f),
            cornerRadius = CornerRadius(4f, 4f),
            style = Stroke(width = 1.8f),
        )
    }
}

private fun DrawScope.drawSaturnTopBayDetails(
    vx: Float,
    vy: Float,
    vw: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    // Stepped cartridge bay / arcade marquee bay above screen
    val slotW = (vw * 0.36f).coerceAtLeast(48f)
    val slotX = vx + (vw - slotW) / 2f
    val slotY = (vy * 0.20f).coerceAtLeast(5f)
    val slotH = (vy * 0.28f).coerceIn(7f, 18f)

    if (palette.style == SaturnHardwareStyle.ARCADE_CAB) {
        // Arcade cabinet top marquee stripe + hex bolts
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    palette.bezelAccent.copy(alpha = 0.85f * alpha),
                    palette.trimHighlight.copy(alpha = 0.65f * alpha),
                    palette.bezelAccent.copy(alpha = 0.85f * alpha),
                ),
            ),
            topLeft = Offset(slotX - vw * 0.12f, slotY),
            size = Size(slotW + vw * 0.24f, slotH),
            cornerRadius = CornerRadius(5f, 5f),
        )
    } else {
        // Recessed stepped Saturn Expansion Cartridge door
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.42f * alpha),
            topLeft = Offset(slotX, slotY),
            size = Size(slotW, slotH),
            cornerRadius = CornerRadius(4f, 4f),
        )
        drawRoundRect(
            color = palette.trimHighlight.copy(alpha = 0.32f * alpha),
            topLeft = Offset(slotX + 2f, slotY + 2f),
            size = Size((slotW - 4f).coerceAtLeast(8f), (slotH - 4f).coerceAtLeast(4f)),
            cornerRadius = CornerRadius(3f, 3f),
            style = Stroke(width = 1.3f),
        )
    }

    // Family-specific left/right top bezel trim
    val ribSpan = (vy * 0.34f).coerceIn(10f, 34f)
    for (i in 0..4) {
        val off = i * 7.5f
        if (vx + off + 16f < slotX - 8f) {
            drawLine(
                color = Color.Black.copy(alpha = 0.34f * alpha),
                start = Offset(vx + off, vy - ribSpan),
                end = Offset(vx + off + 10f, vy - 5f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = palette.trimHighlight.copy(alpha = 0.18f * alpha),
                start = Offset(vx + off + 1f, vy - ribSpan),
                end = Offset(vx + off + 11f, vy - 5f),
                strokeWidth = 1.0f,
                cap = StrokeCap.Round,
            )
        }
        val rx = vx + vw - off
        if (rx - 16f > slotX + slotW + 8f) {
            drawLine(
                color = Color.Black.copy(alpha = 0.34f * alpha),
                start = Offset(rx, vy - ribSpan),
                end = Offset(rx - 10f, vy - 5f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
        }
    }

    // Power & CD Access Chrome-Ringed LEDs
    val ledY = (vy - 12f).coerceAtLeast(10f)
    val pwrCenter = Offset((vx + vw - 22f).coerceAtMost(size.width - 14f), ledY)
    val accCenter = Offset(pwrCenter.x - 18f, ledY)
    drawGlowLed(pwrCenter, palette.powerLed, alpha, radius = 4.2f)
    drawGlowLed(accCenter, palette.accessLed, alpha, radius = 3.6f)
}

private fun DrawScope.drawPortraitConsoleDeck(
    deckTopY: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    val deckH = (size.height - deckTopY).coerceAtLeast(0f)
    if (deckH < 36f) return

    val cx = size.width / 2f
    // Upper Saturn swooping console deck contour
    val ridgeY = deckTopY + min(20f, deckH * 0.08f)
    val swoop = Path().apply {
        moveTo(0f, ridgeY + 7f)
        quadraticTo(cx * 0.45f, ridgeY - 9f, cx, ridgeY)
        quadraticTo(size.width - cx * 0.45f, ridgeY - 9f, size.width, ridgeY + 7f)
    }
    drawPath(swoop, color = Color.Black.copy(alpha = 0.48f * alpha), style = Stroke(width = 3.8f))
    drawPath(swoop, color = palette.trimHighlight.copy(alpha = 0.32f * alpha), style = Stroke(width = 1.4f))

    val cdRadius = min(size.width * 0.24f, deckH * 0.34f).coerceAtLeast(24f)
    val cdCenter = Offset(cx, deckTopY + deckH * 0.36f)

    when (palette.style) {
        SaturnHardwareStyle.ARCADE_CAB -> {
            // CRT Studio / Arcade speaker grille perforations & calibration dials
            drawArcadeCabinetDeck(cdCenter, cdRadius, palette, alpha)
        }
        SaturnHardwareStyle.AURORA_PRO -> {
            // Sculpted CD drive bay + glowing Saturn planet & tilted orbital ring
            drawCdLidBase(cdCenter, cdRadius, palette, alpha, recessed = false)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.bezelAccent.copy(alpha = 0.32f * alpha), Color.Transparent),
                    center = cdCenter,
                    radius = cdRadius * 0.72f,
                ),
                radius = cdRadius * 0.72f,
                center = cdCenter,
            )
            rotate(degrees = -18f, pivot = cdCenter) {
                drawOval(
                    color = palette.bezelAccent.copy(alpha = 0.75f * alpha),
                    topLeft = Offset(cdCenter.x - cdRadius * 0.78f, cdCenter.y - cdRadius * 0.22f),
                    size = Size(cdRadius * 1.56f, cdRadius * 0.44f),
                    style = Stroke(width = 2.6f),
                )
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.trimHighlight.copy(alpha = 0.55f * alpha), palette.bezelAccent.copy(alpha = 0.40f * alpha)),
                    center = Offset(cdCenter.x - cdRadius * 0.14f, cdCenter.y - cdRadius * 0.14f),
                    radius = cdRadius * 0.36f,
                ),
                radius = cdRadius * 0.36f,
                center = cdCenter,
            )
        }
        else -> {
            // Classic Sega Saturn circular CD-ROM Drive Lid
            drawCdLidBase(
                cdCenter = cdCenter,
                cdRadius = cdRadius,
                palette = palette,
                alpha = alpha,
                recessed = palette.style == SaturnHardwareStyle.MODEL1_OVAL || palette.style == SaturnHardwareStyle.HI_SATURN_METAL,
            )
            // Center spindle disc hub / Saturn orbit logo motif
            drawCircle(
                color = palette.bezelAccent.copy(alpha = 0.24f * alpha),
                radius = cdRadius * 0.42f,
                center = cdCenter,
                style = Stroke(width = 1.6f),
            )
            drawOval(
                color = palette.bezelAccent.copy(alpha = 0.45f * alpha),
                topLeft = Offset(cdCenter.x - cdRadius * 0.55f, cdCenter.y - cdRadius * 0.17f),
                size = Size(cdRadius * 1.10f, cdRadius * 0.34f),
                style = Stroke(width = 2.0f),
            )
            if (palette.style == SaturnHardwareStyle.HI_SATURN_METAL) {
                // Brushed VCD badge pill on lower CD lid edge
                drawRoundRect(
                    color = palette.bezelAccent.copy(alpha = 0.55f * alpha),
                    topLeft = Offset(cdCenter.x - cdRadius * 0.32f, cdCenter.y + cdRadius * 0.42f),
                    size = Size(cdRadius * 0.64f, 7f),
                    cornerRadius = CornerRadius(3.5f, 3.5f),
                )
            }
        }
    }

    // Left Hardware Buttons (Oval on Model 1 / Hi-V / Aurora, Round on Model 2 / Arcade)
    val btnY = cdCenter.y - cdRadius * 0.35f
    val btnX = (cx - cdRadius - min(42f, size.width * 0.12f)).coerceAtLeast(18f)
    when (palette.style) {
        SaturnHardwareStyle.MODEL2_ROUND, SaturnHardwareStyle.ARCADE_CAB -> {
            drawCircle(color = Color.Black.copy(alpha = 0.45f * alpha), radius = 12f, center = Offset(btnX, btnY))
            drawCircle(color = palette.ovalButtonColor.copy(alpha = alpha), radius = 10f, center = Offset(btnX, btnY))
            drawCircle(color = palette.trimHighlight.copy(alpha = 0.50f * alpha), radius = 10f, center = Offset(btnX, btnY), style = Stroke(1.4f))
            drawCircle(color = Color.Black.copy(alpha = 0.40f * alpha), radius = 10.5f, center = Offset(btnX, btnY + 28f))
            drawCircle(color = palette.ovalButtonColor.copy(alpha = 0.9f * alpha), radius = 8.5f, center = Offset(btnX, btnY + 28f))
        }
        else -> {
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.45f * alpha),
                topLeft = Offset(btnX - 16f, btnY - 8f),
                size = Size(32f, 16f),
                cornerRadius = CornerRadius(8f, 8f),
            )
            drawRoundRect(
                color = palette.ovalButtonColor.copy(alpha = alpha),
                topLeft = Offset(btnX - 14f, btnY - 6f),
                size = Size(28f, 12f),
                cornerRadius = CornerRadius(6f, 6f),
            )
            drawRoundRect(
                color = palette.trimHighlight.copy(alpha = 0.45f * alpha),
                topLeft = Offset(btnX - 14f, btnY - 6f),
                size = Size(28f, 12f),
                cornerRadius = CornerRadius(6f, 6f),
                style = Stroke(1.2f),
            )
            drawRoundRect(
                color = palette.ovalButtonColor.copy(alpha = alpha * 0.85f),
                topLeft = Offset(btnX - 12f, btnY + 15f),
                size = Size(24f, 10f),
                cornerRadius = CornerRadius(5f, 5f),
            )
        }
    }

    // Right Vent Slats / Perforations + Chrome-Ringed Dual Status LEDs
    val rightX = (cx + cdRadius + 18f).coerceAtMost(size.width - 30f)
    if (palette.style == SaturnHardwareStyle.MODEL2_ROUND || palette.style == SaturnHardwareStyle.ARCADE_CAB) {
        for (row in 0..2) {
            for (col in 0..3) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.42f * alpha),
                    radius = 2.0f,
                    center = Offset(rightX + col * 6.5f, btnY + row * 7.5f),
                )
            }
        }
    } else {
        for (i in 0..3) {
            val sy = btnY + i * 7f
            drawLine(
                color = Color.Black.copy(alpha = 0.42f * alpha),
                start = Offset(rightX, sy),
                end = Offset(rightX + 22f, sy),
                strokeWidth = 2.8f,
                cap = StrokeCap.Round,
            )
        }
    }
    drawGlowLed(Offset(rightX + 4f, btnY + 36f), palette.powerLed, alpha, radius = 3.8f)
    drawGlowLed(Offset(rightX + 19f, btnY + 36f), palette.accessLed, alpha, radius = 3.4f)

    // Crisp vector hardware branding on the CD lid lower lip
    if (deckH >= 96f && palette.brandText.isNotEmpty()) {
        val brandColor = palette.trimHighlight.copy(alpha = 0.72f * alpha).toArgb()
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brandColor
            textAlign = Paint.Align.CENTER
            textSize = min(size.width * 0.036f, 15f).coerceAtLeast(8.5f)
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.14f
        }
        drawContext.canvas.nativeCanvas.drawText(
            palette.brandText,
            cx,
            cdCenter.y + cdRadius + min(18f, deckH * 0.10f),
            labelPaint,
        )
    }

    // Authentic Saturn front P1 / P2 controller port cutouts along deck bottom if height allows
    val portsY = cdCenter.y + cdRadius + min(34f, deckH * 0.22f)
    if (portsY + 18f < size.height - 8f) {
        val portW = min(size.width * 0.14f, 44f).coerceAtLeast(24f)
        val portH = 11f
        for (portOffset in listOf(-size.width * 0.22f, size.width * 0.22f)) {
            val px = cx + portOffset - portW / 2f
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.56f * alpha),
                topLeft = Offset(px, portsY),
                size = Size(portW, portH),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawRoundRect(
                color = palette.trimHighlight.copy(alpha = 0.26f * alpha),
                topLeft = Offset(px, portsY),
                size = Size(portW, portH),
                cornerRadius = CornerRadius(4f, 4f),
                style = Stroke(1.1f),
            )
            val pinStep = portW / 6f
            for (pIdx in 1..5) {
                drawCircle(
                    color = Color(0xFF94A3B8).copy(alpha = 0.55f * alpha),
                    radius = 1.1f,
                    center = Offset(px + pinStep * pIdx, portsY + portH * 0.5f),
                )
            }
        }
    }
}

private fun DrawScope.drawCdLidBase(
    cdCenter: Offset,
    cdRadius: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
    recessed: Boolean,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                palette.bodyPrimary.copy(alpha = alpha),
                palette.bodySecondary.copy(alpha = alpha * 0.96f),
            ),
            center = Offset(cdCenter.x - cdRadius * 0.22f, cdCenter.y - cdRadius * 0.22f),
            radius = cdRadius,
        ),
        radius = cdRadius,
        center = cdCenter,
    )
    drawCircle(
        color = Color.Black.copy(alpha = 0.48f * alpha),
        radius = cdRadius,
        center = cdCenter,
        style = Stroke(width = if (recessed) 4.0f else 2.6f),
    )
    drawCircle(
        color = palette.trimHighlight.copy(alpha = 0.34f * alpha),
        radius = (cdRadius - 4f).coerceAtLeast(4f),
        center = cdCenter,
        style = Stroke(width = 1.4f),
    )
}

private fun DrawScope.drawArcadeCabinetDeck(
    center: Offset,
    radius: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    // Stereo PVM/Cabinet speaker grille bay + rotary calibration dials
    val panelW = radius * 2.2f
    val panelH = radius * 1.45f
    val topLeft = Offset(center.x - panelW / 2f, center.y - panelH / 2f)
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.36f * alpha),
        topLeft = topLeft,
        size = Size(panelW, panelH),
        cornerRadius = CornerRadius(12f, 12f),
    )
    drawRoundRect(
        color = palette.bezelAccent.copy(alpha = 0.45f * alpha),
        topLeft = topLeft,
        size = Size(panelW, panelH),
        cornerRadius = CornerRadius(12f, 12f),
        style = Stroke(width = 2.0f),
    )
    // Rotary control dials in center
    val dialR = (radius * 0.28f).coerceIn(10f, 22f)
    for (dx in listOf(-panelW * 0.24f, 0f, panelW * 0.24f)) {
        val dc = Offset(center.x + dx, center.y)
        drawCircle(color = palette.ovalButtonColor.copy(alpha = alpha), radius = dialR, center = dc)
        drawCircle(color = palette.trimHighlight.copy(alpha = 0.45f * alpha), radius = dialR, center = dc, style = Stroke(1.4f))
        drawLine(
            color = palette.trimHighlight.copy(alpha = 0.85f * alpha),
            start = dc,
            end = Offset(dc.x, dc.y - dialR * 0.72f),
            strokeWidth = 2.0f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawLandscapeWingDetails(
    vx: Float,
    vy: Float,
    vw: Float,
    vh: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    val leftWingW = vx
    val rightWingX = vx + vw
    val rightWingW = size.width - rightWingX

    if (leftWingW > 24f) {
        val pad = min(14f, leftWingW * 0.14f)
        val rectW = (leftWingW - pad * 2f).coerceAtLeast(8f)
        drawRoundRect(
            color = palette.bodySecondary.copy(alpha = 0.70f * alpha),
            topLeft = Offset(pad, vy + vh * 0.10f),
            size = Size(rectW, vh * 0.80f),
            cornerRadius = CornerRadius(14f, 14f),
        )
        drawRoundRect(
            color = palette.trimHighlight.copy(alpha = 0.25f * alpha),
            topLeft = Offset(pad, vy + vh * 0.10f),
            size = Size(rectW, vh * 0.80f),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(width = 1.5f),
        )
        if (palette.style == SaturnHardwareStyle.AURORA_PRO) {
            drawLine(
                color = palette.bezelAccent.copy(alpha = 0.75f * alpha),
                start = Offset(pad + 5f, vy + vh * 0.22f),
                end = Offset(pad + 5f, vy + vh * 0.78f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
        }
    }

    if (rightWingW > 24f) {
        val pad = min(14f, rightWingW * 0.14f)
        val rectW = (rightWingW - pad * 2f).coerceAtLeast(8f)
        drawRoundRect(
            color = palette.bodySecondary.copy(alpha = 0.70f * alpha),
            topLeft = Offset(rightWingX + pad, vy + vh * 0.10f),
            size = Size(rectW, vh * 0.80f),
            cornerRadius = CornerRadius(14f, 14f),
        )
        drawRoundRect(
            color = palette.bezelAccent.copy(alpha = 0.34f * alpha),
            topLeft = Offset(rightWingX + pad, vy + vh * 0.10f),
            size = Size(rectW, vh * 0.80f),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(width = 1.5f),
        )
        if (palette.style == SaturnHardwareStyle.AURORA_PRO) {
            val lx = rightWingX + pad + rectW - 5f
            drawLine(
                color = palette.bezelAccent.copy(alpha = 0.75f * alpha),
                start = Offset(lx, vy + vh * 0.22f),
                end = Offset(lx, vy + vh * 0.78f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
        }
        // Relocate Power & CD Access LEDs onto the right wing when landscape top margin is tight (vy <= 22f)
        if (vy <= 22f) {
            val ledX = rightWingX + pad + rectW * 0.36f
            val ledY = (vy + 16f).coerceAtLeast(12f)
            drawGlowLed(Offset(ledX, ledY), palette.powerLed, alpha, radius = 3.8f)
            drawGlowLed(Offset(ledX + 16f, ledY), palette.accessLed, alpha, radius = 3.3f)
        }
    }
}

private fun DrawScope.drawGlowLed(
    center: Offset,
    color: Color,
    alpha: Float,
    radius: Float,
) {
    // 1. Soft bloom halo
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.62f * alpha), Color.Transparent),
            center = center,
            radius = radius * 2.8f,
        ),
        radius = radius * 2.8f,
        center = center,
    )
    // 2. Dark metallic socket collar
    drawCircle(
        color = Color(0xFF0A0D14).copy(alpha = 0.85f * alpha),
        radius = radius + 1.4f,
        center = center,
    )
    // 3. Chrome bezel ring
    drawCircle(
        color = Color(0xFFCBD5E1).copy(alpha = 0.42f * alpha),
        radius = radius + 1.0f,
        center = center,
        style = Stroke(width = 0.9f),
    )
    // 4. 3-stop luminous diode lens + specular pinpoint
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.85f * alpha),
                color.copy(alpha = 0.96f * alpha),
                color.copy(alpha = 0.65f * alpha),
            ),
            center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
            radius = radius,
        ),
        radius = radius,
        center = center,
    )
}
