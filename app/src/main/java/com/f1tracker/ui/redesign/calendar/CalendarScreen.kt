package com.f1tracker.ui.redesign.calendar

import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.RaceCard
import com.f1tracker.ui.design.paddock.SeasonPlaceholderCard
import com.f1tracker.ui.design.paddock.CardSwitch
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.design.paddock.CardSectionHeaderSkeleton
import com.f1tracker.ui.redesign.round.formatDateRange
import com.f1tracker.ui.redesign.round.formatDayMonth
import com.f1tracker.ui.redesign.round.FlagImage
import com.f1tracker.ui.redesign.round.toTopThree
import com.f1tracker.ui.redesign.round.valueOrNull
import com.f1tracker.ui.design.paddock.TopThreeCard
import com.f1tracker.ui.design.paddock.TopThreeCardSkeleton
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Calendar tab: the season and its picker, the current or next round as the hero card, then the
 * rounds to come and the results behind a pinned switch, grouped by month. Every round is a card
 * led by a photo (its flag and circuit, or its winner) and opens its round. Once a season is over
 * and the next calendar is out, the next season's opener leads instead. Loading, error and loaded
 * states crossfade, and the loading skeleton has the sizes of the loaded layout.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun CalendarScreen(
    contentPadding: PaddingValues,
    onOpenRound: (season: String, round: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var calendarView by rememberSaveable { mutableStateOf(CalendarView.Upcoming) }
    val viewModel: CalendarViewModel = hiltViewModel()
    val season by viewModel.selectedSeason.collectAsStateWithLifecycle()
    val seasonOptions by viewModel.seasonOptions.collectAsStateWithLifecycle()
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val winners by viewModel.winners.collectAsStateWithLifecycle()
    val nextOpener by viewModel.nextOpener.collectAsStateWithLifecycle()
    val latestPodium by viewModel.latestPodium.collectAsStateWithLifecycle()

    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Instant.now()
        }
    }

    val header: @Composable (title: String?) -> Unit = { title ->
        SeasonHeader(
            title = title,
            season = season,
            seasons = seasonOptions.seasons,
            currentSeason = seasonOptions.current,
            onSelectSeason = viewModel::selectSeason,
        )
    }

    updateTransition(calendar, label = "calendar").Crossfade(
        modifier = modifier
            .fillMaxSize()
            .background(BoxTheme.colors.ground),
        animationSpec = BoxMotion.fade(),
        contentKey = { it::class },
    ) { state ->
        when (state) {
            LoadState.Loading -> CalendarSkeleton(contentPadding = contentPadding, header = { header(null) })
            is LoadState.Failed -> CalendarMessage(contentPadding = contentPadding, header = { header("$season season") }) {
                NoticeCard(message = state.message, actionLabel = "Try again", onAction = viewModel::retry)
            }
            LoadState.Empty -> CalendarMessage(contentPadding = contentPadding, header = { header("$season season") }) {
                SeasonPlaceholderCard(season = season, modifier = Modifier.padding(horizontal = Gutter))
            }
            is LoadState.Ready -> CalendarList(
                data = state.value,
                winners = winners,
                latestPodium = latestPodium,
                nextOpener = nextOpener?.takeIf { state.value.season == seasonOptions.current },
                now = now,
                contentPadding = contentPadding,
                header = { header(progressTitle(state.value)) },
                onOpenRound = onOpenRound,
                onSelectSeason = viewModel::selectSeason,
                onRetryWinners = viewModel::retryWinners,
                view = calendarView,
                onViewChange = { calendarView = it },
            )
        }
    }
}

