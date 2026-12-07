package com.f1tracker.ui.redesign.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.live.LapCount
import com.f1tracker.data.live.LiveSessionInfo
import com.f1tracker.data.live.LiveSessionStatus
import com.f1tracker.data.live.LiveSessionType
import com.f1tracker.data.live.LiveTimingRepository
import com.f1tracker.data.live.LiveTimingState
import com.f1tracker.data.models.Constructor
import com.f1tracker.data.models.ConstructorStanding
import com.f1tracker.data.models.DriverStanding
import com.f1tracker.data.models.Race
import com.f1tracker.data.repository.F1Repository
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.PositionChange
import com.f1tracker.ui.design.components.shortTeamName
import com.f1tracker.ui.design.paddock.TeamPhoto
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.TopThreeCard
import com.f1tracker.ui.design.paddock.TopThreeCardSkeleton
import com.f1tracker.ui.design.paddock.TopThreeEntry
import com.f1tracker.ui.design.paddock.canonical
import com.f1tracker.ui.design.paddock.rememberTeam
import com.f1tracker.ui.design.paddock.shortName
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.resolveDriver
import androidx.compose.runtime.remember
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Year
import javax.inject.Inject
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.RowSeparator
import com.f1tracker.ui.design.paddock.CardTopFrame
import com.f1tracker.ui.design.paddock.cardTop
import com.f1tracker.ui.design.paddock.RankingRow
import com.f1tracker.ui.design.paddock.RankingRowSkeleton
import com.f1tracker.ui.design.paddock.RowFigure
import com.f1tracker.ui.design.paddock.RowPhoto
import com.f1tracker.ui.design.paddock.RowSize
import com.f1tracker.ui.design.paddock.rowSubtitle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/*
 * "If the race ended now": the drivers' and constructors' championships as they would stand if
 * the running race or sprint finished in the current order. The standings before the session are
 * fetched once per live session; live points are added to them on every timing update.
 */

/** Points for P1 to P10 of a grand prix. The 2026 rules award no point for the fastest lap. */
internal val GrandPrixPoints: List<Int> = listOf(25, 18, 15, 12, 10, 8, 6, 4, 2, 1)

/** Points for P1 to P8 of a sprint. */
internal val SprintPoints: List<Int> = listOf(8, 7, 6, 5, 4, 3, 2, 1)

/** Gap in points at or below which two adjacent rows are marked as a close fight. */
internal const val CloseFightPoints = 10.0

// Models.

/** One car of the live session, reduced to the fields the projection uses. */
internal data class ChampionshipCar(
    val racingNumber: String,
    val code: String,
    val position: Int?,
    /** True when the car has retired or stopped; it scores nothing. */
    val out: Boolean,
    val teamName: String?,
    /** Team colour as six hex digits, or null. */
    val teamColour: String?,
)

/** The parts of the live state the projection depends on. */
internal data class ChampionshipLive(
    /** Null when no session is known. */
    val sessionType: LiveSessionType?,
    val status: LiveSessionStatus,
    val lap: LapCount?,
    val cars: List<ChampionshipCar>,
)

/** Standings the projection starts from. */
internal data class ChampionshipBase(
    val drivers: List<DriverStanding>,
    val constructors: List<ConstructorStanding>,
    /** True when the standings already include the live session, so no live points are added. */
    val includesSession: Boolean,
)

/** Loading state of the standings before the live session. */
internal sealed interface ChampionshipBaseLoad {
    /** No race or sprint is live, so nothing is fetched. */
    object Idle : ChampionshipBaseLoad
    object Loading : ChampionshipBaseLoad
    object Failed : ChampionshipBaseLoad
    data class Loaded(val base: ChampionshipBase) : ChampionshipBaseLoad
}

/** One row of the drivers' or the constructors' table. */
internal data class ChampionshipRow(
    val key: String,
    val rank: Int,
    /** Places gained (positive) or lost (negative) against the standings before the session. */
    val rankChange: Int,
    /** Driver code or short team name. */
    val title: String,
    val teamColor: Color,
    /** Position in the session, such as "P3 now" or "Out"; null when not shown. */
    val sessionStatus: String?,
    val points: Double,
    /** Points scored in the session if it ended now; null when not shown. */
    val sessionPoints: Double?,
    /** Close fight with the row above, such as "4 pts to P3"; null when the gap is larger. */
    val fightNote: String?,
)

