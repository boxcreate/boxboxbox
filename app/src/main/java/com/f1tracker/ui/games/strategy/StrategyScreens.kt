package com.f1tracker.ui.games.strategy

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.RankingRow
import com.f1tracker.ui.design.paddock.RankingRowSkeleton
import com.f1tracker.ui.design.paddock.RowSize
import com.f1tracker.ui.design.paddock.RowsCard
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.cardDisplayFigure
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.design.paddock.rowSubtitle
import com.f1tracker.ui.design.paddock.tap
import com.f1tracker.ui.games.GamePlayer
import com.f1tracker.ui.games.LeaderboardEntry
import com.f1tracker.ui.games.LeaderboardState
import com.f1tracker.ui.redesign.round.AutoShrinkText
import com.f1tracker.ui.redesign.round.displayRaceTitle
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * The screens around the race: the briefing (today's race, the forecast, the starting tyre and the
 * board), the result, and today's leaderboard.
 */

/** Height of the race image at the top of the briefing and result cards. */
private val RaceArtHeight = 112.dp

/** Space between cards. */
private val CardGap = 12.dp

// ---------------------------------------------------------------------------------------------
// Briefing

@Composable
internal fun BriefingScreen(
    setup: RaceSetup,
    start: Compound,
    onStartTyre: (Compound) -> Unit,
    board: LeaderboardState,
    player: GamePlayer.Profile,
    onStart: () -> Unit,
    onClose: () -> Unit,
    onLeaderboard: () -> Unit,
    onShowGuide: () -> Unit,
) {
    val colors = BoxTheme.colors
    Column(Modifier.fillMaxSize()) {
        StrategyTopBar(title = "Strategy", onClose = onClose) {
            BarButton(icon = BoxIcons.Trophy, label = "Today's leaderboard", onClick = onLeaderboard)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            val inset = Modifier.padding(horizontal = Gutter)
            Spacer(Modifier.height(4.dp))
            RaceCardBlock(setup, inset)
            Spacer(Modifier.height(CardGap))
            ForecastCard(setup, inset)
            CardSectionHeader(title = "Starting tyre", first = true)
            StartTyres(setup = setup, selected = start, onSelect = onStartTyre, modifier = inset)
            CardSectionHeader(title = "How to play", action = "Show me in the race", onAction = onShowGuide, first = true)
            HowToPlay(inset)
            CardSectionHeader(title = "Today's board", action = "Leaderboard", onAction = onLeaderboard, first = true)
            BoardSummary(board = board, player = player, onClick = onLeaderboard, modifier = inset)
            Spacer(Modifier.height(20.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .background(colors.ground)
                .padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 12.dp),
        ) {
            CardButton(text = "Start the race", onClick = onStart, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun RaceCardBlock(setup: RaceSetup, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val circuit = setup.circuit
    val date = setup.day?.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))
    PhotoCard(modifier = modifier, photoHeight = RaceArtHeight, photo = { RaceArt(circuit) }) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 16.dp)) {
            Text(
                text = if (date != null) "Today's race · $date" else "Today's race",
                style = type.label,
                color = colors.textSoft,
                maxLines = 1,
            )
            Spacer(Modifier.height(8.dp))
            AutoShrinkText(
                text = displayRaceTitle(circuit.grandPrix),
                style = cardDisplayTitle(),
                color = colors.text,
                minFontSize = 15.sp,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(text = "${circuit.track}, ${circuit.country}", style = type.label, color = colors.textSoft, maxLines = 1)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Stat("P${setup.playerSlot}", "Grid slot", Modifier.weight(1f))
                Stat("${setup.laps}", "Laps", Modifier.weight(1f))
                Stat("%.0f s".format(circuit.pitLoss), "Pit stop loss", Modifier.weight(1.2f))
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.clearAndSetSemantics { contentDescription = "$label $value" }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(value, style = BoxTheme.type.figureSmall, color = BoxTheme.colors.text, maxLines = 1)
        Text(label, style = BoxTheme.type.caption, color = BoxTheme.colors.text2, maxLines = 1)
    }
}

@Composable
private fun ForecastCard(setup: RaceSetup, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val weather = setup.weather
    val rain = weather.forecastLap
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
    ) {
        ConditionLine(
            icon = if (rain != null) BoxIcons.Rain else if (weather.rainRisk >= 20) BoxIcons.Cloud else BoxIcons.Sun,
            tint = if (rain != null) colors.tyreWet else colors.text2,
            title = when {
                rain != null -> "Rain likely from lap $rain"
                weather.rainRisk >= 20 -> "Dry, small chance of rain"
                else -> "Dry all race"
            },
            detail = "Forecast · rain risk ${weather.rainRisk} %",
        )
        Spacer(Modifier.height(10.dp))
        ConditionLine(
            icon = BoxIcons.Flag,
            tint = colors.yellow,
            title = "Safety car chance ${setup.safetyCarChance} %",
            detail = "A stop under it costs about half",
        )
        if (rain != null) {
            Spacer(Modifier.height(12.dp))
            ForecastStrip(setup)
        }
    }
}

@Composable
private fun ConditionLine(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, detail: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(BoxTheme.colors.tile),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = BoxTheme.type.cardTitle, color = BoxTheme.colors.text, maxLines = 1)
            Text(detail, style = BoxTheme.type.label, color = BoxTheme.colors.text2, maxLines = 1)
        }
    }
}

