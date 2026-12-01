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
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.SaturnCartridge
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.RomModTagExtractor
import com.stormsaturn.emulator.sgw.SgwUpdateKind
import com.stormsaturn.emulator.ui.common.StormCoverModPill
import com.stormsaturn.emulator.ui.common.StormCoverPlatformPill
import com.stormsaturn.emulator.ui.common.resolveRomVersionLabel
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
    sgwUpdateKind: SgwUpdateKind? = null,
    onSgwUpdateClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = watermelon
    val context = LocalContext.current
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
    val showUpdateBadge = sgwUpdateKind != null && sgwUpdateKind != SgwUpdateKind.TRANSLATION_AVAILABLE
    val topBadgeGap = if (showUpdateBadge) 21.dp else 7.dp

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

        val leftSpineInset = if (cardStyle == "3d_boxart") 15.dp else 7.dp
        val modLabel = remember(rom.fileName, rom.name, rom.config.customName) {
            RomModTagExtractor.primaryModTag(rom)
        }
        val gridVersionLabel = remember(rom.fileName, rom.name) { resolveRomVersionLabel(rom) }
        val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
        val consoleOverride = rom.config.consoleModel
            ?: remember(rom.uri, rom.fileName, rom.retroAchievementsHash) {
                val key = "rom_console_model_${rom.retroAchievementsHash.ifBlank { rom.fileName }}"
                prefs.getString(key, null)?.let { SaturnConsoleSystem.fromPreference(it) }
            }
        val consoleSystem = remember(rom.fileName, rom.name, rom.developerName, rom.productId, rom.format, consoleOverride) {
            SaturnConsoleSystem.detectForMetadata(
                fileName = rom.fileName,
                romName = rom.name,
                developerName = rom.developerName,
                productId = rom.productId,
                format = rom.format,
                overrideModel = consoleOverride,
            )
        }
        val platformColor = when (consoleSystem) {
            SaturnConsoleSystem.VICTOR_VSATURN -> Color(0xD97C3AED)
            SaturnConsoleSystem.SEGA_STV -> Color(0xD9D97706)
            else -> Color(0xD90284C7)
        }
        val hwTags = remember(rom.recommendedCartridge, rom.supports3dPad, rom.discCount) {
            buildList {
                when (rom.recommendedCartridge) {
                    SaturnCartridge.RAM_4MB -> add("4MB RAM")
                    SaturnCartridge.RAM_1MB -> add("1MB RAM")
                    SaturnCartridge.KOF_95, SaturnCartridge.ULTRAMAN -> add("ROM CART")
                    else -> Unit
                }
                if (rom.supports3dPad) add("3D PAD")
                if (rom.discCount > 1) add("${rom.discCount}-DISC")
            }
        }

        // Top-Center SGW Update pill (exact STORM DS parity)
        if (showUpdateBadge) {
            val badgeShape = RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .clip(badgeShape)
                    .background(Color(0xD90A101C))
                    .border(0.85.dp, colors.green.copy(alpha = 0.85f), badgeShape)
                    .clickable(enabled = onSgwUpdateClick != null) { onSgwUpdateClick?.invoke() }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdateAlt,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(9.dp),
                    )
                    Text(
                        text = stringResource(R.string.sgw_badge_update),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // Top badges row: Left (Platform on row 1, Region on row 2, MOD underneath); Right (Star, Version, RA)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = leftSpineInset, end = 7.dp, top = topBadgeGap, bottom = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                StormCoverPlatformPill(
                    text = consoleSystem.badgeLabel,
                    accentColor = platformColor,
                )
                val regionBadge = resolveRomRegionBadge(rom)
                if (regionBadge != null) {
                    RegionBadge(flag = regionBadge.first, code = regionBadge.second)
                }
                if (modLabel != null) {
                    StormCoverModPill(
                        text = modLabel,
                        compact = false,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (rom.isFavorite) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = WatermelonColors.favoriteStar,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xD90F172A))
                        .border(0.7.dp, Color(0x9900E5FF), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = gridVersionLabel,
                        color = Color(0xFF00E5FF),
                        fontFamily = WatermelonMono,
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (showAchievementBadge) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xD90F172A))
                            .border(0.7.dp, WatermelonColors.gold.copy(alpha = 0.70f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.5.dp),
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
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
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
                if (hwTags.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(bottom = 3.dp),
                    ) {
                        hwTags.forEach { tag -> CoverHardwareChip(tag) }
                    }
                }
                Text(
                    text = romDisplayName(rom),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val hours = formatHoursLabel(context, rom.totalPlayTime)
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
            if (hwTags.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(start = 34.dp, end = 7.dp, bottom = 7.dp),
                ) {
                    hwTags.take(2).forEach { tag -> CoverHardwareChip(tag) }
                }
            }
        }

        if (isFocused) {
            Box(Modifier.aspectRatio(SaturnBoxArtAspectRatio).fillMaxWidth().border(3.dp, colors.red, shape))
        }
    }
}

@Composable
private fun CoverHardwareChip(tag: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xD90F172A))
            .border(0.7.dp, Color(0x9900E5FF), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        Text(
            text = tag,
            color = Color(0xFF00E5FF),
            fontFamily = WatermelonMono,
            fontSize = 7.sp,
            lineHeight = 8.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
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
