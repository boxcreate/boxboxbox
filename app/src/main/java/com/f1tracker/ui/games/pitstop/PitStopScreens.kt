package com.f1tracker.ui.games.pitstop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.R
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
import com.f1tracker.ui.design.paddock.RowFigure
import com.f1tracker.ui.design.paddock.RowSeparator
import com.f1tracker.ui.design.paddock.RowSize
import com.f1tracker.ui.design.paddock.RowsCardSkeleton
import com.f1tracker.ui.design.paddock.Tag
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.panelColor
import com.f1tracker.ui.design.paddock.rowSubtitle
import com.f1tracker.ui.design.paddock.tap
import com.f1tracker.ui.games.LeaderboardEntry
import com.f1tracker.ui.games.LeaderboardState

/** The leaderboard as the screens read it, with the player's own place in it. */
internal class BoardView(val state: LeaderboardState, val uid: String) {
    val entries: List<LeaderboardEntry> = (state as? LeaderboardState.Ready)?.entries.orEmpty()
    val leader: LeaderboardEntry? = entries.firstOrNull()
    val rank: Int? = entries.indexOfFirst { it.uid == uid }.takeIf { it >= 0 }?.plus(1)
    val mine: LeaderboardEntry? = rank?.let { entries[it - 1] }
    val loading: Boolean get() = state is LeaderboardState.Loading
    val failed: Boolean get() = state is LeaderboardState.Failed
}

/** A finished stop as the result screen shows it. */
internal data class FinishedStop(
    val result: PitStopResult,
    val team: TeamLook,
    val previousBest: Long?,
    val personalBest: Boolean,
    val practice: Boolean = false,
)

/** How many leaderboard rows the leaderboard screen lists. */
internal const val BOARD_ROWS = 50

/** Space between the cards of a screen. */
private val CardGap = 12.dp

// region Intro

/**
 * The game's front page: the artwork card with how to play, the player's best and the leader, the
 * name the player plays under, and Play.
 */
@Composable
internal fun PitStopIntro(
    best: Long?,
    board: BoardView,
    playerName: String,
    practised: Boolean,
    onPlay: () -> Unit,
    onPractice: () -> Unit,
    onLeaderboard: () -> Unit,
    onChangeName: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(Modifier.fillMaxSize()) {
        PitStopTopBar(icon = CloseIcon, iconLabel = "Close", onIcon = onClose)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            PhotoCard(
                modifier = Modifier.padding(horizontal = Gutter),
                photoHeight = 188.dp,
                photo = {
                    Image(
                        painter = painterResource(R.drawable.game_pitstop),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = BiasAlignment(0.2f, 0f),
                        modifier = Modifier.matchParentSize(),
                    )
                },
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 18.dp)) {
                    Text(
                        text = "PIT STOP",
                        style = cardDisplayTitle(),
                        color = colors.text,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "You are the whole crew: stop the car, change all four wheels and send it on its way.",
                        style = type.body,
                        color = colors.textSoft,
                    )
                    Spacer(Modifier.height(18.dp))
                    HowToStep(1, "Stop", "Tap Stop when the front wheels reach the line.")
                    Spacer(Modifier.height(14.dp))
                    HowToStep(2, "Change", "Tap each wheel when its needle is in the green: once to undo, once to tighten. All four wheels run at the same time.") {
                        Spacer(Modifier.height(10.dp))
                        MeterDiagram()
                    }
                    Spacer(Modifier.height(14.dp))
                    HowToStep(3, "Release", "Tap Go when the light turns green. Going earlier costs 5 s.")
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "The record is 1.80 s (McLaren, Qatar 2023).",
                        style = type.label,
                        color = colors.text2,
                    )
                }
                if (practised) {
                    Box(
                        Modifier
                            .padding(start = 16.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.divider),
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .tap("Practise again", onPractice)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = "Practise again", style = type.action, color = colors.text, modifier = Modifier.weight(1f))
                        Text(text = "Slow needles, not scored", style = type.label, color = colors.text2)
                        androidx.compose.material3.Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(CardGap))
            BestAndLeaderCard(best = best, board = board)
            Spacer(Modifier.height(CardGap))
            NameCard(name = playerName, onChangeName = onChangeName)
        }
        BottomActions(
            secondary = "Leaderboard",
            onSecondary = onLeaderboard,
            primary = if (practised) "Play" else "Start practice",
            onPrimary = onPlay,
        )
    }
}