/** Gap between the round cards of a month. */
private val CardGap = 12.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalendarList(
    data: CalendarSeason,
    winners: LoadState<Map<String, DriverVisual>>,
    latestPodium: LoadState<RoundPodium>,
    nextOpener: NextSeasonOpener?,
    now: Instant,
    contentPadding: PaddingValues,
    header: @Composable () -> Unit,
    onOpenRound: (season: String, round: String) -> Unit,
    onSelectSeason: (String) -> Unit,
    onRetryWinners: () -> Unit,
    view: CalendarView = CalendarView.Upcoming,
    onViewChange: (CalendarView) -> Unit = {},
) {
    val upcoming = remember(data) {
        data.rounds.filter { !it.finished && it.round != data.featured?.round }.byMonth()
    }
    val results = remember(data) { data.rounds.filter { it.finished }.reversed().byMonth() }
    val featured = data.featured
    val upcomingCount = upcoming.sumOf { it.rounds.size }
    val resultsCount = results.sumOf { it.rounds.size }
    val showResults = view == CalendarView.Results || upcomingCount == 0
    val switched = upcomingCount > 0 && resultsCount > 0
    val switch: @Composable () -> Unit = {
        CardSwitch(
            options = listOf("Upcoming", "Results"),
            counts = listOf(upcomingCount, resultsCount),
            selected = if (showResults) 1 else 0,
            onSelect = { onViewChange(if (it == 1) CalendarView.Results else CalendarView.Upcoming) },
            modifier = Modifier
                .background(BoxTheme.colors.ground)
                .padding(start = Gutter, end = Gutter, top = 16.dp, bottom = 4.dp),
        )
    }
    // The switch scrolls with the list, and a copy pins under the app header once the switch has
    // scrolled under it (a sticky header of the list would pin beneath the header, out of sight).
    val listState = rememberLazyListState()
    // The season header, then the hero card or the next season's opener when there is one.
    val switchIndex = if (featured != null || nextOpener != null) 2 else 1
    val pinned by remember(listState, switchIndex) {
        derivedStateOf {
            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == SwitchKey }
            if (item != null) item.offset < 0 else listState.firstVisibleItemIndex > switchIndex
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "season", contentType = "season") { header() }
            if (featured != null) {
                item(key = "featured", contentType = "featured") {
                    FeaturedRoundCard(
                        round = featured,
                        season = data,
                        now = now,
                        onClick = { onOpenRound(featured.season, featured.round) },
                    )
                }
            } else if (nextOpener != null) {
                // The season is over and the next calendar is out: its opener leads the screen.
                item(key = "next-season", contentType = "next-season") {
                    Column {
                        CardSectionHeader(
                            title = "${nextOpener.season} season",
                            action = "Calendar",
                            onAction = { onSelectSeason(nextOpener.season) },
                            first = true,
                        )
                        RaceCard(
                            round = nextOpener.round,
                            totalRounds = nextOpener.totalRounds,
                            raceName = nextOpener.raceName,
                            country = nextOpener.country,
                            raceStart = nextOpener.start,
                            now = now,
                            onClick = { onOpenRound(nextOpener.season, nextOpener.round) },
                            modifier = Modifier.padding(horizontal = Gutter),
                        )
                    }
                }
            }
            // Upcoming races and results are two views behind a switch that stays pinned while the
            // list scrolls, so results are one tap away however many races are still to come.
            // Without a hero or a switch above, the first month sits close under the season header.
            val firstPulled = switched || (featured == null && nextOpener == null)
            if (switched) {
                item(key = SwitchKey, contentType = "switch") { switch() }
            }
            if (!showResults && upcoming.isNotEmpty()) {
                monthGroups(upcoming, prefix = "upcoming", firstPulled = firstPulled, firstNote = "Your local time") { round, modifier ->
                    UpcomingRoundCard(round = round, onClick = { onOpenRound(round.season, round.round) }, modifier = modifier)
                }
            }
            if (showResults && results.isNotEmpty()) {
                val failure = winners as? LoadState.Failed
                if (failure != null) {
                    item(key = "winners-error", contentType = "notice") {
                        NoticeCard(
                            message = failure.message,
                            actionLabel = "Try again",
                            onAction = onRetryWinners,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                }
                val latest = results.firstOrNull()?.rounds?.firstOrNull()?.round
                monthGroups(results, prefix = "result", firstPulled = firstPulled, firstNote = null) { round, modifier ->
                    val open = { onOpenRound(round.season, round.round) }
                    if (round.round == latest) {
                        // The latest result shows its podium, as the last race does on Home.
                        LatestResultCard(round = round, podium = latestPodium, winners = winners, onClick = open, modifier = modifier)
                    } else {
                        ResultRoundCard(round = round, winners = winners, onClick = open, modifier = modifier)
                    }
                }
            }
        }
        if (switched && pinned) {
            Box(Modifier.padding(top = contentPadding.calculateTopPadding())) { switch() }
        }
    }
}

/** Key of the upcoming and results switch in the calendar list. */
private const val SwitchKey = "view-switch"

/**
 * Adds a section header per month of [groups] and its rounds as cards, [CardGap] apart. The first
 * month header sits closer to a pinned switch above it ([firstPulled]) and carries [firstNote].
 */
private fun LazyListScope.monthGroups(
    groups: List<MonthGroup>,
    prefix: String,
    firstPulled: Boolean,
    firstNote: String?,
    card: @Composable (CalendarRound, Modifier) -> Unit,
) {
    groups.forEachIndexed { index, group ->
        item(key = "$prefix-month-${group.key}", contentType = "month-header") {
            if (index == 0) {
                CardSectionHeader(title = group.label, action = firstNote, first = firstPulled)
            } else {
                CardSectionHeader(title = group.label)
            }
        }
        group.rounds.forEachIndexed { position, round ->
            item(key = "$prefix-${round.round}", contentType = "round-card") {
                card(round, Modifier.padding(top = if (position == 0) 0.dp else CardGap))
            }
        }
    }
}

