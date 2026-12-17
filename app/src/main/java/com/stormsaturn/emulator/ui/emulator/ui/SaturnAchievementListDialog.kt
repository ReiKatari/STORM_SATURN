package com.stormsaturn.emulator.ui.emulator.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.ui.common.RequestInitialFocus
import com.stormsaturn.emulator.ui.common.UnifiedBackButton
import com.stormsaturn.emulator.ui.common.achievements.ui.model.AchievementUiModel
import com.stormsaturn.emulator.ui.emulator.EmulatorViewModel
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun SaturnAchievementListDialog(
    rom: Rom,
    viewModel: EmulatorViewModel,
    onDismiss: () -> Unit,
    onResumeGame: (() -> Unit)? = null,
) {
    val colors = watermelon
    val context = LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val achievementListState by viewModel.achievementsUiState.collectAsState()
    val backButtonFocusRequester = remember { FocusRequester() }

    var detailAchievement by remember {
        mutableStateOf<Pair<AchievementUiModel, Boolean>?>(null)
    }

    val handleBack: () -> Unit = {
        when {
            detailAchievement != null -> detailAchievement = null
            else -> onDismiss()
        }
    }

    BackHandler(onBack = handleBack)

    LaunchedEffect(rom.uri, rom.retroAchievementsHash) {
        viewModel.loadAchievementsForRom(rom)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.82f else 0.65f))
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onDismiss() }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && (event.key == Key.ButtonB || event.key == Key.Back)) {
                    handleBack()
                    true
                } else {
                    false
                }
            },
        contentAlignment = if (isLandscape) Alignment.Center else Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .then(if (isLandscape) Modifier.fillMaxHeight() else Modifier)
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(vertical = if (isLandscape) 4.dp else 6.dp)
                .focusProperties { canFocus = false }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isLandscape) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f, fill = false).fillMaxHeight(0.85f))
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(20.dp)),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EmojiEvents,
                            contentDescription = null,
                            tint = colors.green,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.retroachievements),
                                color = colors.text,
                                fontFamily = SpaceGrotesk,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "RetroAchievements",
                                color = colors.text3,
                                fontSize = 10.5.sp,
                            )
                        }
                        if (onResumeGame != null) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface2)
                                    .border(1.dp, colors.green.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .clickable(onClick = onResumeGame)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.pause_resume),
                                        tint = colors.green,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.pause_resume_button),
                                        color = colors.green,
                                        fontFamily = SpaceGrotesk,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

                    AchievementList(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        state = achievementListState,
                        onAchievementSelected = { model, inLedger -> detailAchievement = model to inLedger },
                        onViewLeaderboard = { lb ->
                            val url = "https://retroachievements.org/leaderboardinfo.php?i=${lb.id}"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        },
                        onLoadLeaderboardRanking = viewModel::getLeaderboardRanking,
                        onRetry = { viewModel.loadAchievementsForRom(rom) },
                        onDismiss = onDismiss,
                    )
                }
            }

            Spacer(Modifier.height(if (isLandscape) 4.dp else 6.dp))
            UnifiedBackButton(
                onClick = handleBack,
                modifier = Modifier.focusRequester(backButtonFocusRequester),
            )
        }

        RequestInitialFocus(backButtonFocusRequester)

        detailAchievement?.let { (model, inLedger) ->
            AchievementDetailOverlay(
                achievementModel = model,
                isInOfflineLedger = inLedger,
                onClose = { detailAchievement = null },
            )
        }
    }
}
