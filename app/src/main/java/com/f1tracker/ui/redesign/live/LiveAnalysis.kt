package com.f1tracker.ui.redesign.live

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.RankRow
import com.f1tracker.ui.design.components.RowFigure
import com.f1tracker.ui.design.components.ValueBar
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.rowClickable
import java.util.Locale
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.RowSeparator
import com.f1tracker.ui.design.paddock.CardTopFrame

/** Rows of the fastest lap list shown before "Show all". */
private const val FastestPreviewRows = 10
private val KeyHeight = 30.dp
private val RankWidth = 22.dp
private val CodeWidth = 40.dp

/** Inset of the hairlines between ranked rows, aligned with the start of the row title. */
private val RankDividerStart = 68.dp

/**
 * Analysis page of the Live screen: the race trace, lap times by tyre for one driver, fastest and
 * ideal laps with the best sectors, the speed trap ranking and the weather trend.
 *
 * Charts draw from [LiveAnalysisViewModel], which records lap history from the moment the app
 * receives the session; [onDriverClick] opens the driver sheet from the lap table and sector cells.
 */
@Composable
internal fun AnalysisPage(
    listState: LazyListState,
    contentPadding: PaddingValues,
    onDriverClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LiveAnalysisViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    // Racing numbers picked on the race trace, comma separated; empty means the default top five.
    var picked by rememberSaveable { mutableStateOf("") }
    var showAllLaps by rememberSaveable { mutableStateOf(false) }
    val selection = picked.split(',').filter { it.isNotEmpty() }.toSet()
    val highlight = selection.ifEmpty { ui.trace.defaultHighlight }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        if (!ui.hasSession) {
            item(key = "analysis-empty", contentType = "notice") {
                NoticeCard(
                    title = "No analysis yet",
                    message = "Analysis starts when the session data arrives.",
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            return@LazyColumn
        }
        var first = true
        fun isFirst(): Boolean = first.also { first = false }

        if (ui.raceLike) {
            traceSection(
                ui = ui,
                first = isFirst(),
                selection = selection,
                highlight = highlight,
                onToggle = { number ->
                    val next = when {
                        selection.isEmpty() -> setOf(number)
                        number in selection -> selection - number
                        else -> selection + number
                    }
                    picked = next.joinToString(",")
                },
                onReset = { picked = "" },
            )
        }
        paceSection(ui = ui, first = isFirst(), onSelect = viewModel::selectPaceDriver)
        fastestSection(
            ui = ui,
            first = isFirst(),
            showAll = showAllLaps,
            onToggleAll = { showAllLaps = !showAllLaps },
            onDriverClick = onDriverClick,
        )
        if (ui.speedTrap.isNotEmpty()) speedSection(ui = ui, first = isFirst(), onDriverClick = onDriverClick)
        weatherSection(ui = ui, first = isFirst())
    }
}

// Race trace.

private fun LazyListScope.traceSection(
    ui: AnalysisUi,
    first: Boolean,
    selection: Set<String>,
    highlight: Set<String>,
    onToggle: (String) -> Unit,
    onReset: () -> Unit,
) {
    sectionHead(key = "trace", title = "Race trace", fact = recordedFact(ui) ?: lapFact(ui), first = first)
    val trace = ui.trace
    item(key = "trace-card", contentType = "chart-card") {
        ChartCard(note = "Gap to the leader after each lap. A line moving down is losing time to the leader.") {
            if (!trace.drawable) {
                val laps = trace.lapSpan
                CardNote(
                    text = when {
                        laps == 0 && (ui.currentLap ?: 0) <= 1 -> "The race trace starts after lap 1."
                        laps == 0 -> "The trace draws once $MIN_CHART_LAPS laps are recorded. The first one ends shortly."
                        else -> "The trace draws once $MIN_CHART_LAPS laps are recorded; ${plural(laps, "lap")} so far."
                    },
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                )
            } else {
                val withLines = trace.series.map { it.driver }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 6.dp),
                ) {
                    item(key = "top") {
                        DriverKey(
                            label = "Top 5",
                            selected = selection.isEmpty(),
                            onClick = onReset,
                            description = "Highlight the top five",
                        )
                    }
                    items(withLines, key = { it.racingNumber }) { driver ->
                        DriverKey(
                            label = driver.code,
                            selected = driver.racingNumber in highlight,
                            onClick = { onToggle(driver.racingNumber) },
                            description = "Highlight " + driver.code,
                            swatch = { dim -> LineSwatch(color = driver.color, dashed = driver.dashed, dim = dim) },
                        )
                    }
                }
                RaceTraceChart(
                    trace = trace,
                    bands = ui.bands,
                    highlight = highlight,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

private fun lapFact(ui: AnalysisUi): String? {
    val lap = ui.currentLap ?: return if (ui.carsRunning > 0) "${ui.carsRunning} cars" else null
    return "Lap $lap · ${ui.carsRunning} cars"
}

/**
 * "Recorded since lap N" when the app joined the race after its first laps. Both lap sections
 * carry it in the same place, the header, so the reader knows why early laps are missing.
 */
private fun recordedFact(ui: AnalysisUi): String? =
    ui.recordedFromLap?.takeIf { ui.raceLike && it > 2 }?.let { "Recorded since lap $it" }

// Lap times by tyre.

private fun LazyListScope.paceSection(ui: AnalysisUi, first: Boolean, onSelect: (String) -> Unit) {
    val pace = ui.pace
    sectionHead(key = "pace", title = "Lap times by tyre", fact = recordedFact(ui) ?: paceFact(pace), first = first)
    item(key = "pace-card", contentType = "chart-card") {
        ChartCard(
            note = "Each dot is one lap, faster laps higher. Each line is one set of tyres; the steeper it falls, the faster the tyre is wearing.",
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(bottom = 6.dp),
            ) {
                items(ui.drivers, key = { it.racingNumber }) { driver ->
                    DriverKey(
                        label = driver.code,
                        selected = driver.racingNumber == pace.driver?.racingNumber,
                        onClick = { onSelect(driver.racingNumber) },
                        description = "Show lap times of " + driver.code,
                        swatch = { dim ->
                            TeamBar(
                                color = driver.color.takeOrElse { BoxTheme.colors.text3 }.copy(alpha = if (dim) 0.35f else 1f),
                                height = 12.dp,
                                width = 3.dp,
                            )
                        },
                    )
                }
            }
            if (pace.laps.size < MIN_CHART_LAPS) {
                val code = pace.driver?.code
                val recorded = pace.laps.size
                CardNote(
                    text = buildString {
                        append(if (code != null) "$code's lap times appear here as laps complete" else "Lap times appear here as laps complete")
                        append(if (recorded == 0) "." else "; ${plural(recorded, "lap")} recorded so far.")
                    },
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                )
            } else {
                StintPaceChart(
                    pace = pace,
                    bands = ui.bands,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

private fun paceFact(pace: PaceUi): String? {
    if (pace.laps.size < MIN_CHART_LAPS) return null
    return plural(pace.stints.size, "stint") + " · " + plural(pace.laps.size, "lap")
}

// Fastest and ideal laps.

/** Lines of the fastest lap list: one per driver, then the show-all toggle. */
private sealed interface FastestEntry {
    data class Lap(val row: FastestRow) : FastestEntry
    data object Toggle : FastestEntry
}

private fun LazyListScope.fastestSection(
    ui: AnalysisUi,
    first: Boolean,
    showAll: Boolean,
    onToggleAll: () -> Unit,
    onDriverClick: (String) -> Unit,
) {
    sectionHead(key = "fastest", title = "Fastest laps", fact = ui.sessionIdeal?.let { "Ideal $it" }, first = first)
    val note = "Each driver's best lap, and the ideal lap their best three sectors would add up to."
    if (ui.fastest.isEmpty()) {
        item(key = "fastest-empty", contentType = "chart-card") {
            ChartCard(note = note) {
                CardNote("Best laps appear once drivers complete a timed lap.", Modifier.padding(bottom = 4.dp))
            }
        }
        return
    }
    item(key = "fastest-top", contentType = "card-top") {
        CardTopFrame(divider = true) {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                CardNote(note)
                if (ui.sectorBests.size == 3) {
                    SectorStrip(
                        sectors = ui.sectorBests,
                        onDriverClick = onDriverClick,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                } else {
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
    }
    val shown = if (showAll) ui.fastest else ui.fastest.take(FastestPreviewRows)
    val entries = shown.map(FastestEntry::Lap) + if (ui.fastest.size > FastestPreviewRows) listOf(FastestEntry.Toggle) else emptyList()
    cardRows(
        items = entries,
        key = { entry ->
            when (entry) {
                is FastestEntry.Lap -> "fastest-" + entry.row.driver.racingNumber
                FastestEntry.Toggle -> "fastest-toggle"
            }
        },
        contentType = "fastest-row",
        continues = true,
        separator = RowSeparator.Hairline,
        animatePlacement = true,
    ) { entry ->
        when (entry) {
            is FastestEntry.Lap -> FastestLapRow(entry.row, onDriverClick)
            FastestEntry.Toggle -> ShowAllRow(
                label = if (showAll) "Show fewer" else "Show all ${ui.fastest.size}",
                onClick = onToggleAll,
            )
        }
    }
}

/** One driver's best lap as a ranked row: the lap time on the right, the ideal lap beneath the code. */
@Composable
private fun FastestLapRow(row: FastestRow, onDriverClick: (String) -> Unit) {
    val colors = BoxTheme.colors
    val subtitle = row.ideal?.let { ideal ->
        val toFind = row.toIdeal
        if (toFind == null || toFind == "0.000") "Ideal $ideal · matches the best lap" else "Ideal $ideal · $toFind to find"
    }
    RankRow(
        title = row.driver.code,
        position = row.rank.toString(),
        accent = row.driver.color.orTeamFallback(),
        subtitle = subtitle,
        trailing = {
            RowFigure(
                value = row.bestLap,
                caption = row.bestLapNumber?.let { "Lap $it" },
                color = if (row.overallBest) colors.purple else colors.text,
            )
        },
        onClick = { onDriverClick(row.driver.racingNumber) },
        onClickLabel = "Open driver details",
    )
}

@Composable
private fun ShowAllRow(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .rowClickable(onClickLabel = label, onClick = onClick)
            .padding(start = RankDividerStart),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text = label, style = BoxTheme.type.action, color = BoxTheme.colors.text2)
    }
}

/** The three overall best sectors side by side, in purple, with their holders. */
@Composable
private fun SectorStrip(sectors: List<SectorBest>, onDriverClick: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(modifier = modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(78.dp)) {
            sectors.forEachIndexed { index, best ->
                if (index > 0) CellDivider()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .rowClickable(onClickLabel = "Open driver details") { onDriverClick(best.driver.racingNumber) }
                        .clearAndSetSemantics {
                            contentDescription = "Sector ${best.sector} best, ${best.time}, ${best.driver.code}"
                            role = Role.Button
                        }
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                ) {
                    Text("Sector ${best.sector}", style = type.micro, color = colors.text2, maxLines = 1)
                    Text(best.time, style = type.timing.copy(fontSize = 16.sp, lineHeight = 19.sp), color = colors.purple, maxLines = 1, softWrap = false)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        TeamBar(color = best.driver.color.orTeamFallback(), height = 10.dp, width = 3.dp)
                        Text(best.driver.code, style = type.codeSmall, color = colors.text2, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

// Speed trap.

private fun LazyListScope.speedSection(ui: AnalysisUi, first: Boolean, onDriverClick: (String) -> Unit) {
    sectionHead(key = "speed", title = "Speed trap", fact = "Top ${ui.speedTrap.size}", first = first)
    item(key = "speed-top", contentType = "card-top") {
        CardTopFrame(divider = false) {
            CardNote(
                text = "The highest speed each driver has reached through the speed trap.",
                modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
            )
        }
    }
    val fastest = ui.speedTrap.maxOf { it.value }
    val slowest = ui.speedTrap.minOf { it.value }
    cardRows(
        items = ui.speedTrap,
        key = { "speed-" + it.driver.racingNumber },
        contentType = "speed-row",
        continues = true,
        separator = RowSeparator.Hairline,
        animatePlacement = true,
    ) { row ->
        // Bars span the fifth to the first speed, so small differences stay visible.
        val fraction = if (fastest > slowest) 0.2f + 0.8f * ((row.value - slowest) / (fastest - slowest)).toFloat() else 1f
        SpeedBarRow(row = row, fraction = fraction, onDriverClick = onDriverClick)
    }
}

/** A speed trap reading: rank, team bar and code, a bar against the fastest, and the speed. */
@Composable
private fun SpeedBarRow(row: SpeedRow, fraction: Float, onDriverClick: (String) -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .rowClickable(onClickLabel = "Open driver details") { onDriverClick(row.driver.racingNumber) }
            .clearAndSetSemantics {
                contentDescription = "${row.rank}, ${row.driver.code}, ${row.kmh} kilometres per hour"
                role = Role.Button
            }
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = row.rank.toString(),
            style = type.code,
            color = colors.text3,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(RankWidth),
        )
        TeamBar(color = row.driver.color.orTeamFallback(), height = 18.dp, width = 3.dp)
        Text(
            text = row.driver.code,
            style = type.timingCode.copy(fontSize = 13.sp),
            color = colors.text,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(CodeWidth),
        )
        ValueBar(
            fraction = fraction,
            color = row.driver.color.orTeamFallback(),
            modifier = Modifier.weight(1f),
            height = 6.dp,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = row.kmh,
                style = type.timing,
                color = if (row.rank == 1) colors.purple else colors.text,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = " km/h",
                style = type.micro,
                color = colors.text3,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(bottom = 1.dp),
            )
        }
    }
}

// Weather.

private fun LazyListScope.weatherSection(ui: AnalysisUi, first: Boolean) {
    sectionHead(key = "weather", title = "Weather", fact = weatherFact(ui), first = first)
    item(key = "weather-card", contentType = "chart-card") {
        ChartCard(note = "Track and air temperature through the session, with humidity below.") {
            if (ui.weather.samples.size < 2) {
                CardNote("The weather trend draws once two readings have arrived, one a minute.", Modifier.padding(bottom = 4.dp))
            } else {
                WeatherChart(weather = ui.weather, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
    }
}

private fun weatherFact(ui: AnalysisUi): String? {
    val condition = if (ui.raining) "Raining" else "Dry"
    val wind = ui.windMs ?: return condition
    return condition + " · wind " + String.format(Locale.ROOT, "%.1f", wind) + " m/s"
}

/** A section header with its live fact. */
private fun LazyListScope.sectionHead(key: String, title: String, fact: String?, first: Boolean) {
    item(key = "$key-header", contentType = "header") {
        CardSectionHeader(title = title, action = fact, first = first)
    }
}

/** A chart's card: one plain line on how to read it, then the keys and the chart. */
@Composable
private fun ChartCard(note: String, content: @Composable () -> Unit) {
    LiveCard {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp)) {
            CardNote(note, Modifier.padding(bottom = 12.dp))
            content()
        }
    }
}

private fun plural(count: Int, noun: String): String = if (count == 1) "1 $noun" else "$count ${noun}s"

// Shared pieces.

/**
 * A compact key for a driver (or the "Top 5" reset): a swatch and a label. Selected keys sit on a
 * tile; others fade back, mirroring the dimmed lines on the chart.
 */
@Composable
private fun DriverKey(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    description: String,
    swatch: (@Composable (dim: Boolean) -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val container by animateColorAsState(if (selected) colors.raised else colors.raised.copy(alpha = 0f), BoxMotion.fade(), label = "keyContainer")
    val content by animateColorAsState(if (selected) colors.text else colors.text3, BoxMotion.fade(), label = "keyContent")
    Row(
        modifier = Modifier
            .heightIn(min = KeyHeight)
            .selectable(selected = selected, role = Role.Checkbox, onClick = onClick)
            .clip(BoxShapes.pill)
            .drawBehind { drawRect(container) }
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Checkbox
                this.selected = selected
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        swatch?.invoke(!selected)
        Text(
            text = label,
            style = if (swatch != null) BoxTheme.type.timingCode.copy(fontSize = 13.sp) else BoxTheme.type.label.copy(fontSize = 13.sp, fontFeatureSettings = "tnum"),
            color = content,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** A short sample of a driver's trace line: team colour, dashed for the team's second car. */
@Composable
private fun LineSwatch(color: Color, dashed: Boolean, dim: Boolean) {
    val tint = color.takeOrElse { BoxTheme.colors.text3 }
    Canvas(
        Modifier
            .size(width = 14.dp, height = 8.dp)
            .alpha(if (dim) 0.35f else 1f),
    ) {
        val y = size.height / 2f
        drawLine(
            color = tint,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 2.5.dp.toPx(),
            cap = if (dashed) StrokeCap.Butt else StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.5.dp.toPx())) else null,
        )
    }
}

/** Vertical hairline between the cells of a strip. */
@Composable
private fun CellDivider() {
    Box(
        Modifier
            .padding(vertical = 14.dp)
            .width(1.dp)
            .fillMaxHeight()
            .background(BoxTheme.colors.divider),
    )
}
