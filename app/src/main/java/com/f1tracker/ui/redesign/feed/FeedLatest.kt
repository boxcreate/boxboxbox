package com.f1tracker.ui.redesign.feed

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import com.f1tracker.ui.design.paddock.CardCarousel
import com.f1tracker.ui.design.paddock.CardSectionHeader
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f1tracker.R
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.data.models.Podcast
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.paddock.CarouselGap
import com.f1tracker.ui.design.paddock.NewsBento
import com.f1tracker.ui.design.paddock.NewsBentoSkeleton
import com.f1tracker.ui.design.paddock.NewsColumn
import com.f1tracker.ui.design.paddock.NewsTile
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.StoryCard
import com.f1tracker.ui.design.paddock.StoryCardSkeleton
import com.f1tracker.ui.design.paddock.TilePlay

/** Callbacks for the tiles of the Latest grid. */
internal class LatestActions(
    val onOpenVideo: (String) -> Unit,
    val onOpenPost: (InstagramPost) -> Unit,
    val onOpenArticle: (String?) -> Unit,
    val onOpenPodcast: (Podcast) -> Unit,
    val onPlayEpisode: (PodcastEpisode) -> Unit,
    val onPlayPause: () -> Unit,
    val onOpenGame: (com.f1tracker.ui.games.Game) -> Unit,
    val onOpenGames: () -> Unit,
)

/**
 * Latest filter: the newest videos, posts, reels, news and podcast episodes. Each block opens with
 * the newest video as a full-width story card, followed by a strip of tiles swiped sideways: the
 * same news bento as Home's Latest, with its tiles at the same sizes.
 *
 * Cross-fades from a skeleton of the grid to the loaded rows, and to a notice with a retry action
 * once [loadTimedOut] reports that loading did not produce any content.
 */
