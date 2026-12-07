package com.f1tracker.ui.redesign.round

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.RaceControlIcon
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.RadioWaveform
import com.f1tracker.ui.design.components.RowFigure
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.components.TyreCompound
import com.f1tracker.ui.design.components.ValueBar
import com.f1tracker.ui.design.components.color
import com.f1tracker.ui.design.rowClickable
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.design.paddock.*
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard

private const val DefaultRadioCount = 5

/** Width of the position, team bar and code columns before the stint bars of the strategy chart. */
private val StrategyLabelWidth = 79.dp

/** Vertical gap between rows of the strategy chart. */
private val StrategyRowGap = 6.dp

/**
 * Story page of a round: tyre strategy, key moments, fastest pit stops, team radio and overtakes.
 * On a sprint weekend a selector above the page switches between the race and the sprint; it stays
 * in place while the page scrolls beneath it, and each session keeps its own scroll position.
 */
@Composable
internal fun StoryPage(
    info: RoundHeader?,
    kind: SessionKind,
    onSelectKind: (SessionKind) -> Unit,
    state: LoadState<StoryData>?,
    onRetry: () -> Unit,
    audio: AudioClipPlayer,
    raceListState: LazyListState,
    sprintListState: LazyListState,
    bottom: Dp,
) {
    var showAllRadio by rememberSaveable(info?.season, info?.round, kind) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        if (info?.isSprintWeekend == true) {
            CardSwitch(
                options = listOf("Race", "Sprint"),
                selected = if (kind == SessionKind.SPRINT) 1 else 0,
                onSelect = { onSelectKind(if (it == 1) SessionKind.SPRINT else SessionKind.RACE) },
                modifier = Modifier.padding(start = Gutter, end = Gutter, top = 12.dp, bottom = 4.dp),
            )
        }
        val shown: LoadState<StoryData> = state ?: LoadState.Loading
        StateFade(
            targetState = kind to shown,
            contentKey = { (session, story) -> session to story.kindKey() },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { (session, story) ->
            val sessionWord = if (session == SessionKind.SPRINT) "sprint" else "race"
            val sessionTitle = sessionWord.replaceFirstChar { it.uppercase() }
            when (story) {
                LoadState.Loading -> PageList(rememberLazyListState(), bottom) { storySkeleton() }
                is LoadState.Failed -> PageList(rememberLazyListState(), bottom) {
                    item(key = "story-error") {
                        NoticeCard(message = story.message, actionLabel = "Try again", onAction = onRetry)
                    }
                }
                LoadState.Empty -> PageList(rememberLazyListState(), bottom) {
                    item(key = "story-empty") {
                        NoticeCard(message = "The $sessionWord story is available after the session.")
                    }
                }
                is LoadState.Ready -> PageList(if (session == SessionKind.SPRINT) sprintListState else raceListState, bottom) {
                    storyItems(
                        story = story.value,
                        sessionWord = sessionWord,
                        audio = audio,
                        showAllRadio = showAllRadio,
                        onToggleRadio = { showAllRadio = !showAllRadio },
                    )
                }
            }
        }
    }
}

