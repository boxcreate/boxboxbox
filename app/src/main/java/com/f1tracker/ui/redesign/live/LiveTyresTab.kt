package com.f1tracker.ui.redesign.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.data.live.LapBand
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.components.TyreCompound
import com.f1tracker.ui.design.components.color
import com.f1tracker.ui.design.rowClickable
import kotlin.math.roundToInt
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.RowSeparator

private val StintHeight = 20.dp
private val StintGap = 2.dp
private val StintShape = RoundedCornerShape(5.dp)
private val RowHeight = 40.dp
private val AxisHeight = 30.dp
private val RowStart = 14.dp
private val RowEnd = 16.dp
private val PositionWidth = 20.dp
private val CodeWidth = 36.dp
private val UsedAlpha = 0.55f

/** Lines of the grouped strategy card: the lap axis, then one line per driver. */
private sealed interface StrategyEntry {
    data object Legend : StrategyEntry
    data object Axis : StrategyEntry
    data class Driver(val row: StrategyRow) : StrategyEntry
}

/**
 * Tyres page: a compound legend and one grouped card with a lap axis and a stint bar per driver in
 * classification order. Bars are scaled to the race distance (or, outside races, to the longest
 * run so far); the running stint grows with each lap.
 *
 * In races, laps run under a safety car, VSC, red flag or yellow flag are shaded as vertical bands
 * through every line and labelled in the axis line. [bands] defaults to those recorded by
 * [LiveAnalysisViewModel].
 */
@Composable
internal fun TyresPage(
    strategy: StrategyUi,
    onDriverClick: (String) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    bands: List<LapBand> = rememberTyreBands(),
) {
    val shownBands = if (strategy.raceLike) bands else emptyList()
    val entries = remember(strategy.rows) { listOf(StrategyEntry.Legend, StrategyEntry.Axis) + strategy.rows.map(StrategyEntry::Driver) }
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "tyres-header", contentType = "header") {
            CardSectionHeader(title = "Tyre strategy", action = axisNote(strategy), first = true)
        }
        if (strategy.rows.isEmpty()) {
            item(key = "tyres-empty", contentType = "notice") {
                NoticeCard(
                    title = "No tyre data yet",
                    message = "Stints appear here once cars have run. The backup feed does not carry tyre history.",
                )
            }
            return@LazyColumn
        }
        cardRows(
            items = entries,
            key = { entry ->
                when (entry) {
                    StrategyEntry.Legend -> "tyres-legend"
                    StrategyEntry.Axis -> "tyres-axis"
                    is StrategyEntry.Driver -> "tyres-" + entry.row.racingNumber
                }
            },
            contentType = "strategy-row",
            separated = { it != StrategyEntry.Legend },
            separator = RowSeparator.Hairline,
            animatePlacement = true,
        ) { entry ->
            when (entry) {
                StrategyEntry.Legend -> CompoundLegend(strategy.compounds)
                StrategyEntry.Axis -> LapAxis(axisLaps = strategy.axisLaps, raceLike = strategy.raceLike, bands = shownBands)
                is StrategyEntry.Driver -> StrategyRowItem(
                    row = entry.row,
                    axisLaps = strategy.axisLaps,
                    raceLike = strategy.raceLike,
                    bands = shownBands,
                    onClick = onDriverClick,
                )
            }
        }
    }
}

/** Caution bands recorded for the live race, from [LiveAnalysisViewModel]. */
@Composable
private fun rememberTyreBands(): List<LapBand> {
    val viewModel: LiveAnalysisViewModel = hiltViewModel()
    val bands by viewModel.tyreBands.collectAsStateWithLifecycle()
    return bands
}

/** Washes the laps of each band across the full height, with laps mapped onto [axisLaps]. */
private fun DrawScope.drawLapBands(bands: List<LapBand>, axisLaps: Int, colors: com.f1tracker.ui.design.BoxColors) {
    val axis = axisLaps.coerceAtLeast(1).toFloat()
    bands.forEach { band ->
        val left = size.width * ((band.firstLap - 1) / axis).coerceIn(0f, 1f)
        val right = size.width * (band.lastLap / axis).coerceIn(0f, 1f)
        if (right <= left) return@forEach
        drawRect(
            color = band.kind.tint(colors).copy(alpha = band.kind.wash()),
            topLeft = Offset(left, 0f),
            size = Size((right - left).coerceAtLeast(1.5.dp.toPx()), size.height),
        )
    }
}

