package com.stormsaturn.emulator.ui.emulator.skin

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.ui.theme.AppThemeManager

enum class SaturnSkinTheme(val key: String, val displayName: String) {
    AURORA_AUTO_THEME("aurora_auto_theme", "STORM Aurora (Auto Theme)"),
    SATURN_MODEL1_JP_GRAY("saturn_model1_jp_gray", "Sega Saturn Model 1 (JP Gray)"),
    SATURN_MODEL1_BLACK("saturn_model1_black", "Sega Saturn Model 1 (US/EU Black)"),
    SATURN_MODEL2_JP_WHITE("saturn_model2_jp_white", "Sega Saturn Model 2 (JP White)"),
    SATURN_MODEL2_BLACK("saturn_model2_black", "Sega Saturn Model 2 (Black)"),
    SATURN_THIS_IS_COOL_SMOKE("saturn_skeleton_smoke", "Saturn This Is Cool (Skeleton)"),
    SATURN_DERBY_STALLION_CLEAR("saturn_derby_clear", "Saturn Derby Stallion (Clear)"),
    HI_SATURN_MMP1("hi_saturn_mmp1", "Hitachi Hi-Saturn MMP-1"),
    HI_SATURN_NAVI("hi_saturn_navi", "Hitachi Hi-Saturn Navi Gold"),
    V_SATURN_MODEL1("v_saturn_model1", "Victor V-Saturn Model 1"),
    V_SATURN_MODEL2("v_saturn_model2", "Victor V-Saturn Model 2"),
    SATURN_3D_CONTROL_PAD("saturn_3d_pad", "Saturn 3D Control Pad Frame"),
    SATURN_VIRTUA_STICK_PRO("saturn_virtua_stick", "Virtua Stick Pro Arcade"),
    SATURN_SAKURA_TAISEN("saturn_sakura_taisen", "Sakura Taisen Special Edition"),
    SATURN_DEV_KIT_BLUE("saturn_devkit_blue", "Saturn Sophia DevKit Blue"),
    STORM_OBSIDIAN_PRO("storm_obsidian_pro", "STORM Obsidian Pro"),
    STORM_AURORA_MIDNIGHT("storm_aurora_midnight", "STORM Aurora Midnight"),
    STORM_CYBER_NEON("storm_cyber_neon", "STORM Cyber Neon"),
    STORM_SOLAR_GOLD("storm_solar_gold", "STORM Solar Gold"),
    STORM_MATRIX_EMERALD("storm_matrix_emerald", "STORM Matrix Emerald"),
    PANZER_DRAGOON_AZURE("panzer_dragoon_azure", "Panzer Dragoon Azure"),
    NIGHTS_PURPLE_DREAM("nights_purple_dream", "NiGHTS Purple Dream"),
    RADIANT_SILVERGUN("radiant_silvergun", "Radiant Silvergun Metallic"),
    CASTLEVANIA_NOCTURNE("castlevania_nocturne", "Castlevania Nocturne Crimson"),
    SEGA_RALLY_GOLD("sega_rally_gold", "Sega Rally Championship Gold"),
    VIRTUA_FIGHTER_CARBON("virtua_fighter_carbon", "Virtua Fighter Carbon"),
    CRT_TRINITRON_PVM("crt_trinitron_pvm", "Trinitron PVM Studio Monitor"),
    ASTRO_CITY_ARCADE("astro_city_arcade", "Sega Astro City Cabinet"),
    NEW_ASTRO_CITY_LIME("new_astro_city_lime", "Sega New Astro City Lime"),
    MINIMAL_GLASS("minimal_glass", "Minimal Frosted Glass");

    companion object {
        fun fromKey(key: String?): SaturnSkinTheme {
            return entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) }
                ?: AURORA_AUTO_THEME
        }
    }
}

private data class SaturnSkinPalette(
    val bodyPrimary: Color,
    val bodySecondary: Color,
    val bezelAccent: Color,
    val trimHighlight: Color,
    val ledColor: Color,
    val screenRim: Color = Color(0xFF06080D),
    val translucentAlpha: Float = 1f,
)

