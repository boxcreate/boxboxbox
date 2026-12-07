package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.SnapPositionInLayout
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxTheme

/*
 * The photo card, the container of the card language: a photo forms the top (or the left side) of
 * the card and the same card continues as a solid surface that holds the text. One outer radius,
 * square joins inside, no card inside a card.
 */

/** Height of the photo of a [PhotoCard] unless a card sets its own. */
internal val PhotoCardPhotoHeight = 156.dp

/**
 * A card whose [photo] forms its top, [photoHeight] tall, with the card continuing beneath it as a
 * solid surface for [body]. Use it for any block that pairs one image with text: a race, a team, a
 * driver, a story. With [onClick] the whole card is one tap target, read out as [clickLabel].
 */
@Composable
internal fun PhotoCard(
    modifier: Modifier = Modifier,
    photoHeight: Dp = PhotoCardPhotoHeight,
    onClick: (() -> Unit)? = null,
    clickLabel: String = "",
    photo: @Composable BoxScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card)
            .then(if (onClick != null) Modifier.tap(clickLabel, onClick) else Modifier),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(photoHeight),
            content = photo,
        )
        body()
    }
}

/**
 * A card whose [photo] forms its left side, [photoFraction] of its width and the card's full
 * [height], with the card continuing to the right of it for [body]. Use it for a portrait beside a
 * short list, such as a leader beside the standings.
 */
@Composable
internal fun SidePhotoCard(
    height: Dp,
    modifier: Modifier = Modifier,
    photoFraction: Float = 0.42f,
    onClick: (() -> Unit)? = null,
    clickLabel: String = "",
    photo: @Composable BoxScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CardShape)
            .background(BoxTheme.colors.card)
            .then(if (onClick != null) Modifier.tap(clickLabel, onClick) else Modifier),
    ) {
        Box(
            Modifier
                .fillMaxWidth(photoFraction)
                .fillMaxHeight(),
            content = photo,
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
            content = body,
        )
    }
}

/** Gap between the cards of a [CardCarousel] and the columns of a [NewsBento]. */
internal val CarouselGap = 10.dp

/** How far the next card of a [CardCarousel] peeks in from the right edge. */
internal val CarouselPeek = 28.dp

/** Snaps a horizontal list so an item comes to rest against the start gutter. */
@OptIn(ExperimentalFoundationApi::class)
private object StartSnapPosition : SnapPositionInLayout {
    @OptIn(ExperimentalFoundationApi::class)
    override fun Density.position(layoutSize: Int, itemSize: Int, itemIndex: Int): Int = 0
}

/** Fling behaviour that snaps [state]'s items to the start gutter, for every card carousel. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun rememberStartSnapping(state: LazyListState): FlingBehavior =
    rememberSnapFlingBehavior(remember(state) { SnapLayoutInfoProvider(state, StartSnapPosition) })

/**
 * Cards of one size swiped sideways on the gutters, snapping to the start, with the next card
 * peeking in from the right; a single item fills the width instead. The row starts again from the
 * first item whenever [resetKey] changes, such as when a newer item arrives in front. [card] gets
 * the width every card must take.
 */
@Composable
internal fun <T> CardCarousel(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    resetKey: Any? = items.map(key),
    card: @Composable (item: T, width: Dp) -> Unit,
) {
    val state = remember(resetKey) { LazyListState() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = if (items.size == 1) maxWidth - Gutter * 2 else maxWidth - Gutter - CarouselGap - CarouselPeek
        LazyRow(
            state = state,
            flingBehavior = rememberStartSnapping(state),
            contentPadding = PaddingValues(horizontal = Gutter),
            horizontalArrangement = Arrangement.spacedBy(CarouselGap),
        ) {
            items(items, key = key) { item -> card(item, width) }
        }
    }
}
