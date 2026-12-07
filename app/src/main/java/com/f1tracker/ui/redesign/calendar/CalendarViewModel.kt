package com.f1tracker.ui.redesign.calendar

import androidx.lifecycle.ViewModel
import com.f1tracker.ui.design.paddock.inSeason
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.models.Race
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.data.multiviewer.CircuitRepository
import com.f1tracker.data.openf1.OpenF1Repository
import com.f1tracker.data.repository.F1Repository
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.PodiumEntry
import com.f1tracker.ui.redesign.round.RoundViewModel
import com.f1tracker.ui.redesign.round.WeekendSession
import com.f1tracker.ui.redesign.round.countryName
import com.f1tracker.ui.redesign.round.isFinished
import com.f1tracker.ui.redesign.round.meetingFor
import com.f1tracker.ui.redesign.round.raceStart
import com.f1tracker.ui.redesign.round.resolveDriver
import com.f1tracker.ui.redesign.round.safeCircuit
import com.f1tracker.ui.redesign.round.safeDate
import com.f1tracker.ui.redesign.round.safeLocality
import com.f1tracker.ui.redesign.round.safeName
import com.f1tracker.ui.redesign.round.safeTime
import com.f1tracker.ui.redesign.round.weekendSessions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.Year
import javax.inject.Inject

/** One round of the season calendar. */
data class CalendarRound(
    val season: String,
    val round: String,
    val raceName: String,
    val country: String,
    val locality: String,
    val raceStart: Instant?,
    val sessions: List<WeekendSession>,
    val isSprintWeekend: Boolean,
    val finished: Boolean,
    /** False when the source gives only the race date; [raceStart] then holds noon UTC. */
    val raceTimeKnown: Boolean = true,
    /** False when the race or another listed session has a date but no start time yet. */
    val sessionTimesKnown: Boolean = true,
)

/** The season calendar with the round to feature at the top. */
data class CalendarSeason(
    val season: String,
    val rounds: List<CalendarRound>,
    /** Current or next round; null once the season is over. */
    val featured: CalendarRound?,
) {
    val doneCount: Int get() = rounds.count { it.finished }
}

/**
 * Seasons offered by the season picker, newest first, and [current], the season in progress or
 * most recently completed. [seasons] may start with the next season once its schedule is out.
 */
data class SeasonOptions(val seasons: List<String>, val current: String) {
    companion object {
        /** First World Championship season, where the Jolpica archive begins. */
        const val FIRST_SEASON = 1950

        /** Every season from [latest] back to [FIRST_SEASON]. */
        fun range(latest: Int, current: Int): SeasonOptions =
            SeasonOptions((latest downTo FIRST_SEASON).map { it.toString() }, current.toString())
    }
}

/** The first round of the season after the current one, once that season's calendar is out. */
data class NextSeasonOpener(
    val season: String,
    val round: String,
    val raceName: String,
    val country: String,
    val start: Instant,
    val totalRounds: Int,
)

/** The podium of a finished round, for the calendar's latest result. */
data class RoundPodium(val round: String, val entries: List<PodiumEntry>)

