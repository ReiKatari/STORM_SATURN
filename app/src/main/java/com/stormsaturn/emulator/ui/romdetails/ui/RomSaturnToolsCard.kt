package com.stormsaturn.emulator.ui.romdetails.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun RomSaturnToolsCard(
    rom: Rom,
    selectedCoreEngine: SaturnCoreEngine?,
    onSelectCoreEngine: (SaturnCoreEngine?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Text(
            text = stringResource(R.string.saturn_tools_card_title),
            color = colors.green,
            fontFamily = SpaceGrotesk,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = buildString {
                append(rom.format.ifBlank { "SATURN" })
                if (rom.productId.isNotBlank()) append(" | ${rom.productId}")
                if (rom.regionCode.isNotBlank()) append(" | ${rom.regionCode}")
                if (rom.isMultiDisc) append(" | ${context.getString(R.string.saturn_tools_discs_fmt, rom.discCount)}")
            },
            color = colors.text2,
            fontFamily = WatermelonMono,
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val active = selectedCoreEngine
            CoreChoiceRow(
                label = stringResource(R.string.saturn_tools_global_default),
                selected = active == null,
                onClick = { onSelectCoreEngine(null) },
            )
            SaturnCoreEngine.entries.forEach { engine ->
                CoreChoiceRow(
                    label = engine.displayName,
                    selected = active == engine,
                    onClick = { onSelectCoreEngine(engine) },
                )
            }
        }
    }
}

@Composable
private fun CoreChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = watermelon
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) colors.green.copy(alpha = 0.16f) else colors.surface2)
            .border(1.dp, if (selected) colors.green else colors.line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (selected) colors.green else colors.text,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
