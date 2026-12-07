package com.f1tracker.ui.design.paddock

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.pagePosition
import com.f1tracker.ui.design.selectionTick
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The switch between two or three views of one page: upcoming races and results, drivers and teams,
 * the race and the sprint. One bar in the button radius on the card colour, the selected view
 * filled in white (as the Feed's selected tab and filter), the fill sliding between the options.
 */

/** Height of a [CardSwitch]. */
internal val CardSwitchHeight = 48.dp

/** Inset of the options inside a [CardSwitch], and the space between them. */
private val SwitchInset = 4.dp

/** Corners of the selected fill of a [CardSwitch], inside the bar's [ButtonShape]. */
private val SwitchFillShape = RoundedCornerShape(10.dp)

/**
 * The one switch between views of a page: a full-width bar on the card colour with [options] side
 * by side and the [selected] one filled in white. [counts] adds a quiet figure after a label, such as
 * the number of races in each view. With [position] (a pager's page position) the fill follows a
 * swipe; otherwise it slides to the selected option.
 */
@Composable
internal fun CardSwitch(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    counts: List<Int?> = emptyList(),
    position: (() -> Float)? = null,
) {
    val colors = BoxTheme.colors
    val haptics = LocalHapticFeedback.current
    val animated by animateFloatAsState(selected.toFloat(), BoxMotion.indicator(), label = "switchFill")
    val at: () -> Float = position ?: { animated }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(CardSwitchHeight)
            .clip(ButtonShape)
            .background(colors.card)
            .padding(SwitchInset),
    ) {
        val count = options.size.coerceAtLeast(1)
        val segment = (maxWidth - SwitchInset * (count - 1)) / count
        val step = with(LocalDensity.current) { (segment + SwitchInset).toPx() }
        Box(
            Modifier
                .offset { IntOffset((step * at().coerceIn(0f, (count - 1).toFloat())).roundToInt(), 0) }
                .width(segment)
                .fillMaxHeight()
                .clip(SwitchFillShape)
                .background(colors.text),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(SwitchInset),
        ) {
            options.forEachIndexed { index, label ->
                val closeness = 1f - abs(at() - index).coerceAtMost(1f)
                val ink = lerp(colors.textSoft, colors.ground, closeness)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = index == selected,
                            role = Role.Tab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (index != selected) haptics.selectionTick()
                                onSelect(index)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val figure = counts.getOrNull(index)
                    Text(
                        text = buildAnnotatedString {
                            append(label)
                            if (figure != null) withStyle(SpanStyle(color = ink.copy(alpha = 0.6f))) { append("  $figure") }
                        },
                        style = BoxTheme.type.button,
                        color = ink,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** A [CardSwitch] bound to [pagerState]: a tap scrolls the pager, and the fill follows a swipe. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CardSwitch(
    options: List<String>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    counts: List<Int?> = emptyList(),
) {
    val scope = rememberCoroutineScope()
    CardSwitch(
        options = options,
        selected = pagerState.targetPage,
        onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page, animationSpec = BoxMotion.indicator()) } },
        modifier = modifier,
        counts = counts,
        position = { pagerState.pagePosition() },
    )
}