/** Band labels along the bottom of the axis line, centred on each band; colliding labels are left out. */
@OptIn(ExperimentalTextApi::class)
private fun DrawScope.drawBandLabels(
    bands: List<LapBand>,
    axisLaps: Int,
    colors: com.f1tracker.ui.design.BoxColors,
    measurer: TextMeasurer,
    style: androidx.compose.ui.text.TextStyle,
) {
    val axis = axisLaps.coerceAtLeast(1).toFloat()
    // Safety car, VSC and red flag labels win over yellow flags when they compete for space.
    val order = bands.sortedWith(compareByDescending<LapBand> { it.kind.ordinal }.thenBy { it.firstLap })
    val taken = ArrayList<ClosedFloatingPointRange<Float>>()
    order.forEach { band ->
        val layout = measurer.measure(text = band.kind.label, style = style.copy(color = band.kind.tint(colors)), maxLines = 1, softWrap = false)
        val centre = size.width * (((band.firstLap - 1) + band.lastLap) / 2f / axis)
        val width = layout.size.width.toFloat()
        val left = (centre - width / 2f).coerceIn(0f, (size.width - width).coerceAtLeast(0f))
        val span = (left - 3.dp.toPx())..(left + width + 3.dp.toPx())
        if (taken.any { it.start < span.endInclusive && span.start < it.endInclusive }) return@forEach
        taken += span
        drawText(textLayoutResult = layout, topLeft = Offset(left, size.height - layout.size.height - 2.dp.toPx()), alpha = 0.9f)
    }
}

private fun axisNote(strategy: StrategyUi): String = when {
    !strategy.raceLike -> "Laps per set"
    strategy.currentLap != null -> "Lap ${strategy.currentLap} of ${strategy.axisLaps}"
    else -> "${strategy.axisLaps} laps"
}

@Composable
private fun CompoundLegend(compounds: List<TyreCompound>) {
    val colors = BoxTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        compounds.filter { it != TyreCompound.Unknown }.forEach { compound ->
            LegendItem(label = compound.label) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(compound.color(colors)),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        LegendItem(label = "Used set") {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.text2.copy(alpha = UsedAlpha)),
            )
        }
    }
}

@Composable
private fun LegendItem(label: String, swatch: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        swatch()
        Text(label, style = BoxTheme.type.label, color = BoxTheme.colors.textSoft, maxLines = 1)
    }
}

/** Leading columns shared by the axis and the driver lines, so every bar starts at the same x. */
@Composable
private fun StrategyLine(
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit,
    bars: @Composable (Modifier) -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = RowStart, end = RowEnd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        leading()
        bars(Modifier.weight(1f))
    }
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun LapAxis(axisLaps: Int, raceLike: Boolean, bands: List<LapBand>) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val measurer = rememberTextMeasurer()
    val bandStyle = type.micro.copy(fontWeight = FontWeight.Bold)
    val axis = axisLaps.coerceAtLeast(1)
    val marks = remember(axis) { listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { it to (axis * it).roundToInt() }.distinctBy { it.second } }
    StrategyLine(
        modifier = Modifier
            .height(AxisHeight)
            .clearAndSetSemantics {},
        leading = {
            Text(
                text = if (raceLike) "Lap" else "Laps",
                style = type.micro,
                color = colors.text3,
                modifier = Modifier.width(PositionWidth + 8.dp + 3.dp + 8.dp + CodeWidth),
            )
        },
        bars = { barModifier ->
            Box(
                modifier = barModifier
                    .fillMaxHeight()
                    .drawBehind {
                        if (bands.isNotEmpty()) {
                            drawLapBands(bands, axisLaps, colors)
                            drawBandLabels(bands, axisLaps, colors, measurer, bandStyle)
                        }
                    },
            ) {
                AxisLabels(marks = marks)
            }
        },
    )
}

