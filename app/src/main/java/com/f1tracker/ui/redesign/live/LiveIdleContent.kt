package com.f1tracker.ui.redesign.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.live.ConnectionStatus
import com.f1tracker.data.models.Race
import com.f1tracker.data.models.RaceWeekendState
import com.f1tracker.data.models.SessionInfo
import com.f1tracker.data.models.SessionType
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.CardRadius
import com.f1tracker.ui.design.paddock.HeroTextTop
import com.f1tracker.ui.design.paddock.RaceCard
import com.f1tracker.ui.design.paddock.SeasonPlaceholderCard
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.SquareShape
import com.f1tracker.ui.design.paddock.TopThreeCardSkeleton
import com.f1tracker.ui.design.components.SkeletonBlock
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.ui.design.paddock.CardSkeleton
import com.f1tracker.ui.design.paddock.Countdown
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.HeroBlockGap
import com.f1tracker.ui.design.paddock.LiveTag
import com.f1tracker.ui.design.paddock.RankingRow
import com.f1tracker.ui.design.paddock.RowPhoto
import com.f1tracker.ui.design.paddock.Tag
import com.f1tracker.ui.design.paddock.rowSubtitle
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.PhotoHero
import com.f1tracker.ui.design.paddock.RaceImage
import com.f1tracker.ui.design.paddock.RaceImageHeight
import com.f1tracker.ui.design.paddock.TopThreeCard
import com.f1tracker.ui.design.paddock.TopThreeEntry
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.design.paddock.heroTitleStyle
import com.f1tracker.ui.design.paddock.rememberCircuitName
import com.f1tracker.ui.design.paddock.shortName
import com.f1tracker.ui.design.rowClickable
import com.f1tracker.ui.redesign.round.AutoShrinkText
import com.f1tracker.ui.redesign.round.FlagImage
import com.f1tracker.ui.redesign.round.ScaleDownToFit
import com.f1tracker.ui.redesign.round.countryName
import com.f1tracker.ui.redesign.round.safeName
import com.f1tracker.ui.viewmodels.RaceViewModel
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.RowSeparator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Next session derived from the weekend schedule. */
private data class NextSession(
    val race: Race,
    val sessionName: String,
    val start: Instant?,
)

/** What the schedule block of the idle screen shows. */
private sealed interface ScheduleState {
    data object Loading : ScheduleState
    data object Error : ScheduleState
    data object SeasonComplete : ScheduleState
    data object WeekendComplete : ScheduleState
    data class Next(val next: NextSession) : ScheduleState
    data class Underway(val sessionName: String, val race: Race, val start: Instant?) : ScheduleState
}

/** The latest finished session of the weekend from the schedule, with its top three. */
private data class LatestResult(val race: Race, val sessionType: SessionType, val top: List<TopThreeEntry>)

/** Which layout the idle screen takes; each has its own skeleton and its own scroll position. */
private enum class IdleKind {
    /** The feed holds a finished session: its winner, top three and classification. */
    Finished,

    /** The weekend is over and only the schedule knows the race's top three. */
    WeekendResult,

    /** A session is next this weekend or under way. */
    Upcoming,

    /** Nothing more this weekend or season: the next race leads. */
    SeasonOver,
}

/** How long the idle screen waits for its data before showing what it has. */
private const val IdleReadyTimeoutMs = 10_000L

/**
 * The Live screen when no session is running. A finished session leads with its winner (or pole
 * sitter) full bleed, the top three as a card that continues into the rest of the classification,
 * then the next race. Otherwise the next session leads as a card with its race image and countdown
 * (or the session under way), with the latest result and the streams below; once the season is
 * over, the next season's opening race leads. A skeleton of the coming layout stands in until the
 * feed, the schedule and the next race are known, and the screen then appears whole, at the top.
 */