private fun LazyListScope.storyItems(
    story: StoryData,
    sessionWord: String,
    audio: AudioClipPlayer,
    showAllRadio: Boolean,
    onToggleRadio: () -> Unit,
) {
    var first = true
    fun header(key: String, title: String, action: String?, onAction: (() -> Unit)? = null) {
        cardSection(key = key, title = title, action = action, onAction = onAction, first = first)
        first = false
    }

    if (story.strategy.isNotEmpty() && story.totalLaps > 0) {
        header("strategy-header", "Tyre strategy", "Top ${story.strategy.size} finishers")
        item(key = "strategy") { StrategyCard(story) }
    }

    if (story.moments.isNotEmpty()) {
        header("moments-header", "Key moments", "Race control")
        cardRows(items = story.moments, key = { "moment-${it.id}" }, separator = RowSeparator.None) { moment ->
            val index = story.moments.indexOf(moment)
            MomentRowView(moment = moment, first = index == 0, last = index == story.moments.lastIndex)
        }
    }

    if (story.pitStops.isNotEmpty()) {
        header("pits-header", "Fastest pit stops", if (story.pitUsesLaneTime) "Pit lane time" else "Stationary time")
        val fastest = story.pitStops.minOf { it.seconds }
        cardRows(items = story.pitStops.withIndex().toList(), key = { "pit-${it.value.id}" }) { entry ->
            PitStopRow(row = entry.value, index = entry.index, fastest = fastest)
        }
    }

    if (story.radio.isNotEmpty()) {
        val clips = radioClips(story.radio, showAllRadio)
        val expandable = story.radio.size > clips.size || showAllRadio
        header(
            key = "radio-header",
            title = "Team radio",
            action = when {
                !expandable -> if (story.radio.size == 1) "1 clip" else "${story.radio.size} clips"
                showAllRadio -> "Show fewer"
                else -> "All ${story.radio.size} clips"
            },
            onAction = if (expandable) onToggleRadio else null,
        )
        cardRows(items = clips, key = { "radio-${it.url}" }) { clip ->
            RadioClipRow(
                clip = clip,
                isPlaying = audio.isPlaying(clip.url),
                progress = if (audio.currentUrl == clip.url) audio.progress else 0f,
                onToggle = { audio.toggle(clip.url) },
            )
        }
    }

    if (story.overtakes.isNotEmpty()) {
        header("overtakes-header", "Most overtakes", "${story.totalOvertakes} in the $sessionWord")
        val max = story.overtakes.maxOf { it.count }.coerceAtLeast(1)
        cardRows(items = story.overtakes.withIndex().toList(), key = { "overtake-${it.index}-${it.value.driver.code}" }) { entry ->
            OvertakeRowView(row = entry.value, rank = entry.index + 1, max = max)
        }
    }

    if (first) {
        item(key = "story-nothing") {
            NoticeCard(message = "Timing data for this $sessionWord has not been published yet.")
        }
    }
}

private fun LazyListScope.storySkeleton() {
    cardSectionSkeleton("strategy-skeleton-header", first = true)
    item(key = "strategy-skeleton") { StrategyCardSkeleton() }
    cardSectionSkeleton("moments-skeleton-header")
    item(key = "moments-skeleton") { RowsCardSkeleton(rows = 4, photo = false) }
}

// Tyre strategy.

/** Stints of the top finishers as one chart card, with a compound legend and a lap axis. */
@Composable
private fun StrategyCard(story: StoryData) {
    Column(
        modifier = Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 18.dp, top = 18.dp, bottom = 16.dp)) {
            CompoundLegend(compounds = story.compounds)
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(StrategyRowGap)) {
                story.strategy.forEach { row ->
                    key(row.position, row.driver.code) { StrategyRowView(row = row, totalLaps = story.totalLaps) }
                }
            }
            Spacer(Modifier.height(10.dp))
            LapAxis(totalLaps = story.totalLaps)
        }
    }
}