/** One numbered step of how to play: a short [title] over the [text], with optional [extra] below. */
@Composable
private fun HowToStep(number: Int, title: String, text: String, extra: @Composable () -> Unit = {}) {
    val colors = BoxTheme.colors
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(colors.raised),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = number.toString(), style = BoxTheme.type.code.copy(fontSize = 13.sp), color = colors.text)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, style = BoxTheme.type.cardTitle, color = colors.text)
            Spacer(Modifier.height(2.dp))
            Text(text = text, style = BoxTheme.type.body, color = colors.textSoft)
            extra()
        }
    }
}

/** A wheel's meter as it looks in play, with what its colours mean. */
@Composable
private fun MeterDiagram() {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val palette = MeterPalette(colors.green, colors.purple, colors.yellow, colors.lost, colors.text, colors.text2)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(ButtonShape)
            .background(FieldColors.asphalt)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(text = "Gun off", style = type.labelStrong, color = colors.text)
        Spacer(Modifier.height(8.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(top = 6.dp),
        ) {
            val g = FieldGeometry(size.width, size.height, density)
            val rect = androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)
            drawMeter(g, rect, MeterMode.Live, target = 0.68, needle = 0.6, palette = palette, alpha = 1f)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendDot(colors.purple, "Perfect")
            LegendDot(colors.green.copy(alpha = 0.6f), "Good")
            LegendDot(FieldColors.meterTrack, "Outside: the gun slips")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(6.dp))
        Text(text = label, style = BoxTheme.type.caption, color = BoxTheme.colors.text2, maxLines = 1)
    }
}