@Composable
internal fun IdleContent(
    ui: LiveUiState,
    weekend: RaceWeekendState,
    raceViewModel: RaceViewModel,
    onOpenRound: (season: String, round: String) -> Unit,
    onDriverClick: (String) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    nextRaceViewModel: LiveNextRaceViewModel = hiltViewModel(),
) {
    val nextRace by nextRaceViewModel.state.collectAsStateWithLifecycle()
    val finished = ui.phase == LivePhase.Finished && ui.tower.rows.size >= 3
    val schedule = remember(weekend, finished) { scheduleStateOf(weekend, finished) }
    val latest = remember(weekend) { latestResultOf(weekend) }
    val kind = when {
        finished -> IdleKind.Finished
        schedule is ScheduleState.Next || schedule is ScheduleState.Underway || schedule is ScheduleState.Loading -> IdleKind.Upcoming
        latest != null && latest.sessionType == SessionType.RACE -> IdleKind.WeekendResult
        else -> IdleKind.SeasonOver
    }

    // The screen appears once, whole: when the feed has answered, the schedule is in and, for the
    // layouts that end with it, the next race is known; or after a timeout with what there is.
    var timedOut by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(IdleReadyTimeoutMs)
        timedOut = true
    }
    val needsNextRace = kind != IdleKind.Upcoming || schedule is ScheduleState.Underway
    val ready = timedOut || (
        ui.phase != LivePhase.Connecting &&
            weekend !is RaceWeekendState.Loading &&
            (!needsNextRace || nextRace !is NextRaceLoad.Loading)
        )
    var shown by remember { mutableStateOf(false) }
    if (ready) shown = true

    Crossfade(
        targetState = shown,
        animationSpec = BoxMotion.fade(),
        label = "idleReady",
        modifier = modifier.fillMaxSize(),
    ) { isShown ->
        if (!isShown) {
            IdleSkeleton(
                hero = kind != IdleKind.Upcoming || weekend is RaceWeekendState.Loading && ui.phase == LivePhase.Connecting,
                contentPadding = contentPadding,
            )
            return@Crossfade
        }
        // A new layout starts at the top rather than keeping the scroll of the previous one.
        val listState = remember(kind) { LazyListState() }
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            val race = (weekend as? RaceWeekendState.Active)?.race ?: (weekend as? RaceWeekendState.ComingUp)?.race
            when (kind) {
                IdleKind.Finished -> {
                    val rest = ui.tower.rows.drop(3)
                    item(key = "final-hero", contentType = "hero") {
                        FinishedHero(ui = ui, race = race, continues = rest.isNotEmpty())
                    }
                    cardRows(
                        items = rest,
                        key = { "final-" + it.racingNumber },
                        contentType = "final-row",
                        continues = true,
                        separator = RowSeparator.PhotoGap,
                        animatePlacement = true,
                    ) { row ->
                        FinalRow(row = row, mode = ui.tower.mode, onClick = onDriverClick)
                    }
                    if (schedule is ScheduleState.Next || schedule is ScheduleState.Underway) {
                        scheduleBlock(schedule, ui.connection, raceViewModel, onOpenRound, onRetry, lead = false)
                    } else {
                        nextRaceBlock(nextRace, onOpenRound, first = false)
                    }
                }
                IdleKind.WeekendResult -> {
                    item(key = "weekend-hero", contentType = "hero") {
                        WeekendResultHero(latest!!)
                    }
                    nextRaceBlock(nextRace, onOpenRound, first = false)
                }
                IdleKind.SeasonOver -> {
                    if (schedule is ScheduleState.Error) {
                        scheduleBlock(schedule, ui.connection, raceViewModel, onOpenRound, onRetry, lead = true)
                    }
                    nextRaceBlock(nextRace, onOpenRound, first = schedule !is ScheduleState.Error)
                }
                IdleKind.Upcoming -> {
                    scheduleBlock(schedule, ui.connection, raceViewModel, onOpenRound, onRetry, lead = true)
                    if (latest != null && schedule !is ScheduleState.Underway) {
                        item(key = "latest-header", contentType = "header") {
                            CardSectionHeader(title = "Latest result", action = latest.sessionType.displayName())
                        }
                        item(key = "latest", contentType = "top-three") {
                            TopThreeCard(
                                entries = latest.top,
                                title = latest.race.raceName,
                                note = latest.sessionType.displayName(),
                                leading = { FlagImage(country = latest.race.circuit.location.country, width = 24.dp, height = 16.dp) },
                                modifier = Modifier.padding(horizontal = Gutter),
                            )
                        }
                    }
                    item(key = "streams-header", contentType = "header") {
                        CardSectionHeader(title = "Streams", action = "Plays in Ace Stream")
                    }
                    item(key = "streams", contentType = "stream") {
                        AceStreamSection(raceViewModel = raceViewModel, modifier = Modifier.padding(horizontal = Gutter))
                    }
                }
            }
        }
    }
}

