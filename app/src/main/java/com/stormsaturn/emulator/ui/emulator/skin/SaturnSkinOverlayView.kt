package com.stormsaturn.emulator.ui.emulator.skin

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.watermelon
import kotlin.math.min

enum class SaturnSkinTheme(val key: String, val labelResId: Int, val fallbackName: String) {
    AURORA_AUTO_THEME("aurora_auto_theme", R.string.saturn_skin_name_aurora_auto, "STORM Aurora (Auto Theme)"),
    SATURN_MODEL1_JP_GRAY("saturn_model1_jp_gray", R.string.saturn_skin_name_m1_jp_gray, "Sega Saturn Model 1 (JP Gray)"),
    SATURN_MODEL1_BLACK("saturn_model1_black", R.string.saturn_skin_name_m1_black, "Sega Saturn Model 1 (US/EU Black)"),
    SATURN_MODEL2_JP_WHITE("saturn_model2_jp_white", R.string.saturn_skin_name_m2_jp_white, "Sega Saturn Model 2 (JP White)"),
    SATURN_MODEL2_BLACK("saturn_model2_black", R.string.saturn_skin_name_m2_black, "Sega Saturn Model 2 (Black)"),
    SATURN_THIS_IS_COOL_SMOKE("saturn_skeleton_smoke", R.string.saturn_skin_name_skeleton, "Saturn This Is Cool (Skeleton)"),
    SATURN_DERBY_STALLION_CLEAR("saturn_derby_clear", R.string.saturn_skin_name_derby, "Saturn Derby Stallion (Clear)"),
    HI_SATURN_MMP1("hi_saturn_mmp1", R.string.saturn_skin_name_hi_mmp1, "Hitachi Hi-Saturn MMP-1"),
    HI_SATURN_NAVI("hi_saturn_navi", R.string.saturn_skin_name_hi_navi, "Hitachi Hi-Saturn Navi Gold"),
    V_SATURN_MODEL1("v_saturn_model1", R.string.saturn_skin_name_v_m1, "Victor V-Saturn Model 1"),
    V_SATURN_MODEL2("v_saturn_model2", R.string.saturn_skin_name_v_m2, "Victor V-Saturn Model 2"),
    SATURN_3D_CONTROL_PAD("saturn_3d_pad", R.string.saturn_skin_name_3d_pad, "Saturn 3D Control Pad Frame"),
    SATURN_VIRTUA_STICK_PRO("saturn_virtua_stick", R.string.saturn_skin_name_virtua_stick, "Virtua Stick Pro Arcade"),
    SATURN_SAKURA_TAISEN("saturn_sakura_taisen", R.string.saturn_skin_name_sakura, "Sakura Taisen Special Edition"),
    SATURN_DEV_KIT_BLUE("saturn_devkit_blue", R.string.saturn_skin_name_devkit, "Saturn Sophia DevKit Blue"),
    STORM_OBSIDIAN_PRO("storm_obsidian_pro", R.string.saturn_skin_name_obsidian, "STORM Obsidian Pro"),
    STORM_AURORA_MIDNIGHT("storm_aurora_midnight", R.string.saturn_skin_name_midnight, "STORM Aurora Midnight"),
    STORM_CYBER_NEON("storm_cyber_neon", R.string.saturn_skin_name_cyber, "STORM Cyber Neon"),
    STORM_SOLAR_GOLD("storm_solar_gold", R.string.saturn_skin_name_solar, "STORM Solar Gold"),
    STORM_MATRIX_EMERALD("storm_matrix_emerald", R.string.saturn_skin_name_matrix, "STORM Matrix Emerald"),
    PANZER_DRAGOON_AZURE("panzer_dragoon_azure", R.string.saturn_skin_name_panzer, "Panzer Dragoon Azure"),
    NIGHTS_PURPLE_DREAM("nights_purple_dream", R.string.saturn_skin_name_nights, "NiGHTS Purple Dream"),
    RADIANT_SILVERGUN("radiant_silvergun", R.string.saturn_skin_name_silvergun, "Radiant Silvergun Metallic"),
    CASTLEVANIA_NOCTURNE("castlevania_nocturne", R.string.saturn_skin_name_nocturne, "Castlevania Nocturne Crimson"),
    SEGA_RALLY_GOLD("sega_rally_gold", R.string.saturn_skin_name_rally, "Sega Rally Championship Gold"),
    VIRTUA_FIGHTER_CARBON("virtua_fighter_carbon", R.string.saturn_skin_name_vf, "Virtua Fighter Carbon"),
    CRT_TRINITRON_PVM("crt_trinitron_pvm", R.string.saturn_skin_name_pvm, "Trinitron PVM Studio Monitor"),
    ASTRO_CITY_ARCADE("astro_city_arcade", R.string.saturn_skin_name_astro, "Sega Astro City Cabinet"),
    NEW_ASTRO_CITY_LIME("new_astro_city_lime", R.string.saturn_skin_name_new_astro, "Sega New Astro City Lime"),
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
    HI_V_SATURN,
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
    val translucentAlpha: Float = 1f,
)

