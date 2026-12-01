package com.stormsaturn.emulator.ui.emulator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonColors
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun SaturnCheatsRamOverlay(
    nativeHandle: Long,
    hardcoreActive: Boolean,
    onSwitchToSoftcore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    var searchValText by remember { mutableStateOf("") }
    var searchCount by remember { mutableIntStateOf(-1) }
    var results by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }

    BackHandler(onBack = onDismiss)

    fun refreshResults() {
        val raw = if (nativeHandle != 0L) NativeSaturnCore.nativeMemSearchGetResults(nativeHandle, 40) else IntArray(0)
        val parsed = ArrayList<Pair<Int, Int>>(raw.size / 2)
        var i = 0
        while (i + 1 < raw.size) {
            parsed += raw[i] to raw[i + 1]
            i += 2
        }
        results = parsed
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.80f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(20.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.Code, contentDescription = null, tint = colors.green, modifier = Modifier.size(22.dp))
                    Text(
                        text = stringResource(R.string.saturn_ram_finder_title),
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = colors.text,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (hardcoreActive) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(WatermelonColors.gold.copy(alpha = 0.14f))
                            .border(1.dp, WatermelonColors.gold.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.saturn_ram_hardcore_blocked),
                            fontFamily = SpaceGrotesk,
                            fontSize = 13.5.sp,
                            color = WatermelonColors.gold,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.green)
                                .bouncingClickable { onSwitchToSoftcore() }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.saturn_ram_switch_softcore),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF061014),
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.bg)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            if (searchValText.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.v790_ram_enter_value),
                                    color = colors.text3,
                                    fontFamily = WatermelonMono,
                                    fontSize = 13.sp,
                                )
                            }
                            BasicTextField(
                                value = searchValText,
                                onValueChange = { s -> searchValText = s.filter { it.isDigit() } },
                                textStyle = TextStyle(color = colors.text, fontFamily = WatermelonMono, fontSize = 13.sp),
                                cursorBrush = SolidColor(colors.green),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.green)
                                .bouncingClickable {
                                    val v = searchValText.toLongOrNull()?.toInt() ?: return@bouncingClickable
                                    if (nativeHandle != 0L) {
                                        if (searchCount < 0) NativeSaturnCore.nativeMemSearchReset(nativeHandle, 2, 2)
                                        searchCount = NativeSaturnCore.nativeMemSearchFilter(nativeHandle, 0, v)
                                        refreshResults()
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.v790_ram_filter),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Color(0xFF061014),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface2)
                                .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                .bouncingClickable {
                                    if (nativeHandle != 0L) {
                                        searchCount = NativeSaturnCore.nativeMemSearchReset(nativeHandle, 2, 2)
                                        results = emptyList()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.saturn_ram_reset_search),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = colors.text2,
                            )
                        }
                    }

                    if (searchCount >= 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.v790_ram_results_count, searchCount),
                            fontFamily = WatermelonMono,
                            fontSize = 12.sp,
                            color = colors.green,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(results) { (addr, value) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "0x%08X".format(addr),
                                    fontFamily = WatermelonMono,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.text,
                                )
                                Text(
                                    text = stringResource(R.string.v790_ram_current_val, value.toString()),
                                    fontFamily = WatermelonMono,
                                    fontSize = 12.sp,
                                    color = colors.green,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            UnifiedBackButton(onClick = onDismiss)
        }
    }
}
