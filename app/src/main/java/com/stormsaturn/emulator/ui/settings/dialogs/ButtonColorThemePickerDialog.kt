package com.stormsaturn.emulator.ui.settings.dialogs

import android.app.Dialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.ui.theme.LocalWatermelonColors
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk

internal data class ButtonSwatchColors(
    val capA: Pair<Color, Color>,
    val capB: Pair<Color, Color>,
    val capX: Pair<Color, Color>,
    val capY: Pair<Color, Color>,
    val glow: Color,
)

internal fun resolveButtonSwatches(key: String): ButtonSwatchColors {
    fun solid(top: Long, bot: Long, glow: Long): ButtonSwatchColors {
        val p = Color(top) to Color(bot)
        return ButtonSwatchColors(p, p, p, p, Color(glow))
    }
    return when (key) {
        "saturn_model2_jp" -> solid(0xFF3B82F6, 0xFF1D4ED8, 0xFF60A5FA)
        "saturn_model1_gray" -> solid(0xFF64748B, 0xFF334155, 0xFF3B82F6)
        "saturn_black_useu" -> solid(0xFF475569, 0xFF1E293B, 0xFF94A3B8)
        "saturn_skeleton" -> solid(0xFF38BDF8, 0xFF0369A1, 0xFF38BDF8)
        "v_saturn_teal" -> ButtonSwatchColors(
            capA = Color(0xFFA855F7) to Color(0xFF6B21A8),
            capB = Color(0xFF9333EA) to Color(0xFF581C87),
            capX = Color(0xFF14B8A6) to Color(0xFF0F766E),
            capY = Color(0xFF2DD4BF) to Color(0xFF0D9488),
            glow = Color(0xFF2DD4BF),
        )
        "vsaturn_rg_jx1" -> ButtonSwatchColors(
            capA = Color(0xFFA855F7) to Color(0xFF6B21A8),
            capB = Color(0xFFC084FC) to Color(0xFF7E22CE),
            capX = Color(0xFF14B8A6) to Color(0xFF0F766E),
            capY = Color(0xFF2DD4BF) to Color(0xFF115E59),
            glow = Color(0xFF2DD4BF),
        )
        "vsaturn_rg_jx2" -> ButtonSwatchColors(
            capA = Color(0xFF38BDF8) to Color(0xFF0284C7),
            capB = Color(0xFF3B82F6) to Color(0xFF1D4ED8),
            capX = Color(0xFF94A3B8) to Color(0xFF475569),
            capY = Color(0xFFCBD5E1) to Color(0xFF64748B),
            glow = Color(0xFF0284C7),
        )
        "hi_saturn_gold" -> solid(0xFFF59E0B, 0xFF92400E, 0xFFFBBF24)
        "sakura_taisen" -> solid(0xFFF472B6, 0xFF9D174D, 0xFFF472B6)
        "nights_violet" -> solid(0xFFC084FC, 0xFF581C87, 0xFFE879F9)
        "panzer_azure" -> solid(0xFF38BDF8, 0xFF0369A1, 0xFF38BDF8)
        "radiant_silver" -> solid(0xFF94A3B8, 0xFF334155, 0xFF38BDF8)
        "castlevania_crimson" -> solid(0xFFEF4444, 0xFF7F1D1D, 0xFFFF1744)
        "sega_rally_gold" -> solid(0xFFFACC15, 0xFF854D0E, 0xFFFACC15)
        "astro_city_lime" -> solid(0xFF84CC16, 0xFF4D7C0F, 0xFF84CC16)
        "virtua_carbon" -> solid(0xFFEF4444, 0xFF3F3F46, 0xFFEF4444)
        "daytona_racing" -> ButtonSwatchColors(
            capA = Color(0xFFEF4444) to Color(0xFF991B1B),
            capB = Color(0xFFFACC15) to Color(0xFF854D0E),
            capX = Color(0xFF3B82F6) to Color(0xFF1D4ED8),
            capY = Color(0xFFF8FAFC) to Color(0xFFCBD5E1),
            glow = Color(0xFF3B82F6),
        )
        "shining_force" -> solid(0xFFF59E0B, 0xFF312E81, 0xFFFBBF24)
        "guardian_heroes" -> solid(0xFFF97316, 0xFF1E3A8A, 0xFFF97316)
        "dragon_force" -> solid(0xFFA855F7, 0xFF4C1D95, 0xFFA855F7)
        "burning_rangers" -> solid(0xFFFB923C, 0xFF991B1B, 0xFFF97316)
        "classic_white" -> solid(0xFFFFFFFF, 0xFFCBD5E1, 0xFF38BDF8)
        "classic_grey" -> solid(0xFF64748B, 0xFF334155, 0xFF94A3B8)
        "crimson_ruby" -> solid(0xFFDC2626, 0xFF5B090E, 0xFFFF1744)
        "midnight_purple" -> solid(0xFF9333EA, 0xFF3B0764, 0xFFC084FC)
        "gold_luxury" -> solid(0xFFD97706, 0xFF5C2B05, 0xFFFFD700)
        "emerald_matrix" -> solid(0xFF059669, 0xFF022C22, 0xFF00E676)
        "arcade_retro" -> ButtonSwatchColors(
            capA = Color(0xFF2563EB) to Color(0xFF1E3A8A),
            capB = Color(0xFFD97706) to Color(0xFF78350F),
            capX = Color(0xFFDC2626) to Color(0xFF7F1D1D),
            capY = Color(0xFF059669) to Color(0xFF064E3B),
            glow = Color(0xFFFBBF24),
        )
        "aurora_spectrum" -> ButtonSwatchColors(
            capA = Color(0xFFFDA4AF) to Color(0xFFE11D48),
            capB = Color(0xFF6EE7B7) to Color(0xFF059669),
            capX = Color(0xFF7DD3FC) to Color(0xFF0284C7),
            capY = Color(0xFFFDE047) to Color(0xFFD97706),
            glow = Color(0xFF38BDF8),
        )
        "cyberpunk_neon" -> ButtonSwatchColors(
            capA = Color(0xFFFCEE0A) to Color(0xFF857E02),
            capB = Color(0xFFFF003C) to Color(0xFF8A001F),
            capX = Color(0xFF00F0FF) to Color(0xFF007D85),
            capY = Color(0xFFB026FF) to Color(0xFF5A008A),
            glow = Color(0xFF00F0FF),
        )
        "frost_glacier" -> ButtonSwatchColors(
            capA = Color(0xFFBAE6FD) to Color(0xFF0284C7),
            capB = Color(0xFF99F6E4) to Color(0xFF0D9488),
            capX = Color(0xFFA5F3FC) to Color(0xFF0891B2),
            capY = Color(0xFFE0F2FE) to Color(0xFF0369A1),
            glow = Color(0xFF38BDF8),
        )
        "sakura_blossom" -> ButtonSwatchColors(
            capA = Color(0xFFFB7185) to Color(0xFFBE123C),
            capB = Color(0xFFF472B6) to Color(0xFFDB2777),
            capX = Color(0xFFE879F9) to Color(0xFFA21CAF),
            capY = Color(0xFFFBCFE8) to Color(0xFFE11D48),
            glow = Color(0xFFF472B6),
        )
        "solar_fusion" -> ButtonSwatchColors(
            capA = Color(0xFFFDE68A) to Color(0xFFD97706),
            capB = Color(0xFFFCD34D) to Color(0xFFB45309),
            capX = Color(0xFFFB923C) to Color(0xFFEA580C),
            capY = Color(0xFFFDBA74) to Color(0xFFC2410C),
            glow = Color(0xFFF59E0B),
        )
        "galaxy_nebula" -> ButtonSwatchColors(
            capA = Color(0xFF9333EA) to Color(0xFF3B0764),
            capB = Color(0xFFDB2777) to Color(0xFF701A75),
            capX = Color(0xFF6366F1) to Color(0xFF1E1B4B),
            capY = Color(0xFFC026D3) to Color(0xFF4A044E),
            glow = Color(0xFFE879F9),
        )
        "crystal_prism_3d" -> solid(0xFF475569, 0xFF1E293B, 0xFF7DD3FC)
        else -> solid(0xFF334155, 0xFF0F172A, 0xFF00E5FF) // cyber_cyan
    }
}