@Composable
internal fun LatestGrid(
    rows: List<LatestRow>,
    hasContent: Boolean,
    loadTimedOut: Boolean,
    onRetry: () -> Unit,
    currentEpisode: PodcastEpisode?,
    isPlaying: Boolean,
    actions: LatestActions,
    listState: LazyListState,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val contentPadding = PaddingValues(top = PageTop, bottom = bottomPadding + 16.dp)
    // Sources arrive one by one; until the reader drags the list, a row that arrives in front (the
    // newest video) shows at the top instead of being kept above the rows already on screen.
    var dragged by remember(listState) { mutableStateOf(false) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.filterIsInstance<DragInteraction.Start>().first()
        dragged = true
    }
    val firstKey = rows.firstOrNull()?.key
    var shownFirst by remember { mutableStateOf(firstKey) }
    LaunchedEffect(firstKey) {
        if (firstKey != shownFirst) {
            shownFirst = firstKey
            if (!dragged && firstKey != null) listState.scrollToItem(0)
        }
    }
    Crossfade(
        targetState = feedPhase(hasContent, loadTimedOut),
        animationSpec = BoxMotion.fade(),
        label = "latestPhase",
        modifier = modifier.fillMaxSize(),
    ) { phase ->
        when (phase) {
            FeedPhase.Loading -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = PageTop),
                verticalArrangement = Arrangement.spacedBy(CarouselGap),
            ) {
                StoryCardSkeleton(lead = true)
                NewsBentoSkeleton()
            }
            FeedPhase.Failed -> Column(Modifier.fillMaxSize().padding(top = PageTop)) {
                NoticeCard(
                    message = "The feed could not be loaded. Check your connection and try again.",
                    actionLabel = "Try again",
                    onAction = onRetry,
                )
            }
            FeedPhase.Ready -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(CarouselGap),
            ) {
                items(rows, key = { it.key }, contentType = { it::class.simpleName }) { row ->
                    when (row) {
                        is LatestRow.Hero -> {
                            val tile = rememberTile(row.tile, currentEpisode, isPlaying, actions, hero = true)
                            StoryCard(tile = tile, lead = true)
                        }
                        LatestRow.Games -> LatestGames(actions)
                        is LatestRow.Strip -> NewsBento(
                            columns = row.columns.map { column ->
                                when (column) {
                                    is LatestColumn.Large -> NewsColumn.Large(
                                        rememberTile(column.tile, currentEpisode, isPlaying, actions, hero = false),
                                    )
                                    is LatestColumn.Pair -> NewsColumn.Pair(
                                        top = rememberTile(column.top, currentEpisode, isPlaying, actions, hero = false),
                                        bottom = column.bottom?.let { rememberTile(it, currentEpisode, isPlaying, actions, hero = false) },
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The games in Latest: a header with a link to the Games tab, then a swipe of game cards. */
@Composable
private fun LatestGames(actions: LatestActions) {
    Column(Modifier.fillMaxWidth()) {
        CardSectionHeader(title = "Games", action = "All games", onAction = actions.onOpenGames, first = true)
        CardCarousel(items = com.f1tracker.ui.games.Game.entries, key = { it.key }) { game, width ->
            com.f1tracker.ui.games.GameCard(
                game = game,
                onPlay = { actions.onOpenGame(game) },
                modifier = Modifier.width(width),
            )
        }
    }
}

/** [tile] as a card, rebuilt when the playing episode changes. */
@Composable
private fun rememberTile(
    tile: LatestTile,
    currentEpisode: PodcastEpisode?,
    isPlaying: Boolean,
    actions: LatestActions,
    hero: Boolean,
): NewsTile {
    val current = tile is LatestTile.Episode && currentEpisode?.audioUrl == tile.episode.audioUrl
    return remember(tile, current, current && isPlaying, actions, hero) {
        tile.toNewsTile(current, current && isPlaying, actions, hero)
    }
}

/** Reel covers are portrait; the upper part usually holds the subject. */
internal val ReelCoverAlignment = BiasAlignment(0f, -0.4f)

/** Story photos keep the upper part, where faces and cars usually are. */
internal val StoryPhotoAlignment = BiasAlignment(0.2f, -0.2f)

private fun LatestTile.toNewsTile(current: Boolean, playing: Boolean, actions: LatestActions, hero: Boolean): NewsTile = when (this) {
    is LatestTile.Video -> video.toNewsTile(onOpen = actions.onOpenVideo, withViews = hero)
    is LatestTile.Post -> NewsTile(
        key = key,
        image = post.previewImageUrl(),
        title = post.tileTitle(),
        source = post.handle(),
        details = listOf(relativeAge(post.timestamp.orEmpty())),
        clickLabel = "Open post",
        onClick = { actions.onOpenPost(post) },
        badge = "Post",
        imageAlignment = BiasAlignment(0f, -0.2f),
    )
    is LatestTile.Reel -> post.toReelTile(onOpen = { actions.onOpenPost(post) })
    is LatestTile.Article -> article.toNewsTile(actions.onOpenArticle)
    is LatestTile.Episode -> NewsTile(
        key = key,
        image = episode.imageUrl.ifBlank { podcast.imageUrl },
        title = episode.title,
        source = podcast.name,
        details = listOf(episode.duration),
        clickLabel = "Open podcast",
        onClick = { actions.onOpenPodcast(podcast) },
        badge = "Podcast",
        badgeIcon = Icons.Filled.Headphones,
        play = TilePlay(
            current = current,
            playing = playing,
            onToggle = { if (current) actions.onPlayPause() else actions.onPlayEpisode(episode) },
        ),
    )
}

/** A video as a card: the thumbnail with its duration, the channel and the age. */
internal fun com.f1tracker.data.models.F1Video.toNewsTile(onOpen: (String) -> Unit, withViews: Boolean): NewsTile = NewsTile(
    key = "video-$videoId",
    image = thumbnailUrl,
    title = title,
    source = channelLabel(channelTitle),
    details = if (withViews) listOf(views, relativeAge(publishedDate)) else listOf(relativeAge(publishedDate)),
    clickLabel = "Play video",
    onClick = { onOpen(videoId) },
    badge = duration.takeIf { it.isNotBlank() } ?: "Video",
    badgeIcon = BoxIcons.Play,
    imageAlignment = Alignment.Center,
)

/** A news story as a card: the header photo, the headline, the publisher and the age. */
internal fun com.f1tracker.data.models.NewsArticle.toNewsTile(onOpen: (String?) -> Unit, withSummary: Boolean = false): NewsTile = NewsTile(
    key = feedKey(),
    image = imageUrl(),
    title = headline,
    source = sourceLabel(),
    details = listOf(relativeAge(published)),
    clickLabel = "Read article",
    onClick = { onOpen(articleUrl()) },
    imageAlignment = StoryPhotoAlignment,
    summary = description.takeIf { withSummary },
)

/** A reel as a card: the cover with the reel badge, the caption's first line and the account. */
internal fun InstagramPost.toReelTile(onOpen: () -> Unit): NewsTile = NewsTile(
    key = "reel-$id",
    image = previewImageUrl(),
    title = tileTitle(),
    source = handle(),
    details = listOf(relativeAge(timestamp.orEmpty())),
    clickLabel = "Play reel",
    onClick = onOpen,
    badge = "Reel",
    badgeIcon = BoxIcons.Play,
    imageAlignment = ReelCoverAlignment,
)

/** Channel name for display; the official channel is reported in capitals by the feed. */
internal fun channelLabel(channel: String): String =
    if (channel.equals("FORMULA 1", ignoreCase = true)) "Formula 1" else channel
