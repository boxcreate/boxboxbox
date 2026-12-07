package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme

/*
 * A card that continues as rows down a lazy list: a long ranking, a list of messages or episodes
 * stays lazy (one list item per row) and still reads as one card. An optional top ([cardTop]) holds
 * the photo, the top three or a chart the rows extend; the rows ([cardRows]) carry the card on and
 * the last one closes it with the outer corners. Outside a lazy list the same card is a [RowsCard].
 */

/** The top corners of a card that continues in the list items below it. */
internal val CardTopShape: Shape = RoundedCornerShape(topStart = CardRadius, topEnd = CardRadius)

/** The bottom corners of the last list item of a card. */
internal val CardBottomShape: Shape = RoundedCornerShape(bottomStart = CardRadius, bottomEnd = CardRadius)

/** Start inset of the hairline between rows of text. */
internal val RowHairlineStart = 16.dp

/** How the rows of one card are told apart. */
internal enum class RowSeparator {
    /**
     * A thin gap in the card's colour ([PhotoGap]) above every row after the first: for rows led by
     * a photo at the card's edge, whose photos then read as one column of frames, as a top three's do.
     */
    PhotoGap,

    /** A hairline from [RowHairlineStart] to the right edge under every row but the last: for rows of text. */
    Hairline,

    /** Nothing: for rows that carry their own spacing. */
    None,
}

/**
 * The top of a card that continues below with [cardRows] (`continues = true`): [content] on the
 * card surface with the outer corners on top, on the gutters. [closed] rounds the bottom as well,
 * for a card with no rows beneath; [divider] draws a hairline under the top. Content that is itself
 * a card, such as a [TopThreeCard], sits on it seamlessly.
 */
@Composable
internal fun CardTopFrame(
    modifier: Modifier = Modifier,
    closed: Boolean = false,
    divider: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = BoxTheme.colors
    Box(
        modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(if (closed) CardShape else CardTopShape)
            .background(colors.card)
            .then(
                if (divider && !closed) {
                    Modifier.drawBehind {
                        val stroke = 1.dp.toPx()
                        drawRect(colors.divider, Offset(0f, size.height - stroke), Size(size.width, stroke))
                    }
                } else {
                    Modifier
                },
            ),
    ) { content() }
}

/** Adds a [CardTopFrame] item: the top of a card whose rows follow as [cardRows] with `continues = true`. */
internal fun LazyListScope.cardTop(
    key: Any,
    contentType: Any = "card-top",
    closed: Boolean = false,
    divider: Boolean = false,
    content: @Composable () -> Unit,
) {
    item(key = key, contentType = contentType) { CardTopFrame(closed = closed, divider = divider, content = content) }
}

/**
 * Adds [items] to a lazy list as the rows of one card on the gutters, one item per row: the first
 * row carries the top corners (with [continues], it carries on square from a [cardTop] above), the
 * last the bottom corners. Rows are told apart by [separator]; [separated] leaves the separator out
 * after the rows it returns false for. With [animatePlacement] (and a [key]) rows slide to their new
 * place when the order changes, as in live timing.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun <T> LazyListScope.cardRows(
    items: List<T>,
    key: ((T) -> Any)? = null,
    contentType: Any = "card-row",
    continues: Boolean = false,
    separator: RowSeparator = RowSeparator.PhotoGap,
    separated: (T) -> Boolean = { true },
    animatePlacement: Boolean = false,
    row: @Composable (item: T) -> Unit,
) {
    itemsIndexed(
        items = items,
        key = if (key != null) { _, item -> key(item) } else null,
        contentType = { _, _ -> contentType },
    ) { index, item ->
        val gapAbove = separator == RowSeparator.PhotoGap &&
            (index > 0 || continues) &&
            (index == 0 || separated(items[index - 1]))
        val lineBelow = separator == RowSeparator.Hairline && index < items.lastIndex && separated(item)
        CardRowFrame(
            first = index == 0 && !continues,
            last = index == items.lastIndex,
            gapAbove = gapAbove,
            lineBelow = lineBelow,
            modifier = if (animatePlacement && key != null) Modifier.animateItemPlacement(BoxMotion.resize()) else Modifier,
        ) { row(item) }
    }
}

/**
 * One row of a card built from several lazy items (see [cardRows]): the card surface on the
 * gutters, the top corners when [first], the bottom corners when [last], a [PhotoGap] above when
 * [gapAbove] and a hairline below when [lineBelow].
 */
@Composable
internal fun CardRowFrame(
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    gapAbove: Boolean = false,
    lineBelow: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = BoxTheme.colors
    val top = if (first) CardRadius else 0.dp
    val bottom = if (last) CardRadius else 0.dp
    Column(
        modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom))
            .background(colors.card)
            .then(
                if (lineBelow) {
                    Modifier.drawBehind {
                        val stroke = 1.dp.toPx()
                        val start = RowHairlineStart.toPx()
                        drawRect(colors.divider, Offset(start, size.height - stroke), Size(size.width - start, stroke))
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        if (gapAbove) Spacer(Modifier.height(PhotoGap))
        content()
    }
}

/**
 * Rows as one card outside a lazy list, on the gutters: the rows of a short ranking, a single row
 * such as the fastest lap. Rows led by a photo are [PhotoGap] apart ([gap]).
 */
@Composable
internal fun RowsCard(
    modifier: Modifier = Modifier,
    gap: Dp = PhotoGap,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}
