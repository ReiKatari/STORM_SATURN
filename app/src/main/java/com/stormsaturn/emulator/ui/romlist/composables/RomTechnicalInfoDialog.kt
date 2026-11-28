package com.stormsaturn.emulator.ui.romlist.composables

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun RomTechnicalInfoDialog(
    rom: Rom,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = romDisplayName(rom),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            InfoRow(stringResource(R.string.saturn_tech_file), rom.fileName)
            InfoRow(stringResource(R.string.saturn_tech_format), rom.format.ifBlank { "-" })
            InfoRow(stringResource(R.string.saturn_tech_product_id), rom.productId.ifBlank { "-" })
            InfoRow(stringResource(R.string.saturn_tech_region), rom.regionCode.ifBlank { rom.region.displayName })
            InfoRow(stringResource(R.string.saturn_tech_publisher), rom.developerName.ifBlank { "Sega" })
            InfoRow(stringResource(R.string.saturn_tech_discs), if (rom.isMultiDisc) "${rom.discNumber} / ${rom.discCount}" else "1 / 1")
            InfoRow(stringResource(R.string.saturn_tech_recommended_cart), rom.recommendedCartridge.displayName)
            InfoRow(
                stringResource(R.string.saturn_tech_3d_pad),
                if (rom.supports3dPad) stringResource(R.string.saturn_tech_3d_pad_supported)
                else stringResource(R.string.saturn_tech_3d_pad_standard),
            )
            InfoRow(stringResource(R.string.saturn_tech_ra_hash), rom.retroAchievementsHash.ifBlank { "-" })
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.green)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text(
                    text = stringResource(R.string.ok),
                    color = colors.bg,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val colors = watermelon
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = colors.text3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(12.dp))
        Text(text = value, color = colors.text, fontFamily = WatermelonMono, fontSize = 12.sp)
    }
}
