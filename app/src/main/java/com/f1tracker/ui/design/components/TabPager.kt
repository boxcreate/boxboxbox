package com.f1tracker.ui.design.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.selectionTick
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Tabs bound to a HorizontalPager. Each tab row reads the pager's position on every frame, so its
 * indicator follows a swipe with the finger and settles with the pager. Tapping a tab animates
 * the pager to that page. A light haptic tick marks each page change.
 *
 * Pages should fill the pager's height (a LazyColumn with fillMaxSize), so switching tabs never
 * changes the height of the screen.
 */

/** The pager's position as a fractional page index, for example 1.4 while swiping from 1 to 2. */
@OptIn(ExperimentalFoundationApi::class)
fun PagerState.pagePosition(): Float = currentPage + currentPageOffsetFraction

/** Ticks [haptics] whenever the pager settles on a new target page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageChangeHaptics(pagerState: PagerState, haptics: HapticFeedback) {
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { haptics.selectionTick() }
    }
}

/** How close the pager is to [index], from 0 (a page or more away) to 1 (on it). */
@OptIn(ExperimentalFoundationApi::class)
private fun PagerState.closeness(index: Int): Float = 1f - abs(pagePosition() - index).coerceAtMost(1f)

/**
 * Pill segmented control bound to [pagerState]. The white indicator slides with the pager, and the
 * labels fade between white and black as it passes under them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SegmentedTabs(
    tabs: List<String>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val colors = BoxTheme.colors
    val scope = rememberCoroutineScope()
    PageChangeHaptics(pagerState, LocalHapticFeedback.current)
    val height = if (large) 42.dp else 40.dp
    val gap = 4.dp
    val labelStyle = BoxTheme.type.label.copy(fontSize = if (large) 14.sp else 13.sp, fontWeight = FontWeight.Bold)
    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(BoxShapes.pill)
            .background(colors.tile)
            .padding(gap),
    ) {
        val count = tabs.size.coerceAtLeast(1)
        val segmentWidth = (maxWidth - gap * (count - 1)) / count
        val step = with(LocalDensity.current) { (segmentWidth + gap).toPx() }
        Box(
            Modifier
                .offset { IntOffset((step * pagerState.pagePosition().coerceIn(0f, (count - 1).toFloat())).roundToInt(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(BoxShapes.pill)
                .background(colors.text),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            tabs.forEachIndexed { index, label ->
                val closeness by remember(pagerState, index) { derivedStateOf { pagerState.closeness(index) } }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = pagerState.targetPage == index,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index, animationSpec = BoxMotion.indicator()) } },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = labelStyle,
                        color = lerp(colors.text2, colors.ground, closeness),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Measured left edge and width of each tab in a scrolling tab row, in pixels. */
@Stable
private class TabBounds(count: Int) {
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
        return lerpFloat(left[from], left[to], f) to lerpFloat(width[from], width[to], f)
    }
}