/** Two figures side by side: the player's best and the leader's. */
@Composable
private fun BestAndLeaderCard(best: Long?, board: BoardView) {
    val colors = BoxTheme.colors
    Row(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(vertical = 16.dp),
    ) {
        FigureColumn(
            label = "Your best",
            figure = best?.let { "${formatStop(it)} s" },
            empty = "No stop yet",
            caption = board.rank?.let { "Rank $it" },
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .width(1.dp)
                .height(64.dp)
                .background(colors.divider)
                .align(Alignment.CenterVertically),
        )
        FigureColumn(
            label = "Leader",
            figure = board.leader?.let { "${formatStop(it.score)} s" },
            empty = when {
                board.loading -> "Loading"
                board.failed -> "Unavailable"
                else -> "No stops yet"
            },
            caption = board.leader?.name,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FigureColumn(label: String, figure: String?, empty: String, caption: String?, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(modifier.padding(horizontal = 16.dp)) {
        Text(text = label, style = type.label, color = colors.text2, maxLines = 1)
        Spacer(Modifier.height(6.dp))
        if (figure != null) {
            Text(text = figure, style = type.figure, color = colors.text, maxLines = 1)
        } else {
            Text(text = empty, style = type.cardTitle, color = colors.text3, maxLines = 1, modifier = Modifier.height(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(text = caption ?: " ", style = type.label, color = colors.textSoft, maxLines = 1)
    }
}

/** The name on the leaderboard, with a way to change it. */
@Composable
private fun NameCard(name: String, onChangeName: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(CardShape)
            .background(colors.card)
            .tap(if (name.isBlank()) "Add your name" else "Change your name", onChangeName)
            .padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = "Leaderboard name", style = type.label, color = colors.text2, maxLines = 1)
            Text(
                text = name.ifBlank { "Not set yet" },
                style = type.rowTitle.copy(fontSize = 16.sp, lineHeight = 20.sp),
                color = if (name.isBlank()) colors.text3 else colors.text,
                maxLines = 1,
            )
        }
        Text(text = if (name.isBlank()) "Add" else "Change", style = type.action, color = colors.text2)
        androidx.compose.material3.Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
    }
}

/** The two buttons at the bottom of a screen: a secondary one and the primary one. */
@Composable
private fun BottomActions(secondary: String, onSecondary: () -> Unit, primary: String, onPrimary: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CardButton(text = secondary, onClick = onSecondary, primary = false, modifier = Modifier.weight(1f))
        CardButton(text = primary, onClick = onPrimary, modifier = Modifier.weight(1.3f))
    }
}

// endregion

// region Result

/**
 * The result of a stop: the time over the team's car, how it compares with the player's best and
 * the leader, the place on the leaderboard, and the breakdown of the stop.
 */
@Composable
internal fun PitStopResultScreen(
    stop: FinishedStop,
    board: BoardView,
    hasName: Boolean,
    onAgain: () -> Unit,
    onLeaderboard: () -> Unit,
    onPractice: () -> Unit,
    onAddName: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = BoxTheme.colors
    val result = stop.result
    Column(Modifier.fillMaxSize()) {
        PitStopTopBar(icon = CloseIcon, iconLabel = "Close", onIcon = onClose)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            ResultHero(stop = stop, board = board, hasName = hasName, onAddName = onAddName)
            CardSectionHeader(title = "Breakdown")
            Breakdown(result = result)
        }
        if (stop.practice) {
            BottomActions(secondary = "Practise again", onSecondary = onPractice, primary = "Play for real", onPrimary = onAgain)
        } else {
            BottomActions(secondary = "Leaderboard", onSecondary = onLeaderboard, primary = "Go again", onPrimary = onAgain)
        }
    }
}

@Composable
private fun ResultHero(stop: FinishedStop, board: BoardView, hasName: Boolean, onAddName: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val result = stop.result
    val livery = CarLivery(carBodyColor(stop.team.color))
    PhotoCard(
        modifier = Modifier.padding(horizontal = Gutter),
        photoHeight = 156.dp,
        photo = {
            Box(
                Modifier
                    .matchParentSize()
                    .background(panelColor(stop.team.color)),
            )
            Canvas(Modifier.matchParentSize()) {
                // Between the tag at the top and the team name at the bottom.
                val scale = minOf(size.width * 0.66f / CarSpec.LENGTH, size.height * 0.44f / (2f * CarSpec.HALF_WIDTH))
                val middle = (CarSpec.NOSE - CarSpec.WHEELBASE - CarSpec.TAIL) / 2f
                translate(size.width / 2f, size.height * 0.52f) {
                    rotate(-90f, pivot = Offset.Zero) {
                        drawCar(Offset(0f, -middle * scale), scale, livery) { WheelLook(fresh = true) }
                    }
                }
            }
            Text(
                text = stop.team.name,
                style = type.labelStrong,
                color = colors.text,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
            )
            if (stop.practice) {
                Tag(
                    text = "Practice, not scored",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                )
            } else if (stop.personalBest && stop.previousBest != null) {
                Tag(
                    text = "New personal best",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                )
            }
        },
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = "Stationary time", style = type.label, color = colors.text2)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${formatStop(result.totalMs)} s",
                    style = type.countdown.copy(fontSize = 38.sp, lineHeight = 44.sp),
                    color = colors.text,
                    maxLines = 1,
                )
            }
            if (board.rank != null && !stop.practice) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(text = "Your rank", style = type.label, color = colors.text2)
                    Text(text = board.rank.toString(), style = type.figureLarge, color = colors.text, maxLines = 1)
                }
            }
        }
        Box(
            Modifier
                .padding(start = 16.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )
        if (stop.practice) {
            Text(
                text = "Well done. In a real stop the needles run twice as fast and your time goes on the leaderboard.",
                style = type.body,
                color = colors.textSoft,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
            )
            return@PhotoCard
        }
        val best = stop.previousBest
        CompareRow(
            label = "Your best",
            value = when {
                best == null -> "First stop"
                stop.personalBest -> "${formatStop(result.totalMs)} s"
                else -> "${formatStop(best)} s"
            },
            note = when {
                best == null -> null
                stop.personalBest -> formatDelta(result.totalMs - best) to colors.green
                else -> formatDelta(result.totalMs - best) to colors.text2
            },
        )
        val leader = board.leader
        val leaderIsYou = leader != null && leader.uid == board.uid
        CompareRow(
            label = when {
                leader == null -> "Leader"
                leaderIsYou -> "Leader, you"
                else -> "Leader, ${leader.name}"
            },
            value = leader?.let { "${formatStop(it.score)} s" } ?: if (board.loading) "Loading" else "None yet",
            note = leader?.takeUnless { leaderIsYou && it.score == result.totalMs }?.let {
                formatDelta(result.totalMs - it.score) to colors.text2
            },
        )
        if (!hasName) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .tap("Add your name", onAddName)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Add your name to join the leaderboard",
                    style = type.action,
                    color = colors.pinkTonalText,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.pinkTonalText, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun CompareRow(label: String, value: String, note: Pair<String, Color>?) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = type.body, color = colors.textSoft, maxLines = 1, modifier = Modifier.weight(1f))
        if (note != null) {
            Text(text = note.first, style = type.timing.copy(fontSize = 14.sp), color = note.second, maxLines = 1)
            Spacer(Modifier.width(12.dp))
        }
        Text(text = value, style = type.timing.copy(fontSize = 16.sp), color = colors.text, maxLines = 1)
    }
}

