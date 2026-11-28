package com.stormsaturn.emulator.ui.cheats.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.Game
import com.stormsaturn.emulator.domain.model.RomInfo
import com.stormsaturn.emulator.domain.repositories.CheatsRepository
import com.stormsaturn.emulator.ui.cheats.model.CheatsScreenUiState
import com.stormsaturn.emulator.ui.cheats.ui.item.GameItem
import com.stormsaturn.emulator.ui.theme.SpaceGrotesk
import com.stormsaturn.emulator.ui.theme.watermelon

@Composable
fun GameListScreen(
    modifier: Modifier,
    contentPadding: PaddingValues,
    games: CheatsScreenUiState<List<Game>>,
    onGameClick: (Game) -> Unit,
    cheatsRepository: CheatsRepository? = null,
    romInfo: RomInfo? = null,
    onCheatAttached: () -> Unit = {},
) {
    val colors = watermelon

    Column(modifier = modifier.consumeWindowInsets(contentPadding)) {
        run {
            when (games) {
                is CheatsScreenUiState.Loading -> LoadingScreen(modifier = Modifier.fillMaxSize())
                is CheatsScreenUiState.Ready -> {
                    if (games.data.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = stringResource(R.string.no_cheats_found),
                                    color = colors.text3,
                                    fontFamily = SpaceGrotesk,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(
                                start = contentPadding.calculateStartPadding(LocalLayoutDirection.current) + 16.dp,
                                top = 4.dp,
                                end = contentPadding.calculateEndPadding(LocalLayoutDirection.current) + 16.dp,
                                bottom = contentPadding.calculateBottomPadding() + 16.dp,
                            ),
                        ) {
                            items(games.data) {
                                GameItem(
                                    modifier = Modifier.fillMaxWidth(),
                                    game = it,
                                    onClick = { onGameClick(it) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