/**
 * Text tabs with a 3dp pink underline bound to [pagerState], as on the round page. The underline
 * stretches between tabs while swiping, and the row scrolls to keep the selected tab in view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UnderlineTabs(
    tabs: List<String>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = BoxDimens.contentInset),
) {
    val colors = BoxTheme.colors
    val scope = rememberCoroutineScope()
    PageChangeHaptics(pagerState, LocalHapticFeedback.current)
    val bounds = remember(tabs.size) { TabBounds(tabs.size) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(pagerState, bounds) {
        snapshotFlow { pagerState.targetPage to (bounds.measured > 0) }.distinctUntilChanged().collect { (page, measured) ->
            if (!measured) return@collect
            if (page !in tabs.indices) return@collect
            val padding = with(density) { 24.dp.toPx() }
            val left = bounds.left[page] - padding
            val right = bounds.left[page] + bounds.width[page] + padding
            val viewport = bounds.viewport.toFloat()
            val target = when {
                left < scroll.value -> left
                right > scroll.value + viewport -> right - viewport
                else -> return@collect
            }
            val clamped = target.roundToInt().coerceIn(0, scroll.maxValue)
            if (clamped != scroll.value) scroll.animateScrollTo(clamped)
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(colors.ground)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRect(colors.hairline, topLeft = Offset(0f, size.height - stroke), size = Size(size.width, stroke))
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .onSizeChanged { bounds.viewport = it.width }
                .horizontalScroll(scroll)
                .padding(contentPadding)
                .drawBehind {
                    val (x, w) = bounds.indicator(pagerState.pagePosition())
                    val bar = 3.dp.toPx()
                    drawRoundRect(
                        color = colors.pink,
                        topLeft = Offset(x, size.height - bar),
                        size = Size(w, bar),
                        cornerRadius = CornerRadius(bar / 2f),
                    )
                }
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            tabs.forEachIndexed { index, label ->
                val closeness by remember(pagerState, index) { derivedStateOf { pagerState.closeness(index) } }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .onPlaced { coordinates ->
                            bounds.left[index] = coordinates.positionInParent().x
                            bounds.width[index] = coordinates.size.width.toFloat()
                            if (index == tabs.lastIndex) bounds.measured++
                        }
                        .selectable(
                            selected = pagerState.targetPage == index,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index, animationSpec = BoxMotion.indicator()) } },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = BoxTheme.type.button,
                        color = lerp(colors.text3, colors.text, closeness),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * A scrolling row of pill tabs bound to [pagerState], as on Feed. Every tab sits on a dark pill and
 * a white pill slides between them with the pager. Tapping the selected tab calls [onReselect].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PillTabs(
    tabs: List<String>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = BoxDimens.contentInset),
    leading: (@Composable () -> Unit)? = null,
    onReselect: ((Int) -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val scope = rememberCoroutineScope()
    PageChangeHaptics(pagerState, LocalHapticFeedback.current)
    val bounds = remember(tabs.size) { TabBounds(tabs.size) }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(pagerState, bounds) {
        snapshotFlow { pagerState.targetPage to (bounds.measured > 0) }.distinctUntilChanged().collect { (page, measured) ->
            if (!measured) return@collect
            if (page !in tabs.indices) return@collect
            val padding = with(density) { 48.dp.toPx() }
            val left = bounds.left[page] - padding
            val right = bounds.left[page] + bounds.width[page] + padding
            val viewport = bounds.viewport.toFloat()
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
            .height(40.dp)
            .onSizeChanged { bounds.viewport = it.width }
            .horizontalScroll(scroll)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading()
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .drawBehind {
                    val radius = CornerRadius(size.height / 2f)
                    for (i in tabs.indices) {
                        drawRoundRect(colors.tile, Offset(bounds.left[i], 0f), Size(bounds.width[i], size.height), radius)
                    }
                    val (x, w) = bounds.indicator(pagerState.pagePosition())
                    drawRoundRect(colors.text, Offset(x, 0f), Size(w, size.height), radius)
                }
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEachIndexed { index, label ->
                val closeness by remember(pagerState, index) { derivedStateOf { pagerState.closeness(index) } }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .onPlaced { coordinates ->
                            bounds.left[index] = coordinates.positionInParent().x
                            bounds.width[index] = coordinates.size.width.toFloat()
                            if (index == tabs.lastIndex) bounds.measured++
                        }
                        .selectable(
                            selected = pagerState.targetPage == index,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (pagerState.targetPage == index && onReselect != null) {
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
                        color = lerp(colors.text, colors.ground, closeness),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Screen layout with a [header] that scrolls away, a [pinned] row (usually tabs) that sticks to the
 * top once the header is gone, and a [body] (usually a HorizontalPager of LazyColumns) that fills
 * the rest of the screen.
 *
 * Scrolling a page up first collapses the header; scrolling down expands it again once the page
 * is back at its top. The body always has the same height, so changing tabs never resizes the
 * screen. Each page keeps its own scroll position.
 */
@Composable
fun CollapsingHeaderLayout(
    header: @Composable () -> Unit,
    pinned: @Composable () -> Unit,
    body: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = BoxTheme.colors.ground,
) {
    val savedOffset = rememberSaveable { mutableFloatStateOf(0f) }
    val state = remember(savedOffset) { CollapsingHeaderState(savedOffset) }
    Layout(
        content = {
            Box { header() }
            Box { pinned() }
            Box { body() }
        },
        modifier = modifier
            .clipToBounds()
            .background(background)
            .nestedScroll(state.connection),
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = constraints.maxWidth, minHeight = 0, maxHeight = Constraints.Infinity)
        val headerPlaceable = measurables[0].measure(loose)
        val pinnedPlaceable = measurables[1].measure(loose)
        state.headerHeight = headerPlaceable.height
        val bodyHeight = (constraints.maxHeight - pinnedPlaceable.height).coerceAtLeast(0)
        val bodyPlaceable = measurables[2].measure(
            constraints.copy(minWidth = constraints.maxWidth, minHeight = bodyHeight, maxHeight = bodyHeight),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            val y = state.offset.roundToInt().coerceIn(-headerPlaceable.height, 0)
            // The body is placed first so the header and the pinned row draw above it.
            bodyPlaceable.place(0, y + headerPlaceable.height + pinnedPlaceable.height)
            headerPlaceable.place(0, y)
            pinnedPlaceable.place(0, y + headerPlaceable.height)
        }
    }
}

@Stable
private class CollapsingHeaderState(private val saved: MutableFloatState) {
    var headerHeight: Int = 0

    /** Header offset in pixels, from 0 (expanded) to minus the header height (collapsed). */
    var offset: Float
        get() = saved.floatValue
        set(value) {
            saved.floatValue = value
        }

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy >= 0f) return Offset.Zero
            val next = (offset + dy).coerceAtLeast(-headerHeight.toFloat())
            val consumed = next - offset
            offset = next
            return Offset(0f, consumed)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy <= 0f) return Offset.Zero
            val next = (offset + dy).coerceAtMost(0f)
            val used = next - offset
            offset = next
            return Offset(0f, used)
        }
    }
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction
