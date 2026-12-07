package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.redesign.feed.MediaBadge
import com.f1tracker.ui.redesign.feed.MediaImage
import com.f1tracker.ui.redesign.feed.MediaMeta

/*
 * The news tiles: stories, videos, reels, posts and episodes as cards whose photo forms the top (or
 * the left side) and whose body holds the headline cut at a whole word, the source and the age.
 * [NewsBento] swipes them sideways in two sizes, as on Home and in the Feed's Latest; [StoryCard] is
 * the full-width lead of a list; [WideTileCard] is a tile with its photo on the left, for a list or a
 * grid row with one item.
 */

/** One story, video, reel, post, episode or game shown as a news tile, a story card or a wide tile. */
internal class NewsTile(
    /** Stable identifier, unique within its list. */
    val key: String,
    /** Image URL or drawable resource. */
    val image: Any?,
    val title: String,
    /** Publisher, channel, handle or show, shown first in the meta line. */
    val source: String?,
    /** Age, views or duration after the source. */
    val details: List<String?>,
    /** Read out for the tile's tap, such as "Read article" or "Play". */
    val clickLabel: String,
    val onClick: () -> Unit,
    /** "12:34", "Video", "Reel", "Podcast" and the like, on the photo; null on stories. */
    val badge: String? = null,
    val badgeIcon: ImageVector? = null,
    /** Where the image is anchored when it is cropped, such as higher up for portrait reel covers. */
    val imageAlignment: Alignment = Alignment.Center,
    /** A play control on the photo, for podcast episodes. */
    val play: TilePlay? = null,
    /** A summary under the headline of a lead [StoryCard]. */
    val summary: String? = null,
)

/** The play control of an episode tile: whether it is playing and what a tap does. */
internal class TilePlay(val current: Boolean, val playing: Boolean, val onToggle: () -> Unit)

/** A column of a [NewsBento]: one large tile, or two small tiles stacked. */
internal sealed interface NewsColumn {
    val key: String

    class Large(val tile: NewsTile) : NewsColumn {
        override val key: String get() = "large-${tile.key}"
    }

    /** Two tiles stacked; with no [bottom], [top] takes the column's full height as a large tile. */
    class Pair(val top: NewsTile, val bottom: NewsTile?) : NewsColumn {
        override val key: String get() = "pair-${top.key}"
    }
}

/** Height of a [NewsBento]: a large tile, or two small tiles and the gap between them. */
internal val NewsBentoHeight = 332.dp

private val LargeWidth = 232.dp
private val PairWidth = 212.dp
private val LargeImageHeight = 212.dp
private val SmallImageHeight = 76.dp

/**
 * The news bento: large tiles and columns of two small tiles, all the same height, swiped sideways
 * and snapping to the gutter with the next column peeking in. It starts again from the first
 * column when a newer one arrives in front. Use it wherever the latest stories, videos and reels are
 * shown together.
 */
@Composable
internal fun NewsBento(columns: List<NewsColumn>, modifier: Modifier = Modifier) {
    val newest = columns.firstOrNull()?.key
    val state = remember(newest) { LazyListState() }
    LazyRow(
        state = state,
        flingBehavior = rememberStartSnapping(state),
        modifier = modifier
            .fillMaxWidth()
            .height(NewsBentoHeight)
            // A swipe that reaches either end stays with the bento, so a bento inside a tab pager
            // (the Feed's Latest) does not turn the page.
            .nestedScroll(KeepHorizontalScroll),
        contentPadding = PaddingValues(horizontal = Gutter),
        horizontalArrangement = Arrangement.spacedBy(CarouselGap),
    ) {
        items(columns, key = { it.key }) { column ->
            when (column) {
                is NewsColumn.Large -> NewsTileCard(
                    tile = column.tile,
                    large = true,
                    modifier = Modifier
                        .width(LargeWidth)
                        .fillMaxHeight(),
                )
                is NewsColumn.Pair -> Column(
                    modifier = Modifier
                        .width(PairWidth)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(CarouselGap),
                ) {
                    val bottom = column.bottom
                    if (bottom == null) {
                        NewsTileCard(tile = column.top, large = true, modifier = Modifier.fillMaxSize())
                    } else {
                        listOf(column.top, bottom).forEach { tile ->
                            NewsTileCard(
                                tile = tile,
                                large = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Keeps the horizontal scroll and fling a bento leaves over, so no parent pager takes them. */
private object KeepHorizontalScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = Velocity(available.x, 0f)
}

/** Height of a small news tile: half a bento column less the gap. */
internal val SmallTileHeight = (NewsBentoHeight - CarouselGap) / 2

/**
 * A news tile: the image forms the top of the card, with a badge for videos and reels and a play
 * control for episodes, and the card holds the headline (three lines on a large tile, two on a small
 * one, cut at a whole word) and the source with the details. The size comes from [modifier].
 */
@Composable
internal fun NewsTileCard(tile: NewsTile, large: Boolean, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Column(
        modifier
            .clip(CardShape)
            .background(colors.card)
            .tap(tile.clickLabel, tile.onClick)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (large) LargeImageHeight else SmallImageHeight),
        ) {
            MediaImage(model = tile.image, alignment = tile.imageAlignment, modifier = Modifier.fillMaxSize())
            if (tile.badge != null) {
                MediaBadge(
                    text = tile.badge,
                    icon = tile.badgeIcon,
                    compact = !large,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(if (large) 10.dp else 8.dp),
                )
            }
            tile.play?.let { play ->
                PlayButton(
                    playing = play.playing,
                    current = play.current,
                    onClick = play.onToggle,
                    size = if (large) 44.dp else 36.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(if (large) 6.dp else 2.dp),
                )
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 14.dp, end = 14.dp, top = if (large) 14.dp else 10.dp, bottom = if (large) 14.dp else 11.dp),
        ) {
            WholeWordText(
                text = tile.title,
                style = if (large) tileTitleStyle() else smallTileTitleStyle(),
                maxLines = if (large) 3 else 2,
                modifier = Modifier.weight(1f),
            )
            MediaMeta(source = tile.source, details = tile.details)
        }
    }
}

/** Headline of a large news tile. */
@Composable
private fun tileTitleStyle(): TextStyle = BoxTheme.type.cardTitle.copy(fontSize = 16.sp, lineHeight = 21.sp)

/** Headline of a small news tile and of a [WideTileCard]. */
@Composable
private fun smallTileTitleStyle(): TextStyle = BoxTheme.type.labelStrong.copy(fontSize = 14.sp, lineHeight = 18.sp)

/**
 * A tile with its photo on the left, [photoFraction] of its width, and the card continuing to the
 * right with the headline (cut at a whole word, as many lines as fit) over the source and the
 * details. For a list of further videos, or a grid row with a single item. The height comes from
 * [modifier].
 */
@Composable
internal fun WideTileCard(tile: NewsTile, modifier: Modifier = Modifier, photoFraction: Float = 0.42f, maxLines: Int = 3) {
    val colors = BoxTheme.colors
    Row(
        modifier
            .clip(CardShape)
            .background(colors.card)
            .tap(tile.clickLabel, tile.onClick)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(
            Modifier
                .fillMaxWidth(photoFraction)
                .fillMaxHeight(),
        ) {
            MediaImage(model = tile.image, alignment = tile.imageAlignment, modifier = Modifier.fillMaxSize())
            if (tile.badge != null) {
                MediaBadge(
                    text = tile.badge,
                    icon = tile.badgeIcon,
                    compact = true,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 11.dp),
        ) {
            WholeWordText(text = tile.title, style = smallTileTitleStyle(), maxLines = maxLines, modifier = Modifier.weight(1f))
            MediaMeta(source = tile.source, details = tile.details)
        }
    }
}

/** Photo aspect of a [StoryCard]: a video frame. */
internal const val StoryPhotoAspect = 16f / 9f

/**
 * A full-width story card on the gutters: the photo forms the top of the card at [photoAspect],
 * with its badge (and a play control for an episode), and the card continues beneath it with the
 * headline, the summary on a [lead] card, and the source with the details. A lead card sets the
 * headline larger. The lead of the Feed's lists and of a round's highlights.
 */
@Composable
internal fun StoryCard(
    tile: NewsTile,
    lead: Boolean,
    modifier: Modifier = Modifier,
    photoAspect: Float = StoryPhotoAspect,
) {
    val colors = BoxTheme.colors
    Column(
        modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .tap(tile.clickLabel, tile.onClick)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(photoAspect),
        ) {
            MediaImage(model = tile.image, alignment = tile.imageAlignment, modifier = Modifier.fillMaxSize())
            if (tile.badge != null) {
                MediaBadge(
                    text = tile.badge,
                    icon = tile.badgeIcon,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                )
            }
            tile.play?.let { play ->
                PlayButton(
                    playing = play.playing,
                    current = play.current,
                    onClick = play.onToggle,
                    size = 44.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                )
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
            WholeWordText(text = tile.title, style = storyTitleStyle(lead), maxLines = 3)
            val summary = tile.summary?.trim()?.takeIf { lead && it.isNotEmpty() && it != tile.title }
            if (summary != null) {
                Spacer(Modifier.height(6.dp))
                WholeWordText(
                    text = summary,
                    style = BoxTheme.type.body.copy(lineHeight = 20.sp),
                    color = colors.textSoft,
                    maxLines = 2,
                )
            }
            Spacer(Modifier.height(10.dp))
            MediaMeta(source = tile.source, details = tile.details)
        }
    }
}

/** Headline of a story card: larger on the lead card. */
@Composable
private fun storyTitleStyle(lead: Boolean): TextStyle =
    if (lead) {
        BoxTheme.type.cardTitle.copy(fontSize = 20.sp, lineHeight = 25.sp)
    } else {
        BoxTheme.type.cardTitle.copy(fontSize = 17.sp, lineHeight = 22.sp)
    }

/** Skeleton of a [StoryCard] at its usual height: two headline lines and the meta line. */
@Composable
internal fun StoryCardSkeleton(lead: Boolean, modifier: Modifier = Modifier, photoAspect: Float = StoryPhotoAspect) {
    Column(
        modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        SkeletonBlock(
            Modifier
                .fillMaxWidth()
                .aspectRatio(photoAspect),
            shape = SquareShape,
        )
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            SkeletonBlock(Modifier.fillMaxWidth(0.94f).height(if (lead) 15.dp else 13.dp), shape = TextBarShape)
            SkeletonBlock(Modifier.fillMaxWidth(0.62f).height(if (lead) 15.dp else 13.dp), shape = TextBarShape)
            Spacer(Modifier.height(4.dp))
            SkeletonBar(width = 132.dp, height = 10.dp)
        }
    }
}

/** Skeleton of a [NewsTileCard]: the photo block over a headline and a meta line on the card. */
@Composable
internal fun NewsTileSkeleton(large: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        SkeletonBlock(
            Modifier
                .fillMaxWidth()
                .height(if (large) LargeImageHeight else SmallImageHeight),
            shape = SquareShape,
        )
        Column(
            Modifier.padding(start = 14.dp, end = 14.dp, top = if (large) 16.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SkeletonBlock(Modifier.fillMaxWidth(0.92f).height(12.dp), shape = TextBarShape)
            SkeletonBlock(Modifier.fillMaxWidth(0.6f).height(12.dp), shape = TextBarShape)
            Spacer(Modifier.height(if (large) 14.dp else 2.dp))
            SkeletonBlock(Modifier.fillMaxWidth(0.5f).height(10.dp), shape = TextBarShape)
        }
    }
}

/** Corners of a skeleton text bar. */
private val TextBarShape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)

/** Skeleton of [NewsBento] at its height: a large tile and a column of two. */
@Composable
internal fun NewsBentoSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(NewsBentoHeight)
            .padding(start = Gutter),
        horizontalArrangement = Arrangement.spacedBy(CarouselGap),
    ) {
        SkeletonBlock(
            Modifier
                .width(LargeWidth)
                .fillMaxHeight(),
            shape = CardShape,
        )
        Column(
            Modifier
                .width(PairWidth)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(CarouselGap),
        ) {
            repeat(2) {
                SkeletonBlock(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = CardShape,
                )
            }
        }
    }
}
