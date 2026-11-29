package com.stormsaturn.emulator.sgw

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.WatermelonRowSeparator
import com.stormsaturn.emulator.ui.common.bouncingClickable
import com.stormsaturn.emulator.ui.theme.Manrope
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.WatermelonColors
import com.stormsaturn.emulator.ui.theme.WatermelonMono
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun SgwStoreScreen(
    state: SgwStoreUiState,
    highlightedRomUri: String? = null,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onFilterChanged: (SgwCatalogFilter) -> Unit,
    onInstallOrUpdate: (SgwStoreItem, SgwDownloadSourceChoice, Rom?) -> Unit,
    onCancelDownload: () -> Unit,
    onDismissStatus: () -> Unit,
) {
    val colors = watermelon
    val context = LocalContext.current
    val sgwImageLoader = remember(context) {
        ImageLoader.Builder(context)
            .okHttpClient { SgwApiClient.imageClient }
            .crossfade(true)
            .build()
    }
    var pendingItemDialog by remember { mutableStateOf<Pair<SgwStoreItem, Rom?>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg),
    ) {
        // Top Header Bar (100% identical to STORM DS / STORM GBCA; back uses bottom UnifiedBackButton)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudDownload,
                        contentDescription = null,
                        tint = colors.red,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.sgw_store_title),
                        color = colors.text,
                        fontFamily = Manrope,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.sgw_store_subtitle),
                        color = colors.text2,
                        fontFamily = Manrope,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                        .bouncingClickable(enabled = !state.isLoading, onClick = onRefresh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = if (state.isLoading) colors.text3 else colors.text,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            WatermelonRowSeparator()
        }

        // Main Content Area
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            // Search input (identical to STORM DS / STORM GBCA)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = colors.text3, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.sgw_store_search_hint),
                            color = colors.text3,
                            fontSize = 14.sp,
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChanged,
                        singleLine = true,
                        textStyle = TextStyle(color = colors.text, fontSize = 14.sp),
                        cursorBrush = SolidColor(colors.red),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = null,
                        tint = colors.text3,
                        modifier = Modifier.size(18.dp).clickable { onSearchQueryChanged("") },
                    )
                }
            }

            // Tabs row (identical to STORM DS / STORM GBCA): Sega Saturn | Translations | Updates (N)
            val tabs = remember(state.updatesCount) {
                listOf(
                    SgwCatalogFilter.SATURN to "Sega Saturn",
                    SgwCatalogFilter.TRANSLATIONS to null,
                    SgwCatalogFilter.UPDATES to null,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tabs.forEach { (tab, fixedLabel) ->
                    val selected = state.filter == tab
                    val label = when (tab) {
                        SgwCatalogFilter.TRANSLATIONS -> stringResource(R.string.sgw_tab_translations)
                        SgwCatalogFilter.UPDATES -> stringResource(R.string.sgw_tab_updates, state.updatesCount)
                        else -> fixedLabel ?: tab.name
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.red else colors.surface)
                            .border(1.dp, if (selected) colors.red else colors.line, RoundedCornerShape(8.dp))
                            .clickable { onFilterChanged(tab) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.White else colors.text2,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Active download bar (identical to STORM DS / STORM GBCA)
            val dl = state.activeDownload
            if (dl != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.green, RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dl.title,
                                color = colors.text,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val dlStr = Formatter.formatShortFileSize(context, dl.bytesDownloaded)
                            val totStr = if (dl.totalBytes > 0L) {
                                " / ${Formatter.formatShortFileSize(context, dl.totalBytes)}"
                            } else {
                                ""
                            }
                            Text("${dl.stageLabel}: $dlStr$totStr", color = colors.text2, fontSize = 11.sp)
                        }
                        Text(
                            text = stringResource(R.string.cancel),
                            color = colors.red,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { onCancelDownload() }.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    if (dl.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = (dl.bytesDownloaded.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f),
                            color = colors.green,
                            backgroundColor = colors.surface3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(
                            color = colors.green,
                            backgroundColor = colors.surface3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Result feedback banner (identical to STORM DS / STORM GBCA)
            val statusMsg = state.lastStatusMessage
            if (!statusMsg.isNullOrBlank()) {
                val bgColor = if (state.lastStatusIsError) colors.surface2 else colors.greenDim
                val borderColor = if (state.lastStatusIsError) colors.red else colors.green
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(statusMsg, color = colors.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = null,
                        tint = colors.text2,
                        modifier = Modifier.size(18.dp).clickable { onDismissStatus() },
                    )
                }
            }

            val isBusy = state.activeDownload != null
            val q = state.searchQuery.trim()
            val triggerInstallOrDialog: (SgwStoreItem, Rom?) -> Unit = { item, replacingRom ->
                val choices = SgwGameUpdateChecker.buildDownloadChoices(item)
                if (choices.size == 1 && replacingRom == null) {
                    onInstallOrUpdate(item, choices.first(), null)
                } else if (choices.isNotEmpty()) {
                    if (replacingRom != null && choices.size == 1) {
                        onInstallOrUpdate(item, choices.first(), replacingRom)
                    } else {
                        pendingItemDialog = Pair(item, replacingRom)
                    }
                }
            }

            // Content body
            when {
                state.isLoading && state.totalCatalogCount == 0 -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.red)
                    }
                }
                state.filter == SgwCatalogFilter.UPDATES -> {
                    if (state.updateItems.isEmpty()) {
                        val hasCatalogError = state.updatesCount == 0 && state.errorMessage != null
                        val message = when {
                            q.isNotBlank() -> stringResource(R.string.no_roms_found)
                            hasCatalogError -> state.errorMessage.orEmpty()
                            else -> stringResource(R.string.sgw_no_updates_found)
                        }
                        SgwEmptyState(
                            message = message,
                            showRetry = q.isBlank() && hasCatalogError,
                            isLoading = state.isLoading,
                            onRetry = onRefresh,
                        )
                    } else {
                        val listState = rememberLazyListState()
                        LaunchedEffect(highlightedRomUri, state.updateItems) {
                            val targetUri = highlightedRomUri ?: return@LaunchedEffect
                            val idx = state.updateItems.indexOfFirst { it.romUri == targetUri }
                            if (idx >= 0) {
                                listState.animateScrollToItem(idx)
                            }
                        }
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(state.updateItems, key = { "${it.romUri}_${it.storeItem.key}" }) { updateInfo ->
                                val localRom = state.localRomByUri[updateInfo.romUri]
                                SgwUpdateCard(
                                    updateInfo = updateInfo,
                                    fallbackCoverUrl = state.fallbackCoverByItemKey[updateInfo.storeItem.key],
                                    busy = isBusy,
                                    highlighted = highlightedRomUri != null && updateInfo.romUri == highlightedRomUri,
                                    imageLoader = sgwImageLoader,
                                    onUpdate = { triggerInstallOrDialog(updateInfo.storeItem, localRom) },
                                )
                            }
                        }
                    }
                }
                else -> {
                    if (state.items.isEmpty()) {
                        val hasCatalogError = state.totalCatalogCount == 0 && state.errorMessage != null
                        val message = when {
                            q.isNotBlank() -> stringResource(R.string.no_roms_found)
                            hasCatalogError -> state.errorMessage.orEmpty()
                            else -> stringResource(R.string.sgw_empty_catalog)
                        }
                        SgwEmptyState(
                            message = message,
                            showRetry = state.totalCatalogCount == 0,
                            isLoading = state.isLoading,
                            onRetry = onRefresh,
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(state.items, key = { it.key }) { item ->
                                val updateInfo = state.updatesByItemKey[item.key]
                                val installedRom = state.matchedLocalRomByItemKey[item.key]
                                val replacingRom = updateInfo?.let { state.localRomByUri[it.romUri] } ?: installedRom
                                SgwCatalogCard(
                                    item = item,
                                    fallbackCoverUrl = state.fallbackCoverByItemKey[item.key],
                                    busy = isBusy,
                                    updateInfo = updateInfo,
                                    isInstalled = installedRom != null && updateInfo == null,
                                    imageLoader = sgwImageLoader,
                                    onDownload = { triggerInstallOrDialog(item, installedRom) },
                                    onUpdate = { triggerInstallOrDialog(item, replacingRom) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Standard STORM Bottom Bar with centered UnifiedBackButton (identical to STORM DS / STORM GBCA)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WatermelonRowSeparator()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                UnifiedBackButton(onClick = onBack)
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
private fun SgwEmptyState(
    message: String,
    showRetry: Boolean,
    isLoading: Boolean,
    onRetry: () -> Unit,
) {
    val colors = watermelon
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                color = colors.text2,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            if (showRetry) {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isLoading) colors.surface3 else colors.red)
                        .clickable(enabled = !isLoading, onClick = onRetry)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = stringResource(R.string.sgw_retry_action),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SgwEntryCoverBox(
    item: SgwStoreItem,
    fallbackCoverUrl: String?,
    imageLoader: ImageLoader,
    isUpdate: Boolean = false,
) {
    val colors = watermelon
    val context = LocalContext.current
    var primaryFailed by remember(item.key, item.coverUrl) { mutableStateOf(false) }

    val primaryUrl = item.coverUrl?.takeIf { it.isNotBlank() }
    val resolvedUrl = when {
        !primaryFailed && primaryUrl != null -> primaryUrl
        !fallbackCoverUrl.isNullOrBlank() -> fallbackCoverUrl
        else -> null
    }

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(colors.surface2),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = when {
                isUpdate -> Icons.Filled.SystemUpdateAlt
                item.hasRussian -> Icons.Filled.Translate
                else -> Icons.Filled.CloudDownload
            },
            contentDescription = null,
            tint = when {
                isUpdate || item.hasRussian -> colors.green
                else -> colors.red
            },
            modifier = Modifier.size(21.dp),
        )
        if (resolvedUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(resolvedUrl)
                    .build(),
                imageLoader = imageLoader,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                onError = {
                    if (!primaryFailed && primaryUrl != null && resolvedUrl == primaryUrl) {
                        primaryFailed = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SgwCatalogCard(
    item: SgwStoreItem,
    fallbackCoverUrl: String?,
    busy: Boolean,
    updateInfo: SgwGameUpdateInfo?,
    isInstalled: Boolean,
    imageLoader: ImageLoader,
    onDownload: () -> Unit,
    onUpdate: () -> Unit,
) {
    val colors = watermelon
    val canDownload = item.canDownload
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(
                1.dp,
                if (updateInfo != null) colors.green else colors.line,
                RoundedCornerShape(12.dp),
            )
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SgwEntryCoverBox(
                item = item,
                fallbackCoverUrl = fallbackCoverUrl,
                imageLoader = imageLoader,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = colors.text,
                    fontFamily = Manrope,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SgwPillBadge(
                        text = item.platform.label,
                        bg = colors.surface2,
                        textColor = colors.text2,
                    )
                    if (item.isStormTeam) {
                        SgwPillBadge(
                            text = "STORM TEAM",
                            bg = colors.greenDim,
                            textColor = colors.green,
                        )
                    } else if (item.hasRussian) {
                        SgwPillBadge(
                            text = "RUS",
                            bg = colors.greenDim,
                            textColor = colors.green,
                        )
                    }
                    if (item.hasRetroAchievements) {
                        SgwPillBadge(
                            text = "RA",
                            bg = WatermelonColors.gold.copy(alpha = 0.2f),
                            textColor = WatermelonColors.gold,
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            when {
                updateInfo != null -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (busy || !canDownload) colors.surface3 else colors.green)
                            .bouncingClickable(enabled = !busy && canDownload, onClick = onUpdate)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_update_action),
                            color = MaterialTheme.colors.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                }
                isInstalled -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.greenDim)
                            .border(1.dp, colors.green, RoundedCornerShape(8.dp))
                            .bouncingClickable(enabled = !busy && canDownload, onClick = onDownload)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_status_installed),
                            color = colors.green,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                        )
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (busy || !canDownload) colors.surface3 else colors.red)
                            .bouncingClickable(enabled = !busy && canDownload, onClick = onDownload)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.sgw_download_action),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        if (updateInfo != null) {
            Spacer(Modifier.height(6.dp))
            val reasonText = when (updateInfo.updateKind) {
                SgwUpdateKind.TRANSLATION_AVAILABLE -> stringResource(R.string.sgw_reason_rus_available)
                SgwUpdateKind.TRANSLATION_UPDATE -> stringResource(R.string.sgw_reason_trans_update)
                SgwUpdateKind.CATALOG_VERSION -> stringResource(R.string.sgw_reason_new_version)
            }
            Text(
                text = "$reasonText (${updateInfo.currentVersion} -> ${updateInfo.latestVersion})",
                color = colors.green,
                fontFamily = WatermelonMono,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
            )
        }

        Spacer(Modifier.height(10.dp))
        WatermelonRowSeparator()
        Spacer(Modifier.height(8.dp))

        SgwEntryMetadataBlock(item = item, showVersionRow = true)
    }
}

@Composable
private fun SgwUpdateCard(
    updateInfo: SgwGameUpdateInfo,
    fallbackCoverUrl: String?,
    busy: Boolean,
    highlighted: Boolean = false,
    imageLoader: ImageLoader,
    onUpdate: () -> Unit,
) {
    val colors = watermelon
    val item = updateInfo.storeItem
    val reasonText = when (updateInfo.updateKind) {
        SgwUpdateKind.TRANSLATION_AVAILABLE -> stringResource(R.string.sgw_reason_rus_available)
        SgwUpdateKind.TRANSLATION_UPDATE -> stringResource(R.string.sgw_reason_trans_update)
        SgwUpdateKind.CATALOG_VERSION -> stringResource(R.string.sgw_reason_new_version)
    }
    val localVerClean = SgwVersionComparator.cleanVersionString(updateInfo.currentVersion).ifBlank { "1.0" }
    val remoteVerClean = SgwVersionComparator.cleanVersionString(updateInfo.latestVersion).ifBlank { "1.0" }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) colors.greenDim else colors.surface)
            .border(if (highlighted) 2.dp else 1.dp, colors.green, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SgwEntryCoverBox(
                item = item,
                fallbackCoverUrl = fallbackCoverUrl,
                imageLoader = imageLoader,
                isUpdate = true,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title.ifBlank { updateInfo.romName },
                    color = colors.text,
                    fontFamily = Manrope,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = reasonText,
                    color = colors.green,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$localVerClean -> $remoteVerClean (${item.platform.label})",
                    color = colors.text2,
                    fontFamily = WatermelonMono,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (busy) colors.surface3 else colors.green)
                    .bouncingClickable(enabled = !busy, onClick = onUpdate)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.sgw_update_action),
                    color = MaterialTheme.colors.onPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        WatermelonRowSeparator()
        Spacer(Modifier.height(8.dp))

        SgwEntryMetadataBlock(item = item, showVersionRow = true)
    }
}

@Composable
private fun SgwEntryMetadataBlock(
    item: SgwStoreItem,
    showVersionRow: Boolean,
) {
    val colors = watermelon
    val context = LocalContext.current
    val cleanVersion = SgwVersionComparator.cleanVersionString(item.version)
    val cleanTransVersion = SgwVersionComparator.cleanVersionString(item.effectiveTranslationVersion)
    val translatorBase = item.effectiveTranslator

    Column(modifier = Modifier.fillMaxWidth()) {
        if (item.regions.isNotEmpty()) {
            SgwMetaRow(
                label = stringResource(R.string.sgw_meta_region),
                value = item.regions.joinToString(", "),
            )
        }
        if (showVersionRow && cleanVersion.isNotBlank()) {
            SgwMetaRow(
                label = stringResource(R.string.sgw_meta_version),
                value = cleanVersion,
            )
        }
        if (item.codeName.isNotBlank()) {
            SgwMetaRow(
                label = stringResource(R.string.sgw_meta_codename),
                value = item.codeName,
            )
        }
        if (item.serialId.isNotBlank()) {
            SgwMetaRow(
                label = stringResource(R.string.sgw_meta_title_id),
                value = item.serialId,
            )
        }
        if (translatorBase.isNotBlank()) {
            val stormExtras = if (item.isStormTeam) {
                listOfNotNull(
                    item.translationType.takeIf { it.isNotBlank() },
                    item.translationProgress.takeIf { it.isNotBlank() },
                ).joinToString(", ")
            } else {
                ""
            }
            val translatorText = if (stormExtras.isNotBlank()) {
                "$translatorBase ($stormExtras)"
            } else {
                translatorBase
            }
            SgwMetaRow(
                label = stringResource(R.string.sgw_meta_translator),
                value = translatorText,
                valueColor = if (item.isStormTeam || item.hasRussian) colors.green else colors.text,
            )
        }
        if (cleanTransVersion.isNotBlank()) {
            SgwMetaRow(
                label = stringResource(R.string.sgw_meta_translation_version),
                value = cleanTransVersion,
            )
        }
        val sizeDisplay = when {
            item.fileSizeBytes > 0L -> Formatter.formatShortFileSize(context, item.fileSizeBytes)
            item.sizeLabel.isNotBlank() -> item.sizeLabel
            else -> ""
        }
        if (sizeDisplay.isNotBlank()) {
            SgwMetaRow(
                label = stringResource(R.string.sgw_meta_size),
                value = sizeDisplay,
            )
        }

        val notes = item.translationNotes.trim()
        if (notes.isNotBlank() && item.isStormTeam) {
            var expanded by remember(item.key) { mutableStateOf(false) }
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface2)
                    .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (expanded) R.string.sgw_meta_notes_hide else R.string.sgw_meta_notes_show,
                        ),
                        color = colors.green,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = colors.green,
                        modifier = Modifier.size(16.dp),
                    )
                }
                AnimatedVisibility(visible = expanded) {
                    Text(
                        text = notes,
                        color = colors.text2,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SgwMetaRow(
    label: String,
    value: String,
    valueColor: Color = watermelon.text,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = watermelon.text3,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(136.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            color = valueColor,
            fontFamily = WatermelonMono,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SgwPillBadge(
    text: String,
    bg: Color,
    textColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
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
                val notes = updateInfo?.changelog?.ifBlank { item.translationNotes }.orEmpty()
                if (notes.isNotBlank()) {
                    Text(
                        text = notes,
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
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.cancel),
                    color = colors.text2,
                )
            }
        },
    )
}
