package com.f1tracker.ui.redesign.feed

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.components.pagePosition
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardRadius
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.CarouselGap
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NewsBentoHeight
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.WholeWordText
import com.f1tracker.ui.design.paddock.tap
import com.f1tracker.ui.design.selectionTick
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The Feed's own controls and helpers. Its cards are the shared news tiles of the paddock package
 * (NewsTileCard in a NewsBento, StoryCard, WideTileCard), the same as Home's: every item is a card
 * whose photo forms its top (or left side) and whose body holds the headline cut at a whole word,
 * the source and the age.
 */

/** Gap between full-width cards stacked in a list, as between Home's championship cards. */
internal val CardStackGap = 12.dp

/** Photo aspect of a story card in the News list, a little shorter than a video frame. */
internal const val NewsPhotoAspect = 2f

/**
 * A name set in the display face, as large as [style] allows down to [minSize], so that it fits
 * [maxLines] without breaking a word; used for show and game names.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun FittedDisplayName(
    text: String,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier = Modifier,
    minSize: TextUnit = 14.sp,
    color: Color = BoxTheme.colors.text,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val fitted = remember(text, style, maxLines, width, density) {
            if (width == Constraints.Infinity) return@remember style
            val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
            var size = style.fontSize.value
            while (size > minSize.value) {
                val candidate = style.copy(fontSize = size.sp, lineHeight = (size * 1.12f).sp)
                val wordsFit = words.all { measurer.measure(it, candidate, maxLines = 1, softWrap = false).size.width <= width }
                val linesFit = !measurer.measure(text, candidate, maxLines = maxLines, constraints = Constraints(maxWidth = width)).hasVisualOverflow
                if (wordsFit && linesFit) return@remember candidate
                size -= 1f
            }
            style.copy(fontSize = minSize, lineHeight = (minSize.value * 1.12f).sp)
        }
        Text(text = text, style = fitted, color = color, maxLines = maxLines)
    }
}

/** A square icon button in the button radius family, on the tile colour. */
@Composable
internal fun SquareIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 18.dp,
    background: Color = BoxTheme.colors.tile,
    tint: Color = BoxTheme.colors.text,
) {
    Box(
        modifier
            .size(size)
            .clip(ButtonShape)
            .background(background)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Measured positions of the tabs of [FeedTabs], for the sliding indicator. */
private class TabPositions(count: Int) {
    val left = FloatArray(count)
    val width = FloatArray(count)
    var measured by mutableIntStateOf(0)
    var viewport: Int = 0

    fun indicator(position: Float): Pair<Float, Float> {
        if (left.isEmpty()) return 0f to 0f
        val clamped = position.coerceIn(0f, (left.size - 1).toFloat())
        val from = clamped.toInt()
        val to = (from + 1).coerceAtMost(left.size - 1)
        val f = clamped - from
        return (left[from] + (left[to] - left[from]) * f) to (width[from] + (width[to] - width[from]) * f)
    }
}

/** Height of the Feed's filter tabs and of the search button beside them. */
private val TabHeight = 40.dp

/**
 * The Feed's filters as rounded-rectangle tabs bound to [pagerState], after a search button. Every
 * tab sits on the tile colour and a white rectangle slides between them with the pager, so the
 * selection follows a swipe. The row scrolls to keep the selected tab in view. Tapping the
 * selected tab calls [onReselect].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeedTabs(
    tabs: List<String>,
    pagerState: PagerState,
    onSearch: () -> Unit,
    onReselect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val positions = remember(tabs.size) { TabPositions(tabs.size) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage }.distinctUntilChanged().drop(1).collect { haptics.selectionTick() }
    }
    LaunchedEffect(pagerState, positions) {
        snapshotFlow { pagerState.targetPage to (positions.measured > 0) }.distinctUntilChanged().collect { (page, measured) ->
            if (!measured || page !in tabs.indices) return@collect
            val margin = with(density) { 56.dp.toPx() }
            val left = positions.left[page] - margin
            val right = positions.left[page] + positions.width[page] + margin
            val viewport = positions.viewport.toFloat()
            val target = when {
                left < scroll.value -> left
                right > scroll.value + viewport -> right - viewport
                else -> return@collect
            }
            val clamped = target.roundToInt().coerceIn(0, scroll.maxValue)
            if (clamped != scroll.value) scroll.animateScrollTo(clamped)
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TabHeight)
            .padding(start = Gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Search stays in place while the tabs scroll beside it.
        SquareIconButton(icon = BoxIcons.Search, contentDescription = "Search", onClick = onSearch, size = TabHeight)
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .onSizeChanged { positions.viewport = it.width }
                    .horizontalScroll(scroll)
                    .padding(start = 8.dp, end = Gutter)
                    .drawBehind {
                        val radius = CornerRadius(14.dp.toPx())
                        for (i in tabs.indices) {
                            drawRoundRect(colors.tile, Offset(positions.left[i], 0f), Size(positions.width[i], size.height), radius)
                        }
                        val (x, w) = positions.indicator(pagerState.pagePosition())
                        drawRoundRect(colors.text, Offset(x, 0f), Size(w, size.height), radius)
                    }
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tabs.forEachIndexed { index, label ->
                    val closeness by remember(pagerState, index) {
                        derivedStateOf { 1f - abs(pagerState.pagePosition() - index).coerceAtMost(1f) }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .onPlaced { coordinates ->
                                positions.left[index] = coordinates.positionInParent().x
                                positions.width[index] = coordinates.size.width.toFloat()
                                if (index == tabs.lastIndex) positions.measured++
                            }
                            .selectable(
                                selected = pagerState.targetPage == index,
                                role = Role.Tab,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (pagerState.targetPage == index) {
                                        onReselect(index)
                                    } else {
                                        scope.launch { pagerState.animateScrollToPage(index, animationSpec = BoxMotion.indicator()) }
                                    }
                                },
                            )
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = BoxTheme.type.label.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            color = lerp(colors.textSoft, colors.ground, closeness),
                            maxLines = 1,
                        )
                    }
                }
            }
            // Tabs scrolled under the search button fade out instead of being cut beside it.
            if (scroll.value > 0) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .width(24.dp)
                        .fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(colors.ground, colors.ground.copy(alpha = 0f)))),
                )
            }
        }
    }
}

/** One option of a [FilterChips] row: the stored [key] and its displayed [label]. */
internal data class FilterOption(val key: String, val label: String)

/**
 * A page's own filters as smaller rounded-rectangle chips on the tile colour, the selected one
 * white, scrolling sideways when they do not fit.
 */
@Composable
internal fun FilterChips(
    options: List<FilterOption>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Gutter)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option.key == selected
            Box(
                Modifier
                    .height(36.dp)
                    .clip(ChipShape)
                    .background(if (isSelected) colors.text else colors.card)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(option.key) })
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = BoxTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) colors.ground else colors.text2,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Corners of a filter chip, in proportion with the tabs above it. */
private val ChipShape: Shape = RoundedCornerShape(12.dp)

/** Corners of a skeleton text bar. */
private val TextBarShape: Shape = RoundedCornerShape(4.dp)

/** A skeleton text bar [fraction] of the available width. */
@Composable
internal fun TextBarSkeleton(fraction: Float, modifier: Modifier = Modifier, height: Dp = 12.dp) {
    SkeletonBlock(modifier.fillMaxWidth(fraction).height(height), shape = TextBarShape)
}

/**
 * Space between the tabs and the first card of a page, a gutter; cards scrolling up fade out over
 * it under the tabs.
 */
internal val PageTop = 16.dp