/** Placeholder of [StrategyCard] with the same measurements. */
@Composable
private fun StrategyCardSkeleton(rows: Int = 10) {
    Column(
        modifier = Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 18.dp, top = 18.dp, bottom = 16.dp)) {
            Box(Modifier.height(16.dp), contentAlignment = Alignment.CenterStart) {
                SkeletonBlock(Modifier.size(150.dp, 10.dp))
            }
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(StrategyRowGap)) {
                repeat(rows) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SkeletonBlock(Modifier.size(StrategyLabelWidth - 8.dp, 12.dp))
                        SkeletonBlock(
                            Modifier
                                .weight(1f)
                                .height(16.dp),
                            shape = RoundedCornerShape(4.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun CompoundLegend(compounds: List<TyreCompound>) {
    val colors = BoxTheme.colors
    Row(
        modifier = Modifier.height(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        compounds.filter { it != TyreCompound.Unknown }.forEach { compound ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(compound.color(colors)),
                )
                Text(text = compound.label, style = BoxTheme.type.caption, color = colors.text2, maxLines = 1)
            }
        }
    }
}

@Composable
private fun StrategyRowView(row: StrategyRow, totalLaps: Int) {
    val colors = BoxTheme.colors
    val description = remember(row) {
        "P${row.position} ${row.driver.fullName}: " +
            row.stints.joinToString(", ") { "${it.compound.label} for ${it.laps} laps" }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = row.position.toString(),
            style = BoxTheme.type.code,
            color = colors.text3,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.End,
            modifier = Modifier.width(24.dp),
        )
        TeamBar(color = row.driver.teamColor ?: colors.raised, height = 16.dp, width = 3.dp)
        Text(
            text = row.driver.code,
            style = BoxTheme.type.timingCode.copy(fontSize = 13.sp),
            color = colors.text,
            maxLines = 1,
            modifier = Modifier.width(34.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val used = row.stints.sumOf { it.laps }
            row.stints.forEach { stint ->
                Box(
                    modifier = Modifier
                        .weight(stint.laps.toFloat())
                        .height(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(stint.compound.color(colors))
                        .padding(start = 5.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (stint.laps >= 4) {
                        Text(
                            text = stint.compound.letter,
                            style = BoxTheme.type.tiny.copy(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.ExtraBold),
                            color = colors.ground,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (used < totalLaps) {
                Spacer(Modifier.weight((totalLaps - used).toFloat()))
            }
        }
    }
}

@Composable
private fun LapAxis(totalLaps: Int) {
    val colors = BoxTheme.colors
    val ticks = remember(totalLaps) {
        val step = if (totalLaps > 40) 20 else 10
        buildList {
            add(1)
            var lap = step
            while (lap < totalLaps - step / 2) {
                add(lap)
                lap += step
            }
            if (totalLaps > 1) add(totalLaps)
        }
    }
    val style = BoxTheme.type.tiny.copy(fontFeatureSettings = "tnum")
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = StrategyLabelWidth)
            .height(14.dp)
            .clearAndSetSemantics { contentDescription = "Laps 1 to $totalLaps" },
    ) {
        val width = maxWidth
        ticks.forEachIndexed { index, lap ->
            val label = if (index == 0) "Lap 1" else lap.toString()
            val fraction = if (totalLaps > 1) (lap - 1).toFloat() / (totalLaps - 1) else 0f
            when (index) {
                0 -> Text(text = label, style = style, color = colors.textFaint, maxLines = 1, modifier = Modifier.align(Alignment.CenterStart))
                ticks.lastIndex -> Text(text = label, style = style, color = colors.textFaint, maxLines = 1, modifier = Modifier.align(Alignment.CenterEnd))
                else -> Text(
                    text = label,
                    style = style,
                    color = colors.textFaint,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .width(32.dp)
                        .offset(x = width * fraction - 16.dp),
                )
            }
        }
    }
}

// Key moments.

/**
 * One key moment as a step of a timeline: the race control badge sits on a line that joins the
 * moments of the group, with the lap on the right.
 */
@Composable
private fun MomentRowView(moment: MomentRow, first: Boolean, last: Boolean) {
    val colors = BoxTheme.colors
    val line = colors.markerOutline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .drawBehind {
                val x = 16.dp.toPx() + 14.dp.toPx()
                val width = 2.dp.toPx()
                val top = if (first) size.height / 2f else 0f
                val bottom = if (last) size.height / 2f else size.height
                if (bottom > top) drawRect(line, topLeft = Offset(x - width / 2f, top), size = Size(width, bottom - top))
            }
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RaceControlIcon(kind = moment.kind, size = 28.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = moment.title,
                style = BoxTheme.type.body.copy(fontWeight = FontWeight.SemiBold, lineHeight = 18.sp),
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (moment.detail != null) {
                Text(
                    text = moment.detail,
                    style = BoxTheme.type.caption,
                    color = colors.text3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val lap = moment.lap
        if (lap != null) {
            TrailingSlot(minWidth = 36.dp) { RowFigure(value = lap.toString(), caption = "Lap") }
        }
    }
}

// Pit stops.

@Composable
private fun PitStopRow(row: PitRow, index: Int, fastest: Double) {
    val colors = BoxTheme.colors
    val isFastest = index == 0
    val driver = remember(row.driver) { row.driver.canonical() }
    RankingRow(
        photo = RowPhoto.Driver(driver),
        title = driver.fullName,
        subtitle = rowSubtitle(driver.teamName, row.lap?.let { "lap $it" }),
        lead = (index + 1).toString(),
        trailing = {
            TrailingSlot(minWidth = 56.dp) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SecondsFigure(seconds = row.seconds, color = if (isFastest) colors.purple else colors.text)
                    Text(
                        text = if (isFastest) "Fastest" else pitGap(row.seconds - fastest),
                        style = BoxTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                        color = if (isFastest) colors.purpleTonalText else colors.text3,
                        maxLines = 1,
                    )
                }
            }
        },
    )
}

private fun pitGap(seconds: Double): String {
    val text = formatSeconds(seconds)
    return if (text == "0.0") "Same time" else "+${text}s"
}

/** Seconds as a Display figure with a small grey unit, such as "2.1s". */
@Composable
internal fun SecondsFigure(
    seconds: Double,
    modifier: Modifier = Modifier,
    color: Color = BoxTheme.colors.text,
) {
    val colors = BoxTheme.colors
    Text(
        text = buildAnnotatedString {
            append(formatSeconds(seconds))
            withStyle(SpanStyle(fontSize = 10.sp, color = colors.text2)) { append("s") }
        },
        style = BoxTheme.type.timingPosition,
        color = color,
        maxLines = 1,
        modifier = modifier,
        textAlign = TextAlign.End,
    )
}

// Team radio.

/**
 * The radio clips to list: by default the latest clip of each of the leading finishers; with
 * [showAll], every clip, newest first.
 */
private fun radioClips(radio: List<RadioRow>, showAll: Boolean): List<RadioRow> =
    if (showAll) {
        radio.sortedByDescending { it.date }
    } else {
        radio
            .groupBy { it.driver.code }
            .mapNotNull { (_, list) -> list.maxByOrNull { it.date ?: java.time.Instant.EPOCH } }
            .sortedWith(compareBy<RadioRow> { it.classifiedPosition ?: Int.MAX_VALUE }.thenByDescending { it.date })
            .take(DefaultRadioCount)
    }

/**
 * One clip of team radio as a row of the radio card: the driver's photo, the name over the moment
 * and the waveform, and the pink play button against the right edge. The whole row plays the clip.
 */
@Composable
private fun RadioClipRow(clip: RadioRow, isPlaying: Boolean, progress: Float, onToggle: () -> Unit) {
    val colors = BoxTheme.colors
    val levels = remember(clip.url) { waveformFor(clip.url) }
    val driver = remember(clip.driver) { clip.driver.canonical() }
    val label = if (isPlaying) "Pause ${driver.fullName} radio" else "Play ${driver.fullName} radio"
    RankingRow(
        photo = RowPhoto.Driver(driver),
        title = driver.fullName,
        subtitle = rowSubtitle(clip.context),
        size = RowSize.Tall,
        modifier = Modifier
            .rowClickable(onClickLabel = label, onClick = onToggle)
            .semantics { stateDescription = if (isPlaying) "Playing" else "Paused" },
        below = { RadioWaveform(levels = levels, progress = progress, maxHeight = 16.dp) },
        trailing = { PlayButton(playing = isPlaying, size = 44.dp) },
    )
}

/** Stable placeholder waveform derived from the clip URL; the feed carries no audio levels. */
internal fun waveformFor(seed: String, count: Int = 22): List<Float> {
    var state = seed.hashCode().toLong() and 0xFFFFFFFFL
    return List(count) {
        state = (state * 1103515245L + 12345L) and 0x7FFFFFFFL
        0.2f + (state % 1000L) / 1000f * 0.8f
    }
}

// Overtakes.

@Composable
private fun OvertakeRowView(row: OvertakeRow, rank: Int, max: Int) {
    val colors = BoxTheme.colors
    val driver = remember(row.driver) { row.driver.canonical() }
    RankingRow(
        photo = RowPhoto.Driver(driver),
        title = driver.fullName,
        subtitle = rowSubtitle(driver.teamName),
        lead = rank.toString(),
        size = RowSize.Tall,
        below = { ValueBar(fraction = row.count.toFloat() / max, color = colors.textSoft) },
        trailing = {
            TrailingSlot(minWidth = 56.dp) {
                RowFigure(value = row.count.toString(), caption = if (row.count == 1) "pass" else "passes")
            }
        },
    )
}

@Preview(widthDp = 390, heightDp = 800, backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun StoryPreview() {
    BoxTheme {
        val driver = DriverVisual(
            fullName = "Kimi Antonelli", familyName = "Antonelli", code = "ANT", number = 12,
            teamName = "Mercedes", teamAbbreviation = "MER", teamColor = Color(0xFF27F4D2),
            headshotUrl = null, numberArtUrl = null,
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StrategyCard(
                StoryData(
                    totalLaps = 57,
                    strategy = listOf(
                        StrategyRow(1, driver, listOf(StintBar(TyreCompound.Medium, 11), StintBar(TyreCompound.Hard, 24), StintBar(TyreCompound.Hard, 22))),
                    ),
                    compounds = listOf(TyreCompound.Medium, TyreCompound.Hard),
                    moments = emptyList(),
                    pitStops = emptyList(),
                    pitUsesLaneTime = false,
                    radio = emptyList(),
                    overtakes = emptyList(),
                    totalOvertakes = 0,
                ),
            )
            RowsCard {
                PitStopRow(PitRow("a", driver, 2.1, 9), index = 0, fastest = 2.1)
                OvertakeRowView(OvertakeRow(driver, 27), rank = 1, max = 27)
            }
        }
    }
}