/** The stop, step by step: the call, each corner around the car, the light and the release. */
@Composable
private fun Breakdown(result: PitStopResult) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(vertical = 6.dp),
    ) {
        val arrival = result.arrival
        BreakdownRow(
            label = "Stop on the line",
            value = when (arrival.grade) {
                StopGrade.Perfect -> AnnotatedString("Perfect")
                StopGrade.Overshoot -> AnnotatedString("${formatDistance(arrival.offsetM)} long")
                else -> AnnotatedString("${formatDistance(arrival.offsetM)} ${if (arrival.offsetM < 0) "short" else "long"}")
            },
            valueColor = if (arrival.grade == StopGrade.Perfect) colors.purple else colors.text,
            cost = arrival.penaltyMs.takeIf { it > 0 },
            costNote = if (arrival.grade == StopGrade.Overshoot) "Pushed back" else null,
        )
        Divider()
        CornerGrid(result)
        Divider()
        BreakdownRow(label = "Light green", value = AnnotatedString("${formatStop(result.greenMs, 2)} s"))
        BreakdownRow(label = "Release reaction", value = AnnotatedString("${formatStop(result.reactionMs, 2)} s"))
        if (result.unsafeRelease) {
            BreakdownRow(
                label = "Unsafe release",
                value = AnnotatedString(formatCost(PitStopRules.UNSAFE_RELEASE_MS)),
                valueColor = colors.lost,
            )
        }
        BreakdownRow(
            label = "Perfect gun taps",
            value = AnnotatedString("${result.perfects} of 8"),
            valueColor = if (result.perfects == 8) colors.purple else colors.text,
        )
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .padding(start = 16.dp, top = 6.dp, bottom = 6.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(BoxTheme.colors.divider),
    )
}

@Composable
private fun BreakdownRow(
    label: String,
    value: AnnotatedString,
    valueColor: Color = BoxTheme.colors.text,
    cost: Long? = null,
    costNote: String? = null,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = type.body, color = colors.textSoft, maxLines = 1, modifier = Modifier.weight(1f))
        if (cost != null) {
            Text(
                text = listOfNotNull(costNote, formatCost(cost)).joinToString(" "),
                style = type.label,
                color = colors.yellow,
                maxLines = 1,
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(text = value, style = type.timing.copy(fontSize = 15.sp), color = valueColor, maxLines = 1)
    }
}

/** The four corners around a small drawing of the car, in the places they have on the field. */
@Composable
private fun CornerGrid(result: PitStopResult) {
    val slowest = result.slowest.corner
    val byCorner = result.corners.associateBy { it.corner }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                CornerCell(byCorner.getValue(Corner.RearRight), slowest == Corner.RearRight, alignEnd = false)
                CornerCell(byCorner.getValue(Corner.FrontRight), slowest == Corner.FrontRight, alignEnd = false)
            }
            Canvas(
                Modifier
                    .padding(horizontal = 8.dp)
                    .width(52.dp)
                    .height(150.dp),
            ) {
                val scale = size.height / (CarSpec.LENGTH + 0.1f)
                val axleY = size.height - (CarSpec.NOSE + 0.05f) * scale
                drawCar(Offset(size.width / 2f, axleY), scale, CarLivery(Color(0xFF3A3A3A))) { WheelLook(fresh = true) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp), horizontalAlignment = Alignment.End) {
                CornerCell(byCorner.getValue(Corner.RearLeft), slowest == Corner.RearLeft, alignEnd = true)
                CornerCell(byCorner.getValue(Corner.FrontLeft), slowest == Corner.FrontLeft, alignEnd = true)
            }
        }
        Spacer(Modifier.height(14.dp))
        TapLegend()
    }
}

@Composable
private fun CornerCell(corner: CornerResult, slowest: Boolean, alignEnd: Boolean) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(
            text = if (slowest) "${corner.corner.label}, slowest" else corner.corner.label,
            style = type.label,
            color = if (slowest) colors.yellow else colors.text2,
            maxLines = 1,
        )
        Text(
            text = "${formatStop(corner.finishMs, 2)} s",
            style = type.timing.copy(fontSize = 20.sp, lineHeight = 24.sp),
            color = if (slowest) colors.yellow else colors.text,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        TapDots(corner.taps)
    }
}