private fun paletteFor(
    theme: SaturnSkinTheme,
    accentColor: Color,
    surfaceBg: Color,
    surfaceCard: Color,
    lineColor: Color,
): SaturnSkinPalette = when (theme) {
    SaturnSkinTheme.AURORA_AUTO_THEME -> {
        val isLight = surfaceBg.luminance() > 0.5f
        SaturnSkinPalette(
            bodyPrimary = surfaceCard,
            bodySecondary = surfaceBg,
            bezelAccent = accentColor,
            trimHighlight = if (isLight) Color.White else accentColor.copy(alpha = 0.72f),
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
    )
    SaturnSkinTheme.SATURN_MODEL2_BLACK -> SaturnSkinPalette(
        Color(0xFF1B1F27), Color(0xFF0D1016), Color(0xFF38BDF8), Color(0xFF94A3B8),
        Color(0xFF10B981), Color(0xFFEF4444), Color(0xFF334155), SaturnHardwareStyle.MODEL2_ROUND,
    )
    SaturnSkinTheme.SATURN_THIS_IS_COOL_SMOKE -> SaturnSkinPalette(
        Color(0xFF3E4959), Color(0xFF242B36), Color(0xFF38BDF8), Color(0xFFE2E8F0),
        Color(0xFF22C55E), Color(0xFF38BDF8), Color(0xFF64748B), SaturnHardwareStyle.SKELETON_CLEAR,
        translucentAlpha = 0.80f,
    )
    SaturnSkinTheme.SATURN_DERBY_STALLION_CLEAR -> SaturnSkinPalette(
        Color(0xFF264973), Color(0xFF142A47), Color(0xFF60A5FA), Color(0xFFDBEAFE),
        Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFF3B82F6), SaturnHardwareStyle.SKELETON_CLEAR,
        translucentAlpha = 0.80f,
    )
    SaturnSkinTheme.HI_SATURN_MMP1 -> SaturnSkinPalette(
        Color(0xFF373D47), Color(0xFF1F232A), Color(0xFFEC4899), Color(0xFFF9A8D4),
        Color(0xFF22C55E), Color(0xFFEC4899), Color(0xFF52525B), SaturnHardwareStyle.HI_V_SATURN,
    )
    SaturnSkinTheme.HI_SATURN_NAVI -> SaturnSkinPalette(
        Color(0xFF383024), Color(0xFF1F1A12), Color(0xFFF59E0B), Color(0xFFFDE68A),
        Color(0xFFFBBF24), Color(0xFFF59E0B), Color(0xFF78350F), SaturnHardwareStyle.HI_V_SATURN,
    )
    SaturnSkinTheme.V_SATURN_MODEL1 -> SaturnSkinPalette(
        Color(0xFF505968), Color(0xFF333945), Color(0xFF06B6D4), Color(0xFF67E8F9),
        Color(0xFF06B6D4), Color(0xFFF59E0B), Color(0xFF1E293B), SaturnHardwareStyle.HI_V_SATURN,
    )
    SaturnSkinTheme.V_SATURN_MODEL2 -> SaturnSkinPalette(
        Color(0xFFD9DEE6), Color(0xFFB5BDC9), Color(0xFFA855F7), Color(0xFFFFFFFF),
        Color(0xFF10B981), Color(0xFFA855F7), Color(0xFF64748B), SaturnHardwareStyle.MODEL2_ROUND,
        screenRim = Color(0xFF475569),
    )
    SaturnSkinTheme.SATURN_3D_CONTROL_PAD -> SaturnSkinPalette(
        Color(0xFF1E242E), Color(0xFF0F1319), Color(0xFF10B981), Color(0xFF6EE7B7),
        Color(0xFF10B981), Color(0xFF34D399), Color(0xFF334155), SaturnHardwareStyle.MODEL2_ROUND,
    )
    SaturnSkinTheme.SATURN_VIRTUA_STICK_PRO -> SaturnSkinPalette(
        Color(0xFFCBD5E1), Color(0xFF94A3B8), Color(0xFF2563EB), Color(0xFFFFFFFF),
        Color(0xFF22C55E), Color(0xFFEF4444), Color(0xFF1D4ED8), SaturnHardwareStyle.ARCADE_CAB,
        screenRim = Color(0xFF1E293B),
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
        Color(0xFF60A5FA), Color(0xFFFDE047), Color(0xFF1E40AF), SaturnHardwareStyle.HI_V_SATURN,
    )
    SaturnSkinTheme.NIGHTS_PURPLE_DREAM -> SaturnSkinPalette(
        Color(0xFF32135E), Color(0xFF190833), Color(0xFFC084FC), Color(0xFFF3E8FF),
        Color(0xFFC084FC), Color(0xFFFBBF24), Color(0xFF6D28D9), SaturnHardwareStyle.AURORA_PRO,
    )
    SaturnSkinTheme.RADIANT_SILVERGUN -> SaturnSkinPalette(
        Color(0xFF6B7280), Color(0xFF374151), Color(0xFF93C5FD), Color(0xFFF3F4F6),
        Color(0xFF60A5FA), Color(0xFFF97316), Color(0xFF4B5563), SaturnHardwareStyle.HI_V_SATURN,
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
    )
    SaturnSkinTheme.NEW_ASTRO_CITY_LIME -> SaturnSkinPalette(
        Color(0xFFEAF0EB), Color(0xFFC2CEC5), Color(0xFF84CC16), Color(0xFFFFFFFF),
        Color(0xFF84CC16), Color(0xFFEC4899), Color(0xFF65A30D), SaturnHardwareStyle.ARCADE_CAB,
        screenRim = Color(0xFF1E293B),
    )
    SaturnSkinTheme.MINIMAL_GLASS -> SaturnSkinPalette(
        Color(0xFF1E293B), Color(0xFF0B1120), Color(0xFF38BDF8), Color(0xFFE2E8F0),
        Color(0xFF38BDF8), Color(0xFF34D399), Color(0xFF334155), SaturnHardwareStyle.SKELETON_CLEAR,
        translucentAlpha = 0.62f,
    )
}