/**
 * The next race as the shared race card under its header: "Next race", or the season's name when
 * it opens the next season; the season placeholder while that calendar is not out.
 */
private fun LazyListScope.nextRaceBlock(
    nextRace: NextRaceLoad,
    onOpenRound: (season: String, round: String) -> Unit,
    first: Boolean,
) {
    when (nextRace) {
        NextRaceLoad.Loading, NextRaceLoad.Unknown -> Unit
        is NextRaceLoad.Ready -> {
            val race = nextRace.race
            val opener = race.round == "1"
            item(key = "next-race-header", contentType = "header") {
                CardSectionHeader(title = if (opener) "${race.season} season" else "Next race", first = first)
            }
            item(key = "next-race", contentType = "race") {
                RaceCard(
                    round = race.round,
                    totalRounds = nextRace.totalRounds.takeIf { it > 0 },
                    raceName = race.safeName(),
                    country = race.countryName(),
                    raceStart = nextRace.start,
                    now = remember { Instant.now() },
                    onClick = { onOpenRound(race.season, race.round) },
                    modifier = Modifier.padding(horizontal = Gutter),
                )
            }
        }
        is NextRaceLoad.NotOut -> {
            item(key = "next-race-header", contentType = "header") {
                CardSectionHeader(title = "${nextRace.season} season", first = first)
            }
            item(key = "next-race", contentType = "race") {
                SeasonPlaceholderCard(season = nextRace.season, modifier = Modifier.padding(horizontal = Gutter))
            }
        }
    }
}

/**
 * The idle screen's skeleton at the size of what comes: the winner hero with the top three and the
 * first rows of the classification, or the next session's card.
 */