internal sealed interface ChampionshipUiState {
    object Loading : ChampionshipUiState

    /** Quiet notice when there is nothing to project. */
    data class Notice(val title: String, val message: String) : ChampionshipUiState

    object Error : ChampionshipUiState

    data class Ready(
        val title: String,
        val subtitle: String?,
        /** True when the tables are the official standings, without live points. */
        val official: Boolean,
        val drivers: List<ChampionshipRow>,
        val teams: List<ChampionshipRow>,
    ) : ChampionshipUiState
}

// Mapping.

/** Reduces the live state to the fields the projection uses, so unrelated updates are skipped. */
internal fun LiveTimingState.toChampionshipLive(): ChampionshipLive = ChampionshipLive(
    sessionType = session?.sessionType,
    status = sessionStatus,
    lap = lapCount,
    cars = drivers.map { driver ->
        ChampionshipCar(
            racingNumber = driver.racingNumber,
            code = driver.code,
            position = driver.position,
            out = driver.retired || driver.stopped,
            teamName = driver.teamName,
            teamColour = driver.teamColour,
        )
    },
)

/** Pure mapping from the standings before the session and the live order to the page state. */
internal object ChampionshipMapper {

    fun state(base: ChampionshipBaseLoad, live: ChampionshipLive): ChampionshipUiState {
        val type = live.sessionType
            ?: return ChampionshipUiState.Notice(
                title = "No live session",
                message = "The championship as it would stand appears here during a race or sprint.",
            )
        if (!type.isRaceLike) {
            return ChampionshipUiState.Notice(
                title = "Not a race session",
                message = "Only races and sprints score points. The projected championship appears here once one starts.",
            )
        }
        val sessionWord = if (type == LiveSessionType.SPRINT) "sprint" else "race"
        if (base is ChampionshipBaseLoad.Loaded && base.base.includesSession) {
            val tables = project(base.base, live)
            return ChampionshipUiState.Ready(
                title = "Championship standings",
                subtitle = "Official, including this $sessionWord",
                official = true,
                drivers = tables.first,
                teams = tables.second,
            )
        }
        if (!hasStarted(live)) {
            return ChampionshipUiState.Notice(
                title = "Waiting for lights out",
                message = "The championship as it would stand appears once the $sessionWord starts.",
            )
        }
        return when (base) {
            ChampionshipBaseLoad.Failed -> ChampionshipUiState.Error
            is ChampionshipBaseLoad.Loaded -> {
                val tables = project(base.base, live)
                val finished = isFinished(live.status)
                ChampionshipUiState.Ready(
                    title = if (finished) "Provisional championship" else "If the $sessionWord ended now",
                    subtitle = if (finished) "After the chequered flag, before the official results" else lapLabel(live.lap),
                    official = false,
                    drivers = tables.first,
                    teams = tables.second,
                )
            }
            else -> ChampionshipUiState.Loading
        }
    }

    /** True once the session has started; a feed without a status counts from lap one. */
    fun hasStarted(live: ChampionshipLive): Boolean = when (live.status) {
        LiveSessionStatus.STARTED,
        LiveSessionStatus.ABORTED,
        LiveSessionStatus.FINISHED,
        LiveSessionStatus.FINALISED,
        LiveSessionStatus.ENDS -> true
        LiveSessionStatus.INACTIVE -> false
        LiveSessionStatus.UNKNOWN -> (live.lap?.current ?: 0) >= 1 && live.cars.any { it.position != null }
    }

    private fun isFinished(status: LiveSessionStatus): Boolean =
        status == LiveSessionStatus.FINISHED || status == LiveSessionStatus.FINALISED || status == LiveSessionStatus.ENDS

    /** "After lap 17 of 58" from the lap the leader is on; "Lap 1 of 58" on the opening lap. */
    fun lapLabel(lap: LapCount?): String? {
        lap ?: return null
        val completed = lap.current - 1
        val total = lap.total
        return when {
            completed < 1 -> if (total != null) "Lap 1 of $total" else "Lap 1"
            total != null -> "After lap ${completed.coerceAtMost(total)} of $total"
            else -> "After lap $completed"
        }
    }

    /** Session points for a car, or zero when it is out, unplaced or outside the points. */
    fun sessionPoints(car: ChampionshipCar?, table: List<Int>): Int {
        if (car == null || car.out) return 0
        val position = car.position ?: return 0
        return table.getOrElse(position - 1) { 0 }
    }

    /** Projects both tables. Live points are added only when the base excludes the session. */
    fun project(base: ChampionshipBase, live: ChampionshipLive): Pair<List<ChampionshipRow>, List<ChampionshipRow>> {
        val table = if (live.sessionType == LiveSessionType.SPRINT) SprintPoints else GrandPrixPoints
        val addLive = !base.includesSession
        val constructors = base.constructors.map { it.constructor }

        // Match cars to standings by driver code first, then by permanent number.
        val byCode = base.drivers.filter { it.driver.code.clean().isNotEmpty() }
            .associateBy { it.driver.code.clean().uppercase() }
        val byNumber = base.drivers.filter { it.driver.permanentNumber.clean().isNotEmpty() }
            .associateBy { it.driver.permanentNumber.clean() }
        val carOf = HashMap<String, ChampionshipCar>()
        val unmatched = ArrayList<ChampionshipCar>()
        for (car in live.cars) {
            val standing = byCode[car.code.clean().uppercase()]?.takeIf { it.driver.driverId !in carOf }
                ?: byNumber[car.racingNumber.clean()]?.takeIf { it.driver.driverId !in carOf }
            if (standing != null) carOf[standing.driver.driverId] = car else unmatched += car
        }

        val entries = base.drivers.mapIndexed { index, standing ->
            val car = carOf[standing.driver.driverId]
            DriverEntry(
                key = standing.driver.driverId,
                title = standing.driver.code.clean().ifEmpty { standing.driver.familyName },
                basePosition = standing.position.clean().toIntOrNull() ?: (index + 1),
                basePoints = standing.points.clean().toDoubleOrNull() ?: 0.0,
                wins = standing.wins.clean().toIntOrNull() ?: 0,
                car = car,
                constructorId = constructorOf(standing.constructors, car)?.constructorId,
            )
        } + unmatched.map { car ->
            DriverEntry(
                key = "car-" + car.racingNumber,
                title = car.code.clean().ifEmpty { car.racingNumber },
                basePosition = null,
                basePoints = 0.0,
                wins = 0,
                car = car,
                constructorId = constructors.firstOrNull { teamMatches(car.teamName, it) }?.constructorId,
            )
        }

        // Team colour from the live feed: a constructor takes the colour of any of its cars.
        val teamColour = HashMap<String, Color>()
        for (entry in entries) {
            val id = entry.constructorId ?: continue
            val colour = parseTeamColour(entry.car?.teamColour)
            if (colour != Color.Unspecified && id !in teamColour) teamColour[id] = colour
        }

        val driverRows = entries.map { entry ->
            val gained = if (addLive) sessionPoints(entry.car, table) else 0
            ProjectedEntry(
                key = entry.key,
                title = entry.title,
                basePosition = entry.basePosition,
                points = entry.basePoints + gained,
                wins = entry.wins + if (addLive && gained > 0 && entry.car?.position == 1) 1 else 0,
                teamColor = parseTeamColour(entry.car?.teamColour).takeIf { it != Color.Unspecified }
                    ?: entry.constructorId?.let { teamColour[it] }
                    ?: Color.Unspecified,
                sessionStatus = if (addLive) driverStatus(entry.car) else null,
                sessionPoints = if (addLive) gained.toDouble() else null,
            )
        }

        val teamRows = base.constructors.mapIndexed { index, standing ->
            val id = standing.constructor.constructorId
            val members = entries.filter { it.constructorId == id }
            val cars = members.mapNotNull { it.car }
            val gained = if (addLive) members.sumOf { sessionPoints(it.car, table) } else 0
            val won = addLive && cars.any { !it.out && it.position == 1 }
            ProjectedEntry(
                key = id,
                // The live team name ("Racing Bulls") reads better than some standings names ("RB F1 Team").
                title = shortTeamName(
                    cars.firstOrNull { teamMatches(it.teamName, standing.constructor) }?.teamName
                        ?: standing.constructor.name,
                ),
                basePosition = standing.position.clean().toIntOrNull() ?: (index + 1),
                points = (standing.points.clean().toDoubleOrNull() ?: 0.0) + gained,
                wins = (standing.wins.clean().toIntOrNull() ?: 0) + if (won) 1 else 0,
                teamColor = teamColour[id] ?: Color.Unspecified,
                sessionStatus = if (addLive) teamStatus(cars) else null,
                sessionPoints = if (addLive) gained.toDouble() else null,
            )
        }
        return rank(driverRows) to rank(teamRows)
    }