@Composable
fun SaturnSkinOverlayView(
    screenRect: Rect?,
    modifier: Modifier = Modifier,
    overrideTheme: SaturnSkinTheme? = null,
    brightnessOverride: Int? = null,
) {
    val context = LocalContext.current
    val appColors = watermelon
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var skinEnabled by remember { mutableStateOf(prefs.getBoolean("console_skin_enabled", true)) }
    var skinThemeKey by remember {
        mutableStateOf(prefs.getString("console_skin_theme", "aurora_auto_theme") ?: "aurora_auto_theme")
    }
    var skinBrightness by remember {
        mutableIntStateOf(prefs.getInt("console_skin_brightness", 85).coerceIn(30, 100))
    }

    if (overrideTheme == null) {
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
    }

    if (overrideTheme == null && (!skinEnabled || screenRect == null || screenRect.width <= 0 || screenRect.height <= 0)) {
        return
    }
    val rect = screenRect ?: return
    if (rect.width <= 0 || rect.height <= 0) return

    val theme = overrideTheme ?: SaturnSkinTheme.fromKey(skinThemeKey)
    val accent = Color(AppThemeManager.getAccentColor(context))
    val palette = paletteFor(theme, accent, appColors.bg, appColors.surface, appColors.line)
    val brightnessFactor = (brightnessOverride ?: skinBrightness).coerceIn(30, 100) / 100f

    Canvas(modifier = modifier.fillMaxSize()) {
        drawSaturn3dConsoleFrame(
            viewport = rect,
            palette = palette,
            brightness = brightnessFactor,
        )
    }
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
    // Solid hardware skins stay 100% opaque outside screenRect (no game bleed-through);
    // brightness modulates luminance on solid shells and opacity on skeleton/frosted-glass shells.
    val alpha = if (isTranslucentShell) (palette.translucentAlpha * brightness).coerceIn(0.25f, 0.95f) else 1f
    val luma = brightness.coerceIn(0.35f, 1.1f)
    fun shade(c: Color): Color = Color(
        red = (c.red * luma).coerceIn(0f, 1f),
        green = (c.green * luma).coerceIn(0f, 1f),
        blue = (c.blue * luma).coerceIn(0f, 1f),
        alpha = alpha,
    )
    val isPortrait = size.height >= size.width

    // 1. Paint full 3D console shell OUTSIDE screenRect only (ClipOp.Difference guarantees zero video occlusion)
    clipRect(
        left = vx,
        top = vy,
        right = vx + vw,
        bottom = vy + vh,
        clipOp = ClipOp.Difference,
    ) {
        val shellBrush = Brush.linearGradient(
            colors = listOf(
                shade(palette.bodyPrimary),
                shade(palette.bodySecondary),
                shade(palette.bodyPrimary.copy(alpha = 0.94f)),
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        drawRect(brush = shellBrush)

        // Subtle overhead specular sheen
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    palette.trimHighlight.copy(alpha = 0.14f * alpha),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = size.height * 0.25f,
            ),
        )

        // Inner brushed bevel / Saturn top-edge cartridge & expansion seam lines
        if (vy > 22f) {
            drawSaturnTopBayDetails(vx, vy, vw, palette, alpha)
        }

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
    }

    // 2. Sculpted recessed 3D hardware bezel around the Saturn display cutout (STORM DS/3DS style)
    val outerRimPad = min(size.minDimension * 0.020f, 10f)
    drawRoundRect(
        color = palette.screenRim.copy(alpha = 0.95f * alpha),
        topLeft = Offset((vx - outerRimPad).coerceAtLeast(0f), (vy - outerRimPad).coerceAtLeast(0f)),
        size = Size(vw + outerRimPad * 2f, vh + outerRimPad * 2f),
        cornerRadius = CornerRadius(outerRimPad * 1.15f, outerRimPad * 1.15f),
        style = Stroke(width = outerRimPad),
    )
    drawRoundRect(
        color = palette.trimHighlight.copy(alpha = 0.28f * alpha),
        topLeft = Offset(vx - 1f, vy - 1f),
        size = Size(vw + 2f, vh + 2f),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 1.5f),
    )
}

