package com.f1tracker.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.f1tracker.R
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.BoxButtonSize
import com.f1tracker.ui.design.components.BoxCard
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipSize
import com.f1tracker.ui.design.components.PrimaryButton
import com.f1tracker.ui.screens.games.HotlapGame

enum class GameView {
    LIST,
    HOTLAP
}

/** Height of the featured game card. */
private val FeaturedGameHeight = 232.dp

/** Height of a game that is not playable yet. */
private val UpcomingGameHeight = 188.dp

/**
 * Games page of the Feed: the list of mini games, and the Hotlap game in full screen once it is
 * opened. [michromaFont] and [brigendsFont] are passed on to the game itself.
 */
@Composable
fun GameScreen(
    michromaFont: FontFamily,
    brigendsFont: FontFamily,
    onFullScreenToggle: (Boolean) -> Unit
) {
    var currentView by remember { mutableStateOf(GameView.LIST) }

    // Handle system back button
    BackHandler(enabled = currentView != GameView.LIST) {
        currentView = GameView.LIST
        onFullScreenToggle(false)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BoxTheme.colors.ground)
    ) {
        when (currentView) {
            GameView.LIST -> GameList(
                michromaFont = michromaFont,
                brigendsFont = brigendsFont,
                onGameClick = { gameId ->
                    if (gameId == "hotlap") {
                        currentView = GameView.HOTLAP
                        onFullScreenToggle(true)
                    }
                }
            )
            GameView.HOTLAP -> HotlapGame(
                michromaFont = michromaFont,
                brigendsFont = brigendsFont,
                onBack = {
                    currentView = GameView.LIST
                    onFullScreenToggle(false)
                }
            )
        }
    }
}

/**
 * The games as cards: playable games full width with a play button, then the games still to come
 * side by side, so the page has no half-empty row. [michromaFont] and [brigendsFont] are kept for
 * callers that pass them; the list is set in the design system's type.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun GameList(
    michromaFont: FontFamily,
    brigendsFont: FontFamily,
    onGameClick: (String) -> Unit
) {
    val games = listOf(
        GameItem(id = "hotlap", title = "Hotlap", description = "Reflex test", imageRes = R.drawable.game_hotlap, isAvailable = true),
        GameItem(id = "strategy", title = "Strategy", description = "Call the shots", imageRes = R.drawable.game_strategy, isAvailable = false),
        GameItem(id = "pitstop", title = "Pit stop", description = "Perfect timing", imageRes = R.drawable.game_pitstop, isAvailable = false),
    )
    val playable = games.filter { it.isAvailable }
    val upcoming = games.filter { !it.isAvailable }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = BoxDimens.cardInset, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        playable.forEach { game -> FeaturedGameCard(game = game, onPlay = { onGameClick(game.id) }) }
        if (upcoming.isNotEmpty()) {
            Text(
                text = "Coming soon",
                style = BoxTheme.type.sectionTitle,
                color = BoxTheme.colors.text,
                modifier = Modifier
                    .padding(start = BoxDimens.contentInset - BoxDimens.cardInset, top = 18.dp, bottom = 2.dp)
                    .semantics { heading() },
            )
            upcoming.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { game -> UpcomingGameCard(game = game, modifier = Modifier.weight(1f)) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

/** A playable game: its artwork full width, with the title and a play button along the bottom. */
@Composable
private fun FeaturedGameCard(game: GameItem, onPlay: () -> Unit) {
    val colors = BoxTheme.colors
    BoxCard(
        shape = BoxShapes.media,
        onClick = onPlay,
        onClickLabel = "Play ${game.title}",
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(FeaturedGameHeight),
        ) {
            GameArtwork(game.imageRes)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GameTitle(game = game, modifier = Modifier.weight(1f))
                PrimaryButton(
                    text = "Play",
                    icon = BoxIcons.Play,
                    size = BoxButtonSize.Compact,
                    onClick = onPlay,
                )
            }
        }
    }
}

/** A game that is not playable yet: its artwork with the title and a "Soon" tag. */
@Composable
private fun UpcomingGameCard(game: GameItem, modifier: Modifier = Modifier) {
    BoxCard(shape = BoxShapes.media, modifier = modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(UpcomingGameHeight),
        ) {
            GameArtwork(game.imageRes, dim = true)
            GameTitle(
                game = game,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp),
            )
            PillChip(
                text = "Soon",
                size = PillChipSize.ExtraSmall,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            )
        }
    }
}

/** Game artwork cropped to fill its card, darkened towards the bottom so the title stays legible. */
@Composable
private fun GameArtwork(@DrawableRes imageRes: Int, dim: Boolean = false) {
    val ground = BoxTheme.colors.ground
    Image(
        painter = painterResource(id = imageRes),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alpha = if (dim) 0.7f else 1f,
        modifier = Modifier.fillMaxSize(),
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0.35f to ground.copy(alpha = 0f), 1f to ground.copy(alpha = 0.92f))),
    )
}

/** Game title over its one-line description. */
@Composable
private fun GameTitle(game: GameItem, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = game.title,
            style = BoxTheme.type.sectionTitle,
            color = BoxTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = game.description,
            style = BoxTheme.type.caption,
            color = BoxTheme.colors.textOnMedia,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One mini game of the Games page. */
data class GameItem(
    val id: String,
    val title: String,
    val description: String,
    @DrawableRes val imageRes: Int,
    val isAvailable: Boolean
)