private fun paletteFor(theme: SaturnSkinTheme, accentColor: Color): SaturnSkinPalette = when (theme) {
    SaturnSkinTheme.AURORA_AUTO_THEME -> SaturnSkinPalette(Color(0xFF101521), Color(0xFF07090F), accentColor, accentColor.copy(alpha = 0.6f), accentColor)
    SaturnSkinTheme.SATURN_MODEL1_JP_GRAY -> SaturnSkinPalette(Color(0xFF7B8392), Color(0xFF545B68), Color(0xFF2563EB), Color(0xFF93C5FD), Color(0xFF22C55E))
    SaturnSkinTheme.SATURN_MODEL1_BLACK -> SaturnSkinPalette(Color(0xFF1E222A), Color(0xFF111318), Color(0xFF475569), Color(0xFF94A3B8), Color(0xFF22C55E))
    SaturnSkinTheme.SATURN_MODEL2_JP_WHITE -> SaturnSkinPalette(Color(0xFFE5E9F0), Color(0xFFCBD5E1), Color(0xFF94A3B8), Color(0xFFFFFFFF), Color(0xFF10B981))
    SaturnSkinTheme.SATURN_MODEL2_BLACK -> SaturnSkinPalette(Color(0xFF151820), Color(0xFF0A0C10), Color(0xFF334155), Color(0xFF64748B), Color(0xFF22C55E))
    SaturnSkinTheme.SATURN_THIS_IS_COOL_SMOKE -> SaturnSkinPalette(Color(0xFF2C3340), Color(0xFF1A1F28), Color(0xFF38BDF8), Color(0xFFBAE6FD), Color(0xFF38BDF8), translucentAlpha = 0.82f)
    SaturnSkinTheme.SATURN_DERBY_STALLION_CLEAR -> SaturnSkinPalette(Color(0xFF333C4B), Color(0xFF1E242E), Color(0xFFF59E0B), Color(0xFFFDE68A), Color(0xFFF59E0B), translucentAlpha = 0.80f)
    SaturnSkinTheme.HI_SATURN_MMP1 -> SaturnSkinPalette(Color(0xFF2A2E39), Color(0xFF171A21), Color(0xFFD97706), Color(0xFFFBBF24), Color(0xFF22C55E))
    SaturnSkinTheme.HI_SATURN_NAVI -> SaturnSkinPalette(Color(0xFF222834), Color(0xFF12161E), Color(0xFFEAB308), Color(0xFFFEF08A), Color(0xFF38BDF8))
    SaturnSkinTheme.V_SATURN_MODEL1 -> SaturnSkinPalette(Color(0xFF687282), Color(0xFF464E5B), Color(0xFF0D9488), Color(0xFF5EEAD4), Color(0xFF2DD4BF))
    SaturnSkinTheme.V_SATURN_MODEL2 -> SaturnSkinPalette(Color(0xFF2E3440), Color(0xFF1B1F27), Color(0xFF14B8A6), Color(0xFF99F6E4), Color(0xFF14B8A6))
    SaturnSkinTheme.SATURN_3D_CONTROL_PAD -> SaturnSkinPalette(Color(0xFF1D222B), Color(0xFF0F1319), Color(0xFF3B82F6), Color(0xFF93C5FD), Color(0xFF3B82F6))
    SaturnSkinTheme.SATURN_VIRTUA_STICK_PRO -> SaturnSkinPalette(Color(0xFF4B5563), Color(0xFF262B33), Color(0xFFE11D48), Color(0xFFFDA4AF), Color(0xFFE11D48))
    SaturnSkinTheme.SATURN_SAKURA_TAISEN -> SaturnSkinPalette(Color(0xFFFBCFE8), Color(0xFFF472B6), Color(0xFFBE123C), Color(0xFFFFF1F2), Color(0xFFE11D48))
    SaturnSkinTheme.SATURN_DEV_KIT_BLUE -> SaturnSkinPalette(Color(0xFF1E3A8A), Color(0xFF0F172A), Color(0xFF38BDF8), Color(0xFFBAE6FD), Color(0xFF00E5FF))
    SaturnSkinTheme.STORM_OBSIDIAN_PRO -> SaturnSkinPalette(Color(0xFF0D111A), Color(0xFF05070B), Color(0xFF00E5FF), Color(0xFF67E8F9), Color(0xFF00E5FF))
    SaturnSkinTheme.STORM_AURORA_MIDNIGHT -> SaturnSkinPalette(Color(0xFF18102C), Color(0xFF0B0716), Color(0xFFA855F7), Color(0xFFD8B4FE), Color(0xFFA855F7))
    SaturnSkinTheme.STORM_CYBER_NEON -> SaturnSkinPalette(Color(0xFF130B24), Color(0xFF07040E), Color(0xFFFF007F), Color(0xFF00F5D4), Color(0xFFFF007F))
    SaturnSkinTheme.STORM_SOLAR_GOLD -> SaturnSkinPalette(Color(0xFF221808), Color(0xFF0F0A03), Color(0xFFF59E0B), Color(0xFFFDE68A), Color(0xFFF59E0B))
    SaturnSkinTheme.STORM_MATRIX_EMERALD -> SaturnSkinPalette(Color(0xFF081B11), Color(0xFF030C07), Color(0xFF00FF66), Color(0xFF86EFAC), Color(0xFF00FF66))
    SaturnSkinTheme.PANZER_DRAGOON_AZURE -> SaturnSkinPalette(Color(0xFF0C2340), Color(0xFF061222), Color(0xFF38BDF8), Color(0xFFE0F2FE), Color(0xFF38BDF8))
    SaturnSkinTheme.NIGHTS_PURPLE_DREAM -> SaturnSkinPalette(Color(0xFF2E1065), Color(0xFF170736), Color(0xFFE879F9), Color(0xFFF5D0FE), Color(0xFFF0ABFC))
    SaturnSkinTheme.RADIANT_SILVERGUN -> SaturnSkinPalette(Color(0xFF475569), Color(0xFF1E293B), Color(0xFF38BDF8), Color(0xFFF8FAFC), Color(0xFF38BDF8))
    SaturnSkinTheme.CASTLEVANIA_NOCTURNE -> SaturnSkinPalette(Color(0xFF2A0810), Color(0xFF110306), Color(0xFFE50914), Color(0xFFFCA5A5), Color(0xFFFF2A37))
    SaturnSkinTheme.SEGA_RALLY_GOLD -> SaturnSkinPalette(Color(0xFF1F2937), Color(0xFF0F172A), Color(0xFFFACC15), Color(0xFFFEF08A), Color(0xFFFACC15))
    SaturnSkinTheme.VIRTUA_FIGHTER_CARBON -> SaturnSkinPalette(Color(0xFF18181B), Color(0xFF09090B), Color(0xFFEF4444), Color(0xFFA1A1AA), Color(0xFFEF4444))
    SaturnSkinTheme.CRT_TRINITRON_PVM -> SaturnSkinPalette(Color(0xFF3F3F46), Color(0xFF27272A), Color(0xFF10B981), Color(0xFFD4D4D8), Color(0xFF10B981))
    SaturnSkinTheme.ASTRO_CITY_ARCADE -> SaturnSkinPalette(Color(0xFFF1F5F9), Color(0xFFCBD5E1), Color(0xFF0284C7), Color(0xFF38BDF8), Color(0xFF10B981))
    SaturnSkinTheme.NEW_ASTRO_CITY_LIME -> SaturnSkinPalette(Color(0xFFF8FAFC), Color(0xFFE2E8F0), Color(0xFF65A30D), Color(0xFFA3E635), Color(0xFF84CC16))
    SaturnSkinTheme.MINIMAL_GLASS -> SaturnSkinPalette(Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF94A3B8), Color(0xFFE2E8F0), Color(0xFF38BDF8), translucentAlpha = 0.52f)
}

