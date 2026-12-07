package com.f1tracker.ui.redesign.round

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.roundToInt
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.DriverAvatar
import com.f1tracker.ui.design.components.DriverColumnCard
import com.f1tracker.ui.design.components.EmptyState
import com.f1tracker.ui.design.components.GroupDivider
import com.f1tracker.ui.design.components.ListGroup
import com.f1tracker.ui.design.components.SectionHeader
import com.f1tracker.ui.design.components.SkeletonBlock

/** Country flag thumbnail; a neutral tile is drawn when the country has no known flag. */
@Composable
fun FlagImage(
    country: String?,
    modifier: Modifier = Modifier,
    width: Dp = 30.dp,
    height: Dp = 20.dp,
    shape: Shape = BoxShapes.flag,
) {
    val url = remember(country) { flagImageUrl(country) }
    val base = modifier
        .size(width, height)
        .clip(shape)
        .background(BoxTheme.colors.tile)
    if (url == null) {
        Box(base)
    } else {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = base,
        )
    }
}

/**
 * Text that shrinks its font size, down to [minFontSize], until every line fits the available
 * width without breaking a word and the text fits in [maxLines].
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun AutoShrinkText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
    minFontSize: TextUnit = 14.sp,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val maxWidthPx = constraints.maxWidth
        val fitted = remember(text, style, maxWidthPx, density, maxLines, minFontSize) {
            if (maxWidthPx == Constraints.Infinity) return@remember style
            val baseSize = style.fontSize.value
            val minSize = minFontSize.value
            val lineRatio = if (style.lineHeight.isSp && style.fontSize.isSp) style.lineHeight.value / baseSize else Float.NaN
            var size = baseSize
            var candidate = style
            while (size >= minSize) {
                candidate = style.copy(
                    fontSize = size.sp,
                    lineHeight = if (lineRatio.isNaN()) style.lineHeight else (size * lineRatio).sp,
                )
                val layout = measurer.measure(
                    text = text,
                    style = candidate,
                    maxLines = maxLines,
                    constraints = Constraints(maxWidth = maxWidthPx),
                )
                val longestWord = text.split(' ', '\n').filter { it.isNotEmpty() }.maxOfOrNull { word ->
                    measurer.measure(text = word, style = candidate, maxLines = 1, softWrap = false).size.width
                } ?: 0
                if (!layout.hasVisualOverflow && longestWord <= maxWidthPx) return@remember candidate
                size -= 1f
            }
            candidate
        }
        Text(text = text, style = fitted, color = color, maxLines = maxLines)
    }
}

/** One podium or top-three column. */
data class PodiumEntry(
    val driver: DriverVisual,
    val position: Int,
    val value: String?,
)

/** Medal colour of a podium position; other positions use secondary text. */
@Composable
fun medalColor(position: Int): Color {
    val colors = BoxTheme.colors
    return when (position) {
        1 -> colors.yellow
        2 -> colors.medalSilver
        3 -> colors.medalBronze
        else -> colors.text2
    }
}