/** One dot per gun tap in its verdict's colour, the taps on the old nut apart from those on the new one. */
@Composable
private fun TapDots(taps: List<TapEvent>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        taps.forEachIndexed { index, tap ->
            if (index > 0) {
                val newNut = taps[index - 1].nut != tap.nut
                Spacer(Modifier.width(if (newNut) 10.dp else 4.dp))
            }
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(tapColor(tap.grade)),
            )
        }
    }
}

@Composable
private fun tapColor(grade: TapGrade): Color {
    val colors = BoxTheme.colors
    return when (grade) {
        TapGrade.Perfect -> colors.purple
        TapGrade.Good -> colors.green
        TapGrade.Slipped -> colors.yellow
        TapGrade.CrossThreaded -> colors.lost
    }
}

/** What the colours of the tap dots mean. */
@Composable
private fun TapLegend() {
    val colors = BoxTheme.colors
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(TapGrade.Perfect to "Perfect", TapGrade.Good to "Good", TapGrade.Slipped to "Slip", TapGrade.CrossThreaded to "Cross-thread")
            .forEach { (grade, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(tapColor(grade)),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(text = label, style = BoxTheme.type.caption, color = colors.text2, maxLines = 1)
                }
            }
    }
}

// endregion

// region Leaderboard

/** The top of the leaderboard, the player's row highlighted, and their rank below when it is further down. */
@Composable
internal fun PitStopLeaderboardScreen(
    board: BoardView,
    playerName: String,
    onChangeName: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val top = board.entries.take(BOARD_ROWS)
    Column(Modifier.fillMaxSize()) {
        PitStopTopBar(icon = BoxIcons.Back, iconLabel = "Back", onIcon = onBack, title = "Leaderboard") {
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .tap(if (playerName.isBlank()) "Add your name" else "Change your name", onChangeName)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (playerName.isBlank()) "Add name" else "Change name",
                    style = type.action,
                    color = colors.text2,
                )
            }
        }
        LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            item(key = "intro") {
                Text(
                    text = "Every stop ever made, fastest first. Only your best stop counts.",
                    style = type.label,
                    color = colors.text2,
                    modifier = Modifier.padding(start = Gutter, end = Gutter, top = 4.dp, bottom = 12.dp),
                )
            }
            when {
                board.loading -> item(key = "loading") { RowsCardSkeleton(rows = 8, photo = false) }
                board.failed -> item(key = "failed") {
                    NoticeCard(title = "Leaderboard unavailable", message = "It could not be loaded. Check your connection and open it again.")
                }
                top.isEmpty() -> item(key = "empty") {
                    NoticeCard(title = "No stops yet", message = "Make the first stop and lead the leaderboard.")
                }
                else -> {
                    cardRows(items = top.withIndex().toList(), key = { it.value.uid }, separator = RowSeparator.Hairline) { (index, entry) ->
                        BoardRow(rank = index + 1, entry = entry, mine = entry.uid == board.uid)
                    }
                    val rank = board.rank
                    val mine = board.mine
                    if (rank != null && mine != null && rank > BOARD_ROWS) {
                        item(key = "mine-header") { CardSectionHeader(title = "Your place") }
                        cardRows(items = listOf(mine), key = { "mine-" + it.uid }, separator = RowSeparator.None) { entry ->
                            BoardRow(rank = rank, entry = entry, mine = true)
                        }
                    }
                }
            }
            item(key = "end") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun BoardRow(rank: Int, entry: LeaderboardEntry, mine: Boolean) {
    val colors = BoxTheme.colors
    val perfects = entry.extras["perfects"]
    Box(
        Modifier
            .fillMaxWidth()
            .background(if (mine) colors.pink.copy(alpha = 0.1f) else Color.Transparent),
    ) {
        RankingRow(
            title = entry.name.ifBlank { "Anonymous" },
            lead = rank.toString(),
            size = RowSize.Regular,
            subtitle = rowSubtitle(if (mine) "You" else null, perfects?.let { "$it of 8 perfect" }),
            description = "$rank, ${entry.name}, ${formatStop(entry.score)} seconds",
            trailing = { RowFigure(value = "${formatStop(entry.score)} s", caption = null) },
        )
        if (mine) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(RowSize.Regular.height)
                    .background(colors.pink),
            )
        }
    }
}

// endregion
