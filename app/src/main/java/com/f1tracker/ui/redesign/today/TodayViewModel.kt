@file:Suppress("USELESS_CAST")

package com.f1tracker.ui.redesign.today

import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.fantasy.FantasyRepository
import com.f1tracker.data.live.LapCount
import com.f1tracker.data.live.LiveTimingDriver
import com.f1tracker.data.live.LiveTimingRepository
import com.f1tracker.data.live.LiveSessionStatus
import com.f1tracker.data.live.LiveTimingState
import com.f1tracker.data.live.RadioSpeech
import com.f1tracker.data.live.TeamRadioAnalyzer
import com.f1tracker.data.local.DriverInfo
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.data.models.DriverStanding
import com.f1tracker.data.models.Race
import com.f1tracker.data.models.WeatherIcon
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.data.multiviewer.CircuitRepository
import com.f1tracker.data.openf1.OpenF1Meeting
import com.f1tracker.data.openf1.OpenF1Repository
import com.f1tracker.data.openf1.OpenF1Session
import com.f1tracker.data.openf1.OpenF1TeamRadio
import com.f1tracker.data.openf1.RaceStoryBuilder
import com.f1tracker.data.repository.F1Repository
import com.f1tracker.ui.design.components.WeatherCondition
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.PodiumEntry
import com.f1tracker.ui.redesign.round.RoundViewModel
import com.f1tracker.ui.redesign.round.SessionKind
import com.f1tracker.ui.redesign.round.TeamVisual
import com.f1tracker.ui.redesign.round.WeekendSession
import com.f1tracker.ui.redesign.round.countryName
import com.f1tracker.ui.redesign.round.formatLapTime
import com.f1tracker.ui.redesign.round.formatPoints
import com.f1tracker.ui.redesign.round.formatRaceTime
import com.f1tracker.ui.redesign.round.isFinished
import com.f1tracker.ui.redesign.round.kind
import com.f1tracker.ui.redesign.round.meetingFor
import com.f1tracker.ui.redesign.round.parseGmtOffset
import com.f1tracker.ui.redesign.round.parseHexColor
import com.f1tracker.ui.redesign.round.parseOpenF1Instant
import com.f1tracker.ui.redesign.round.raceStart
import com.f1tracker.ui.redesign.round.resolveDriver
import com.f1tracker.ui.redesign.round.resolveTeam
import com.f1tracker.ui.redesign.round.safeCircuit
import com.f1tracker.ui.redesign.round.safeDate
import com.f1tracker.ui.redesign.round.safeFamilyName
import com.f1tracker.ui.redesign.round.safeGivenName
import com.f1tracker.ui.redesign.round.safeId
import com.f1tracker.ui.redesign.round.safeCode
import com.f1tracker.ui.redesign.round.safeName
import com.f1tracker.ui.redesign.round.shortRaceName
import com.f1tracker.ui.redesign.round.weekendSessions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.Year
import java.util.Locale
import javax.inject.Inject

/** The race weekend featured on the Today tab. */
data class TodayRace(
    val season: String,
    val round: String,
    val totalRounds: Int,
    val raceName: String,
    val circuitName: String,
    val country: String,
    val sessions: List<WeekendSession>,
)

/** What the Today tab shows: a race weekend, or the off-season after the final race. */
sealed interface TodayMode {
    data class Weekend(val race: TodayRace) : TodayMode
    data class OffSeason(val season: String, val nextSeason: String) : TodayMode
}

/** Forecast for one session. */
data class SessionForecast(val temperature: Int, val rainChance: Int, val condition: WeatherCondition) {
    /** Pill text such as "27°C, dry" or "19°C, 60% rain". */
    val text: String get() = if (rainChance < 20) "$temperature°C, dry" else "$temperature°C, $rainChance% rain"
}

/** Top three of a finished session. */
data class SessionTop(val entries: List<PodiumEntry>, val meta: String?)

/** One team in the championship summary; [symbolUrl] is the team's white logo. */
data class TeamStanding(val position: Int, val team: TeamVisual, val points: String, val symbolUrl: String? = null)

/**
 * Championship summary after the latest round: the top three of each championship and the
 * leaders' margins over second place, such as "111".
 */
data class ChampionshipSummary(
    val round: String?,
    val drivers: List<PodiumEntry>,
    val teams: List<TeamStanding>,
    val driversLead: String? = null,
    val teamsLead: String? = null,
)

/** Podium of the most recent race. */
data class LastRaceSummary(
    val season: String,
    val round: String,
    val raceName: String,
    val country: String,
    val date: Instant?,
    val podium: List<PodiumEntry>,
)

/**
 * The team radio clip featured on the Today tab. [speechStartMs] and [speechEndMs] bound the
 * spoken part of the clip, which is the only part played.
 */
data class FeaturedRadio(
    val url: String,
    val driver: DriverVisual,
    val context: String,
    val season: String,
    val round: String,
    val speechStartMs: Long = 0L,
    val speechEndMs: Long? = null,
)

/** One car of the live top three on the race card. */
data class LiveLeader(
    val position: Int,
    val code: String,
    val lastName: String?,
    val teamColor: Color?,
    val logoUrl: String?,
    /**
     * Gap to the leader, such as "+4.512" or "+1 lap". For the leader of a session classified by
     * lap time it is the best lap; null when the feed has no figure.
     */
    val gap: String?,
    val retired: Boolean,
    /** Headshot, race number art and team of the driver, for designs that show portraits. */
    val visual: DriverVisual? = null,
)

/** Live top three of the session under way, with the race's lap count. */
data class LiveTop(
    val leaders: List<LiveLeader>,
    /** Current and scheduled laps of a race or sprint; null in sessions classified by lap time. */
    val lap: LapCount?,
    /** True for a race or sprint, classified by position and gaps. */
    val raceLike: Boolean,
    /** True once the feed has shown the chequered flag: the order is the provisional result. */
    val finished: Boolean = false,
)