    /** Sorts by points, then wins, then the standing before the session, and marks close fights. */
    private fun rank(entries: List<ProjectedEntry>): List<ChampionshipRow> {
        val sorted = entries.sortedWith(
            compareByDescending<ProjectedEntry> { it.points }
                .thenByDescending { it.wins }
                .thenBy { it.basePosition ?: Int.MAX_VALUE },
        )
        return sorted.mapIndexed { index, entry ->
            val rank = index + 1
            val above = sorted.getOrNull(index - 1)
            ChampionshipRow(
                key = entry.key,
                rank = rank,
                rankChange = entry.basePosition?.let { it - rank } ?: 0,
                title = entry.title,
                teamColor = entry.teamColor,
                sessionStatus = entry.sessionStatus,
                points = entry.points,
                sessionPoints = entry.sessionPoints,
                fightNote = above?.let { fightNote(it.points - entry.points, rank - 1, entry.points) },
            )
        }
    }

    /** "4 pts to P3" for a gap within [CloseFightPoints]; nothing between two pointless rows. */
    fun fightNote(gap: Double, rankAbove: Int, points: Double): String? {
        if (gap > CloseFightPoints || gap < 0.0) return null
        if (gap == 0.0) return if (points > 0.0) "Level with P$rankAbove" else null
        val unit = if (gap == 1.0) "pt" else "pts"
        return "${formatPoints(gap)} $unit to P$rankAbove"
    }

    private fun driverStatus(car: ChampionshipCar?): String? = when {
        car == null -> null
        car.out -> "Out"
        car.position != null -> "P${car.position} now"
        else -> null
    }

    private fun teamStatus(cars: List<ChampionshipCar>): String? {
        if (cars.isEmpty()) return null
        val running = cars.filter { !it.out && it.position != null }.mapNotNull { it.position }.sorted()
        val out = cars.count { it.out }
        return when {
            running.isEmpty() && out == 0 -> null
            running.isEmpty() -> if (out >= 2) "Both out" else "Out"
            out == 0 -> running.joinToString(separator = " and ", prefix = "", postfix = " now") { "P$it" }
            else -> "P${running.first()} now, other car out"
        }
    }

    /** The constructor a driver scores for: the one matching the live team name, else the latest. */
    private fun constructorOf(constructors: List<Constructor>?, car: ChampionshipCar?): Constructor? {
        val list = constructors.orEmpty()
        if (list.size <= 1) return list.firstOrNull()
        return list.firstOrNull { teamMatches(car?.teamName, it) } ?: list.last()
    }

    private data class DriverEntry(
        val key: String,
        val title: String,
        val basePosition: Int?,
        val basePoints: Double,
        val wins: Int,
        val car: ChampionshipCar?,
        val constructorId: String?,
    )

    private data class ProjectedEntry(
        val key: String,
        val title: String,
        val basePosition: Int?,
        val points: Double,
        val wins: Int,
        val teamColor: Color,
        val sessionStatus: String?,
        val sessionPoints: Double?,
    )
}

/** True when the live team name, such as "Racing Bulls" or "Haas F1 Team", names [constructor]. */
internal fun teamMatches(teamName: String?, constructor: Constructor): Boolean {
    val team = normalizeName(teamName ?: return false)
    if (team.isEmpty()) return false
    val id = normalizeName(constructor.constructorId)
    val name = normalizeName(shortTeamName(constructor.name))
    if (id == "rb" || name == "rb") {
        return team == "rb" || "racingbulls" in team || "visacashapp" in team || team.startsWith("rbf1")
    }
    return (id.length >= 3 && (id in team || team in id)) || (name.length >= 3 && (name in team || team in name))
}

/**
 * True when the standings already include the live session. The standings round is not trusted
 * (Jolpica reports the current round before it has results); the round of the latest race results
 * is compared with the live meeting's round instead, falling back to dates when the round is unknown.
 */