/** The race's laps as a strip, with the laps the forecast gives to rain tinted. */
@Composable
private fun ForecastStrip(setup: RaceSetup) {
    val colors = BoxTheme.colors
    val rain = setup.weather.forecastLap
    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clearAndSetSemantics { },
        ) {
            val n = setup.laps
            val gap = 2.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            val r = CornerRadius(2.dp.toPx())
            for (i in 0 until n) {
                val lap = i + 1
                val likely = rain != null && lap in (rain - 1)..(rain + 3)
                val color = if (likely) colors.tyreWet.copy(alpha = if (lap >= rain!!) 0.9f else 0.45f) else colors.track
                drawRoundRect(color, Offset(i * (w + gap), 0f), Size(w, size.height), r)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row {
            Text("Lap 1", style = BoxTheme.type.micro, color = colors.text3, modifier = Modifier.weight(1f))
            Text("Lap ${setup.laps}", style = BoxTheme.type.micro, color = colors.text3)
        }
    }
}

@Composable
private fun StartTyres(setup: RaceSetup, selected: Compound, onSelect: (Compound) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Compound.Slicks.forEach { compound ->
            val note = when (compound) {
                Compound.Soft -> "Fastest"
                Compound.Medium -> "Balanced"
                else -> "Lasts longest"
            }
            StartTyreTile(
                compound = compound,
                note = note,
                life = setup.tyreLife(compound).toInt(),
                selected = compound == selected,
                onClick = { onSelect(compound) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StartTyreTile(compound: Compound, note: String, life: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(
        modifier = modifier
            .clip(CardShape)
            .background(colors.card)
            .then(if (selected) Modifier.border(2.dp, colors.pink, CardShape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = 10.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
    ) {
        // The mark sits above the name so the name has the tile's full width on narrow phones.
        TyreMark(compound, size = 24.dp)
        Spacer(Modifier.height(8.dp))
        Text(compound.label, style = type.cardTitle.copy(fontSize = 15.sp), color = colors.text, maxLines = 1, softWrap = false)
        Spacer(Modifier.height(4.dp))
        Text(note, style = type.caption, color = colors.text2, maxLines = 1)
        Text("About ${laps(life)}", style = type.labelStrong, color = colors.textSoft, maxLines = 1)
    }
}

@Composable
private fun HowToPlay(modifier: Modifier = Modifier) {
    val lines = HowToPlay
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card)
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        lines.forEachIndexed { index, line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${index + 1}",
                    style = BoxTheme.type.figureCompact.copy(fontSize = 16.sp),
                    color = BoxTheme.colors.text3,
                    modifier = Modifier.width(24.dp),
                )
                Text(line, style = BoxTheme.type.body, color = BoxTheme.colors.textSoft)
            }
        }
    }
}

@Composable
private fun BoardSummary(board: LeaderboardState, player: GamePlayer.Profile, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .tap("Open today's leaderboard", onClick)
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 16.dp),
    ) {
        when (board) {
            is LeaderboardState.Loading -> {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBar(60.dp, 12.dp)
                    SkeletonBar(110.dp, 18.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBar(60.dp, 12.dp)
                    SkeletonBar(110.dp, 18.dp)
                }
            }
            is LeaderboardState.Failed -> Text("Today's board is unavailable right now.", style = type.body, color = colors.textSoft)
            is LeaderboardState.Ready -> {
                val mine = board.entries.indexOfFirst { it.uid == player.uid }
                val leader = board.entries.firstOrNull()
                BoardFigure(
                    label = "Your best today",
                    value = if (mine >= 0) raceTime(board.entries[mine].score) else "No race yet",
                    detail = if (mine >= 0) "${ordinal(mine + 1)} of ${board.entries.size}" + finishOf(board.entries[mine]) else "Race to set a time",
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                BoardFigure(
                    label = "Today's leader",
                    value = leader?.let { raceTime(it.score) } ?: "Nobody yet",
                    detail = leader?.name ?: "Be the first",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun finishOf(entry: LeaderboardEntry): String = entry.extras["position"]?.let { ", finished P$it" } ?: ""

@Composable
private fun BoardFigure(label: String, value: String, detail: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = BoxTheme.type.caption, color = BoxTheme.colors.text2, maxLines = 1)
        Text(value, style = BoxTheme.type.figureCompact.copy(fontSize = 17.sp, lineHeight = 21.sp), color = BoxTheme.colors.text, maxLines = 1)
        Text(detail, style = BoxTheme.type.caption, color = BoxTheme.colors.textSoft, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Result

/** Where the player's result stands with today's board. */
internal sealed interface SubmitState {
    object Saving : SubmitState
    data class Saved(val newBest: Boolean) : SubmitState
    object NeedsName : SubmitState
    object Failed : SubmitState
}

@Composable
internal fun ResultScreen(
    result: RaceResult,
    submit: SubmitState,
    board: LeaderboardState,
    player: GamePlayer.Profile,
    onAddName: () -> Unit,
    onAgain: () -> Unit,
    onLeaderboard: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = BoxTheme.colors
    Column(Modifier.fillMaxSize()) {
        StrategyTopBar(title = "Result", onClose = onClose) {
            BarButton(icon = BoxIcons.Trophy, label = "Today's leaderboard", onClick = onLeaderboard)
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            item(key = "hero") { ResultHero(result, Modifier.padding(horizontal = Gutter, vertical = 4.dp)) }
            item(key = "strategy-header") { CardSectionHeader(title = "Your strategy", first = true) }
            item(key = "strategy") { StrategyCard(result, Modifier.padding(horizontal = Gutter)) }
            item(key = "board-header") {
                CardSectionHeader(title = "Today's board", action = "Leaderboard", onAction = onLeaderboard, first = true)
            }
            item(key = "board") { ResultBoard(result, submit, board, player, onAddName, Modifier.padding(horizontal = Gutter)) }
            item(key = "class-header") { CardSectionHeader(title = "Classification", first = true) }
            item(key = "class") { Classification(result) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.ground)
                .padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CardButton(text = "Leaderboard", onClick = onLeaderboard, primary = false, modifier = Modifier.weight(1f))
            CardButton(text = "Go again", onClick = onAgain, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ResultHero(result: RaceResult, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val me = result.player
    val startSlot = result.setup.playerSlot
    val moved = startSlot - me.position
    val headline = when (me.position) {
        1 -> "Race winner"
        2, 3 -> "On the podium"
        in 4..10 -> "In the points"
        else -> "Out of the points"
    }
    // The position counts from the grid slot to the finish.
    val shown = remember { androidx.compose.animation.core.Animatable(startSlot.toFloat()) }
    LaunchedEffect(me.position) {
        delay(350)
        shown.animateTo(me.position.toFloat(), tween(durationMillis = 300 + 120 * kotlin.math.abs(moved), easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    PhotoCard(modifier = modifier, photoHeight = 112.dp, photo = { RaceArt(result.setup.circuit) }) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp)) {
            Text(result.setup.circuit.grandPrix, style = type.label, color = colors.textSoft, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "P${shown.value.roundToInt()}",
                    style = type.displayLarge.copy(fontSize = 60.sp, lineHeight = 62.sp),
                    color = colors.text,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = "Finished P${me.position}, from P$startSlot" },
                )
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(headline.uppercase(), style = type.code.copy(fontSize = 13.sp, lineHeight = 16.sp), color = colors.text, maxLines = 1)
                    GainPill(moved = moved, from = startSlot)
                    Text(
                        text = if (me.points == 1) "1 point" else "${me.points} points",
                        style = type.labelStrong,
                        color = colors.textSoft,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                Stat(raceTime(result.scoreMillis), "Race time", Modifier.weight(1.3f))
                Stat(
                    if (me.position == 1) {
                        "%.3f s".format(result.classification.getOrNull(1)?.let { it.time - me.time } ?: 0.0)
                    } else {
                        gap(result.gapToWinner)
                    },
                    if (me.position == 1) "Ahead of P2" else "To the winner",
                    Modifier.weight(1f),
                )
            }
        }
    }
}

/** Places gained or lost from the grid, as a filled pill: green up, red down. */
@Composable
private fun GainPill(moved: Int, from: Int) {
    val colors = BoxTheme.colors
    val (text, container, content) = when {
        moved > 0 -> Triple("Up $moved from P$from", colors.green, Color.Black)
        moved < 0 -> Triple("Down ${-moved} from P$from", colors.lost, Color.Black)
        else -> Triple("Held P$from", colors.raised, colors.text)
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(container)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, style = BoxTheme.type.labelStrong, color = content, maxLines = 1)
    }
}

@Composable
private fun StrategyCard(result: RaceResult, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val me = result.player
    val setup = result.setup
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
    ) {
        Text(
            text = when (me.stops) {
                0 -> "No stops"
                1 -> "One stop"
                2 -> "Two stops"
                else -> "${me.stops} stops"
            },
            style = type.cardTitle,
            color = colors.text,
        )
        Text(
            me.stints.joinToString(" · ") { "${it.compound.label}, laps ${it.fromLap}–${it.toLap}" },
            style = type.label,
            color = colors.text2,
        )
        Spacer(Modifier.height(14.dp))
        // The race as one bar: each stint in its compound's colour, rain and safety cars above.
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clearAndSetSemantics { },
        ) {
            val n = setup.laps
            val lapW = size.width / n
            val mark = 4.dp.toPx()
            val barTop = mark * 2 + 6.dp.toPx()
            val round = CornerRadius(mark / 2f)
            // Runs of wet laps on the top line, safety car laps on the second.
            fun runs(test: (Int) -> Boolean, y: Float, color: Color) {
                var lap = 1
                while (lap <= n) {
                    if (!test(lap)) {
                        lap++
                        continue
                    }
                    val from = lap
                    while (lap <= n && test(lap)) lap++
                    drawRoundRect(color, Offset((from - 1) * lapW, y), Size((lap - from) * lapW - 2.dp.toPx(), mark), round)
                }
            }
            runs({ setup.weather.wet(it) >= StrategyRace.Crossover }, 0f, colors.tyreWet)
            runs({ setup.safetyCarOn(it) != null }, mark + 2.dp.toPx(), colors.yellow)
            val gap = 2.dp.toPx()
            me.stints.forEach { stint ->
                val x = (stint.fromLap - 1) * lapW
                val w = stint.laps * lapW - if (stint.toLap < n) gap else 0f
                drawRoundRect(stint.compound.color(colors), Offset(x, barTop), Size(w, size.height - barTop), CornerRadius(4.dp.toPx()))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row {
            Text("Lap 1", style = type.micro, color = colors.text3, modifier = Modifier.weight(1f))
            Text("Lap ${setup.laps}", style = type.micro, color = colors.text3)
        }
        val legend = buildList {
            if ((1..setup.laps).any { setup.weather.wet(it) >= StrategyRace.Crossover }) add("Blue: wet track")
            if (setup.safetyCars.isNotEmpty()) add("Yellow: safety car")
        }
        if (legend.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(legend.joinToString(" · "), style = type.caption, color = colors.text2)
        }
        if (me.penalty > 0) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.lost)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text("+%.0f s".format(me.penalty), style = type.labelStrong, color = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                Text("Penalty: only one dry compound used.", style = type.label, color = colors.textSoft)
            }
        }
    }
}

@Composable
private fun ResultBoard(
    result: RaceResult,
    submit: SubmitState,
    board: LeaderboardState,
    player: GamePlayer.Profile,
    onAddName: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = 18.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
    ) {
        val entries = (board as? LeaderboardState.Ready)?.entries
        val rank = entries?.indexOfFirst { it.uid == player.uid }?.takeIf { it >= 0 }?.plus(1)
        val best = entries?.firstOrNull { it.uid == player.uid }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val title = when (submit) {
                    SubmitState.Saving -> "Saving your time"
                    is SubmitState.Saved -> if (submit.newBest) "New best today" else "Your best today stands"
                    SubmitState.NeedsName -> "Not on the board yet"
                    SubmitState.Failed -> "Could not save your time"
                }
                Text(title, style = type.cardTitle, color = colors.text, maxLines = 1)
                val detail = when {
                    submit == SubmitState.NeedsName -> "Add your name to join today's board."
                    submit == SubmitState.Failed -> "Check your connection and race again."
                    best != null && submit is SubmitState.Saved && !submit.newBest -> "Best ${raceTime(best.score)}, this race ${raceTime(result.scoreMillis)}"
                    entries != null -> "${entries.size} ${if (entries.size == 1) "player" else "players"} today"
                    else -> "Loading today's board"
                }
                Text(detail, style = type.label, color = colors.text2, maxLines = 2)
            }
            Spacer(Modifier.width(12.dp))
            if (submit == SubmitState.NeedsName) {
                CardButton(text = "Add name", onClick = onAddName, modifier = Modifier.width(120.dp))
            } else if (rank != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(ordinal(rank), style = cardDisplayFigure(), color = colors.text, maxLines = 1)
                    Text("of ${entries.size}", style = type.label, color = colors.text2, maxLines = 1)
                }
            }
        }
    }
}

/** Height of a row of the classification. */
private val ClassRowHeight = 36.dp

@Composable
private fun Classification(result: RaceResult) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val winner = result.winner
    val density = LocalDensity.current
    val rowPx = with(density) { ClassRowHeight.toPx() }
    // The cars line up in grid order, then race to where they finished.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(500)
        settled = true
    }
    RowsCard(gap = 0.dp) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .height(ClassRowHeight * result.classification.size),
        ) {
            result.classification.forEach { car ->
                val me = car.entrant.isPlayer
                val y by animateFloatAsState(
                    targetValue = ((if (settled) car.position else car.entrant.slot) - 1) * rowPx,
                    animationSpec = tween(durationMillis = 900, delayMillis = if (me) 150 else 0, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    label = "classRow",
                )
                Row(
                    Modifier
                        .zIndex(if (me) 1f else 0f)
                        .offset { IntOffset(0, y.roundToInt()) }
                        .fillMaxWidth()
                        .height(ClassRowHeight)
                        .padding(horizontal = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (me) colors.pink.copy(alpha = 0.24f) else colors.card)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${car.position}",
                        style = type.timingPosition,
                        color = if (me) colors.text else colors.text2,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(26.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .size(width = 3.dp, height = 16.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(Color(car.entrant.color)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (me) "Your car" else car.entrant.name,
                        style = type.rowTitle.copy(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = if (me) FontWeight.Bold else FontWeight.SemiBold),
                        color = colors.text,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    val change = car.entrant.slot - car.position
                    if (change != 0) {
                        Text(
                            text = (if (change > 0) "+" else "") + change,
                            style = type.timingSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold),
                            color = if (change > 0) colors.green else colors.lost,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(28.dp),
                        )
                    } else {
                        Spacer(Modifier.width(28.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (car.position == 1) raceTime(car.time) else gap(car.time - winner.time, 1),
                        style = type.timing.copy(fontSize = 13.sp),
                        color = if (car.position == 1) colors.text else colors.text2,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.width(70.dp),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Leaderboard

/** How many entries the leaderboard lists before the player's own row. */
private const val TopShown = 50

@Composable
internal fun LeaderboardScreen(
    setup: RaceSetup,
    board: LeaderboardState,
    player: GamePlayer.Profile,
    onChangeName: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val date = setup.day?.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH))
    Column(Modifier.fillMaxSize()) {
        StrategyTopBar(title = "Today's board", onClose = onBack, closeLabel = "Back", back = true)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "intro") {
                Row(
                    Modifier
                        .padding(horizontal = Gutter)
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(colors.card)
                        .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(setup.circuit.grandPrix, style = type.cardTitle, color = colors.text, maxLines = 1)
                        Text(
                            text = listOfNotNull(date, if (player.hasName) "Playing as ${player.name}" else "No name yet").joinToString(" · "),
                            style = type.label,
                            color = colors.text2,
                            maxLines = 1,
                        )
                    }
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clip(ButtonShape)
                            .tap(if (player.hasName) "Change name" else "Add name", onChangeName)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (player.hasName) "Change name" else "Add name", style = type.action, color = colors.text2)
                    }
                }
            }
            item(key = "header") {
                CardSectionHeader(title = "Fastest race times", action = "Lower is better", first = true)
            }
            when (board) {
                is LeaderboardState.Loading -> item(key = "loading") {
                    RowsCard {
                        repeat(6) { RankingRowSkeleton(size = RowSize.Regular, photo = false) }
                    }
                }
                is LeaderboardState.Failed -> item(key = "failed") {
                    NoticeCard(title = "Board unavailable", message = "Today's board could not be loaded. Check your connection.")
                }
                is LeaderboardState.Ready -> {
                    val entries = board.entries
                    if (entries.isEmpty()) {
                        item(key = "empty") {
                            NoticeCard(title = "Nobody yet", message = "Finish today's race to set the first time.")
                        }
                    } else {
                        val mine = entries.indexOfFirst { it.uid == player.uid }
                        item(key = "rows") {
                            RowsCard(gap = 0.dp) {
                                entries.take(TopShown).forEachIndexed { index, entry ->
                                    BoardRow(rank = index + 1, entry = entry, mine = index == mine)
                                }
                                if (mine >= TopShown) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(28.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("···", style = type.labelStrong, color = colors.text3)
                                    }
                                    BoardRow(rank = mine + 1, entry = entries[mine], mine = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardRow(rank: Int, entry: LeaderboardEntry, mine: Boolean) {
    val colors = BoxTheme.colors
    Box(Modifier.background(if (mine) colors.pink.copy(alpha = 0.2f) else Color.Transparent)) {
        RankingRow(
            title = entry.name.ifBlank { "Player" },
            lead = rank.toString(),
            size = RowSize.Regular,
            subtitle = rowSubtitle(entry.extras["position"]?.let { "Finished P$it" }, if (mine) "You" else null),
            description = "$rank, ${entry.name}, ${raceTime(entry.score)}",
            trailing = {
                Text(
                    text = raceTime(entry.score),
                    style = BoxTheme.type.timing.copy(fontSize = 15.sp),
                    color = colors.text,
                    maxLines = 1,
                )
            },
        )
    }
}