@Composable
fun SaturnSkinOverlayView(
    screenRect: Rect?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var skinEnabled by remember { mutableStateOf(prefs.getBoolean("console_skin_enabled", true)) }
    var skinThemeKey by remember { mutableStateOf(prefs.getString("console_skin_theme", "aurora_auto_theme") ?: "aurora_auto_theme") }
    var skinBrightness by remember { mutableIntStateOf(prefs.getInt("console_skin_brightness", 85).coerceIn(30, 100)) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                "console_skin_enabled" -> skinEnabled = sp.getBoolean(key, true)
                "console_skin_theme" -> skinThemeKey = sp.getString(key, "aurora_auto_theme") ?: "aurora_auto_theme"
                "console_skin_brightness" -> skinBrightness = sp.getInt(key, 85).coerceIn(30, 100)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    if (!skinEnabled || screenRect == null || screenRect.width <= 0 || screenRect.height <= 0) return

    val theme = SaturnSkinTheme.fromKey(skinThemeKey)
    val accent = Color(AppThemeManager.getAccentColor(context))
    val palette = paletteFor(theme, accent)
    val brightnessFactor = skinBrightness / 100f

    Canvas(modifier = modifier.fillMaxSize()) {
        drawSaturnChassisAroundViewport(
            viewport = screenRect,
            palette = palette,
            brightness = brightnessFactor,
        )
    }
}

private fun DrawScope.drawSaturnChassisAroundViewport(
    viewport: Rect,
    palette: SaturnSkinPalette,
    brightness: Float,
) {
    val vx = viewport.x.toFloat()
    val vy = viewport.y.toFloat()
    val vw = viewport.width.toFloat()
    val vh = viewport.height.toFloat()

    val bodyTop = palette.bodyPrimary.copy(alpha = palette.translucentAlpha * brightness)
    val bodyBot = palette.bodySecondary.copy(alpha = palette.translucentAlpha * brightness)
    val brush = Brush.verticalGradient(listOf(bodyTop, bodyBot))

    // Four outer chassis panels leaving the Saturn screen viewport 100% unobstructed
    if (vy > 0f) drawRect(brush, topLeft = Offset.Zero, size = Size(size.width, vy))
    val bottomY = vy + vh
    if (bottomY < size.height) drawRect(brush, topLeft = Offset(0f, bottomY), size = Size(size.width, size.height - bottomY))
    if (vx > 0f) drawRect(brush, topLeft = Offset(0f, vy), size = Size(vx, vh))
    val rightX = vx + vw
    if (rightX < size.width) drawRect(brush, topLeft = Offset(rightX, vy), size = Size(size.width - rightX, vh))

    // Signature Sega Saturn molded ridges along outer bezel
    val ridgeAlpha = 0.22f * brightness
    val ridgeStep = 14f
    if (vy > 36f) {
        for (i in 0..2) {
            val ry = (vy - 18f - i * ridgeStep).coerceAtLeast(6f)
            drawLine(
                color = palette.trimHighlight.copy(alpha = ridgeAlpha),
                start = Offset(vx, ry),
                end = Offset(vx + vw, ry),
                strokeWidth = 2f,
            )
        }
    }

    // Saturn screen rim + accent glow bezel
    drawRoundRect(
        color = palette.screenRim,
        topLeft = Offset(vx - 6f, vy - 6f),
        size = Size(vw + 12f, vh + 12f),
        cornerRadius = CornerRadius(12f, 12f),
        style = Stroke(width = 8f),
    )
    drawRoundRect(
        color = palette.bezelAccent.copy(alpha = 0.65f * brightness),
        topLeft = Offset(vx - 8f, vy - 8f),
        size = Size(vw + 16f, vh + 16f),
        cornerRadius = CornerRadius(14f, 14f),
        style = Stroke(width = 2.5f),
    )

    // Power & CD Access oval LEDs in top-right bezel
    val ledY = (vy - 20f).coerceAtLeast(16f)
    val ledX = (vx + vw - 36f).coerceAtMost(size.width - 28f)
    drawCircle(color = palette.ledColor.copy(alpha = 0.90f), radius = 5.5f, center = Offset(ledX, ledY))
    drawCircle(color = palette.bezelAccent.copy(alpha = 0.45f), radius = 5.5f, center = Offset(ledX - 18f, ledY))
}