/** Style for lap and race times inside driver columns. */
@Composable
fun columnTimeStyle(): TextStyle =
    BoxTheme.type.labelStrong.copy(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum")

/**
 * Three driver columns for a podium or a top three. [positionLabel] formats the strip position,
 * [medals] tints it with medal colours, and [valueStyle] styles the figure.
 */
@Composable
fun RowScope.PodiumColumns(
    entries: List<PodiumEntry>,
    valueStyle: TextStyle,
    medals: Boolean,
    showPositionInStrip: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    entries.take(3).forEach { entry ->
        val driver = entry.driver
        DriverColumnCard(
            headshotUrl = driver.headshotUrl,
            code = driver.code,
            teamAbbreviation = driver.teamAbbreviation,
            teamColor = driver.teamColor ?: colors.raised,
            position = if (showPositionInStrip) entry.position.toString() else null,
            positionColor = if (medals) medalColor(entry.position) else colors.text2,
            value = entry.value,
            valueStyle = valueStyle,
            numberArtUrl = driver.numberArtUrl,
            contentDescription = buildString {
                append("P").append(entry.position).append(", ").append(driver.fullName)
                if (!entry.value.isNullOrBlank()) append(", ").append(entry.value)
            },
            onClick = onClick,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Horizontal 8dp bar on a hairline track, filled to [fraction]. */
@Composable
fun FractionBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .height(8.dp)
            .clip(shape)
            .background(BoxTheme.colors.hairline),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                .clip(shape)
                .background(color),
        )
    }
}

/** Error block with a retry action. */
@Composable
fun SectionError(
    title: String,
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    EmptyState(
        title = title,
        message = message,
        icon = BoxIcons.Flag,
        actionLabel = if (onRetry != null) "Try again" else null,
        onAction = onRetry,
        modifier = modifier,
    )
}

/**
 * Lays out [content] at its natural width and scales it down uniformly when that width exceeds
 * the available width, as for a countdown that gains a days unit.
 */
@Composable
fun ScaleDownToFit(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeable = measurables.firstOrNull()?.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            ?: return@Layout layout(0, 0) {}
        val scale = if (constraints.hasBoundedWidth && placeable.width > constraints.maxWidth) {
            constraints.maxWidth.toFloat() / placeable.width
        } else {
            1f
        }
        layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

// Shared building blocks of the round and circuit pages.

/** Space above a section header that follows other content. */
internal val SectionSpacing: Dp = 28.dp

/** Height of a [SectionHeader] at the default font scale, matched by [SectionHeaderSkeleton]. */
private val SectionHeaderHeight: Dp = 23.dp

/** Identifies the kind of a [LoadState], so a fade runs only when the kind changes. */
internal fun LoadState<*>?.kindKey(): Int = when (this) {
    null, LoadState.Loading -> 0
    is LoadState.Ready -> 1
    LoadState.Empty -> 2
    is LoadState.Failed -> 3
}

/**
 * Fades between the states of a block. Content whose [contentKey] is unchanged updates in place;
 * a new key cross-fades and the size settles with [BoxMotion.resize].
 */
@Composable
internal fun <T> StateFade(
    targetState: T,
    modifier: Modifier = Modifier,
    contentKey: (T) -> Any? = { it },
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            fadeIn(BoxMotion.fade()) togetherWith fadeOut(BoxMotion.fade()) using
                SizeTransform(clip = false) { _, _ -> BoxMotion.resize() }
        },
        contentKey = contentKey,
        label = "stateFade",
    ) { state -> content(state) }
}

/**
 * Scrolling page of the round pager. Pages fill the pager so that every tab has the same height;
 * [bottom] keeps the last item clear of the floating navigation bar.
 */
@Composable
internal fun PageList(
    state: LazyListState,
    bottom: Dp,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = bottom + 16.dp),
        content = content,
    )
}

/** Adds a [SectionHeader] item. The first section of a page sits at the top of the page padding. */
internal fun LazyListScope.sectionHeaderItem(
    key: String,
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    first: Boolean = false,
) {
    item(key = key, contentType = "section-header") {
        SectionHeader(
            title = title,
            actionLabel = actionLabel,
            onAction = onAction,
            modifier = Modifier.padding(top = if (first) 0.dp else SectionSpacing, bottom = BoxDimens.sectionGap),
        )
    }
}

/** Placeholder with the height of a [SectionHeader]. */
@Composable
internal fun SectionHeaderSkeleton(modifier: Modifier = Modifier, width: Dp = 128.dp) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BoxDimens.contentInset)
            .height(SectionHeaderHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        SkeletonBlock(Modifier.size(width, 16.dp))
    }
}

