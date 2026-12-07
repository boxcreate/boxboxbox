package com.f1tracker.ui.redesign.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.paddock.CarouselGap
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.games.Game
import com.f1tracker.ui.games.GameCard
import com.f1tracker.ui.games.openGame

/** Photo height of a game card on the Games page. */
private val GamesPageArtHeight = 188.dp

/**
 * Games page of the Feed: every game as a card led by its artwork, with the leaderboard leader under
 * its name. A game opens full screen.
 */
@Composable
internal fun GamesPage(bottomPadding: Dp) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = PageTop, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(CarouselGap),
    ) {
        Game.entries.forEach { game ->
            GameCard(
                game = game,
                onPlay = { context.openGame(game) },
                photoHeight = GamesPageArtHeight,
                modifier = Modifier.padding(horizontal = Gutter),
            )
        }
    }
}