private fun DrawScope.drawSaturnTopBayDetails(
    vx: Float,
    vy: Float,
    vw: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    // Cartridge slot recessed ridge above display
    val slotW = (vw * 0.34f).coerceAtLeast(48f)
    val slotX = vx + (vw - slotW) / 2f
    val slotY = (vy * 0.22f).coerceAtLeast(6f)
    val slotH = (vy * 0.24f).coerceIn(6f, 16f)
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.35f * alpha),
        topLeft = Offset(slotX, slotY),
        size = Size(slotW, slotH),
        cornerRadius = CornerRadius(4f, 4f),
    )
    drawRoundRect(
        color = palette.trimHighlight.copy(alpha = 0.22f * alpha),
        topLeft = Offset(slotX, slotY),
        size = Size(slotW, slotH),
        cornerRadius = CornerRadius(4f, 4f),
        style = Stroke(width = 1.5f),
    )

    // Signature Saturn diagonal grille ribs left & right of display bezel
    val ribSpan = (vy * 0.32f).coerceIn(10f, 36f)
    for (i in 0..3) {
        val off = i * 8f
        if (vx + off + 18f < slotX) {
            drawLine(
                color = Color.Black.copy(alpha = 0.28f * alpha),
                start = Offset(vx + off, vy - ribSpan),
                end = Offset(vx + off + 12f, vy - 6f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
        }
        val rx = vx + vw - off
        if (rx - 18f > slotX + slotW) {
            drawLine(
                color = Color.Black.copy(alpha = 0.28f * alpha),
                start = Offset(rx, vy - ribSpan),
                end = Offset(rx - 12f, vy - 6f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
        }
    }

    // Power + CD Access LEDs above right edge of viewport
    val ledY = (vy - 12f).coerceAtLeast(10f)
    val pwrCenter = Offset((vx + vw - 20f).coerceAtMost(size.width - 14f), ledY)
    val accCenter = Offset(pwrCenter.x - 16f, ledY)
    drawGlowLed(pwrCenter, palette.powerLed, alpha, radius = 4.2f)
    drawGlowLed(accCenter, palette.accessLed, alpha, radius = 3.5f)
}

private fun DrawScope.drawPortraitConsoleDeck(
    deckTopY: Float,
    palette: SaturnSkinPalette,
    alpha: Float,
) {
    val deckH = (size.height - deckTopY).coerceAtLeast(0f)
    if (deckH < 36f) return

    val cx = size.width / 2f
    // Upper Saturn console deck divider ridge (signature Saturn swooping double curve)
    val ridgeY = deckTopY + min(20f, deckH * 0.08f)
    val swoop = Path().apply {
        moveTo(0f, ridgeY + 6f)
        quadraticTo(cx * 0.45f, ridgeY - 8f, cx, ridgeY)
        quadraticTo(size.width - cx * 0.45f, ridgeY - 8f, size.width, ridgeY + 6f)
    }
    drawPath(swoop, color = Color.Black.copy(alpha = 0.45f * alpha), style = Stroke(width = 3.5f))
    drawPath(swoop, color = palette.trimHighlight.copy(alpha = 0.28f * alpha), style = Stroke(width = 1.5f))

    // Iconic circular Sega Saturn CD-ROM Drive Lid contour centered in upper deck
    val cdRadius = min(size.width * 0.24f, deckH * 0.34f).coerceAtLeast(24f)
    val cdCenter = Offset(cx, deckTopY + deckH * 0.36f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                palette.bodyPrimary.copy(alpha = alpha),
                palette.bodySecondary.copy(alpha = alpha * 0.95f),
            ),
            center = Offset(cdCenter.x - cdRadius * 0.2f, cdCenter.y - cdRadius * 0.2f),
            radius = cdRadius,
        ),
        radius = cdRadius,
        center = cdCenter,
    )
    drawCircle(
        color = Color.Black.copy(alpha = 0.42f * alpha),
        radius = cdRadius,
        center = cdCenter,
        style = Stroke(width = 3f),
    )
    drawCircle(
        color = palette.trimHighlight.copy(alpha = 0.28f * alpha),
        radius = (cdRadius - 4f).coerceAtLeast(4f),
        center = cdCenter,
        style = Stroke(width = 1.5f),
    )
    // Saturn ring orbit motif across the CD lid center
    drawOval(
        color = palette.bezelAccent.copy(alpha = 0.38f * alpha),
        topLeft = Offset(cdCenter.x - cdRadius * 0.52f, cdCenter.y - cdRadius * 0.16f),
        size = Size(cdRadius * 1.04f, cdRadius * 0.32f),
        style = Stroke(width = 2f),
    )

    // Left Power & Reset hardware buttons (oval on Model 1 / Hi-V, round on Model 2)
    val btnY = cdCenter.y - cdRadius * 0.35f
    val btnX = (cx - cdRadius - min(42f, size.width * 0.12f)).coerceAtLeast(18f)
    if (palette.style == SaturnHardwareStyle.MODEL2_ROUND) {
        drawCircle(color = palette.ovalButtonColor.copy(alpha = alpha), radius = 10f, center = Offset(btnX, btnY))
        drawCircle(color = palette.trimHighlight.copy(alpha = 0.45f * alpha), radius = 10f, center = Offset(btnX, btnY), style = Stroke(1.5f))
        drawCircle(color = palette.ovalButtonColor.copy(alpha = alpha), radius = 9f, center = Offset(btnX, btnY + 26f))
    } else {
        drawRoundRect(
            color = palette.ovalButtonColor.copy(alpha = alpha),
            topLeft = Offset(btnX - 14f, btnY - 6f),
            size = Size(28f, 12f),
            cornerRadius = CornerRadius(6f, 6f),
        )
        drawRoundRect(
            color = palette.ovalButtonColor.copy(alpha = alpha * 0.85f),
            topLeft = Offset(btnX - 12f, btnY + 14f),
            size = Size(24f, 10f),
            cornerRadius = CornerRadius(5f, 5f),
        )
    }

    // Right Vent slats + Dual LED indicator next to CD drive lid
    val rightX = (cx + cdRadius + 18f).coerceAtMost(size.width - 28f)
    for (i in 0..3) {
        val sy = btnY + i * 7f
        drawLine(
            color = Color.Black.copy(alpha = 0.38f * alpha),
            start = Offset(rightX, sy),
            end = Offset(rightX + 20f, sy),
            strokeWidth = 2.6f,
            cap = StrokeCap.Round,
        )
    }
    drawGlowLed(Offset(rightX + 4f, btnY + 36f), palette.powerLed, alpha, radius = 3.8f)
    drawGlowLed(Offset(rightX + 18f, btnY + 36f), palette.accessLed, alpha, radius = 3.4f)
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
        // Molded left controller grip recess + vent slats
        val pad = min(14f, leftWingW * 0.14f)
        drawRoundRect(
            color = palette.bodySecondary.copy(alpha = 0.65f * alpha),
            topLeft = Offset(pad, vy + vh * 0.12f),
            size = Size((leftWingW - pad * 2f).coerceAtLeast(8f), vh * 0.76f),
            cornerRadius = CornerRadius(14f, 14f),
        )
        drawRoundRect(
            color = palette.trimHighlight.copy(alpha = 0.22f * alpha),
            topLeft = Offset(pad, vy + vh * 0.12f),
            size = Size((leftWingW - pad * 2f).coerceAtLeast(8f), vh * 0.76f),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(width = 1.5f),
        )
    }

    if (rightWingW > 24f) {
        val pad = min(14f, rightWingW * 0.14f)
        drawRoundRect(
            color = palette.bodySecondary.copy(alpha = 0.65f * alpha),
            topLeft = Offset(rightWingX + pad, vy + vh * 0.12f),
            size = Size((rightWingW - pad * 2f).coerceAtLeast(8f), vh * 0.76f),
            cornerRadius = CornerRadius(14f, 14f),
        )
        drawRoundRect(
            color = palette.bezelAccent.copy(alpha = 0.30f * alpha),
            topLeft = Offset(rightWingX + pad, vy + vh * 0.12f),
            size = Size((rightWingW - pad * 2f).coerceAtLeast(8f), vh * 0.76f),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(width = 1.5f),
        )
    }
}

private fun DrawScope.drawGlowLed(
    center: Offset,
    color: Color,
    alpha: Float,
    radius: Float,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.55f * alpha), Color.Transparent),
            center = center,
            radius = radius * 2.5f,
        ),
        radius = radius * 2.5f,
        center = center,
    )
    drawCircle(
        color = color.copy(alpha = 0.95f * alpha),
        radius = radius,
        center = center,
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.65f * alpha),
        radius = radius * 0.42f,
        center = Offset(center.x - radius * 0.2f, center.y - radius * 0.2f),
    )
}