/** Loads a season's rounds, their winners and the circuit map of the featured round. */
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val repository: F1Repository,
    private val openF1: OpenF1Repository,
    private val circuits: CircuitRepository,
) : ViewModel() {

    private val currentYear = Year.now().value

    private val _seasonOptions = MutableStateFlow(SeasonOptions.range(latest = currentYear, current = currentYear))

    /**
     * Seasons offered by the season picker. Until the first calendar loads, the range ends at the
     * calendar year; afterwards it is derived from the schedules the API returns.
     */
    val seasonOptions: StateFlow<SeasonOptions> = _seasonOptions.asStateFlow()

    /** True once the current season and the availability of the next one are known. */
    private var rangeResolved = false
    private var rangeJob: Job? = null

    private val _selectedSeason = MutableStateFlow(currentYear.toString())
    val selectedSeason: StateFlow<String> = _selectedSeason.asStateFlow()

    private val _calendar = MutableStateFlow<LoadState<CalendarSeason>>(LoadState.Loading)
    val calendar: StateFlow<LoadState<CalendarSeason>> = _calendar.asStateFlow()

    private val _winners = MutableStateFlow<LoadState<Map<String, DriverVisual>>>(LoadState.Loading)

    /** Winner of each completed round, keyed by round number. */
    val winners: StateFlow<LoadState<Map<String, DriverVisual>>> = _winners.asStateFlow()

    private val _latestPodium = MutableStateFlow<LoadState<RoundPodium>>(LoadState.Loading)

    /** The podium of the shown season's most recent finished round. */
    val latestPodium: StateFlow<LoadState<RoundPodium>> = _latestPodium.asStateFlow()

    private val _nextOpener = MutableStateFlow<NextSeasonOpener?>(null)

    /** The opening round of the season after the current one, once its calendar is published. */
    val nextOpener: StateFlow<NextSeasonOpener?> = _nextOpener.asStateFlow()

    private val _featuredMap = MutableStateFlow<LoadState<CircuitGeometry>>(LoadState.Loading)
    val featuredMap: StateFlow<LoadState<CircuitGeometry>> = _featuredMap.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(currentYear.toString())
    }

    /** Shows the calendar of [season]. */
    fun selectSeason(season: String) {
        if (season == _selectedSeason.value && _calendar.value !is LoadState.Failed) return
        load(season)
    }

    /** Reloads the selected season. */
    fun retry() = load(_selectedSeason.value)

    /** Reloads the winners of the shown season. */
    fun retryWinners() {
        val season = (_calendar.value as? LoadState.Ready)?.value?.season ?: return
        _winners.value = LoadState.Loading
        viewModelScope.launch { loadWinners(season) }
    }

    /**
     * Loads the calendar of [season]. The first load of the calendar year also settles the season
     * range: when that year has no schedule yet it falls back to the previous season, and the
     * season shown becomes the current season of the picker.
     */
    private fun load(season: String) {
        loadJob?.cancel()
        _selectedSeason.value = season
        _calendar.value = LoadState.Loading
        _winners.value = LoadState.Loading
        _latestPodium.value = LoadState.Loading
        _featuredMap.value = LoadState.Loading
        val settlesRange = !rangeResolved && season == currentYear.toString()
        loadJob = viewModelScope.launch {
            var shownSeason = season
            var result = repository.getAllRaces(season)
            val requestedIsEmpty = result.getOrNull()?.isEmpty() == true
            if (settlesRange && result.getOrNull().isNullOrEmpty()) {
                // The new season's calendar is not published yet; show the season that just ended.
                val previous = (season.toInt() - 1).toString()
                val fallback = repository.getAllRaces(previous)
                if (!fallback.getOrNull().isNullOrEmpty()) {
                    shownSeason = previous
                    result = fallback
                    _selectedSeason.value = previous
                }
            }
            val races = result.getOrNull()
            if (settlesRange && !races.isNullOrEmpty()) {
                settleSeasonRange(
                    current = shownSeason.toInt(),
                    nextKnownEmpty = shownSeason != season && requestedIsEmpty,
                )
            }
            if (races == null) {
                _calendar.value = LoadState.Failed("Could not load the $shownSeason calendar.")
                _winners.value = LoadState.Empty
                _latestPodium.value = LoadState.Empty
                _featuredMap.value = LoadState.Empty
                return@launch
            }
            if (races.isEmpty()) {
                _calendar.value = LoadState.Empty
                _winners.value = LoadState.Empty
                _latestPodium.value = LoadState.Empty
                _featuredMap.value = LoadState.Empty
                return@launch
            }
            val now = Instant.now()
            val rounds = races.map { it.toCalendarRound(shownSeason, now) }
            val featuredIndex = rounds.indexOfFirst { !it.finished }
            val featured = rounds.getOrNull(featuredIndex)
            _calendar.value = LoadState.Ready(CalendarSeason(shownSeason, rounds, featured))
            launch { loadWinners(shownSeason) }
            val latest = rounds.lastOrNull { it.finished }
            if (latest != null) launch { loadPodium(shownSeason, latest.round) } else _latestPodium.value = LoadState.Empty
            if (featured != null) {
                launch { loadFeaturedMap(races[featuredIndex]) }
            } else {
                _featuredMap.value = LoadState.Empty
            }
        }
    }

    /**
     * Fixes the picker range on [current], the newest season with a published schedule, then
     * offers the following season as well once its schedule is published. [nextKnownEmpty] skips
     * the request when the following season was just requested and came back empty.
     */
    private fun settleSeasonRange(current: Int, nextKnownEmpty: Boolean) {
        rangeResolved = true
        _seasonOptions.value = SeasonOptions.range(latest = current, current = current)
        if (nextKnownEmpty) return
        val next = current + 1
        rangeJob?.cancel()
        rangeJob = viewModelScope.launch {
            val races = repository.getAllRaces(next.toString()).getOrNull().orEmpty()
            if (races.isNotEmpty()) {
                _seasonOptions.value = SeasonOptions.range(latest = next, current = current)
                val first = races.first()
                val start = first.raceStart()
                if (start != null) {
                    @Suppress("USELESS_CAST")
                    _nextOpener.value = NextSeasonOpener(
                        season = next.toString(),
                        round = (first.round as String?).orEmpty().ifBlank { "1" },
                        raceName = first.safeName(),
                        country = first.countryName(),
                        start = start,
                        totalRounds = races.size,
                    )
                }
            }
        }
    }

    private suspend fun loadWinners(season: String) {
        repository.getSeasonWinners(season)
            .onSuccess { races ->
                val map = races.mapNotNull { race ->
                    @Suppress("USELESS_CAST")
                    val round = race.round as String? ?: return@mapNotNull null
                    val winner = race.results?.firstOrNull() ?: return@mapNotNull null
                    round to resolveDriver(winner).inSeason(season)
                }.toMap()
                _winners.value = if (map.isEmpty()) LoadState.Empty else LoadState.Ready(map)
            }
            .onFailure { _winners.value = LoadState.Failed("Could not load the winners.") }
    }

    private suspend fun loadPodium(season: String, round: String) {
        val result = repository.getRaceResultsForRound(season, round)
        val race = result.getOrNull()
        _latestPodium.value = when {
            race != null -> {
                val podium = RoundViewModel.classify(season, race.safeName(), race.results.orEmpty()).podium
                if (podium.size == 3) LoadState.Ready(RoundPodium(round, podium)) else LoadState.Empty
            }
            result.isFailure -> LoadState.Failed("Could not load the podium.")
            else -> LoadState.Empty
        }
    }

    private suspend fun loadFeaturedMap(race: Race) {
        val meeting = openF1.meetingFor(race).getOrNull()
        val key = meeting?.circuitKey
        val year = race.safeDate()?.take(4)?.toIntOrNull()
        if (key == null || year == null) {
            _featuredMap.value = LoadState.Empty
            return
        }
        circuits.geometry(key, year)
            .onSuccess { geometry ->
                _featuredMap.value = if (geometry == null || geometry.outline.size < 2) LoadState.Empty else LoadState.Ready(geometry)
            }
            .onFailure { _featuredMap.value = LoadState.Failed("Map unavailable") }
    }

    private fun Race.toCalendarRound(season: String, now: Instant): CalendarRound {
        @Suppress("USELESS_CAST")
        val roundNumber = (round as String?).orEmpty()
        return CalendarRound(
            season = season,
            round = roundNumber,
            raceName = safeName(),
            country = countryName(),
            locality = safeCircuit()?.safeLocality().orEmpty(),
            raceStart = raceStart(),
            sessions = weekendSessions(),
            isSprintWeekend = sprint != null,
            finished = isFinished(now),
            raceTimeKnown = safeTime() != null,
            sessionTimesKnown = safeTime() != null && listOfNotNull(
                firstPractice,
                secondPractice,
                thirdPractice,
                sprintQualifying,
                sprint,
                qualifying,
            ).filter { it.safeDate() != null }.all { it.safeTime() != null },
        )
    }
}