/** Lap labels placed at fractions of the bar width; the last label is right-aligned to the end. */
@Composable
private fun AxisLabels(marks: List<Pair<Float, Int>>, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val style = BoxTheme.type.timingSmall
    Layout(
        modifier = modifier,
        content = {
            marks.forEach { (_, lap) ->
                Text(
                    text = if (lap == 0) "1" else lap.toString(),
                    style = style,
                    color = colors.text3,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val width = constraints.maxWidth
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val fraction = marks[index].first
                val x = when (index) {
                    0 -> 0
                    placeables.lastIndex -> width - placeable.width
                    else -> (width * fraction - placeable.width / 2f).roundToInt()
                }
                placeable.place(x.coerceIn(0, (width - placeable.width).coerceAtLeast(0)), 0)
            }
        }
    }
}

@Composable
private fun StrategyRowItem(
    row: StrategyRow,
    axisLaps: Int,
    raceLike: Boolean,
    bands: List<LapBand>,
    onClick: (String) -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val description = remember(row) { strategyDescription(row) }
    StrategyLine(
        modifier = Modifier
            .height(RowHeight)
            .rowClickable(onClickLabel = "Open driver details") { onClick(row.racingNumber) }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick(label = "Open driver details") { onClick(row.racingNumber); true }
            }
            .alpha(if (row.dimmed) 0.4f else 1f),
        leading = {
            Text(
                text = row.position,
                style = type.code,
                color = colors.text3,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(PositionWidth),
            )
            TeamBar(color = row.teamColor.orTeamFallback(), height = StintHeight, width = 3.dp)
            Text(
                text = row.code,
                style = type.timingCode.copy(fontSize = 13.sp),
                color = colors.text,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(CodeWidth),
            )
        },
        bars = { barModifier ->
            // Bands run the full line height, so they read as one column through the whole card.
            Box(
                modifier = barModifier
                    .fillMaxHeight()
                    .drawBehind { if (bands.isNotEmpty()) drawLapBands(bands, axisLaps, colors) },
                contentAlignment = Alignment.CenterStart,
            ) {
                StintTrack(row = row, axisLaps = axisLaps, raceLike = raceLike, modifier = Modifier.fillMaxWidth())
            }
        },
    )
}

@Composable
private fun StintTrack(row: StrategyRow, axisLaps: Int, raceLike: Boolean, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val track = colors.track
    val grid = colors.divider
    BoxWithConstraints(
        modifier = modifier
            .height(StintHeight)
            .clip(StintShape)
            .drawBehind {
                if (raceLike) drawRect(track.copy(alpha = 0.6f))
                val stroke = 1.dp.toPx()
                for (quarter in 1..3) {
                    val x = size.width * quarter / 4f
                    drawRect(grid, topLeft = Offset(x - stroke / 2f, 0f), size = Size(stroke, size.height))
                }
            },
    ) {
        val axis = axisLaps.coerceAtLeast(1)
        val gaps = StintGap * (row.stints.size - 1).coerceAtLeast(0)
        val usable = (maxWidth - gaps).coerceAtLeast(0.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(StintGap)) {
            row.stints.forEach { stint ->
                val laps = if (stint.current) stint.laps.coerceAtLeast(1) else stint.laps
                val width = usable * (laps.toFloat() / axis).coerceIn(0f, 1f)
                if (width > 0.dp) StintSegment(stint = stint, width = width)
            }
        }
    }
}

@Composable
private fun StintSegment(stint: StintBar, width: Dp) {
    val colors = BoxTheme.colors
    val fill = stint.compound.color(colors)
    val label = when {
        width >= 38.dp -> "${stint.compound.letter} ${stint.laps}"
        width >= 14.dp -> stint.compound.letter
        else -> null
    }
    Box(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .clip(StintShape)
            .background(if (stint.isNew) fill else fill.copy(alpha = UsedAlpha)),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (label != null) {
            Text(
                text = label,
                style = BoxTheme.type.timingSmall.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold),
                color = colors.ground,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset(x = 6.dp),
            )
        }
    }
}

private fun strategyDescription(row: StrategyRow): String = buildString {
    append("Position ").append(row.position).append(", ").append(row.code).append(": ")
    append(
        row.stints.joinToString("; ") { stint ->
            buildString {
                append(stint.compound.label)
                if (!stint.isNew) append(" used")
                append(", ").append(stint.laps).append(if (stint.laps == 1) " lap" else " laps")
                if (stint.current) append(", current")
            }
        },
    )
}