/** Adds a [SectionHeaderSkeleton] item with the spacing of [sectionHeaderItem]. */
internal fun LazyListScope.sectionSkeletonItem(key: String, first: Boolean = false, width: Dp = 128.dp) {
    item(key = key, contentType = "section-header") {
        SectionHeaderSkeleton(
            width = width,
            modifier = Modifier.padding(top = if (first) 0.dp else SectionSpacing, bottom = BoxDimens.sectionGap),
        )
    }
}

/**
 * Placeholder with the layout of a ranked row: position, team bar, avatar, two lines of text and a
 * trailing figure. [below] adds the third line of rows that carry extra figures.
 */
@Composable
internal fun SkeletonRankRow(
    modifier: Modifier = Modifier,
    position: Boolean = true,
    avatar: Boolean = true,
    below: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (below) 77.dp else 64.dp)
            .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (position) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                SkeletonBlock(Modifier.size(18.dp, 16.dp))
            }
            SkeletonBlock(Modifier.size(4.dp, 30.dp), shape = RoundedCornerShape(2.dp))
        }
        if (avatar) SkeletonBlock(Modifier.size(38.dp), shape = CircleShape)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 2.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            SkeletonBlock(Modifier.size(136.dp, 13.dp))
            SkeletonBlock(Modifier.size(88.dp, 10.dp))
            if (below) SkeletonBlock(Modifier.size(150.dp, 9.dp))
        }
        SkeletonBlock(Modifier.size(60.dp, 15.dp))
    }
}

/** A grouped card of [rows] skeleton rows, inset like the loaded group. */
@Composable
internal fun SkeletonGroup(
    rows: Int,
    modifier: Modifier = Modifier,
    position: Boolean = true,
    avatar: Boolean = true,
    below: Boolean = false,
) {
    ListGroup(modifier = modifier.padding(horizontal = BoxDimens.cardInset)) {
        repeat(rows) { index ->
            if (index > 0) GroupDivider(start = if (position) 116.dp else 16.dp)
            SkeletonRankRow(position = position, avatar = avatar, below = below)
        }
    }
}

/**
 * Driver avatar for result rows. The headshot is framed by [DriverAvatar]; a driver without a
 * headshot gets their initials on a team-colour disc instead of an empty circle.
 */
@Composable
internal fun DriverPortrait(
    driver: DriverVisual,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    val teamColor = driver.teamColor ?: BoxTheme.colors.raised
    val url = driver.headshotUrl
    if (!url.isNullOrBlank()) {
        DriverAvatar(url = url, teamColor = teamColor, size = size, modifier = modifier)
        return
    }
    val fontSize = with(LocalDensity.current) { (size * 0.32f).toSp() }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(teamColor.copy(alpha = 0.85f), teamColor.copy(alpha = 0.4f))))
            .clearAndSetSemantics { contentDescription = driver.fullName },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = driverInitials(driver),
            style = BoxTheme.type.codeSmall.copy(fontSize = fontSize, lineHeight = fontSize),
            color = BoxTheme.colors.text,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
        )
    }
}

/** Two-letter initials of a driver, such as "MV"; falls back to the driver code. */
internal fun driverInitials(driver: DriverVisual): String {
    val parts = driver.fullName.split(' ').filter { part -> part.any { it.isLetter() } }
    val initials = if (parts.size >= 2) {
        "${parts.first().first { it.isLetter() }}${parts.last().first { it.isLetter() }}"
    } else {
        driver.code.take(2)
    }
    return initials.uppercase()
}

/** Centred message for a page whose round could not be shown, kept clear of the shell chrome. */
@Composable
internal fun PageMessage(contentPadding: PaddingValues, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(top = 48.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        content()
    }
}

/** Fixed-width trailing slot, so figures in a grouped list share one right edge and one width. */
@Composable
internal fun TrailingSlot(
    modifier: Modifier = Modifier,
    minWidth: Dp = 64.dp,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.widthIn(min = minWidth), contentAlignment = Alignment.CenterEnd) { content() }
}
