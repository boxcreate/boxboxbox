package com.f1tracker.ui.redesign.feed

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.R
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.CarouselGap
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.screens.games.HotlapGame

/** One mini game of the Games page. */
private class FeedGame(
    val title: String,
    val description: String,
    @DrawableRes val artwork: Int,
    /** Where the square artwork is anchored when the card crops it. */
    val alignment: Alignment,
)

private val Hotlap = FeedGame("Hotlap", "Set your fastest lap", R.drawable.game_hotlap, BiasAlignment(-0.1f, 0.15f))

private val UpcomingGames = listOf(
    FeedGame("Strategy", "Call the shots", R.drawable.game_strategy, BiasAlignment(0f, -0.1f)),
    FeedGame("Pit stop", "Perfect timing", R.drawable.game_pitstop, BiasAlignment(0.2f, 0f)),
)

/** Photo height of the playable game's card. */
private val FeaturedArtHeight = 208.dp

/** Photo height of a game that is still to come. */
private val UpcomingArtHeight = 132.dp

/**
 * Games page of the Feed: the playable Hotlap game as a card led by its artwork with a play button,
 * then the games still to come side by side. Hotlap opens full screen, and [onFullScreenToggle]
 * reports it so the Feed hides its tabs and the shell its chrome; back returns to the list.
 */
@Composable
internal fun GamesPage(
    michromaFont: FontFamily,
    brigendsFont: FontFamily,
    onFullScreenToggle: (Boolean) -> Unit,
    bottomPadding: Dp,
) {
    var playing by remember { mutableStateOf(false) }
    val close = {
        playing = false
        onFullScreenToggle(false)
    }
    BackHandler(enabled = playing, onBack = close)
    if (playing) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = bottomPadding),
        ) {
            HotlapGame(michromaFont = michromaFont, brigendsFont = brigendsFont, onBack = close)
        }
        return
    }
    val start = {
        playing = true
        onFullScreenToggle(true)
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = PageTop, bottom = bottomPadding + 16.dp),
    ) {
        PhotoCard(
            modifier = Modifier.padding(horizontal = Gutter),
            photoHeight = FeaturedArtHeight,
            onClick = start,
            clickLabel = "Play ${Hotlap.title}",
            photo = {
                GameArt(Hotlap)
                MediaBadge(
                    text = "Mini game",
                    icon = BoxIcons.Play,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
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
                    Text(text = Hotlap.title.uppercase(), style = cardDisplayTitle(), color = BoxTheme.colors.text, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Text(text = Hotlap.description, style = BoxTheme.type.body, color = BoxTheme.colors.textSoft, maxLines = 1)
                }
                Spacer(Modifier.width(12.dp))
                CardButton(text = "Play", onClick = start, modifier = Modifier.width(104.dp))
            }
        }
        CardSectionHeader(title = "Coming soon")
        Row(
            Modifier
                .padding(horizontal = Gutter)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CarouselGap),
        ) {
            UpcomingGames.forEach { game ->
                PhotoCard(
                    modifier = Modifier.weight(1f),
                    photoHeight = UpcomingArtHeight,
                    photo = {
                        GameArt(game)
                        MediaBadge(
                            text = "Soon",
                            compact = true,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp),
                        )
                    },
                ) {
                    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp)) {
                        FittedDisplayName(
                            text = game.title.uppercase(),
                            style = cardDisplayTitle().copy(fontSize = 19.sp, lineHeight = 22.sp),
                            maxLines = 1,
                            minSize = 13.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(text = game.description, style = BoxTheme.type.label, color = BoxTheme.colors.text2, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A game's square artwork cropped to fill its card photo. */
@Composable
private fun BoxScope.GameArt(game: FeedGame) {
    Box(Modifier.matchParentSize()) {
        Image(
            painter = painterResource(id = game.artwork),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = game.alignment,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