@Composable
private fun IdleSkeleton(hero: Boolean, contentPadding: PaddingValues) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding()),
    ) {
        if (hero) {
            Box(Modifier.fillMaxWidth()) {
                SkeletonBlock(
                    Modifier
                        .fillMaxWidth()
                        .height(HeroTextTop - 24.dp),
                    shape = SquareShape,
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = HeroTextTop, start = Gutter, end = Gutter),
                ) {
                    SkeletonBar(200.dp, 14.dp)
                    Spacer(Modifier.height(16.dp))
                    SkeletonBar(260.dp, 30.dp)
                    Spacer(Modifier.height(8.dp))
                    SkeletonBar(140.dp, 30.dp)
                    Spacer(Modifier.height(14.dp))
                    SkeletonBar(190.dp, 16.dp)
                    Spacer(Modifier.height(HeroBlockGap))
                    Box(
                        Modifier.drawBehind {
                            val radius = 22.dp.toPx()
                            drawRect(SkeletonSurface, Offset(0f, size.height - radius), Size(size.width, radius))
                        },
                    ) { TopThreeCardSkeleton(title = false) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
                            .background(SkeletonSurface),
                    ) {
                        repeat(4) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(60.dp)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SkeletonBar(20.dp, 18.dp)
                                Spacer(Modifier.width(20.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SkeletonBar(96.dp, 14.dp)
                                    SkeletonBar(64.dp, 10.dp)
                                }
                                Spacer(Modifier.weight(1f))
                                SkeletonBar(58.dp, 14.dp)
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.height(12.dp))
            CardSkeleton(RaceImageHeight + NextBodyHeight, Modifier.padding(horizontal = Gutter))
        }
    }
}

/** The card surface under skeleton pieces that continue a card. */
private val SkeletonSurface = androidx.compose.ui.graphics.Color(0xFF121212)

/** The schedule block: the next session, the session under way, or the state of the season. */
private fun LazyListScope.scheduleBlock(
    schedule: ScheduleState,
    connection: ConnectionStatus,
    raceViewModel: RaceViewModel,
    onOpenRound: (season: String, round: String) -> Unit,
    onRetry: () -> Unit,
    lead: Boolean,
) {
    if (!lead) {
        item(key = "schedule-header", contentType = "header") {
            CardSectionHeader(title = if (schedule is ScheduleState.Underway) "On track now" else "Next session")
        }
    }
    item(key = "schedule", contentType = "schedule") {
        Box(Modifier.padding(top = if (lead) 12.dp else 0.dp)) {
            ScheduleCard(
                state = schedule,
                connection = connection,
                raceViewModel = raceViewModel,
                onOpenRound = onOpenRound,
                onRetry = onRetry,
            )
        }
    }
}

private fun scheduleStateOf(weekend: RaceWeekendState, finished: Boolean): ScheduleState {
    val active = weekend as? RaceWeekendState.Active
    val underway = active?.currentEvent?.takeIf { it.isLive }
    if (active != null && underway != null && !finished) {
        return ScheduleState.Underway(underway.sessionType.displayName(), active.race, parseStart(underway.sessionInfo))
    }
    return when (weekend) {
        RaceWeekendState.Loading -> ScheduleState.Loading
        is RaceWeekendState.Error -> ScheduleState.Error
        RaceWeekendState.SeasonCompleted -> ScheduleState.SeasonComplete
        is RaceWeekendState.Active, is RaceWeekendState.ComingUp ->
            nextSessionOf(weekend)?.let { ScheduleState.Next(it) } ?: ScheduleState.WeekendComplete
    }
}

/** The weekend's latest finished session with a top three, from the schedule. */
private fun latestResultOf(weekend: RaceWeekendState): LatestResult? {
    val active = weekend as? RaceWeekendState.Active ?: return null
    val event = active.completedEvents.lastOrNull { it.topThree.size >= 3 } ?: return null
    val top = event.topThree.sortedBy { it.position }.take(3).map { entry ->
        val driver = liveDriver(null, entry.driverCode, fullName = entry.driverName)
        TopThreeEntry(
            driver = driver,
            position = entry.position,
            name = driver.shortName(),
            figure = driver.teamName.ifBlank { entry.team },
        )
    }
    return LatestResult(active.race, event.sessionType, top)
}

@Composable
private fun ScheduleCard(
    state: ScheduleState,
    connection: ConnectionStatus,
    raceViewModel: RaceViewModel,
    onOpenRound: (season: String, round: String) -> Unit,
    onRetry: () -> Unit,
) {
    when (state) {
        ScheduleState.Loading -> CardSkeleton(RaceImageHeight + NextBodyHeight, Modifier.padding(horizontal = Gutter))
        ScheduleState.Error -> NoticeCard(
            title = "Schedule unavailable",
            message = "The next session could not be loaded.",
            actionLabel = "Retry",
            onAction = { raceViewModel.forceStateRefresh() },
        )
        ScheduleState.SeasonComplete -> NoticeCard(
            title = "Season complete",
            message = "Live timing returns with the first session of next season.",
        )
        ScheduleState.WeekendComplete -> NoticeCard(
            title = "Weekend complete",
            message = "Every session of this weekend has finished.",
        )
        is ScheduleState.Next -> NextSessionCard(
            next = state.next,
            onReached = { raceViewModel.forceStateRefresh() },
            onOpenRound = onOpenRound,
        )
        is ScheduleState.Underway -> SessionUnderwayCard(
            sessionName = state.sessionName,
            race = state.race,
            start = state.start,
            connection = connection,
            onRetry = onRetry,
            onOpenRound = onOpenRound,
        )
    }
}

/** About the height of the body of [NextSessionCard], for its skeleton. */
private val NextBodyHeight = 300.dp

/**
 * The next session as a photo card: the race's flag and circuit on top, then the round, the session
 * in the display face, the race and its circuit, the countdown in the clock face, the start time,
 * and the way to the round.
 */
@Composable
private fun NextSessionCard(
    next: NextSession,
    onReached: () -> Unit,
    onOpenRound: (season: String, round: String) -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val race = next.race
    val country = race.circuit.location.country
    val circuit = rememberCircuitName(country, race.raceName) ?: race.circuit.circuitName
    val openRound = { onOpenRound(race.season, race.round) }
    PhotoCard(
        modifier = Modifier.padding(horizontal = Gutter),
        photoHeight = RaceImageHeight,
        onClick = openRound,
        clickLabel = "Open ${race.raceName}",
        photo = { RaceImage(country = country, raceName = race.raceName) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FlagImage(country = country, width = 24.dp, height = 16.dp)
                Text(
                    text = "Round ${race.round} · next session",
                    style = type.label.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSoft,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
            AutoShrinkText(
                text = next.sessionName.uppercase(Locale.ROOT),
                style = cardDisplayTitle(),
                color = colors.text,
                maxLines = 1,
                minFontSize = 15.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = race.raceName,
                style = type.label,
                color = colors.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = circuit,
                style = type.label,
                color = colors.text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (next.start != null) {
                Spacer(Modifier.height(18.dp))
                TickingCountdown(target = next.start, onReached = onReached)
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Starts", style = type.label, color = colors.text2, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = next.start?.let(::formatStart) ?: "Time to be confirmed",
                    style = if (next.start != null) type.clockSmall else type.label,
                    color = colors.text,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(Modifier.height(18.dp))
            CardButton(text = "Round details", onClick = openRound, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The countdown to [target] in the clock face, ticking once a second; asks for a refresh at zero. */
@Composable
private fun TickingCountdown(target: Instant, onReached: () -> Unit) {
    var remaining by remember(target) { mutableStateOf(Duration.between(Instant.now(), target)) }
    val reached by rememberUpdatedState(onReached)
    LaunchedEffect(target) {
        while (true) {
            remaining = Duration.between(Instant.now(), target)
            if (remaining.isNegative || remaining.isZero) {
                reached()
                delay(5_000)
            } else {
                delay(1_000)
            }
        }
    }
    ScaleDownToFit(Modifier.fillMaxWidth()) {
        Countdown(remaining.coerceAtLeast(Duration.ZERO))
    }
}

/**
 * The session under way by the schedule while the feed has not opened it yet: the race image, LIVE
 * and the session, when it started and how long it has run, and the state of the connection.
 */
@Composable
private fun SessionUnderwayCard(
    sessionName: String,
    race: Race,
    start: Instant?,
    connection: ConnectionStatus,
    onRetry: () -> Unit,
    onOpenRound: (season: String, round: String) -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val connecting = connection == ConnectionStatus.CONNECTING || connection == ConnectionStatus.RECONNECTING
    val connected = connection == ConnectionStatus.CONNECTED
    val country = race.circuit.location.country
    val openRound = { onOpenRound(race.season, race.round) }
    PhotoCard(
        modifier = Modifier.padding(horizontal = Gutter),
        photoHeight = RaceImageHeight,
        onClick = openRound,
        clickLabel = "Open ${race.raceName}",
        photo = { RaceImage(country = country, raceName = race.raceName) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiveTag()
                Text(
                    text = "Round ${race.round} · on track now",
                    style = type.label.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSoft,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(8.dp))
            AutoShrinkText(
                text = sessionName.uppercase(Locale.ROOT),
                style = cardDisplayTitle(),
                color = colors.text,
                maxLines = 1,
                minFontSize = 15.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
            )
            Spacer(Modifier.height(6.dp))
            Text(text = race.raceName, style = type.label, color = colors.textSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth()) {
                ClockFigure(value = start?.let { clockTimeOf(it) } ?: "–", label = "Scheduled start", modifier = Modifier.weight(1f))
                ElapsedFigure(start = start, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (connected || connecting) colors.green else colors.yellow),
                )
                Text(
                    text = when {
                        connecting -> "Connecting to F1 live timing"
                        connected -> "Connected. The tower opens with the first timing data."
                        else -> "No answer from F1 live timing yet"
                    },
                    style = type.label,
                    color = colors.textSoft,
                    modifier = Modifier.weight(1f),
                )
            }
            if (!connecting && !connected) {
                Spacer(Modifier.height(16.dp))
                CardButton(text = "Reconnect", onClick = onRetry, primary = false, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** A time of day in the clock face over its label. */
@Composable
private fun ClockFigure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = value, style = BoxTheme.type.clock, color = BoxTheme.colors.text, maxLines = 1, softWrap = false)
        Text(text = label, style = BoxTheme.type.micro, color = BoxTheme.colors.text2, maxLines = 1)
    }
}

/** Time since [start], ticking once per second. */
@Composable
private fun ElapsedFigure(start: Instant?, modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(start) {
        while (true) {
            now = Instant.now()
            delay(1_000)
        }
    }
    val elapsed = start?.let { Duration.between(it, now).coerceAtLeast(Duration.ZERO) }
    val text = elapsed?.let {
        val minutes = it.toMinutes()
        val seconds = it.seconds % 60
        if (minutes >= 60) "%d:%02d:%02d".format(minutes / 60, minutes % 60, seconds) else "%02d:%02d".format(minutes, seconds)
    } ?: "–"
    ClockFigure(value = text, label = "Running for", modifier = modifier)
}

private val clockTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

private fun clockTimeOf(instant: Instant): String =
    clockTimeFormat.format(instant.atZone(ZoneId.systemDefault()))

/**
 * A finished session the feed still holds, full bleed: the winner (or the fastest driver of a timed
 * session) on the team colour, the race and session, the headline, and the top three as a card.
 */
@Composable
private fun FinishedHero(ui: LiveUiState, race: Race?, continues: Boolean) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val rows = ui.tower.rows
    val mode = ui.tower.mode
    val podium = remember(rows) {
        rows.take(3).mapIndexed { index, row ->
            val driver = liveDriver(row.racingNumber, row.code, row.teamColor, row.headshotUrl, row.fullName)
            TopThreeEntry(
                driver = driver,
                position = index + 1,
                name = driver.shortName(),
                figure = when {
                    row.retired -> "DNF"
                    mode == TowerMode.Race && index == 0 -> "Winner"
                    mode == TowerMode.Race -> row.gapToLeader?.takeIf { it != "Leader" } ?: row.primary
                    else -> row.primary
                },
            )
        }
    }
    val winner = podium.first()
    val sessionName = ui.strip?.sessionName.orEmpty()
    val raceName = race?.raceName ?: ui.strip?.meetingFullName.orEmpty()
    val country = race?.circuit?.location?.country ?: ui.strip?.country
    val headline = when {
        mode == TowerMode.Race -> "${winner.name}\nWINS"
        ui.tower.qualifying -> "${winner.name}\nON POLE"
        else -> "${winner.name}\nFASTEST"
    }.uppercase(Locale.ROOT)
    val fastest = rows.firstOrNull { it.fastestLap }
    PhotoHero(
        subject = winner.driver,
        description = "${winner.driver.fullName}, $sessionName, $raceName",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (country != null) FlagImage(country = country, width = 27.dp, height = 18.dp)
            Text(
                text = listOf(sessionName, raceName).filter { it.isNotBlank() }.joinToString(", "),
                style = type.label,
                color = colors.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        AutoShrinkText(
            text = headline,
            style = heroTitleStyle(),
            color = colors.text,
            minFontSize = 20.sp,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        val line = when {
            mode == TowerMode.Race && fastest?.bestLap != null -> "Fastest lap" to "${fastest.code} ${fastest.bestLap}"
            mode == TowerMode.Timed && rows.first().primary != null -> (if (ui.tower.qualifying) "Pole" else "Fastest lap") to rows.first().primary!!
            else -> null
        }
        if (line != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = line.first, style = type.buttonSecondary, color = colors.textSoft, maxLines = 1)
                Text(
                    text = line.second,
                    style = type.timing,
                    color = colors.purple,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        }
        Spacer(Modifier.height(HeroBlockGap))
        if (continues) {
            // The rest of the classification continues this card below the hero.
            val surface = colors.card
            Box(
                Modifier.drawBehind {
                    val radius = CardRadius.toPx()
                    drawRect(surface, Offset(0f, size.height - radius), Size(size.width, radius))
                },
            ) { TopThreeCard(entries = podium) }
        } else {
            TopThreeCard(entries = podium)
        }
    }
}

/**
 * The weekend's race result from the schedule once every session is over: the winner full bleed,
 * "Verstappen wins", and the podium as a card.
 */
@Composable
private fun WeekendResultHero(result: LatestResult) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val winner = result.top.first()
    PhotoHero(
        subject = winner.driver,
        description = "${winner.driver.fullName} wins the ${result.race.raceName}",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FlagImage(country = result.race.circuit.location.country, width = 27.dp, height = 18.dp)
            Text(text = result.race.raceName, style = type.label, color = colors.textSoft, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        AutoShrinkText(
            text = "${winner.name}\nWINS".uppercase(Locale.ROOT),
            style = heroTitleStyle(),
            color = colors.text,
            minFontSize = 20.sp,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        Spacer(Modifier.height(HeroBlockGap))
        TopThreeCard(entries = result.top)
    }
}

/**
 * One line of the classification after the top three, the shared [RankingRow] as in a round's race
 * result: the driver on the team colour, the place, the name over the team (and the fastest lap in
 * purple), and the gap (or time) against the right edge, "DNF" as a tag. The row opens the driver.
 */
@Composable
private fun FinalRow(row: TowerRow, mode: TowerMode, onClick: (String) -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val driver = rememberLiveDriver(row.racingNumber, row.code, row.teamColor, row.headshotUrl, row.fullName)
    val fastest = mode == TowerMode.Race && row.fastestLap
    val figure = when {
        mode == TowerMode.Race -> row.gapToLeader ?: row.primary ?: "–"
        else -> row.primary ?: "No time"
    }
    RankingRow(
        title = driver.fullName.ifBlank { driver.shortName() },
        photo = RowPhoto.Driver(driver),
        lead = row.position,
        subtitle = rowSubtitle(
            parts = listOf(row.teamName ?: driver.teamName.ifBlank { row.code }),
            marker = if (fastest) row.bestLap?.let { "Fastest lap $it" } ?: "Fastest lap" else null,
            color = colors.purpleTonalText,
        ),
        modifier = Modifier.rowClickable(onClickLabel = "Open driver details") { onClick(row.racingNumber) },
        trailing = {
            Box(Modifier.widthIn(min = 72.dp), contentAlignment = Alignment.CenterEnd) {
                if (row.retired) {
                    Tag("DNF")
                } else {
                    Text(
                        text = figure,
                        style = type.timing.copy(fontSize = 16.sp),
                        color = if (mode == TowerMode.Timed && row.position == "1") colors.purple else colors.text,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        },
    )
}

private fun nextSessionOf(weekend: RaceWeekendState): NextSession? = when (weekend) {
    is RaceWeekendState.Active -> weekend.upcomingEvents.firstOrNull()?.let {
        NextSession(weekend.race, it.sessionType.displayName(), parseStart(it.sessionInfo))
    }
    is RaceWeekendState.ComingUp -> weekend.upcomingEvents.firstOrNull()?.let {
        NextSession(weekend.race, it.sessionType.displayName(), parseStart(it.sessionInfo))
    } ?: NextSession(weekend.race, weekend.nextMainEventType.displayName(), parseStart(weekend.nextMainEvent))
    else -> null
}

/** Session start as an instant; schedule times are UTC, with or without a trailing "Z". */
private fun parseStart(info: SessionInfo): Instant? = runCatching {
    val time = if (info.time.endsWith("Z")) info.time else info.time + "Z"
    Instant.parse("${info.date}T$time")
}.getOrNull()

/** "6:30 PM" today, "Sun 6:30 PM" within the week, "12 Mar 6:30 PM" further ahead. */
private fun formatStart(start: Instant): String {
    val zone = ZoneId.systemDefault()
    val at = start.atZone(zone)
    val days = Duration.between(Instant.now(), start).toDays()
    val time = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(at)
    return when {
        at.toLocalDate() == java.time.LocalDate.now(zone) -> time
        days < 6 -> DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH).format(at) + " " + time
        else -> DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).format(at) + " " + time
    }
}
