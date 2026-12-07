package com.f1tracker.ui.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.rowClickable

/*
 * Grouped lists: rows sit together on one rounded card surface, separated by inset hairlines,
 * instead of floating as bare text on the black ground. Use them for every list of results,
 * standings, sessions, races and messages.
 */

/** Corner radius of a grouped list card. */
val GroupRadius: Dp = 22.dp

/** Shape of row [index] in a group of [count] rows: only the outer corners are rounded. */
fun groupRowShape(index: Int, count: Int, radius: Dp = GroupRadius): Shape = when {
    count <= 1 -> RoundedCornerShape(radius)
    index == 0 -> RoundedCornerShape(topStart = radius, topEnd = radius)
    index == count - 1 -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
    else -> RoundedCornerShape(0.dp)
}

/**
 * Adds [items] to a LazyColumn as one grouped card. Each row is its own lazy item, so long lists
 * stay lazy and rows animate when their order changes (pass [key] for that).
 *
 * [dividerStart] is the inset of the hairline between rows, measured from the card's left edge;
 * align it with the start of the row's text.
 */
@OptIn(ExperimentalFoundationApi::class)
fun <T> LazyListScope.groupedItems(
    items: List<T>,
    key: ((T) -> Any)? = null,
    contentType: Any = "grouped-row",
    horizontalInset: Dp = BoxDimens.cardInset,
    dividerStart: Dp = 16.dp,
    color: @Composable () -> Color = { BoxTheme.colors.card },
    row: @Composable (item: T, index: Int) -> Unit,
) {
    val count = items.size
    itemsIndexed(
        items = items,
        key = if (key != null) { _, item -> key(item) } else null,
        contentType = { _, _ -> contentType },
    ) { index, item ->
        val surface = color()
        val divider = BoxTheme.colors.divider
        Box(
            modifier = Modifier
                .then(if (key != null) Modifier.animateItemPlacement(BoxMotion.resize()) else Modifier)
                .fillMaxWidth()
                .padding(horizontal = horizontalInset)
                .clip(groupRowShape(index, count))
                .background(surface)
                .drawBehind {
                    if (index < count - 1) {
                        val stroke = 1.dp.toPx()
                        val start = dividerStart.toPx()
                        drawRect(divider, Offset(start, size.height - stroke), Size(size.width - start, stroke))
                    }
                },
        ) {
            row(item, index)
        }
    }
}

/**
 * A grouped card for a short, fixed list outside a LazyColumn, or inside one item. Place
 * [GroupDivider] between rows.
 */
@Composable
fun ListGroup(
    modifier: Modifier = Modifier,
    color: Color = BoxTheme.colors.card,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GroupRadius))
            .background(color),
        content = content,
    )
}

/** Hairline between rows of a [ListGroup], inset by [start]. */
@Composable
fun GroupDivider(start: Dp = 16.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = start)
            .height(1.dp)
            .background(BoxTheme.colors.divider),
    )
}

/**
 * A ranked row for results, standings and timing: position, a team-colour bar, an optional
 * [leading] image, a title over a subtitle, and a [trailing] value. [below] sits under the title,
 * for example a [ValueBar] showing points against the leader.
 *
 * [emphasized] tints the row for the user's attention, for example the podium or the leader.
 * Rows use the highlight press effect, so they work inside [groupedItems].
 */
@Composable
fun RankRow(
    title: String,
    modifier: Modifier = Modifier,
    position: String? = null,
    accent: Color? = null,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable () -> Unit)? = null,
    emphasized: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    contentPadding: PaddingValues = PaddingValues(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.rowClickable(onClickLabel = onClickLabel, onClick = onClick) else Modifier)
            .then(
                if (emphasized && accent != null) {
                    Modifier.background(accent.copy(alpha = 0.10f))
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = true) {}
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (position != null) {
            Text(
                text = position,
                style = type.rowFigure,
                color = colors.text,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.widthIn(min = 30.dp),
            )
        }
        if (accent != null) TeamBar(color = accent, height = 30.dp, width = 4.dp)
        if (leading != null) leading()
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = if (leading != null || accent != null) 2.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, style = type.rowTitle, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(text = subtitle, style = type.caption, color = colors.text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (below != null) {
                Spacer(Modifier.height(4.dp))
                below()
            }
        }
        if (trailing != null) trailing()
    }
}

/**
 * A thin bar showing [fraction] of a whole in [color], such as points against the leader. It
 * grows from zero the first time it is shown.
 */
@Composable
fun ValueBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
) {
    val track = BoxTheme.colors.track
    val target = fraction.coerceIn(0f, 1f)
    // Lazy lists keep saveable state for rows that scroll away, so the bar grows only once.
    var shown by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (shown) target else 0f) }
    LaunchedEffect(target) {
        progress.animateTo(target, BoxMotion.resize())
        shown = true
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(track, cornerRadius = radius)
                val w = size.width * progress.value
                if (w > 0f) drawRoundRect(color, size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = radius)
            },
    )
}

/**
 * A right-aligned figure for rows: a bold [value] with an optional [caption] beneath, both in
 * tabular figures, such as "427" over "pts" or "+0.208" over "Q3".
 */
@Composable
fun RowFigure(
    value: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    color: Color = BoxTheme.colors.text,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.End) {
        Text(text = value, style = BoxTheme.type.rowFigure, color = color, maxLines = 1, softWrap = false)
        if (caption != null) {
            Text(text = caption, style = BoxTheme.type.micro, color = BoxTheme.colors.text3, maxLines = 1, softWrap = false)
        }
    }
}

/** A small pill holding a timing value such as a gap or lap time, on the tile surface. */
@Composable
fun TimingPill(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = BoxTheme.colors.text,
    container: Color = BoxTheme.colors.tile,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = BoxTheme.type.timing, color = color, maxLines = 1, softWrap = false)
    }
}
