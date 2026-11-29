package com.stormsaturn.emulator.ui.romlist.composables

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.theme.AppThemeManager
import com.stormsaturn.emulator.ui.theme.WatermelonColors
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

fun Modifier.watermelonFocusRing(focused: Boolean, red: Color, shape: RoundedCornerShape): Modifier {
    return if (focused) this.border(3.dp, red, shape) else this
}

private val RomCardSpineBrush = Brush.horizontalGradient(
    listOf(
        Color.Black.copy(alpha = 0.70f),
        Color.Black.copy(alpha = 0.42f),
        Color.White.copy(alpha = 0.30f),
        Color.Transparent,
    ),
)
private val RomCardTopGlossBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.28f),
        Color.White.copy(alpha = 0.05f),
        Color.Transparent,
    ),
)
private val RomCardGlassBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.15f),
        Color.Transparent,
    ),
)
private val RomCardFooterScrimBrush = Brush.verticalGradient(
    listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RomGridCard(
    rom: Rom,
    coverUrl: String?,
    boxArtUrl: String? = null,
    boxArtLoading: Boolean = false,
    showAchievementBadge: Boolean,
    sgwUpdateKind: com.stormsaturn.emulator.sgw.SgwUpdateKind? = null,
    onSgwUpdateClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val cardStyle = AppThemeManager.cardStyleState.value
    val cornerRadius = when (cardStyle) {
        "3d_boxart" -> 5.dp
        "flat_minimal" -> 2.dp
        else -> 14.dp
    }
    val shadowElevation = when (cardStyle) {
        "3d_boxart" -> 12.dp
        "flat_minimal" -> 0.dp
        else -> 6.dp
    }
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.94f
            isFocused -> 1.03f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    var artLoaded by remember(rom.uri) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .fillMaxWidth()
            .aspectRatio(SaturnBoxArtAspectRatio)
            .shadow(shadowElevation, shape)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongPress,
            ),
    ) {
        WatermelonRomArt(
            rom = rom,
            boxArtUrl = boxArtUrl,
            raCoverUrl = coverUrl,
            initialsFontSize = 40.sp,
            boxArtLoading = boxArtLoading,
            modifier = Modifier.aspectRatio(SaturnBoxArtAspectRatio).fillMaxWidth(),
            onArtLoadedChanged = { artLoaded = it },
        )

        val borderColor = when (cardStyle) {
            "flat_minimal" -> colors.line
            "3d_boxart" -> Color.White.copy(alpha = 0.40f)
            else -> Color.White.copy(alpha = 0.20f)
        }
        val borderWidth = when (cardStyle) {
            "3d_boxart" -> 1.5.dp
            "flat_minimal" -> 1.dp
            else -> 1.2.dp
        }
        Box(Modifier.aspectRatio(SaturnBoxArtAspectRatio).fillMaxWidth().border(borderWidth, borderColor, shape))

        if (cardStyle == "3d_boxart") {
            // Sega Saturn jewel case spine + ridges on left edge
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(11.dp)
                    .background(RomCardSpineBrush),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .background(RomCardTopGlossBrush),
            )
        } else if (cardStyle == "glassmorphism") {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .background(RomCardGlassBrush),
            )
        }

        // Top-left Saturn badges: Region + SATURN + Multi-Disc + RUS + RAM + RA
        val leftSpineInset = if (cardStyle == "3d_boxart") 15.dp else 6.dp
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = leftSpineInset, top = 6.dp, end = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val regionBadge = resolveRomRegionBadge(rom)
                val suppressDuplicateRusRegion = rom.isTranslatedRus && regionBadge?.second == "RUS"
                if (regionBadge != null && !suppressDuplicateRusRegion) {
                    RegionBadge(flag = regionBadge.first, code = regionBadge.second)
                }
                PlatformBadge(text = "SATURN")
                if (rom.isMultiDisc) {
                    SaturnPillBadge(
                        text = "${rom.discCount}D",
                        bg = Color(0xFF0E7490).copy(alpha = 0.90f),
                        border = Color(0xFF22D3EE).copy(alpha = 0.70f),
                        fg = Color(0xFFE0F2FE),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (showAchievementBadge) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF0F172A).copy(alpha = 0.88f))
                            .border(0.7.dp, WatermelonColors.gold.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = "Achievements",
                                tint = WatermelonColors.gold,
                                modifier = Modifier.size(10.dp),
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = "RA",
                                style = TextStyle(
                                    fontSize = 8.sp,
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
                val ramLabel = rom.recommendedCartridge.shortLabel
                if (ramLabel.isNotEmpty()) {
                    SaturnPillBadge(
                        text = ramLabel,
                        bg = Color(0xFF3B0764).copy(alpha = 0.88f),
                        border = Color(0xFFC084FC).copy(alpha = 0.70f),
                        fg = Color(0xFFF3E8FF),
                    )
                }
            }
        }

        if (rom.isFavorite || sgwUpdateKind != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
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
                            .clip(RoundedCornerShape(5.dp))
                            .background(colors.green)
                            .clickable(enabled = onSgwUpdateClick != null) { onSgwUpdateClick?.invoke() }
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = badgeText,
                            color = MaterialTheme.colors.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                        )
                    }
                }
                if (rom.isFavorite) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = WatermelonColors.favoriteStar,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }

        if (!artLoaded) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(RomCardFooterScrimBrush)
                    .padding(start = if (cardStyle == "3d_boxart") 15.dp else 8.dp, end = 8.dp, top = 20.dp, bottom = 8.dp),
            ) {
                Text(
                    text = romDisplayName(rom),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val hours = formatHoursLabel(rom.totalPlayTime)
                if (hours.isNotEmpty()) {
                    Text(
                        text = hours,
                        color = Color.White.copy(alpha = 0.65f),
                        fontFamily = WatermelonMono,
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        } else {
            RomMiniIcon(
                rom = rom,
                raCoverUrl = coverUrl,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = if (cardStyle == "3d_boxart") 15.dp else 7.dp, top = 7.dp, end = 7.dp, bottom = 7.dp),
            )
        }

        if (isFocused) {
            Box(Modifier.aspectRatio(SaturnBoxArtAspectRatio).fillMaxWidth().border(3.dp, colors.red, shape))
        }
    }
}

@Composable
fun SaturnPillBadge(
    text: String,
    bg: Color,
    border: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .border(0.7.dp, border, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.5.dp),
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
fun FolderGridCard(
    name: String,
    relativePath: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    gameCount: Int? = null,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(8.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, if (isFocused) colors.red else colors.line, shape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(start = 11.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Folder,
            contentDescription = null,
            tint = colors.green,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column {
            Text(
                text = name,
                color = colors.text,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = when {
                gameCount != null -> gameCount.toString()
                relativePath.isNotEmpty() && relativePath != name -> relativePath
                else -> null
            }
            if (sub != null) {
                Text(
                    text = sub,
                    color = colors.text3,
                    fontFamily = WatermelonMono,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
