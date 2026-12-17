package com.stormsaturn.emulator.ui.romlist.composables

import android.content.Context
import android.view.Gravity
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.extensions.ApplyImmersiveDialogWindow
import com.stormsaturn.emulator.ui.theme.Manrope
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon
import java.util.Locale

fun showTopCenterToast(context: Context, message: String, duration: Int = Toast.LENGTH_SHORT) {
    Toast.makeText(context, message, duration).apply {
        setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, 96)
    }.show()
}

@Composable
fun RomDeleteConfirmDialog(
    rom: Rom,
    isDeleting: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = watermelon
    Dialog(onDismissRequest = { if (!isDeleting) onDismiss() }) {
        ApplyImmersiveDialogWindow()
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material.LocalElevationOverlay provides null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                elevation = 22.dp,
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .border(1.dp, colors.red.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.red.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteForever,
                                contentDescription = null,
                                tint = colors.red,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.rom_delete_confirm_title),
                            color = colors.text,
                            fontFamily = SpaceGrotesk,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = romDisplayName(rom),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = rom.fileName,
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.rom_delete_confirm_message),
                        color = colors.text2,
                        fontFamily = Manrope,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            enabled = !isDeleting,
                        ) {
                            Text(
                                text = stringResource(android.R.string.cancel),
                                color = colors.text2,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onConfirm,
                            enabled = !isDeleting,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                backgroundColor = colors.red,
                                contentColor = Color.White,
                            ),
                            border = BorderStroke(1.dp, colors.red),
                        ) {
                            Text(
                                text = stringResource(R.string.rom_action_delete_game),
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SgwStreamLaunchDialog(
    rom: Rom,
    bytesDownloaded: Long,
    totalBytes: Long,
    stageLabel: String,
    onCancel: () -> Unit,
) {
    val colors = watermelon
    Dialog(onDismissRequest = onCancel) {
        ApplyImmersiveDialogWindow()
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material.LocalElevationOverlay provides null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surface,
                elevation = 22.dp,
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .border(1.dp, colors.green.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.green.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDownload,
                                contentDescription = null,
                                tint = colors.green,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = romDisplayName(rom),
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stageLabel.ifBlank { stringResource(R.string.sgw_streaming_launch_title) },
                                color = colors.green,
                                fontFamily = Manrope,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    if (totalBytes > 0L) {
                        val fraction = (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = fraction,
                            color = colors.green,
                            backgroundColor = colors.surface2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                        Spacer(Modifier.height(6.dp))
                        val dlMb = String.format(Locale.US, "%.1f", bytesDownloaded / (1024.0 * 1024.0))
                        val totMb = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
                        Text(
                            text = "$dlMb / $totMb MB (${(fraction * 100).toInt()}%)",
                            color = colors.text3,
                            fontFamily = WatermelonMono,
                            fontSize = 11.sp,
                        )
                    } else {
                        LinearProgressIndicator(
                            color = colors.green,
                            backgroundColor = colors.surface2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onCancel) {
                            Text(
                                text = stringResource(android.R.string.cancel),
                                color = colors.red,
                                fontFamily = SpaceGrotesk,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
