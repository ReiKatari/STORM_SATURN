package com.stormsaturn.emulator.ui.romlist.composables

import android.text.format.DateUtils
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.theme.*
import kotlin.time.Duration

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RomListRow(
    rom: Rom,
    coverUrl: String?,
    boxArtUrl: String? = null,
    boxArtLoading: Boolean = false,
    allowConfiguration: Boolean,
    showAchievementBadge: Boolean,
    sgwUpdateKind: com.stormsaturn.emulator.sgw.SgwUpdateKind? = null,
    onSgwUpdateClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onConfigClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
    val cardStyle = AppThemeManager.cardStyleState.value
    val cornerRadius = when (cardStyle) {
        "3d_boxart" -> 4.dp
        "flat_minimal" -> 0.dp
        else -> 8.dp
    }
    val shape = RoundedCornerShape(cornerRadius)
    val borderWidth = when (cardStyle) {
        "3d_boxart" -> 1.2.dp
        "flat_minimal" -> 0.5.dp
        else -> 0.75.dp
    }
    val borderColor = if (cardStyle == "3d_boxart") Color.White.copy(alpha = 0.22f) else colors.line
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .padding(horizontal = 10.dp, vertical = 2.5.dp)
            .clip(shape)
            .background(colors.surface)
            .border(borderWidth, borderColor, shape)
            .then(if (isFocused) Modifier.border(2.5.dp, colors.red, shape) else Modifier)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress,
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(50.dp)
                .aspectRatio(SaturnBoxArtAspectRatio)
                .clip(RoundedCornerShape(6.dp)),
        ) {
            WatermelonRomArt(
                rom = rom,
                boxArtUrl = boxArtUrl,
                raCoverUrl = coverUrl,
                initialsFontSize = 18.sp,
                boxArtLoading = boxArtLoading,
                modifier = Modifier.fillMaxSize(),
            )
            if (rom.isFavorite) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = WatermelonColors.favoriteStar,
                        modifier = Modifier.size(10.dp),
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = romDisplayName(rom),
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontSize = 13.5.sp,
                lineHeight = 17.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            val subtitle = buildSubtitle(rom, context)
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = colors.text3,
                    fontFamily = Manrope,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.5.dp),
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        val regionBadge = resolveRomRegionBadge(rom)
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (showAchievementBadge) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                            .border(0.7.dp, WatermelonColors.gold.copy(alpha = 0.70f), RoundedCornerShape(3.dp))
                            .padding(horizontal = 3.5.dp, vertical = 1.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = "Achievements",
                                tint = WatermelonColors.gold,
                                modifier = Modifier.size(9.dp),
                            )
                            Spacer(Modifier.width(1.5.dp))
                            Text(
                                text = "RA",
                                style = TextStyle(
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = WatermelonColors.gold,
                                ),
                            )
                        }
                    }
                }
                if (rom.isTranslatedRus) {
                    SaturnPillBadge(
                        text = "RUS",
                        bg = Color(0xFF065F46).copy(alpha = 0.92f),
                        border = Color(0xFF34D399).copy(alpha = 0.80f),
                        fg = Color(0xFFD1FAE5),
                    )
                }
                if (rom.isMultiDisc) {
                    SaturnPillBadge(
                        text = "${rom.discCount}D",
                        bg = Color(0xFF0E7490).copy(alpha = 0.90f),
                        border = Color(0xFF22D3EE).copy(alpha = 0.70f),
                        fg = Color(0xFFE0F2FE),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                val suppressDuplicateRusRegion = rom.isTranslatedRus && regionBadge?.second == "RUS"
                if (regionBadge != null && !suppressDuplicateRusRegion) {
                    RegionBadge(flag = regionBadge.first, code = regionBadge.second)
                }
                PlatformBadge(text = "SATURN", fontSize = 8.sp)
            }
            val ramLabel = rom.recommendedCartridge.shortLabel
            if (ramLabel.isNotEmpty()) {
                SaturnPillBadge(
                    text = ramLabel,
                    bg = Color(0xFF3B0764).copy(alpha = 0.88f),
                    border = Color(0xFFC084FC).copy(alpha = 0.70f),
                    fg = Color(0xFFF3E8FF),
                )
            }
            val hours = formatHoursLabel(rom.totalPlayTime)
            if (hours.isNotEmpty()) {
                Text(
                    text = hours,
                    color = colors.text3,
                    fontFamily = WatermelonMono,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }

        if (sgwUpdateKind != null) {
            val badgeText = stringResource(
                if (sgwUpdateKind == com.stormsaturn.emulator.sgw.SgwUpdateKind.TRANSLATION_AVAILABLE) {
                    R.string.sgw_badge_rus
                } else {
                    R.string.sgw_badge_update
                },
            )
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.green)
                    .clickable(enabled = onSgwUpdateClick != null) { onSgwUpdateClick?.invoke() }
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(
                    text = badgeText,
                    color = MaterialTheme.colors.onPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                )
            }
        }

        if (allowConfiguration) {
            IconButton(
                onClick = onConfigClick,
                modifier = Modifier.size(34.dp).padding(start = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.rom_config),
                    tint = colors.text3,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
fun FolderListRow(
    name: String,
    relativePath: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 1.dp)
            .clip(shape)
            .then(if (isFocused) Modifier.border(3.dp, colors.red, shape) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.greenDim),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Folder,
                contentDescription = null,
                tint = colors.green,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = name,
                color = colors.text,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (relativePath.isNotEmpty() && relativePath != name) {
                Text(
                    text = relativePath,
                    color = colors.text3,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun buildSubtitle(rom: Rom, context: android.content.Context): String {
    val parts = mutableListOf<String>()
    if (rom.productId.isNotBlank()) parts += rom.productId
    if (rom.format.isNotBlank()) parts += rom.format
    if (rom.developerName.isNotBlank()) parts += rom.developerName
    if (rom.totalPlayTime != Duration.ZERO) {
        parts += context.getString(R.string.rom_total_play_time_format, formatPlayTime(context, rom.totalPlayTime))
    }
    if (parts.isEmpty()) parts += rom.fileName
    return parts.joinToString(" | ")
}