internal fun standingsIncludeSession(
    liveRound: Int?,
    lastResultsRound: Int?,
    lastResultsDate: LocalDate?,
    sessionDate: LocalDate?,
    sprintResultsExist: Boolean,
): Boolean = when {
    sprintResultsExist -> true
    liveRound != null -> lastResultsRound != null && lastResultsRound >= liveRound
    lastResultsDate != null && sessionDate != null -> !lastResultsDate.isBefore(sessionDate)
    else -> false
}

/** Round of the live meeting in [schedule]: by meeting name, else the race within three days. */
internal fun liveMeetingRound(session: LiveSessionInfo, schedule: List<Race>): Int? {
    val name = normalizeName(session.meetingName)
    if (name.isNotEmpty()) {
        schedule.firstOrNull { normalizeName(it.raceName) == name }?.round?.toIntOrNull()?.let { return it }
    }
    val date = sessionDate(session) ?: return null
    return schedule.firstOrNull { race ->
        val raceDate = parseDate(race.date) ?: return@firstOrNull false
        !raceDate.isBefore(date) && !raceDate.isAfter(date.plusDays(3))
    }?.round?.toIntOrNull()
}

/** Local date of the session from its start time, else from its archive path. */
internal fun sessionDate(session: LiveSessionInfo): LocalDate? =
    parseDate(session.startDate?.take(10))
        ?: session.path?.let { path -> Regex("\\d{4}-\\d{2}-\\d{2}").findAll(path).lastOrNull()?.value?.let(::parseDate) }

/** Whole points without decimals, half points with one. */
internal fun formatPoints(points: Double): String =
    if (points % 1.0 == 0.0) points.toLong().toString() else points.toString()

private fun parseDate(value: String?): LocalDate? = value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

private fun normalizeName(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

private fun String?.clean(): String = this?.trim().orEmpty()

private fun parseTeamColour(hex: String?): Color {
    val digits = hex?.trim()?.removePrefix("#") ?: return Color.Unspecified
    if (digits.length != 6) return Color.Unspecified
    val value = digits.toLongOrNull(16) ?: return Color.Unspecified
    return Color(0xFF000000L or value)
}

// View model.

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveChampionshipViewModel @Inject constructor(
    liveTimingRepository: LiveTimingRepository,
    private val f1Repository: F1Repository,
) : ViewModel() {

    private val retries = MutableStateFlow(0)

    private val live: Flow<ChampionshipLive> = liveTimingRepository.state
        .map { it.toChampionshipLive() }
        .distinctUntilChanged()

    /**
     * Standings before the session, fetched once per race or sprint session (and on retry). It is
     * shared eagerly from the first subscriber, so leaving and reopening the page does not refetch.
     */
    private val base: Flow<ChampionshipBaseLoad> = combine(
        liveTimingRepository.state.map { it.session }.distinctUntilChanged { old, new -> sameSession(old, new) },
        retries,
    ) { session, _ -> session }
        .flatMapLatest { session ->
            if (session == null || !session.sessionType.isRaceLike) {
                flowOf<ChampionshipBaseLoad>(ChampionshipBaseLoad.Idle)
            } else {
                flow<ChampionshipBaseLoad> {
                    emit(ChampionshipBaseLoad.Loading)
                    emit(loadBase(session))
                }
            }
        }
        .shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

    internal val state: StateFlow<ChampionshipUiState> = combine(base, live) { base, live -> ChampionshipMapper.state(base, live) }
        .conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChampionshipUiState.Loading)

    fun retry() {
        retries.value = retries.value + 1
    }

    private suspend fun loadBase(session: LiveSessionInfo): ChampionshipBaseLoad = withContext(Dispatchers.IO) {
        val date = sessionDate(session)
        val season = (date?.year ?: session.path?.take(4)?.toIntOrNull() ?: Year.now().value).toString()
        coroutineScope {
            val drivers = async { f1Repository.getDriverStandings(season) }
            val constructors = async { f1Repository.getConstructorStandings(season) }
            val lastResults = async { f1Repository.getLastRaceResults(season) }
            val schedule = async { f1Repository.getAllRaces(season) }

            val driverList = drivers.await().getOrNull()
            val constructorList = constructors.await().getOrNull()
            val last = lastResults.await()
            if (driverList.isNullOrEmpty() || constructorList == null || last.isFailure) {
                return@coroutineScope ChampionshipBaseLoad.Failed
            }
            val lastRace = last.getOrNull()
            val round = schedule.await().getOrNull()?.let { liveMeetingRound(session, it) }
            val sprintDone = session.sessionType == LiveSessionType.SPRINT && round != null &&
                f1Repository.getSprintResultsForRound(season, round.toString()).getOrNull().orEmpty().isNotEmpty()
            ChampionshipBaseLoad.Loaded(
                ChampionshipBase(
                    drivers = driverList,
                    constructors = constructorList,
                    includesSession = standingsIncludeSession(
                        liveRound = round,
                        lastResultsRound = lastRace?.round?.toIntOrNull(),
                        lastResultsDate = parseDate(lastRace?.date),
                        sessionDate = date,
                        sprintResultsExist = sprintDone,
                    ),
                ),
            )
        }
    }

    private fun sameSession(old: LiveSessionInfo?, new: LiveSessionInfo?): Boolean {
        if (old == null || new == null) return old == new
        return old.meetingName == new.meetingName && old.sessionName == new.sessionName &&
            old.sessionType == new.sessionType && old.startDate == new.startDate
    }
}

