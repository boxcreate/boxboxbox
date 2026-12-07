package com.f1tracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.f1tracker.data.models.Podcast
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.RowSeparator
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.cardTop
import com.f1tracker.ui.redesign.feed.EpisodeLine
import com.f1tracker.ui.redesign.feed.ShowHead

/** Height of the show's artwork and name at the top of its page. */
private val PageHeadHeight = 168.dp

/** Space inside the card above the first episode and below the last. */
private val EpisodeListInset = 6.dp

/**
 * A podcast show's page: one card led by the show's artwork, with its name and episode count
 * beside it, and every episode listed inside the same card below, each with a play control.
 *
 * Tapping an episode plays it, or toggles playback when it is the current episode. When
 * [showCloseButton] is false the caller provides navigation, for example a header back button.
 */
@Composable
fun PodcastDetailOverlay(
    podcast: Podcast,
    onClose: () -> Unit,
    currentlyPlayingEpisode: PodcastEpisode?,
    isPlaying: Boolean,
    onEpisodeClick: (PodcastEpisode) -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = BoxDimens.navBarClearance),
    showCloseButton: Boolean = true,
) {
    val colors = BoxTheme.colors
    val episodes = podcast.episodes
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            cardTop(key = "head", closed = episodes.isEmpty()) {
                Box {
                    ShowHead(podcast = podcast, onOpen = null, height = PageHeadHeight)
                    if (showCloseButton) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(44.dp)
                                .clip(ButtonShape)
                                .clickable(role = Role.Button, onClickLabel = "Close", onClick = onClose),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = colors.text2, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            // The episodes continue the show's card below its artwork.
            val rows = episodes.withIndex().toList()
            cardRows(
                items = rows,
                key = { (index, episode) -> "$index:${episode.audioUrl}" },
                contentType = "episode",
                continues = true,
                separator = RowSeparator.None,
            ) { (index, episode) ->
                val isCurrent = currentlyPlayingEpisode?.audioUrl == episode.audioUrl
                Column(
                    Modifier.padding(
                        top = if (index == 0) EpisodeListInset else 0.dp,
                        bottom = if (index == episodes.lastIndex) EpisodeListInset else 0.dp,
                    ),
                ) {
                    EpisodeLine(
                        episode = episode,
                        current = isCurrent,
                        playing = isPlaying && isCurrent,
                        onClick = { if (isCurrent) onPlayPause() else onEpisodeClick(episode) },
                    )
                }
            }
            item(key = "bottom") { Spacer(Modifier.height(12.dp)) }
        }
    }
}