/**
 * The most recent result as a top-three card: the podium on their team colours, then the flag, the
 * race and its date. While the podium loads a skeleton of the card stands in; without a podium the
 * round shows as the other results do.
 */
@Composable
private fun LatestResultCard(
    round: CalendarRound,
    podium: LoadState<RoundPodium>,
    winners: LoadState<Map<String, DriverVisual>>,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val ready = podium.valueOrNull()?.takeIf { it.round == round.round }
    when {
        ready != null -> TopThreeCard(
            entries = ready.entries.map { it.toTopThree() },
            title = round.raceName,
            note = round.raceDate(),
            leading = { FlagImage(country = round.country, width = 24.dp, height = 16.dp) },
            onClick = onClick,
            clickLabel = "Open ${round.raceName}",
            modifier = modifier.padding(horizontal = Gutter),
        )
        podium is LoadState.Loading -> TopThreeCardSkeleton(modifier.padding(horizontal = Gutter))
        else -> ResultRoundCard(round = round, winners = winners, onClick = onClick, modifier = modifier)
    }
}

/** Header, then [content] beneath it, for the empty and error states. */
@Composable
private fun CalendarMessage(
    contentPadding: PaddingValues,
    header: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding()),
    ) {
        header()
        content()
    }
}

/** "18 of 24 races done", "Season complete" or "Starts 14 March", for the season header. */
private fun progressTitle(data: CalendarSeason): String {
    val total = data.rounds.size
    val done = data.doneCount
    return when {
        total > 0 && done == total -> "Season complete"
        done == 0 -> data.rounds.firstOrNull()?.raceStart?.let { start ->
            "Starts ${StartFormat.format(start.atZone(data.rounds.first().dateZone()))}"
        } ?: "$total races"
        else -> "$done of $total races done"
    }
}

// Loading

/** Skeleton with the header, the hero card, a month header and round cards at their loaded sizes. */
@Composable
private fun CalendarSkeleton(contentPadding: PaddingValues, header: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding()),
    ) {
        header()
        FeaturedRoundSkeleton()
        CardSectionHeaderSkeleton(width = 96.dp)
        Column(verticalArrangement = Arrangement.spacedBy(CardGap)) {
            repeat(3) { RoundCardSkeleton() }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// Grouping

/** Rounds of one calendar month, in the order given. */
private data class MonthGroup(val key: String, val label: String, val rounds: List<CalendarRound>)

/** Groups consecutive rounds by the month of the race, in the device time zone. */
private fun List<CalendarRound>.byMonth(zone: ZoneId = ZoneId.systemDefault()): List<MonthGroup> {
    val groups = LinkedHashMap<YearMonth?, MutableList<CalendarRound>>()
    forEach { round ->
        val month = round.raceStart?.atZone(zone)?.let { YearMonth.from(it) }
        groups.getOrPut(month) { mutableListOf() } += round
    }
    return groups.map { (month, rounds) ->
        MonthGroup(
            key = month?.toString() ?: "unscheduled",
            label = month?.month?.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) ?: "Date to be confirmed",
            rounds = rounds,
        )
    }
}

/**
 * "4–6 Dec" from the first to the last session, or the race day as "Sun 7 Mar" when only the race
 * is listed.
 */
internal fun CalendarRound.weekendRange(): String? {
    if (sessions.size > 1) {
        val zone = if (sessionTimesKnown) ZoneId.systemDefault() else ZoneOffset.UTC
        return formatDateRange(sessions.first().start, sessions.last().start, zone)
    }
    return raceDay()
}

/** Race date as "7 Mar", or null when the date is not known. */
internal fun CalendarRound.raceDate(): String? = raceStart?.let { formatDayMonth(it, dateZone()) }

/** Race day as "Sun 7 Mar", or null when the date is not known. */
internal fun CalendarRound.raceDay(): String? = raceStart?.let { WeekdayDateFormat.format(it.atZone(dateZone())) }

/**
 * Zone for showing the race date. Without a start time the race instant is a placeholder at noon
 * UTC, so the date is read in UTC to keep the day the source gives.
 */
internal fun CalendarRound.dateZone(): ZoneId = if (raceTimeKnown) ZoneId.systemDefault() else ZoneOffset.UTC

/** "Sun 7 Mar". */
internal val WeekdayDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** "14 March". */
private val StartFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

/** The two views of a season's calendar. */
internal enum class CalendarView { Upcoming, Results }