/** One F1 Fantasy pick. */
data class FantasyPick(
    val id: String,
    val name: String,
    val kind: String,
    val teamColorHex: String?,
    val price: String,
    val points: String,
    val picked: String,
)

/** First race of the next season, once its calendar is published. */
data class SeasonOpener(
    val season: String,
    val round: String,
    val raceName: String,
    val country: String,
    val start: Instant,
    /** Rounds in the next season's calendar, when known. */
    val totalRounds: Int? = null,
)

/** Champions of a finished season. */
data class FinaleSummary(
    val season: String,
    val champion: DriverVisual,
    val points: String,
    val wins: String,
    /** Points over the runner-up, such as "+111"; null when unknown. */
    val margin: String?,
    val runnerUp: String?,
    val constructor: TeamVisual?,
    val constructorPoints: String?,
    val nextSeason: String,
    val opener: SeasonOpener?,
)

/** Loads everything the Today tab shows and keeps it current as sessions start and end. */
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val repository: F1Repository,
    private val openF1: OpenF1Repository,
    private val circuits: CircuitRepository,
    private val fantasyRepository: FantasyRepository,
    private val liveTiming: LiveTimingRepository,
    private val radioAnalyzer: TeamRadioAnalyzer,
) : ViewModel() {

    private val _mode = MutableStateFlow<LoadState<TodayMode>>(LoadState.Loading)
    val mode: StateFlow<LoadState<TodayMode>> = _mode.asStateFlow()

    private val _geometry = MutableStateFlow<LoadState<CircuitGeometry>>(LoadState.Loading)
    val geometry: StateFlow<LoadState<CircuitGeometry>> = _geometry.asStateFlow()

    private val _forecast = MutableStateFlow<Map<SessionKind, SessionForecast>>(emptyMap())
    val forecast: StateFlow<Map<SessionKind, SessionForecast>> = _forecast.asStateFlow()

    private val _weekendTops = MutableStateFlow<Map<SessionKind, LoadState<SessionTop>>>(emptyMap())
    val weekendTops: StateFlow<Map<SessionKind, LoadState<SessionTop>>> = _weekendTops.asStateFlow()

    private val _championship = MutableStateFlow<LoadState<ChampionshipSummary>>(LoadState.Loading)

    private val _lastRace = MutableStateFlow<LoadState<LastRaceSummary>>(LoadState.Loading)
    val lastRace: StateFlow<LoadState<LastRaceSummary>> = _lastRace.asStateFlow()

    /**
     * Championship standings. The standings feed can report the next round as soon as its
     * qualifying is published, so the round shown is capped at the last race with results.
     */
    val championship: StateFlow<LoadState<ChampionshipSummary>> =
        combine(_championship, _lastRace) { standings, last ->
            val summary = (standings as? LoadState.Ready)?.value ?: return@combine standings
            val lastRace = (last as? LoadState.Ready)?.value ?: return@combine standings
            val shown = summary.round?.toIntOrNull()
            val finished = lastRace.round.toIntOrNull()
            if (lastRace.season == season && shown != null && finished != null && finished < shown) {
                LoadState.Ready(summary.copy(round = finished.toString()))
            } else {
                standings
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, LoadState.Loading)

    private val _radio = MutableStateFlow<LoadState<FeaturedRadio>>(LoadState.Loading)
    val radio: StateFlow<LoadState<FeaturedRadio>> = _radio.asStateFlow()

    private val _fantasy = MutableStateFlow<LoadState<List<FantasyPick>>>(LoadState.Loading)
    val fantasy: StateFlow<LoadState<List<FantasyPick>>> = _fantasy.asStateFlow()

    private val _finale = MutableStateFlow<LoadState<FinaleSummary>>(LoadState.Loading)
    val finale: StateFlow<LoadState<FinaleSummary>> = _finale.asStateFlow()

    private var races: List<Race> = emptyList()
    private var season: String = Year.now().value.toString()
    private var featured: Race? = null
    private var meeting: OpenF1Meeting? = null
    private var meetingSessions: List<OpenF1Session> = emptyList()
    private var finishedCount = -1

    /** Sessions the live feed reported over before their scheduled end, by kind and start. */
    private val endedByFeed = HashMap<Pair<SessionKind, Instant>, Instant>()

    private val _labGeometry = MutableStateFlow<LoadState<CircuitGeometry>>(LoadState.Loading)

    /** The circuit of the design lab's recorded weekend, loaded on first use. */
    val labGeometry: StateFlow<LoadState<CircuitGeometry>> = _labGeometry.asStateFlow()
    private var labGeometryRequested = false

    /** Loads the outline of the design lab's circuit once. */
    fun loadLabGeometry(circuitKey: Int, year: Int) {
        if (labGeometryRequested) return
        labGeometryRequested = true
        viewModelScope.launch {
            circuits.geometry(circuitKey, year)
                .onSuccess { geometry ->
                    _labGeometry.value = if (geometry == null || geometry.outline.size < 2) LoadState.Empty else LoadState.Ready(geometry)
                }
                .onFailure { _labGeometry.value = LoadState.Failed("Map unavailable") }
        }
    }

    private val _finishedTop = MutableStateFlow<LiveTop?>(null)

    /** Top three of the race as the feed classified it at the flag, for the finished race card. */
    val finishedTop: StateFlow<LiveTop?> = _finishedTop.asStateFlow()

    /** Sessions whose top three comes from the live feed until the official results are out. */
    private val provisionalTops = HashSet<SessionKind>()
    private var loadJob: Job? = null

    /** True while the Today screen is shown and the app is in the foreground. */
    private val screenVisible = MutableStateFlow(false)

    /** Session under way on the race card, or null when the card shows no live session. */
    private val heroLiveSession = MutableStateFlow<WeekendSession?>(null)

    /** True while this screen holds the live timing connection; changed on the main thread only. */
    private var holdingLiveTiming = false

    /**
     * Live top three of the session on the race card, or null when the live feed has no data for
     * that session. Data left from another session is ignored.
     */
    val liveTop: StateFlow<LiveTop?> =
        combine(liveTiming.state, heroLiveSession) { state, session -> session?.let { liveTopOf(state, it) } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        load()
        viewModelScope.launch {
            while (true) {
                delay(TICK_MS)
                onTick()
            }
        }
        // Holds the shared live timing connection only while the screen is visible and the race
        // card shows a live session.
        viewModelScope.launch {
            combine(screenVisible, heroLiveSession) { visible, session -> visible && session != null }
                .distinctUntilChanged()
                .collect { hold -> holdLiveTiming(hold) }
        }
        // The timetable only estimates when a session ends. Once the feed shows the chequered
        // flag, the session ends on the race card even if its estimated end is still ahead.
        viewModelScope.launch {
            combine(liveTiming.state, heroLiveSession) { state, session -> session?.takeIf { feedEnded(state, it) } }
                .distinctUntilChanged()
                .collect { session -> if (session != null) endSession(session) }
        }
    }

    /** Reports whether the Today screen is visible, that is composed and in the foreground. */
    fun setScreenVisible(visible: Boolean) {
        screenVisible.value = visible
    }

    /** Reports the session under way on the race card, or null when none is. */
    fun setLiveSession(session: WeekendSession?) {
        heroLiveSession.value = session
    }

    /** Takes or releases this screen's hold on the live timing connection, at most one at a time. */
    private fun holdLiveTiming(hold: Boolean) {
        if (hold == holdingLiveTiming) return
        holdingLiveTiming = hold
        if (hold) liveTiming.connect() else liveTiming.disconnect()
    }

    override fun onCleared() {
        holdLiveTiming(false)
        super.onCleared()
    }

    /** Reloads every block. */
    fun load() {
        loadJob?.cancel()
        _mode.value = LoadState.Loading
        _geometry.value = LoadState.Loading
        _forecast.value = emptyMap()
        _weekendTops.value = emptyMap()
        _championship.value = LoadState.Loading
        _lastRace.value = LoadState.Loading
        _radio.value = LoadState.Loading
        _fantasy.value = LoadState.Loading
        _finale.value = LoadState.Loading
        meeting = null
        meetingSessions = emptyList()
        finishedCount = -1
        loadJob = viewModelScope.launch {
            val currentYear = Year.now().value
            var seasonYear = currentYear.toString()
            var result = repository.getAllRaces(seasonYear)
            if (result.getOrNull().isNullOrEmpty()) {
                // Before the new calendar is published the season that just ended is still current.
                val previous = (currentYear - 1).toString()
                val fallback = repository.getAllRaces(previous)
                if (!fallback.getOrNull().isNullOrEmpty()) {
                    seasonYear = previous
                    result = fallback
                }
            }
            val list = result.getOrNull()
            if (list == null) {
                _mode.value = LoadState.Failed("Could not load the season. Check your connection and try again.")
                return@launch
            }
            if (list.isEmpty()) {
                _mode.value = LoadState.Empty
                return@launch
            }
            races = list
            season = seasonYear
            val now = Instant.now()
            val next = list.firstOrNull { !it.isFinished(now) }
            featured = next

            launch { loadChampionship() }
            launch { loadLastRace() }
            if (next == null) {
                val nextSeason = (seasonYear.toInt() + 1).toString()
                _mode.value = LoadState.Ready(TodayMode.OffSeason(seasonYear, nextSeason))
                _geometry.value = LoadState.Empty
                _fantasy.value = LoadState.Empty
                launch { loadFinale(seasonYear, nextSeason) }
                launch { loadRadio() }
                return@launch
            }
            _finale.value = LoadState.Empty
            val todayRace = next.toTodayRace(seasonYear, list.size).withFeedEnds()
            _mode.value = LoadState.Ready(TodayMode.Weekend(todayRace))
            finishedCount = todayRace.sessions.count { it.isFinished(now) }
            launch { loadFantasy() }
            launch {
                meeting = openF1.meetingFor(next).getOrNull()
                meetingSessions = meeting?.meetingKey?.let { openF1.sessionsFor(it).getOrNull() }.orEmpty()
                launch { loadGeometry(next) }
                launch { loadForecast(next, todayRace) }
                launch { loadWeekendTops(todayRace, onlyMissing = false) }
                loadRadio()
            }
        }
    }

    private suspend fun onTick() {
        val next = featured ?: return
        val mode = (_mode.value as? LoadState.Ready)?.value as? TodayMode.Weekend ?: return
        val now = Instant.now()
        if (next.isFinished(now)) {
            load()
            return
        }
        val finished = mode.race.sessions.count { it.isFinished(now) }
        if (finished != finishedCount) {
            finishedCount = finished
            loadWeekendTops(mode.race, onlyMissing = true)
            loadRadio(silent = true)
        } else {
            val recent = mode.race.sessions.any { session ->
                session.isFinished(now) && Duration.between(session.end, now) < RESULT_RETRY_WINDOW &&
                    _weekendTops.value[session.kind].let { it is LoadState.Empty || it is LoadState.Failed }
            }
            val failed = _weekendTops.value.values.any { it is LoadState.Failed }
            if (recent || failed) loadWeekendTops(mode.race, onlyMissing = true)
        }
    }

    private fun Race.toTodayRace(season: String, total: Int): TodayRace {
        val roundNumber = (round as String?).orEmpty()
        return TodayRace(
            season = season,
            round = roundNumber,
            totalRounds = total,
            raceName = safeName(),
            circuitName = safeCircuit()?.safeName().orEmpty(),
            country = countryName(),
            sessions = weekendSessions(),
        )
    }

    private suspend fun loadGeometry(race: Race) {
        val key = meeting?.circuitKey
        val year = race.safeDate()?.take(4)?.toIntOrNull()
        if (key == null || year == null) {
            _geometry.value = LoadState.Empty
            return
        }
        circuits.geometry(key, year)
            .onSuccess { geometry ->
                _geometry.value = if (geometry == null || geometry.outline.size < 2) LoadState.Empty else LoadState.Ready(geometry)
            }
            .onFailure { _geometry.value = LoadState.Failed("Map unavailable") }
    }

    private suspend fun loadForecast(race: Race, todayRace: TodayRace) {
        val offset = parseGmtOffset(meeting?.gmtOffset) ?: return
        val location = race.safeCircuit()?.location ?: return
        val latitude = (location.lat as String?)?.toDoubleOrNull() ?: return
        val longitude = (location.long as String?)?.toDoubleOrNull() ?: return
        val response = repository.getWeather(latitude, longitude).getOrNull() ?: return
        val hourly = response.hourly
        // Open-Meteo returns hourly times in the circuit's local time zone.
        val times = hourly.time.map { text -> runCatching { LocalDateTime.parse(text).toInstant(offset) }.getOrNull() }
        val result = mutableMapOf<SessionKind, SessionForecast>()
        todayRace.sessions.forEach { session ->
            var best = -1
            var bestDiff = Long.MAX_VALUE
            times.forEachIndexed { index, instant ->
                if (instant == null) return@forEachIndexed
                val diff = kotlin.math.abs(Duration.between(instant, session.start).toMinutes())
                if (diff < bestDiff) {
                    bestDiff = diff
                    best = index
                }
            }
            if (best >= 0 && bestDiff <= 90) {
                val temperature = hourly.temperature.getOrNull(best)?.let { kotlin.math.round(it).toInt() } ?: return@forEach
                val rain = hourly.precipitationProbability.getOrNull(best) ?: 0
                val icon = WeatherIcon.fromWMOCode(hourly.weatherCode.getOrNull(best) ?: 0)
                val condition = when (icon) {
                    WeatherIcon.CLEAR, WeatherIcon.PARTLY_CLOUDY -> WeatherCondition.Clear
                    WeatherIcon.CLOUDY, WeatherIcon.OVERCAST, WeatherIcon.FOG -> WeatherCondition.Cloudy
                    else -> if (rain >= 20) WeatherCondition.Rain else WeatherCondition.Cloudy
                }
                result[session.kind] = SessionForecast(temperature, rain, condition)
            }
        }
        _forecast.value = result
    }

    private suspend fun loadWeekendTops(race: TodayRace, onlyMissing: Boolean) {
        val now = Instant.now()
        val finished = race.sessions.filter { it.isFinished(now) }
        if (finished.isEmpty()) return
        if (meetingSessions.isEmpty()) {
            val stored = meeting ?: featured?.let { openF1.meetingFor(it).getOrNull() }?.also { meeting = it }
            meetingSessions = stored?.meetingKey?.let { openF1.sessionsFor(it).getOrNull() }.orEmpty()
        }
        finished.forEach { session ->
            var current = _weekendTops.value[session.kind]
            if (onlyMissing && current is LoadState.Ready && session.kind !in provisionalTops) return@forEach
            // The feed's classification fills the gap while the official results are not out.
            if (current !is LoadState.Ready) {
                feedTopOf(session)?.let { provisional ->
                    provisionalTops += session.kind
                    current = LoadState.Ready(provisional)
                    _weekendTops.update { it + (session.kind to LoadState.Ready(provisional)) }
                }
            }
            if (current == null) _weekendTops.update { it + (session.kind to LoadState.Loading) }
            val sessionKey = meetingSessions.firstOrNull { it.kind() == session.kind }?.sessionKey
            if (sessionKey == null) {
                if (session.kind in provisionalTops) return@forEach
                _weekendTops.update { it + (session.kind to if (meetingSessions.isEmpty()) LoadState.Failed("Timing unavailable") else LoadState.Empty) }
                return@forEach
            }
            val top = openF1.sessionTopThree(sessionKey)
            val state: LoadState<SessionTop> = top.fold(
                onSuccess = { list ->
                    if (list.size < 3) {
                        LoadState.Empty
                    } else {
                        val leader = list.first()
                        val meta = when {
                            session.kind.isQualifying -> formatLapTime(leader.durationSeconds)?.let { "Pole $it" }
                            session.kind.isRace -> formatRaceTime(leader.durationSeconds)
                            else -> formatLapTime(leader.durationSeconds)?.let { "Fastest $it" }
                        }
                        LoadState.Ready(
                            SessionTop(
                                entries = list.take(3).map { entry ->
                                    PodiumEntry(resolveDriver(entry.driver), entry.position, "P${entry.position}")
                                },
                                meta = meta,
                            ),
                        )
                    }
                },
                onFailure = { LoadState.Failed("Results unavailable") },
            )
            if (state is LoadState.Ready) {
                provisionalTops -= session.kind
            } else if (session.kind in provisionalTops) {
                return@forEach
            }
            _weekendTops.update { it + (session.kind to state) }
        }
    }

    private suspend fun loadChampionship() {
        val (drivers, teams) = coroutineScope {
            val driversDeferred = async { repository.getDriverStandingsTable(season) }
            val teamsDeferred = async { repository.getConstructorStandingsTable(season) }
            driversDeferred.await() to teamsDeferred.await()
        }
        if (drivers.isFailure && teams.isFailure) {
            _championship.value = LoadState.Failed("Could not load the standings.")
            return
        }
        val driverList = drivers.getOrNull()
        val teamList = teams.getOrNull()
        val driverStandings = driverList?.driverStandings.orEmpty()
        val teamStandings = teamList?.constructorStandings.orEmpty()
        val driverEntries = driverStandings.take(3).mapIndexed { index, standing ->
            PodiumEntry(standing.visual(), standing.positionOr(index + 1), standing.pointsText())
        }
        val teamPoints = teamStandings.map { (it.points as String?)?.toDoubleOrNull() }
        val teamEntries = teamStandings.take(3).mapIndexed { index, standing ->
            val constructor = standing.constructor as com.f1tracker.data.models.Constructor?
            TeamStanding(
                position = (standing.position as String?)?.toIntOrNull() ?: (index + 1),
                team = resolveTeam(constructor?.constructorId, constructor?.name),
                points = teamPoints[index]?.let(::formatPoints) ?: "0",
                symbolUrl = constructor?.constructorId
                    ?.let { id -> runCatching { F1DataProvider.getTeamByApiId(id)?.symbolUrl }.getOrNull() }
                    ?.takeIf { it.isNotBlank() },
            )
        }
        if (driverEntries.size < 3 && teamEntries.size < 3) {
            _championship.value = LoadState.Empty
            return
        }
        val round = (driverList?.round as String?) ?: (teamList?.round as String?)
        _championship.value = LoadState.Ready(
            ChampionshipSummary(
                round = round,
                drivers = driverEntries,
                teams = teamEntries,
                driversLead = margin(driverStandings.getOrNull(0)?.pointsValue(), driverStandings.getOrNull(1)?.pointsValue()),
                teamsLead = margin(teamPoints.getOrNull(0), teamPoints.getOrNull(1)),
            ),
        )
    }

    /** The leader's margin over second place, such as "111"; null when either is unknown. */
    private fun margin(first: Double?, second: Double?): String? =
        if (first == null || second == null) null else formatPoints((first - second).coerceAtLeast(0.0))

    private suspend fun loadLastRace() {
        var lastSeason = season
        var result = repository.getLastRaceResults(season)
        if (result.getOrNull()?.results.isNullOrEmpty()) {
            val previous = (season.toIntOrNull() ?: Year.now().value) - 1
            val fallback = repository.getLastRaceResults(previous.toString())
            if (!fallback.getOrNull()?.results.isNullOrEmpty()) {
                result = fallback
                lastSeason = previous.toString()
            }
        }
        val race = result.getOrNull()
        if (race == null) {
            _lastRace.value = if (result.isFailure) LoadState.Failed("Could not load the last race.") else LoadState.Empty
            return
        }
        val classification = RoundViewModel.classify(lastSeason, race.safeName(), race.results.orEmpty())
        val podium = classification.podium
        if (podium.size < 3) {
            _lastRace.value = LoadState.Empty
            return
        }
        val round = (race.round as String?).orEmpty()
        _lastRace.value = LoadState.Ready(
            LastRaceSummary(
                season = lastSeason,
                round = round,
                raceName = race.safeName(),
                country = race.countryName(),
                date = race.raceStart(),
                podium = podium,
            ),
        )
    }

    /**
     * Features the latest clip of the most recent finished session, preferring the session
     * winner or pole sitter. Falls back to the race of the previous round between weekends.
     */
    private suspend fun loadRadio(silent: Boolean = false) {
        if (!silent || _radio.value !is LoadState.Ready) _radio.value = LoadState.Loading
        val now = Instant.now()
        val current = featured
        var target: Triple<OpenF1Session, Race, OpenF1Meeting?>? = null
        if (current != null) {
            val latest = meetingSessions
                .filter { session -> session.kind() != null && parseOpenF1Instant(session.dateEnd)?.isBefore(now) == true }
                .maxByOrNull { it.dateEnd ?: "" }
            if (latest != null) target = Triple(latest, current, meeting)
        }
        if (target == null) {
            val previous = races.lastOrNull { it.isFinished(now) } ?: run {
                _radio.value = LoadState.Empty
                return
            }
            val previousMeeting = openF1.meetingFor(previous).getOrNull()
            val sessions = previousMeeting?.meetingKey?.let { openF1.sessionsFor(it).getOrNull() }
            if (sessions == null) {
                if (_radio.value !is LoadState.Ready) _radio.value = LoadState.Failed("Team radio unavailable")
                return
            }
            val raceSession = sessions.lastOrNull { it.kind() == SessionKind.RACE } ?: sessions.lastOrNull { it.kind() != null }
            if (raceSession == null) {
                _radio.value = LoadState.Empty
                return
            }
            target = Triple(raceSession, previous, previousMeeting)
        }
        val (session, race, sessionMeeting) = target
        val sessionKey = session.sessionKey ?: run {
            _radio.value = LoadState.Empty
            return
        }
        val clipsResult = openF1.teamRadio(sessionKey)
        val clips = clipsResult.getOrNull()
        if (clips == null) {
            if (_radio.value !is LoadState.Ready) _radio.value = LoadState.Failed("Team radio unavailable")
            return
        }
        val usable = clips.filter { it.driverNumber != null && !it.recordingUrl.isNullOrBlank() }
        if (usable.isEmpty()) {
            if (!silent || _radio.value !is LoadState.Ready) _radio.value = LoadState.Empty
            return
        }
        val leader = openF1.sessionResult(sessionKey).getOrNull()?.firstOrNull { it.position == 1 }?.driverNumber
        // The session winner's or pole sitter's clips come first, then everyone's, newest first.
        val newestFirst = usable.sortedByDescending { it.date ?: "" }
        val candidates = (newestFirst.filter { it.driverNumber == leader } + newestFirst.filter { it.driverNumber != leader })
            .distinctBy { it.recordingUrl }
            .take(MAX_RADIO_CHECKS)
        val spoken = firstSpokenClip(candidates)
        if (spoken == null) {
            // Every clip checked is engine noise only; a silent clip is never featured.
            if (!silent || _radio.value !is LoadState.Ready) _radio.value = LoadState.Empty
            return
        }
        val (clip, speech) = spoken
        // "After pole" and "after the win" need the pole sitter's or winner's clip from the end of
        // the session, when the cool-down lap messages come in; an earlier clip of theirs is not one.
        val lastClipAt = usable.mapNotNull { parseOpenF1Instant(it.date) }.maxOrNull()
        val clipAt = parseOpenF1Instant(clip.date)
        val fromSessionEnd = clipAt != null && lastClipAt != null &&
            Duration.between(clipAt, lastClipAt) <= SESSION_END_RADIO_WINDOW
        val byLeader = leader != null && clip.driverNumber == leader && fromSessionEnd
        val drivers = openF1.drivers(sessionKey).getOrDefault(emptyList())
        val sessionDriver = drivers.firstOrNull { it.driverNumber == clip.driverNumber }?.let(RaceStoryBuilder::toSessionDriver)
        val visual = sessionDriver?.let(::resolveDriver) ?: resolveDriver(
            number = clip.driverNumber, code = null, driverId = null, givenName = null, familyName = null,
            teamId = null, teamName = null, fallbackFullName = "Car ${clip.driverNumber}",
        )
        val kind = session.kind()
        val place = sessionMeeting?.location?.takeIf { it.isNotBlank() } ?: shortRaceName(race.safeName())
        val context = when {
            byLeader && kind == SessionKind.QUALIFYING -> "after pole, $place"
            byLeader && kind == SessionKind.SPRINT_QUALIFYING -> "after sprint pole, $place"
            byLeader && kind == SessionKind.RACE -> "after the win, $place"
            byLeader && kind == SessionKind.SPRINT -> "after the sprint win, $place"
            else -> "${kind?.label ?: session.sessionName.orEmpty()}, $place"
        }
        val round = (race.round as String?).orEmpty()
        Log.i(RADIO_LOG_TAG, "Featured ${clip.recordingUrl}: speech ${speech.speechStartMs}-${speech.speechEndMs} ms, \"$context\"")
        _radio.value = LoadState.Ready(
            FeaturedRadio(
                url = clip.recordingUrl!!,
                driver = visual,
                context = context,
                season = race.safeDate()?.take(4) ?: season,
                round = round,
                speechStartMs = speech.speechStartMs.coerceAtLeast(0L),
                speechEndMs = speech.speechEndMs.takeIf { it > speech.speechStartMs },
            ),
        )
    }

    /**
     * The first of [candidates], in order, whose recording contains speech, with the spoken range;
     * null when none does or none can be analysed. The analyses run ahead of the one awaited, and
     * those still pending are cancelled once a clip with speech is found.
     */
    private suspend fun firstSpokenClip(candidates: List<OpenF1TeamRadio>): Pair<OpenF1TeamRadio, RadioSpeech>? = coroutineScope {
        val checks = candidates.mapNotNull { clip ->
            val url = clip.recordingUrl ?: return@mapNotNull null
            clip to async {
                try {
                    radioAnalyzer.analyze(url)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        }
        var found: Pair<OpenF1TeamRadio, RadioSpeech>? = null
        for ((clip, check) in checks) {
            val speech = check.await()
            if (speech != null && speech.hasSpeech) {
                found = clip to speech
                break
            }
        }
        checks.forEach { (_, check) -> check.cancel() }
        found
    }

    private suspend fun loadFantasy() {
        fantasyRepository.players()
            .onSuccess { players ->
                val picks = players
                    .filter { it.isActive }
                    .sortedWith(compareByDescending<com.f1tracker.data.fantasy.FantasyPlayer> { it.gamedayPoints }.thenByDescending { it.selectedPercentage })
                    .take(3)
                    .map { player ->
                        val name = if (player.isConstructor) {
                            resolveTeam(null, player.teamName).name
                        } else {
                            player.code?.let { code ->
                                F1DataProvider.getAllDrivers().firstOrNull { it.code.equals(code, ignoreCase = true) }?.familyName
                            } ?: player.displayName.substringAfterLast(' ')
                        }
                        val team = resolveTeam(null, player.teamName)
                        FantasyPick(
                            id = player.id,
                            name = name,
                            kind = if (player.isConstructor) "Constructor" else team.name.ifBlank { player.teamName },
                            teamColorHex = F1DataProvider.getTeamColorByName(player.teamName),
                            price = "$" + String.format(Locale.ROOT, "%.1f", player.price) + "M",
                            points = formatPoints(player.gamedayPoints),
                            picked = "${kotlin.math.round(player.selectedPercentage).toInt()}%",
                        )
                    }
                _fantasy.value = if (picks.isEmpty()) LoadState.Empty else LoadState.Ready(picks)
            }
            .onFailure { _fantasy.value = LoadState.Failed("Could not load F1 Fantasy.") }
    }

    private suspend fun loadFinale(season: String, nextSeason: String) = coroutineScope {
        val driversDeferred = async { repository.getDriverStandingsTable(season) }
        val teamsDeferred = async { repository.getConstructorStandingsTable(season) }
        val nextDeferred = async { repository.getAllRaces(nextSeason) }
        val drivers = driversDeferred.await()
        val standings = drivers.getOrNull()?.driverStandings.orEmpty()
        val champion = standings.firstOrNull()
        if (champion == null) {
            _finale.value = if (drivers.isFailure) LoadState.Failed("Could not load the champions.") else LoadState.Empty
            return@coroutineScope
        }
        val runnerUp = standings.getOrNull(1)
        val championPoints = champion.pointsValue()
        val margin = runnerUp?.pointsValue()?.let { second -> championPoints?.let { "+" + formatPoints(it - second) } }
        val constructorStanding = teamsDeferred.await().getOrNull()?.constructorStandings?.firstOrNull()
        val constructor = constructorStanding?.constructor as com.f1tracker.data.models.Constructor?
        val nextRaces = nextDeferred.await().getOrNull()
        val opener = nextRaces?.firstOrNull()?.let { race ->
            val start = race.raceStart() ?: return@let null
                SeasonOpener(nextSeason, (race.round as String?) ?: "1", race.safeName(), race.countryName(), start, totalRounds = nextRaces.size)
        }
        _finale.value = LoadState.Ready(
            FinaleSummary(
                season = season,
                champion = champion.visual(),
                points = champion.pointsText(),
                wins = (champion.wins as String?) ?: "0",
                margin = margin,
                runnerUp = (runnerUp?.driver as com.f1tracker.data.models.Driver?)?.safeFamilyName(),
                constructor = constructor?.let { resolveTeam(it.constructorId, it.name) },
                constructorPoints = (constructorStanding?.points as String?)?.toDoubleOrNull()?.let(::formatPoints),
                nextSeason = nextSeason,
                opener = opener,
            ),
        )
    }

    /**
     * Maps the live feed to the top three of [session], or null when the feed holds no data for
     * it: another kind of session, a session that started at another time, or fewer than three
     * classified cars.
     */
    private fun liveTopOf(state: LiveTimingState, session: WeekendSession): LiveTop? {
        val info = state.session ?: return null
        if (SessionKind.fromOpenF1(info.sessionName) != session.kind) return null
        val feedStart = feedStartOf(info.startDate, info.gmtOffset)
        if (feedStart != null && Duration.between(feedStart, session.start).abs() > LIVE_START_TOLERANCE) return null
        val classified = state.drivers
            .filter { it.showPosition && (it.position ?: 0) in 1..3 }
            .sortedBy { it.position }
            .distinctBy { it.position }
        if (classified.size < 3) return null
        val raceLike = info.sessionType.isRaceLike
        val leaders = classified.map { driver ->
            val profile = profileOf(driver)
            val isLeader = driver.position == 1
            val gap = when {
                driver.retired -> null
                raceLike && isLeader -> null
                raceLike -> lapGap(cleanGap(driver.gapToLeader))
                isLeader -> bestLapOf(state, driver)
                else -> cleanGap(driver.gapToLeader) ?: bestLapOf(state, driver)
            }
            LiveLeader(
                position = driver.position ?: 0,
                code = driver.code.ifBlank { profile?.code.orEmpty() },
                lastName = driver.lastName?.trim()?.takeIf { it.isNotEmpty() } ?: profile?.familyName,
                teamColor = parseHexColor(driver.teamColour)
                    ?: driver.teamName?.let { parseHexColor(F1DataProvider.getTeamColorByName(it)) }
                    ?: profile?.let { parseHexColor(F1DataProvider.getTeamColorHex(it.team)) },
                logoUrl = profile?.let { runCatching { F1DataProvider.getTeamByApiId(it.team)?.symbolUrl }.getOrNull() }
                    ?.takeIf { it.isNotBlank() },
                gap = gap,
                retired = driver.retired,
                visual = resolveDriver(
                    number = driver.racingNumber.toIntOrNull(),
                    code = driver.code,
                    driverId = null,
                    givenName = driver.firstName,
                    familyName = driver.lastName,
                    teamId = profile?.team,
                    teamName = driver.teamName,
                    fallbackColor = parseHexColor(driver.teamColour),
                    fallbackHeadshot = driver.headshotUrl,
                    fallbackFullName = driver.fullName,
                ),
            )
        }
        return LiveTop(
            leaders = leaders,
            lap = state.lapCount?.takeIf { raceLike && it.current > 0 },
            raceLike = raceLike,
        )
    }

    /** Driver profile for a live car, matched by racing number and code as on the Live tab. */
    private fun profileOf(driver: LiveTimingDriver): DriverInfo? {
        val byNumber = runCatching { F1DataProvider.getDriverByRacingNumber(driver.racingNumber) }.getOrNull()
        if (byNumber != null && (driver.code == driver.racingNumber || byNumber.code.equals(driver.code, ignoreCase = true))) {
            return byNumber
        }
        return runCatching { F1DataProvider.getAllDrivers().firstOrNull { it.code.equals(driver.code, ignoreCase = true) } }.getOrNull()
    }

    /** Best lap of the current qualifying part, or of the session. */
    private fun bestLapOf(state: LiveTimingState, driver: LiveTimingDriver): String? {
        val partBest = state.qualifyingPart?.let { driver.qualifyingBestLaps.getOrNull(it - 1) }
        return partBest?.takeIf { it.isNotBlank() } ?: driver.bestLap?.value?.takeIf { it.isNotBlank() }
    }

    /**
     * True when the feed reports [session] as over. Qualifying reports Finished after each part,
     * so only the end of the last part, or the final classification, ends it.
     */
    private fun feedEnded(state: LiveTimingState, session: WeekendSession): Boolean {
        val info = state.session ?: return false
        if (SessionKind.fromOpenF1(info.sessionName) != session.kind) return false
        val feedStart = feedStartOf(info.startDate, info.gmtOffset)
        if (feedStart != null && Duration.between(feedStart, session.start).abs() > LIVE_START_TOLERANCE) return false
        return when (state.sessionStatus) {
            LiveSessionStatus.FINALISED, LiveSessionStatus.ENDS -> true
            LiveSessionStatus.FINISHED -> !session.kind.isQualifying || state.qualifyingPart == 3
            else -> false
        }
    }

    /** Ends [session] now on the race card and everywhere else the weekend is shown. */
    private fun endSession(session: WeekendSession) {
        val now = Instant.now()
        if (!now.isBefore(session.end)) return
        // Rounded down to the 30-second step of the screen's coarse clock, so every block of the
        // screen sees the session as finished at once.
        endedByFeed[session.kind to session.start] = Instant.ofEpochSecond(now.epochSecond / 30 * 30)
        if (session.kind == SessionKind.RACE) {
            liveTopOf(liveTiming.state.value, session)?.let { _finishedTop.value = it.copy(lap = null, finished = true) }
        }
        _mode.update { current ->
            val weekend = (current as? LoadState.Ready)?.value as? TodayMode.Weekend ?: return@update current
            LoadState.Ready(weekend.copy(race = weekend.race.withFeedEnds()))
        }
        val race = ((_mode.value as? LoadState.Ready)?.value as? TodayMode.Weekend)?.race ?: return
        finishedCount = race.sessions.count { it.isFinished(now) }
        viewModelScope.launch {
            loadWeekendTops(race, onlyMissing = true)
            loadRadio(silent = true)
        }
    }

    /**
     * Top three of [session] from the live feed once the feed reports it over, shown until the
     * official results are published; null when the feed holds no such classification.
     */
    private fun feedTopOf(session: WeekendSession): SessionTop? {
        val state = liveTiming.state.value
        if (!feedEnded(state, session)) return null
        val top = state.drivers
            .filter { it.showPosition && (it.position ?: 0) in 1..3 }
            .sortedBy { it.position }
            .distinctBy { it.position }
        if (top.size < 3) return null
        return SessionTop(
            entries = top.map { driver ->
                val visual = resolveDriver(
                    number = driver.racingNumber.toIntOrNull(),
                    code = driver.code,
                    driverId = null,
                    givenName = driver.firstName,
                    familyName = driver.lastName,
                    teamId = null,
                    teamName = driver.teamName,
                    fallbackColor = parseHexColor(driver.teamColour),
                    fallbackHeadshot = driver.headshotUrl,
                    fallbackFullName = driver.fullName,
                )
                PodiumEntry(visual, driver.position ?: 0, "P${driver.position}")
            },
            meta = "Provisional",
        )
    }

    /** This race with the sessions the feed has ended cut short at the time they ended. */
    private fun TodayRace.withFeedEnds(): TodayRace = copy(
        sessions = sessions.map { s ->
            endedByFeed[s.kind to s.start]?.takeIf { it.isBefore(s.end) }?.let { s.copy(end = it) } ?: s
        },
    )

    /** Start of the live session from its local start time and offset; null when unreadable. */
    private fun feedStartOf(localStart: String?, gmtOffset: String?): Instant? {
        val offset = parseGmtOffset(gmtOffset) ?: return null
        val local = localStart?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { LocalDateTime.parse(local).toInstant(offset) }.getOrNull()
    }

    /** Blank and placeholder gaps, such as "-" or the leader's "LAP 34", become null. */
    private fun cleanGap(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty() || text == "-" || text.startsWith("LAP", ignoreCase = true)) return null
        return text
    }

    /** Writes a lapped gap such as "1 L" as "+1 lap"; other gaps keep their leading plus sign. */
    private fun lapGap(gap: String?): String? {
        val text = gap ?: return null
        LappedGap.matchEntire(text)?.let { match ->
            val laps = match.groupValues[1].toIntOrNull() ?: return text
            return if (laps == 1) "+1 lap" else "+$laps laps"
        }
        return if (text.first().isDigit()) "+$text" else text
    }

    private fun DriverStanding.visual(): DriverVisual {
        val constructor = (constructors as List<com.f1tracker.data.models.Constructor>?)?.lastOrNull()
        val person = driver as com.f1tracker.data.models.Driver?
        return resolveDriver(
            number = (person?.permanentNumber as String?)?.toIntOrNull(),
            code = person?.safeCode(),
            driverId = person?.safeId(),
            givenName = person?.safeGivenName(),
            familyName = person?.safeFamilyName(),
            teamId = constructor?.constructorId,
            teamName = constructor?.name,
        )
    }

    private fun DriverStanding.pointsValue(): Double? = (points as String?)?.toDoubleOrNull()

    private fun DriverStanding.pointsText(): String = pointsValue()?.let(::formatPoints) ?: "0"

    private fun DriverStanding.positionOr(fallback: Int): Int = (position as String?)?.toIntOrNull() ?: fallback

    private companion object {
        const val TICK_MS = 60_000L

        /** Team radio clips checked for speech before the section gives up. */
        const val MAX_RADIO_CHECKS = 8

        /** Clips this close to the last clip of a session count as from its end. */
        val SESSION_END_RADIO_WINDOW: Duration = Duration.ofMinutes(6)

        /** Log tag of the featured team radio choice, for checking it on a device. */
        const val RADIO_LOG_TAG = "TodayRadio"

        /** Largest difference between the live feed's session start and the calendar's. */
        val LIVE_START_TOLERANCE: Duration = Duration.ofHours(6)

        /** A gap of whole laps as the feed writes it, such as "1 L" or "+2 L". */
        val LappedGap = Regex("""^\+?(\d+)\s*L(?:APS?)?$""", RegexOption.IGNORE_CASE)

        /** Period after a session ends during which missing results are requested again. */
        val RESULT_RETRY_WINDOW: Duration = Duration.ofHours(6)
    }
}
