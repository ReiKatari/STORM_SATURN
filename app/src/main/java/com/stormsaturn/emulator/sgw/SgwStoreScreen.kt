package com.stormsaturn.emulator.sgw

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.theme.Manrope
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonColors
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun SgwStoreScreen(
    state: SgwStoreUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onFilterChanged: (SgwCatalogFilter) -> Unit,
    onInstallOrUpdate: (SgwStoreItem, SgwDownloadSourceChoice, Rom?) -> Unit,
    onCancelDownload: () -> Unit,
    onDismissStatus: () -> Unit,
) {
    val colors = watermelon
    var pendingItemDialog by remember { mutableStateOf<Pair<SgwStoreItem, Rom?>?>(null) }

    Surface(color = colors.bg, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
        ) {
            // Top bar matching WatermelonLibraryHeader
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.close),
                        tint = colors.text,
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        text = stringResource(R.string.sgw_store_title),
                        color = colors.text,
                        fontFamily = SpaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.sgw_store_subtitle),
                        color = colors.text3,
                        fontFamily = Manrope,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.action_refresh_rom_list),
                        tint = colors.green,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

            // Search box
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = colors.text3,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChanged,
                    singleLine = true,
                    textStyle = TextStyle(color = colors.text, fontSize = 14.sp, fontFamily = Manrope),
                    cursorBrush = SolidColor(colors.green),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth()) {
                            if (state.searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.sgw_store_search_hint),
                                    color = colors.text3,
                                    fontSize = 14.sp,
                                    fontFamily = Manrope,
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                if (state.searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = colors.text3,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onSearchQueryChanged("") },
                    )
                }
            }

            // Filter pills
            val updatesCount = state.updatesByItemKey.size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SgwFilterChip(
                    label = stringResource(R.string.sgw_filter_all),
                    selected = state.filter == SgwCatalogFilter.ALL,
                    onClick = { onFilterChanged(SgwCatalogFilter.ALL) },
                )
                SgwFilterChip(
                    label = stringResource(R.string.sgw_filter_saturn),
                    selected = state.filter == SgwCatalogFilter.SATURN,
                    onClick = { onFilterChanged(SgwCatalogFilter.SATURN) },
                )
                SgwFilterChip(
                    label = stringResource(R.string.sgw_filter_ra),
                    selected = state.filter == SgwCatalogFilter.RETROACHIEVEMENTS,
                    onClick = { onFilterChanged(SgwCatalogFilter.RETROACHIEVEMENTS) },
                )
                SgwFilterChip(
                    label = stringResource(R.string.sgw_filter_rus),
                    selected = state.filter == SgwCatalogFilter.RUSSIAN,
                    onClick = { onFilterChanged(SgwCatalogFilter.RUSSIAN) },
                )
                SgwFilterChip(
                    label = if (updatesCount > 0) {
                        stringResource(R.string.sgw_filter_updates_count, updatesCount)
                    } else {
                        stringResource(R.string.sgw_filter_updates)
                    },
                    selected = state.filter == SgwCatalogFilter.UPDATES,
                    highlight = updatesCount > 0,
                    onClick = { onFilterChanged(SgwCatalogFilter.UPDATES) },
                )
            }

            // Active download bar
            val dl = state.activeDownload
            if (dl != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${dl.stageLabel}: ${dl.title}",
                                color = colors.text,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sizeText = if (dl.totalBytes > 0L) {
                                "${formatBytes(dl.bytesDownloaded)} / ${formatBytes(dl.totalBytes)} (${dl.percent}%)"
                            } else {
                                formatBytes(dl.bytesDownloaded)
                            }
                            Text(
                                text = sizeText,
                                color = colors.text3,
                                fontFamily = WatermelonMono,
                                fontSize = 11.sp,
                            )
                        }
                        TextButton(onClick = onCancelDownload) {
                            Text(text = stringResource(R.string.cancel), color = colors.red)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (dl.percent >= 0) {
                        LinearProgressIndicator(
                            progress = dl.percent / 100f,
                            color = colors.green,
                            backgroundColor = colors.surface3,
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        )
                    } else {
                        LinearProgressIndicator(
                            color = colors.green,
                            backgroundColor = colors.surface3,
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        )
                    }
                }
            }

            // Status message banner
            val statusMsg = state.lastStatusMessage
            if (!statusMsg.isNullOrBlank()) {
                val accent = if (state.lastStatusIsError) colors.red else colors.green
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = statusMsg,
                        color = colors.text,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = colors.text2,
                        modifier = Modifier.size(16.dp).clickable { onDismissStatus() },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            when {
                state.isLoading && state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = colors.green)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.sgw_loading_catalog),
                                color = colors.text2,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
                state.errorMessage != null && state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = state.errorMessage,
                                color = colors.red,
                                fontSize = 14.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = onRefresh,
                                colors = ButtonDefaults.buttonColors(backgroundColor = colors.green),
                            ) {
                                Text(stringResource(R.string.retry), color = Color.Black)
                            }
                        }
                    }
                }
                state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.sgw_empty_results),
                            color = colors.text3,
                            fontSize = 14.sp,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(state.items, key = { it.key }) { item ->
                            val matchedRom = state.matchedLocalRomByItemKey[item.key]
                            val updateInfo = state.updatesByItemKey[item.key]
                            SgwCatalogCard(
                                item = item,
                                matchedRom = matchedRom,
                                updateInfo = updateInfo,
                                isDownloadingAnything = state.activeDownload != null,
                                onActionClick = { pendingItemDialog = Pair(item, matchedRom) },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingItemDialog?.let { (item, matchedRom) ->
        SgwInstallChoiceDialog(
            item = item,
            matchedRom = matchedRom,
            updateInfo = state.updatesByItemKey[item.key],
            onDismiss = { pendingItemDialog = null },
            onConfirm = { choice ->
                pendingItemDialog = null
                onInstallOrUpdate(item, choice, matchedRom)
            },
        )
    }
}

@Composable
private fun SgwFilterChip(
    label: String,
    selected: Boolean,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = watermelon
    val bg = when {
        selected -> colors.green
        highlight -> colors.red.copy(alpha = 0.16f)
        else -> colors.surface
    }
    val border = when {
        selected -> colors.green
        highlight -> colors.red.copy(alpha = 0.6f)
        else -> colors.line
    }
    val fg = when {
        selected -> Color(0xFF071018)
        highlight -> colors.red
        else -> colors.text2
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun SgwCatalogCard(
    item: SgwStoreItem,
    matchedRom: Rom?,
    updateInfo: SgwGameUpdateInfo?,
    isDownloadingAnything: Boolean,
    onActionClick: () -> Unit,
) {
    val colors = watermelon
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(
                width = if (updateInfo != null) 1.5.dp else 1.dp,
                color = if (updateInfo != null) colors.green else colors.line,
                shape = shape,
            )
            .clickable(enabled = !isDownloadingAnything && item.canDownload, onClick = onActionClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(58.dp)
                .aspectRatio(0.85f)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface2),
            contentAlignment = Alignment.Center,
        ) {
            if (!item.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.coverUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = item.title.take(2).uppercase(),
                    color = colors.green,
                    fontFamily = SpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                SmallBadge(
                    text = "SATURN",
                    bg = colors.surface3,
                    fg = colors.text,
                )
                if (item.isMultiDisc) {
                    SmallBadge(
                        text = "${item.discCount.coerceIn(2, 4)}D",
                        bg = Color(0xFF0E7490).copy(alpha = 0.85f),
                        fg = Color(0xFFE0F2FE),
                    )
                }
                if (item.ramBadge.isNotBlank()) {
                    SmallBadge(
                        text = item.ramBadge,
                        bg = Color(0xFF3B0764).copy(alpha = 0.85f),
                        fg = Color(0xFFF3E8FF),
                    )
                }
                if (item.hasRussian) {
                    SmallBadge(
                        text = "RUS",
                        bg = colors.greenDim,
                        fg = colors.green,
                    )
                }
                if (item.hasRetroAchievements) {
                    SmallBadge(
                        text = "RA",
                        bg = WatermelonColors.gold.copy(alpha = 0.2f),
                        fg = WatermelonColors.gold,
                    )
                }
                if (item.effectiveVersion.isNotBlank()) {
                    Text(
                        text = item.effectiveVersion,
                        color = colors.text3,
                        fontFamily = WatermelonMono,
                        fontSize = 10.sp,
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            val metaLine = buildList {
                if (item.sizeLabel.isNotBlank()) add(item.sizeLabel)
                if (item.regions.isNotEmpty()) add(item.regions.joinToString("/"))
                item.latestTranslation?.author?.takeIf { it.isNotBlank() }?.let { add(it) }
            }.joinToString(" | ")
            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    color = colors.text3,
                    fontFamily = Manrope,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (updateInfo != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${updateInfo.currentVersion} -> ${updateInfo.latestVersion}",
                    color = colors.green,
                    fontFamily = WatermelonMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                )
            } else if (matchedRom != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.sgw_installed_badge),
                    color = colors.text2,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        IconButton(
            onClick = onActionClick,
            enabled = !isDownloadingAnything && item.canDownload,
        ) {
            Icon(
                imageVector = if (updateInfo != null) Icons.Filled.SystemUpdateAlt else Icons.Filled.CloudDownload,
                contentDescription = item.title,
                tint = if (updateInfo != null) colors.green else colors.text2,
            )
        }
    }
}

@Composable
private fun SmallBadge(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun SgwInstallChoiceDialog(
    item: SgwStoreItem,
    matchedRom: Rom?,
    updateInfo: SgwGameUpdateInfo?,
    onDismiss: () -> Unit,
    onConfirm: (SgwDownloadSourceChoice) -> Unit,
) {
    val colors = watermelon
    val choices = remember(item) { SgwGameUpdateChecker.buildDownloadChoices(item) }
    var selectedChoice by remember(choices) { mutableStateOf(choices.firstOrNull()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        backgroundColor = colors.surface,
        title = {
            Text(
                text = if (matchedRom != null) {
                    stringResource(R.string.sgw_dialog_update_title, item.title)
                } else {
                    stringResource(R.string.sgw_dialog_download_title, item.title)
                },
                color = colors.text,
                fontFamily = SpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (matchedRom != null) {
                    Text(
                        text = stringResource(R.string.sgw_dialog_replace_notice, matchedRom.fileName),
                        color = colors.text2,
                        fontSize = 12.5.sp,
                    )
                }
                if (updateInfo != null && updateInfo.changelog.isNotBlank()) {
                    Text(
                        text = updateInfo.changelog,
                        color = colors.text3,
                        fontSize = 12.sp,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                choices.forEach { choice ->
                    val selected = choice.id == selectedChoice?.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.greenDim else colors.surface2)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) colors.green else colors.line,
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable { selectedChoice = choice }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = choice.label,
                                color = colors.text,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            )
                            if (choice.sizeLabel.isNotBlank()) {
                                Text(
                                    text = choice.sizeLabel,
                                    color = colors.text3,
                                    fontFamily = WatermelonMono,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val activeChoice = selectedChoice
            Button(
                onClick = { if (activeChoice != null) onConfirm(activeChoice) },
                enabled = activeChoice != null,
                colors = ButtonDefaults.buttonColors(backgroundColor = colors.green),
            ) {
                Text(
                    text = if (matchedRom != null) {
                        stringResource(R.string.sgw_action_update_replace)
                    } else {
                        stringResource(R.string.sgw_action_download_install)
                    },
                    color = Color(0xFF071018),
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel), color = colors.text2)
            }
        },
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(java.util.Locale.US, "%.2f GB", gb)
}