// Page.

private val ChangeWidth = 30.dp

/** Lines of the drivers' card under its top three: the state of the lead, then P4 onwards. */
private sealed interface DriverLine {
    data class Lead(val note: String?, val text: String) : DriverLine
    data class Standing(val row: ChampionshipRow) : DriverLine
}

/**
 * Drivers' and constructors' championships as they would stand if the live race or sprint ended
 * now, with loading, error and quiet notice states. Reads the live state without connecting. The
 * leaders lead their cards: the top three drivers' photos, and the leading team's car.
 */
@Composable
internal fun ChampionshipPage(
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    viewModel: LiveChampionshipViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        when (val current = state) {
            ChampionshipUiState.Loading -> loadingContent()
            is ChampionshipUiState.Notice -> item(key = "champ-notice", contentType = "notice") {
                NoticeCard(
                    title = current.title,
                    message = current.message,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            ChampionshipUiState.Error -> item(key = "champ-error", contentType = "notice") {
                NoticeCard(
                    title = "Standings unavailable",
                    message = "The standings before this race could not be loaded. Check your connection and try again.",
                    actionLabel = "Retry",
                    onAction = viewModel::retry,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            is ChampionshipUiState.Ready -> readyContent(current)
        }
    }
}

private fun LazyListScope.readyContent(state: ChampionshipUiState.Ready) {
    item(key = "champ-header", contentType = "header") {
        CardSectionHeader(title = state.title, first = true)
    }
    val drivers = state.drivers
    val top = drivers.take(3)
    if (top.size == 3) {
        item(key = "champ-top", contentType = "top-three") {
            DriversTopThree(top)
        }
        val lines = listOf<DriverLine>(DriverLine.Lead(state.subtitle, leadText(drivers))) + drivers.drop(3).map(DriverLine::Standing)
        cardRows(
            items = lines,
            key = { line ->
                when (line) {
                    is DriverLine.Lead -> "champ-lead"
                    is DriverLine.Standing -> "champ-driver-" + line.row.key
                }
            },
            contentType = "champ-row",
            continues = true,
            separator = RowSeparator.PhotoGap,
            animatePlacement = true,
        ) { line ->
            when (line) {
                is DriverLine.Lead -> LeadRow(line.note, line.text)
                is DriverLine.Standing -> ChampionshipRowView(line.row, driver = true)
            }
        }
    } else {
        cardRows(items = drivers, key = { "champ-driver-" + it.key }, contentType = "champ-row", animatePlacement = true) { row ->
            ChampionshipRowView(row, driver = true)
        }
    }
    item(key = "champ-teams-header", contentType = "header") {
        CardSectionHeader(title = "Constructors", action = if (state.official) "Official" else "Projected")
    }
    val leader = state.teams.firstOrNull()
    if (leader != null) {
        cardTop(key = "champ-team-photo", contentType = "team-photo") {
            TeamPhoto(team = rememberTeam(leader.title, leader.teamColor.takeIf { it != Color.Unspecified }))
        }
    }
    cardRows(
        items = state.teams,
        key = { "champ-team-" + it.key },
        contentType = "champ-row",
        continues = leader != null,
        animatePlacement = true,
    ) { row ->
        ChampionshipRowView(row, driver = false)
    }
}

/** The top three drivers as a top-three card: photos, names, and points with the live points scored. */
@Composable
private fun DriversTopThree(top: List<ChampionshipRow>) {
    val entries = remember(top) {
        top.map { row ->
            val driver = championshipDriver(row)
            TopThreeEntry(
                driver = driver,
                position = row.rank,
                name = driver.shortName(),
                figure = buildString {
                    append(formatPoints(row.points)).append(" pts")
                    row.sessionPoints?.takeIf { it > 0.0 }?.let { append("  +").append(formatPoints(it)) }
                },
            )
        }
    }
    CardTopFrame {
        TopThreeCard(entries = entries)
    }
}

/** A championship line as the app's driver visual: by its standings id, else by its code. */
private fun championshipDriver(row: ChampionshipRow): DriverVisual {
    val id = row.key.takeIf { !it.startsWith("car-") }
    return resolveDriver(
        number = null,
        code = row.title.takeIf { it.length == 3 },
        driverId = id,
        givenName = null,
        familyName = null,
        teamId = null,
        teamName = null,
        fallbackColor = row.teamColor.takeIf { it != Color.Unspecified },
    ).canonical()
}

/** How the lead stands: who leads and by how much, or who has taken it. */
private fun leadText(drivers: List<ChampionshipRow>): String {
    val leader = drivers.getOrNull(0) ?: return ""
    val second = drivers.getOrNull(1) ?: return ""
    val leaderName = championshipDriver(leader).shortName()
    val gap = leader.points - second.points
    val unit = if (gap == 1.0) "pt" else "pts"
    return when {
        leader.rankChange > 0 -> "$leaderName takes the lead by ${formatPoints(gap)} $unit"
        gap == 0.0 -> "$leaderName and ${championshipDriver(second).shortName()} level on points"
        else -> "$leaderName leads by ${formatPoints(gap)} $unit"
    }
}

/** The state of the lead, under the note on what the table counts (such as "After lap 30 of 58"). */
@Composable
private fun LeadRow(note: String?, text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(text = text, style = BoxTheme.type.cardTitle, color = BoxTheme.colors.text, maxLines = 1)
        if (note != null) Text(text = note, style = BoxTheme.type.label, color = BoxTheme.colors.text2, maxLines = 1)
    }
}

private fun LazyListScope.loadingContent() {
    item(key = "champ-header-loading", contentType = "header") {
        CardSectionHeader(title = "If the race ended now", first = true)
    }
    item(key = "champ-top-loading", contentType = "top-three") {
        CardTopFrame { TopThreeCardSkeleton(title = false) }
    }
    cardRows(items = List(6) { it }, contentType = "champ-skeleton", continues = true) { _ ->
        RankingRowSkeleton()
    }
}

/**
 * One driver or team of the projected standings as the shared [RankingRow]: the driver (or the
 * team's logo) on the team colour, the place, the name over the place in the session, the change
 * against the standings before the session and the points (with the points scored now), and a close
 * fight with the row above beneath.
 */
@Composable
private fun ChampionshipRowView(row: ChampionshipRow, driver: Boolean) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val note = row.fightNote
    val color = row.teamColor.takeIf { it != Color.Unspecified }
    val visual = if (driver) remember(row.key, row.title) { championshipDriver(row) } else null
    val team = if (driver) null else rememberTeam(row.title, color)
    RankingRow(
        title = visual?.fullName?.ifBlank { null } ?: row.title,
        photo = if (visual != null) RowPhoto.Driver(visual) else RowPhoto.Team(team, label = row.title.take(3)),
        lead = row.rank.toString(),
        subtitle = rowSubtitle(if (driver) visual?.teamName else null, row.sessionStatus),
        size = if (note != null) RowSize.Tall else RowSize.Regular,
        below = if (note != null) {
            { Text(text = note, style = type.caption, color = colors.textSoft, maxLines = 1) }
        } else {
            null
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.width(ChangeWidth), contentAlignment = Alignment.CenterEnd) {
                    PositionChange(
                        delta = row.rankChange,
                        style = type.timingSmall.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold),
                    )
                }
                RowFigure(
                    value = formatPoints(row.points),
                    caption = row.sessionPoints?.takeIf { it > 0.0 }?.let { "+" + formatPoints(it) },
                )
            }
        },
    )
}

