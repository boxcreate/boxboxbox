package com.f1tracker.ui.games

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.redesign.feed.MediaBadge
import java.util.Locale

/** Photo height of a game card in a carousel or list. */
internal val GameCardPhotoHeight = 150.dp

/**
 * A game as a card: its artwork, then the name, a line about the game (the leaderboard leader once
 * there is one), and Play. The whole card opens the game.
 */
@Composable
internal fun GameCard(
    game: Game,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    photoHeight: Dp = GameCardPhotoHeight,
) {
    val colors = BoxTheme.colors
    val note = gameNote(game)
    PhotoCard(
        modifier = modifier,
        photoHeight = photoHeight,
        onClick = onPlay,
        clickLabel = "Play ${game.title}",
        photo = {
            GameArt(game)
            MediaBadge(
                text = "Game",
                icon = BoxIcons.Play,
                compact = true,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            )
        },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = game.title.uppercase(),
                    style = cardDisplayTitle(),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = note,
                    style = BoxTheme.type.label,
                    color = colors.textSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            CardButton(text = "Play", onClick = onPlay, modifier = Modifier.width(88.dp))
        }
    }
}

/** A game's square artwork cropped to fill a card photo. */
@Composable
internal fun BoxScope.GameArt(game: Game) {
    Box(Modifier.matchParentSize()) {
        Image(
            painter = painterResource(id = game.artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = game.artAlignment,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** The line under a game's name: the leaderboard leader when there is one, otherwise its tagline. */
@Composable
private fun gameNote(game: Game): String {
    val board = remember(game) {
        when (game) {
            Game.PitStop -> GameLeaderboard.PitStop
            Game.Strategy -> GameLeaderboard.strategyDay()
            Game.Hotlap -> null
        }
    } ?: return game.tagline
    val state by rememberLeaderboard(board, limit = 1)
    val leader = (state as? LeaderboardState.Ready)?.entries?.firstOrNull() ?: return game.tagline
    return when (game) {
        Game.PitStop -> "Record ${formatStopTime(leader.score)} by ${leader.name}"
        Game.Strategy -> leader.extras["position"]?.let { "Today's best: ${leader.name}, P$it" }
            ?: "Today's best: ${leader.name}"
        Game.Hotlap -> game.tagline
    }
}

/** A pit stop time in milliseconds as seconds, such as "2.14 s". */
internal fun formatStopTime(millis: Long): String = String.format(Locale.ENGLISH, "%.2f s", millis / 1000.0)