fun showButtonColorThemePickerDialog(
    context: Context,
    selectedValue: String?,
    onSelect: (String) -> Unit,
): Dialog {
    val entries = context.resources.getStringArray(R.array.button_color_theme_options)
    val values = context.resources.getStringArray(R.array.button_color_theme_values)
    val pairs = values.indices.map { i -> values[i] to entries.getOrElse(i) { values[i] } }

    return showSettingsComposeDialog(context) { dismiss ->
        ButtonColorThemePickerContent(
            items = pairs,
            selectedValue = selectedValue ?: "saturn_model2_jp",
            onSelect = { key ->
                onSelect(key)
                dismiss()
            },
            onDismiss = dismiss,
        )
    }
}

@Composable
private fun ButtonColorThemePickerContent(
    items: List<Pair<String, String>>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalWatermelonColors.current

    SettingsDialogScaffold(
        title = stringResource(R.string.button_theme_picker_title),
        subtitle = stringResource(R.string.button_theme_picker_subtitle),
        icon = Icons.Filled.Palette,
        onDismiss = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(items, key = { _, pair -> pair.first }) { _, (key, title) ->
                val isSelected = key.equals(selectedValue, ignoreCase = true)
                val swatch = resolveButtonSwatches(key)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) colors.green.copy(alpha = 0.14f) else colors.surface2)
                        .border(
                            width = if (isSelected) 1.8.dp else 1.dp,
                            color = if (isSelected) colors.green else colors.line,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelect(key) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 4 miniature ABXY button caps
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MiniButtonCap("A", swatch.capA, swatch.glow)
                        MiniButtonCap("B", swatch.capB, swatch.glow)
                        MiniButtonCap("X", swatch.capX, swatch.glow)
                        MiniButtonCap("Y", swatch.capY, swatch.glow)
                    }

                    Text(
                        text = title,
                        color = if (isSelected) colors.green else colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 13.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(colors.green),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniButtonCap(
    letter: String,
    capColors: Pair<Color, Color>,
    borderGlow: Color,
) {
    val labelColor = if (capColors.first.luminance() > 0.65f) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(capColors.first, capColors.second)))
            .border(1.2.dp, borderGlow.copy(alpha = 0.85f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            color = labelColor,
            fontFamily = SpaceGrotesk,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
