package com.f1tracker.ui.redesign.round

import androidx.lifecycle.ViewModel
import com.f1tracker.ui.design.paddock.inSeason
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.models.HighlightVideo
import com.f1tracker.data.models.QualifyingResult
import com.f1tracker.data.models.Race
import com.f1tracker.data.models.RaceResult
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.data.multiviewer.CircuitRepository
import com.f1tracker.data.openf1.OpenF1Driver
import com.f1tracker.data.openf1.OpenF1Meeting
import com.f1tracker.data.openf1.OpenF1Repository
import com.f1tracker.data.openf1.OpenF1Session
import com.f1tracker.data.openf1.OpenF1SessionResult
import com.f1tracker.data.openf1.RaceMoment
import com.f1tracker.data.openf1.RaceMomentType
import com.f1tracker.data.openf1.RaceStory
import com.f1tracker.data.openf1.RaceStoryBuilder
import com.f1tracker.data.repository.F1Repository
import com.f1tracker.data.wikipedia.WikipediaRepository
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.TyreCompound
import com.google.gson.JsonElement
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale
import javax.inject.Inject

/** Identity and schedule of the round shown on the round page. */
data class RoundHeader(
    val season: String,
    val round: String,
    val race: Race,
    val raceName: String,
    val circuitName: String,
    val country: String,
    val raceStart: Instant?,
    val sessions: List<WeekendSession>,
    val isSprintWeekend: Boolean,
)

/** Classification status of a race result. */
enum class ResultStatus(
    /** Abbreviation shown in place of a gap, or null for classified finishers. */
    val abbreviation: String?,
    /** Spoken form of the abbreviation. */
    val description: String?,
) {
    Classified(null, null),
    Retired("DNF", "Did not finish"),
    NotClassified("NC", "Not classified"),
    Disqualified("DSQ", "Disqualified"),
    DidNotStart("DNS", "Did not start"),
    DidNotQualify("DNQ", "Did not qualify"),
}

/** One classified driver of a race or sprint. */
data class ClassifiedRow(
    val position: Int?,
    val positionLabel: String,
    val driver: DriverVisual,
    /** Race time for the winner, gap or status for the others. */
    val gap: String,
    val grid: Int?,
    /** Places gained (positive) or lost (negative) against the grid; null when not comparable. */
    val delta: Int?,
    val pitLaneStart: Boolean,
    /** Whether the driver was classified, retired, disqualified or did not start. */
    val status: ResultStatus = ResultStatus.Classified,
    /** Specific reason a driver was not classified, such as "Engine", or the reason a classified driver stopped. */
    val statusDetail: String? = null,
    /** Laps completed by a driver who was not classified; null for classified drivers or when unknown. */
    val lapsCompleted: Int? = null,
    /** Time of the fastest lap of the race when this driver set it, otherwise null. */
    val fastestLap: String? = null,
    /** Lap on which [fastestLap] was set. */
    val fastestLapNumber: Int? = null,
)

/** Classification of a race or sprint. */
data class RaceClassification(
    val season: String,
    val raceName: String,
    val rows: List<ClassifiedRow>,
    val laps: Int?,
) {
    val podium: List<PodiumEntry>
        get() = rows.filter { (it.position ?: 0) in 1..3 }.map { PodiumEntry(it.driver, it.position ?: 0, it.gap) }
}

/** One driver in a qualifying classification. */
data class QualifyingRow(
    val position: Int?,
    val driver: DriverVisual,
    /** Time of the furthest part reached. */
    val best: String?,
    /** Earlier parts, such as "Q1 1:24.512 · Q2 1:23.998". */
    val earlierParts: String?,
    /** Gap such as "+0.208" to pole, or to the cut-off time of the part the driver was knocked out of. */
    val gap: String? = null,
    /** True for the driver on pole position. */
    val pole: Boolean = false,
)

/**
 * A knockout group of a qualifying classification. [gapLabel] explains what the gaps of its rows
 * are measured against, such as "Gap to pole".
 */
data class QualifyingGroup(val title: String, val rows: List<QualifyingRow>, val gapLabel: String? = null)

/** One stint bar in the tyre strategy chart. */
data class StintBar(val compound: TyreCompound, val laps: Int)

/** One driver row in the tyre strategy chart. */
data class StrategyRow(val position: Int, val driver: DriverVisual, val stints: List<StintBar>)

/** Visual category of a key moment, used for its dot. */
enum class MomentTone { Neutral, Caution, Danger, Finish }

/** One key moment of a session. */
data class MomentRow(
    val id: String,
    val lapLabel: String,
    val title: String,
    val detail: String?,
    val tag: String,
    val tone: MomentTone,
    /** Race control badge shown for the moment. */
    val kind: RaceControlKind = RaceControlKind.Message,
    /** Lap of the moment, or null when unknown. */
    val lap: Int? = null,
)

/** One pit stop in the fastest stops list. */
data class PitRow(val id: String, val driver: DriverVisual, val seconds: Double, val lap: Int?)

/** One team radio clip with its context. */
data class RadioRow(
    val url: String,
    val driver: DriverVisual,
    val context: String,
    val date: Instant?,
    val classifiedPosition: Int?,
)

/** Overtake count of one driver. */
data class OvertakeRow(val driver: DriverVisual, val count: Int)

/** Everything the Story tab shows for one session. */
data class StoryData(
    val totalLaps: Int,
    val strategy: List<StrategyRow>,
    val compounds: List<TyreCompound>,
    val moments: List<MomentRow>,
    val pitStops: List<PitRow>,
    val pitUsesLaneTime: Boolean,
    val radio: List<RadioRow>,
    val overtakes: List<OvertakeRow>,
    val totalOvertakes: Int,
)

/**
 * Loads a round: schedule, circuit map, results, qualifying, the sprint and sprint qualifying on
 * sprint weekends, the race story and highlights.
 */
@HiltViewModel
class RoundViewModel @Inject constructor(
    private val repository: F1Repository,
    private val openF1: OpenF1Repository,
    private val circuits: CircuitRepository,
    private val wikipedia: WikipediaRepository,
) : ViewModel() {

    private val _header = MutableStateFlow<LoadState<RoundHeader>>(LoadState.Loading)
    val header: StateFlow<LoadState<RoundHeader>> = _header.asStateFlow()

    private val _geometry = MutableStateFlow<LoadState<CircuitGeometry>>(LoadState.Loading)
    val geometry: StateFlow<LoadState<CircuitGeometry>> = _geometry.asStateFlow()

    private val _lapLength = MutableStateFlow<LoadState<String>>(LoadState.Loading)

    /** Lap length such as "5.419", parsed from the circuit article; empty when unknown. */
    val lapLength: StateFlow<LoadState<String>> = _lapLength.asStateFlow()

    private val _race = MutableStateFlow<LoadState<RaceClassification>>(LoadState.Loading)
    val race: StateFlow<LoadState<RaceClassification>> = _race.asStateFlow()

    private val _lastYear = MutableStateFlow<LoadState<RaceClassification>>(LoadState.Loading)

    /** Last season's result at this circuit, loaded for rounds that have not been raced. */
    val lastYear: StateFlow<LoadState<RaceClassification>> = _lastYear.asStateFlow()

    private val _qualifying = MutableStateFlow<LoadState<List<QualifyingGroup>>>(LoadState.Loading)
    val qualifying: StateFlow<LoadState<List<QualifyingGroup>>> = _qualifying.asStateFlow()

    private val _sprint = MutableStateFlow<LoadState<RaceClassification>>(LoadState.Loading)

    /** Sprint classification; empty on weekends without a sprint and before the sprint has run. */
    val sprint: StateFlow<LoadState<RaceClassification>> = _sprint.asStateFlow()

    private val _sprintQualifying = MutableStateFlow<LoadState<List<QualifyingGroup>>>(LoadState.Loading)

    /**
     * Sprint qualifying classification, loaded on demand by [loadSprintQualifying]. Jolpica does
     * not publish sprint qualifying, so the times come from OpenF1.
     */
    val sprintQualifying: StateFlow<LoadState<List<QualifyingGroup>>> = _sprintQualifying.asStateFlow()

    private val _story = MutableStateFlow<Map<SessionKind, LoadState<StoryData>>>(emptyMap())
    val story: StateFlow<Map<SessionKind, LoadState<StoryData>>> = _story.asStateFlow()

    private val _highlights = MutableStateFlow<LoadState<List<HighlightVideo>>>(LoadState.Loading)

    /** Highlight videos of this round, or of last season's race here for rounds not yet raced. */
    val highlights: StateFlow<LoadState<List<HighlightVideo>>> = _highlights.asStateFlow()

    /** Season whose highlights [highlights] holds. */
    private val _highlightsSeason = MutableStateFlow<String?>(null)
    val highlightsSeason: StateFlow<String?> = _highlightsSeason.asStateFlow()

    private var highlightsJob: Job? = null
    private var sprintQualifyingJob: Job? = null
    private var key: Pair<String, String>? = null
    private var meeting: OpenF1Meeting? = null
    private var meetingSessions: List<OpenF1Session>? = null
    private val storyJobs = mutableMapOf<SessionKind, Job>()

    /** Loads the round once; later calls with the same round do nothing. */
    fun load(season: String, round: String) {
        if (key == season to round) return
        key = season to round
        reload()
    }

    /** Reloads every block of the current round. */
    fun reload() {
        val (season, round) = key ?: return
        meeting = null
        meetingSessions = null
        storyJobs.values.forEach { it.cancel() }
        storyJobs.clear()
        _story.value = emptyMap()
        _header.value = LoadState.Loading
        _geometry.value = LoadState.Loading
        _race.value = LoadState.Loading
        _qualifying.value = LoadState.Loading
        _sprint.value = LoadState.Loading
        sprintQualifyingJob?.cancel()
        sprintQualifyingJob = null
        _sprintQualifying.value = LoadState.Loading
        _lastYear.value = LoadState.Loading
        _lapLength.value = LoadState.Loading
        highlightsJob?.cancel()
        highlightsJob = null
        _highlights.value = LoadState.Loading
        _highlightsSeason.value = null
        viewModelScope.launch {
            val raceResult = repository.getRace(season, round)
            val race = raceResult.getOrNull()
            if (race == null) {
                _header.value = if (raceResult.isFailure) {
                    LoadState.Failed("Could not load this round.")
                } else {
                    LoadState.Empty
                }
                _geometry.value = LoadState.Empty
                _race.value = LoadState.Empty
                _qualifying.value = LoadState.Empty
                _sprint.value = LoadState.Empty
                _sprintQualifying.value = LoadState.Empty
                _lastYear.value = LoadState.Empty
                _lapLength.value = LoadState.Empty
                return@launch
            }
            val sessions = race.weekendSessions()
            val header = RoundHeader(
                season = season,
                round = round,
                race = race,
                raceName = race.safeName(),
                circuitName = race.safeCircuit()?.safeName().orEmpty(),
                country = race.countryName(),
                raceStart = race.raceStart(),
                sessions = sessions,
                isSprintWeekend = race.sprint != null,
            )
            _header.value = LoadState.Ready(header)
            if (!header.isSprintWeekend) {
                _sprint.value = LoadState.Empty
                _sprintQualifying.value = LoadState.Empty
            }
            launch { loadGeometry(race) }
            launch { loadLapLength(race) }
            launch { loadRace(season, round, race) }
            launch { loadQualifying(header) }
            if (header.isSprintWeekend) launch { loadSprint(header) }
        }
    }

    private suspend fun loadGeometry(race: Race) {
        val meeting = ensureMeeting(race)
        val circuitKey = meeting?.circuitKey
        val year = race.safeDate()?.take(4)?.toIntOrNull()
        if (circuitKey == null || year == null) {
            _geometry.value = LoadState.Empty
            return
        }
        circuits.geometry(circuitKey, year)
            .onSuccess { geometry ->
                _geometry.value = if (geometry == null || geometry.outline.size < 2) LoadState.Empty else LoadState.Ready(geometry)
            }
            .onFailure { _geometry.value = LoadState.Failed("Map unavailable") }
    }

    private suspend fun loadLapLength(race: Race) {
        val circuit = race.safeCircuit()
        val length = circuit?.let { wikipedia.circuitSummary(it).getOrNull()?.extract }?.let(::parseLapLengthKm)
        _lapLength.value = if (length != null) LoadState.Ready(length) else LoadState.Empty
    }

    private suspend fun loadRace(season: String, round: String, race: Race) {
        val result = repository.getRaceResultsForRound(season, round)
        val withResults = result.getOrNull()
        if (withResults != null) {
            _race.value = LoadState.Ready(classify(season, withResults.safeName(), withResults.results.orEmpty()))
            _lastYear.value = LoadState.Empty
            return
        }
        _race.value = if (result.isFailure && race.isFinished(Instant.now())) {
            LoadState.Failed("Could not load the results.")
        } else {
            LoadState.Empty
        }
        loadLastYear(season, race)
    }

    private suspend fun loadLastYear(season: String, race: Race) {
        val circuitId = race.safeCircuit()?.circuitId
        val previous = season.toIntOrNull()?.minus(1)?.toString()
        if (circuitId.isNullOrBlank() || previous == null) {
            _lastYear.value = LoadState.Empty
            return
        }
        repository.getRaceResultsByCircuit(previous, circuitId)
            .onSuccess { last ->
                val results = last?.results.orEmpty()
                _lastYear.value = if (last == null || results.isEmpty()) {
                    LoadState.Empty
                } else {
                    LoadState.Ready(classify(previous, last.safeName(), results))
                }
            }
            .onFailure { _lastYear.value = LoadState.Failed("Could not load last year's result.") }
    }

    /**
     * Loads qualifying from the results feed. When the feed lists the order but no lap times (it
     * leaves them blank for some recent rounds, such as Qatar 2026), the times come from the timing
     * service instead, so the page never shows a whole field without a time.
     */
    private suspend fun loadQualifying(header: RoundHeader) {
        repository.getQualifyingResultsForRound(header.season, header.round)
            .onSuccess { results ->
                if (results.isEmpty()) {
                    _qualifying.value = LoadState.Empty
                    return@onSuccess
                }
                val feed = LoadState.Ready(groupQualifying(results, header.season))
                val timed = feed.value.any { group -> group.rows.any { it.best != null } }
                _qualifying.value = if (timed) {
                    feed
                } else {
                    (buildOpenF1Qualifying(header, SessionKind.QUALIFYING, prefix = "Q") as? LoadState.Ready) ?: feed
                }
            }
            .onFailure { _qualifying.value = LoadState.Failed("Could not load qualifying.") }
    }

    /**
     * Loads the sprint classification of a sprint weekend. A sprint that has not run yet is empty
     * at once, without a request.
     */
    private suspend fun loadSprint(header: RoundHeader) {
        val session = header.sessions.firstOrNull { it.kind == SessionKind.SPRINT }
        if (session != null && !session.isFinished(Instant.now())) {
            _sprint.value = LoadState.Empty
            return
        }
        repository.getSprintResultsForRound(header.season, header.round)
            .onSuccess { results ->
                _sprint.value = if (results.isEmpty()) {
                    LoadState.Empty
                } else {
                    LoadState.Ready(classify(header.season, header.raceName, results))
                }
            }
            .onFailure { _sprint.value = LoadState.Failed("Could not load the sprint results.") }
    }

    /**
     * Loads sprint qualifying once. Like the story it comes from OpenF1, so it loads when its page
     * is about to be shown rather than with the rest of the round.
     */
    fun loadSprintQualifying(force: Boolean = false) {
        val header = (_header.value as? LoadState.Ready)?.value ?: return
        if (!header.isSprintWeekend) return
        if (!force && sprintQualifyingJob != null && _sprintQualifying.value !is LoadState.Failed) return
        sprintQualifyingJob?.cancel()
        _sprintQualifying.value = LoadState.Loading
        sprintQualifyingJob = viewModelScope.launch {
            _sprintQualifying.value = buildOpenF1Qualifying(header, SessionKind.SPRINT_QUALIFYING, prefix = "SQ")
        }
    }

    /** The [kind] qualifying session of the round from the timing service, its parts named with [prefix]. */
    private suspend fun buildOpenF1Qualifying(
        header: RoundHeader,
        kind: SessionKind,
        prefix: String,
    ): LoadState<List<QualifyingGroup>> {
        val scheduled = header.sessions.firstOrNull { it.kind == kind }
        if (scheduled != null && !scheduled.isFinished(Instant.now())) return LoadState.Empty
        val unavailable = LoadState.Failed("Could not reach the timing service.")
        val sessions = ensureSessions(header.race) ?: return unavailable
        val sessionKey = sessions.firstOrNull { it.kind() == kind }?.sessionKey
            ?: return LoadState.Empty
        return coroutineScope {
            val drivers = async { openF1.drivers(sessionKey).getOrDefault(emptyList()) }
            val results = openF1.sessionResult(sessionKey).getOrElse {
                drivers.cancel()
                return@coroutineScope unavailable
            }
            if (results.isEmpty()) {
                drivers.cancel()
                return@coroutineScope LoadState.Empty
            }
            val groups = groupOpenF1Qualifying(results, drivers.await(), prefix)
            if (groups.isEmpty()) LoadState.Empty else LoadState.Ready(groups)
        }
    }

    /** Loads the story of the race or the sprint once. */
    fun loadStory(kind: SessionKind, force: Boolean = false) {
        val header = (_header.value as? LoadState.Ready)?.value ?: return
        val existing = _story.value[kind]
        if (!force && existing != null && existing !is LoadState.Failed) return
        storyJobs[kind]?.cancel()
        _story.update { it + (kind to LoadState.Loading) }
        storyJobs[kind] = viewModelScope.launch {
            _story.update { it + (kind to buildStory(header, kind)) }
        }
    }

    private suspend fun buildStory(header: RoundHeader, kind: SessionKind): LoadState<StoryData> {
        val session = header.sessions.firstOrNull { it.kind == kind }
        if (session != null && !session.isFinished(Instant.now())) return LoadState.Empty
        val sessions = ensureSessions(header.race) ?: return LoadState.Failed("Could not reach the timing service.")
        val sessionKey = sessions.firstOrNull { it.kind() == kind }?.sessionKey ?: return LoadState.Empty
        return coroutineScope {
            // The classification is fetched first. The story, the top three and the winner's laps
            // then run on the cached classification instead of requesting it again in parallel,
            // which keeps the request count within the OpenF1 rate limit.
            val results = openF1.sessionResult(sessionKey).getOrDefault(emptyList())
            val order = results
                .filter { it.driverNumber != null && it.position != null }
                .associate { it.driverNumber!! to it.position!! }
            val winnerNumber = results.firstOrNull { it.position == 1 }?.driverNumber
            val storyDeferred = async { openF1.raceStory(sessionKey) }
            val lapsDeferred = async {
                winnerNumber?.let { number -> openF1.laps(sessionKey, number).getOrDefault(emptyList()) }.orEmpty()
            }
            val story = storyDeferred.await().getOrNull()
            if (story == null || story.isEmpty) {
                // Without a story the winner's laps are not needed, so the state is published at once.
                lapsDeferred.cancel()
                return@coroutineScope if (story == null) LoadState.Failed("Could not load the race story.") else LoadState.Empty
            }
            val top = openF1.sessionTopThree(sessionKey).getOrDefault(emptyList())
            val winner = top.firstOrNull { it.position == 1 }
            val lapStarts = lapsDeferred.await()
                .mapNotNull { lap -> lap.lapNumber?.let { n -> parseOpenF1Instant(lap.dateStart)?.let { n to it } } }
                .sortedBy { it.first }
            val secondGap = top.firstOrNull { it.position == 2 }?.gapToLeaderSeconds
            LoadState.Ready(
                assembleStory(
                    story = story,
                    order = order,
                    lapStarts = lapStarts,
                    winnerName = winner?.driver?.let { resolveDriver(it).familyName },
                    winnerGap = secondGap,
                    totalLapsHint = winner?.laps,
                ),
            )
        }
    }

    /**
     * Loads highlight videos once. The matching follows the existing race page: a race that has
     * run shows its own season's videos, a race still to come shows last season's.
     */
    fun loadHighlights(force: Boolean = false) {
        val header = (_header.value as? LoadState.Ready)?.value ?: return
        if (!force && highlightsJob != null && _highlights.value !is LoadState.Failed) return
        highlightsJob?.cancel()
        _highlights.value = LoadState.Loading
        highlightsJob = viewModelScope.launch {
            val race = header.race
            val raceYear = race.safeDate()?.take(4) ?: header.season
            val targetYear = if (race.isFinished(Instant.now())) raceYear else (raceYear.toIntOrNull()?.minus(1)?.toString() ?: raceYear)
            _highlightsSeason.value = targetYear
            repository.getHighlights()
                .onSuccess { all ->
                    val names = highlightNames(race.safeName())
                    val matching = all.filter { video ->
                        @Suppress("USELESS_CAST")
                        val videoRace = (video.raceName as String?).orEmpty().lowercase(Locale.ROOT).trim()
                        @Suppress("USELESS_CAST")
                        val videoYear = video.year as String?
                        videoYear == targetYear && videoRace.isNotEmpty() &&
                            names.any { name -> videoRace.contains(name) || name.contains(videoRace) }
                    }
                    _highlights.value = if (matching.isEmpty()) LoadState.Empty else LoadState.Ready(matching)
                }
                .onFailure { _highlights.value = LoadState.Failed("Could not load highlights.") }
        }
    }

    private suspend fun ensureMeeting(race: Race): OpenF1Meeting? {
        meeting?.let { return it }
        return openF1.meetingFor(race).getOrNull()?.also { meeting = it }
    }

    private suspend fun ensureSessions(race: Race): List<OpenF1Session>? {
        meetingSessions?.let { return it }
        val meetingKey = ensureMeeting(race)?.meetingKey ?: return null
        return openF1.sessionsFor(meetingKey).getOrNull()?.also { meetingSessions = it }
    }

    companion object {
        /** Alternative names used by highlight titles, keyed by the race name without "Grand Prix". */
        private val HighlightAliases = mapOf(
            "são paulo" to listOf("brazil", "brazilian", "interlagos", "sao paulo"),
            "sao paulo" to listOf("brazil", "brazilian", "interlagos"),
            "emilia romagna" to listOf("imola", "emilia-romagna"),
            "monaco" to listOf("monte carlo", "monte-carlo"),
            "las vegas" to listOf("vegas"),
            "united states" to listOf("usa", "austin", "cota", "americas"),
            "miami" to listOf("miami"),
            "qatar" to listOf("lusail"),
            "saudi arabian" to listOf("saudi", "jeddah"),
            "saudi arabia" to listOf("saudi", "jeddah"),
            "abu dhabi" to listOf("yas marina", "yas"),
            "british" to listOf("great britain", "silverstone"),
            "great britain" to listOf("british", "silverstone"),
            "united kingdom" to listOf("british", "silverstone", "great britain"),
        )

        /** Names under which highlight videos of a race may be filed. */
        fun highlightNames(raceName: String): List<String> {
            val base = raceName.lowercase(Locale.ROOT).replace("grand prix", "").trim()
            if (base.isEmpty()) return emptyList()
            return listOf(base) + HighlightAliases[base].orEmpty()
        }

        private val LapLengthPattern = Regex("""(\d\.\d{3})[\s -]*(?:km|kilomet)""", RegexOption.IGNORE_CASE)

        /** Extracts a lap length such as "5.281" from article text. */
        fun parseLapLengthKm(text: String?): String? = text?.let { LapLengthPattern.find(it)?.groupValues?.get(1) }

        /** Generic status words that add nothing to the abbreviation of a non-classified result. */
        private val GenericStatuses = setOf(
            "retired", "did not finish", "disqualified", "excluded", "did not start", "withdrew", "withdrawn",
            "not classified", "did not qualify", "did not prequalify",
        )

        /** Status of a Jolpica result from its position text, falling back to the status line. */
        private fun resultStatus(positionText: String?, status: String): ResultStatus {
            val text = positionText?.trim().orEmpty()
            if (text.isNotEmpty() && text.all { it.isDigit() }) return ResultStatus.Classified
            return when (text.uppercase(Locale.ROOT)) {
                "R" -> ResultStatus.Retired
                "D", "E" -> ResultStatus.Disqualified
                "W" -> ResultStatus.DidNotStart
                "N" -> ResultStatus.NotClassified
                "F" -> ResultStatus.DidNotQualify
                else -> when {
                    status.equals("Finished", true) || status.startsWith("+") || status.equals("Lapped", true) ->
                        ResultStatus.Classified
                    status.contains("disqualified", true) || status.contains("excluded", true) -> ResultStatus.Disqualified
                    status.contains("did not start", true) || status.contains("withdr", true) -> ResultStatus.DidNotStart
                    else -> ResultStatus.Retired
                }
            }
        }

        /** Builds a race or sprint classification from Jolpica results. */
        fun classify(season: String, raceName: String, results: List<RaceResult>): RaceClassification {
            val sorted = results.sortedBy { it.positionInt() ?: Int.MAX_VALUE }
            val winnerLaps = sorted.firstOrNull()?.lapsInt()
            val rows = sorted.map { result ->
                val position = result.positionInt()
                val grid = result.gridInt()
                val statusLine = result.safeStatus()
                @Suppress("USELESS_CAST")
                val status = resultStatus(result.positionText as String?, statusLine)
                val classified = status == ResultStatus.Classified
                val pitLane = grid == 0
                val laps = result.lapsInt()
                @Suppress("USELESS_CAST")
                val time = (result.time as com.f1tracker.data.models.Time?)?.let { it.time as String? }
                val lapsBehind = if (winnerLaps != null && laps != null) winnerLaps - laps else null
                // Lapped cars are shown in laps; the feed's time value for them is not a gap to the winner.
                val gap = when {
                    classified && lapsBehind != null && lapsBehind > 0 -> if (lapsBehind == 1) "+1 lap" else "+$lapsBehind laps"
                    !time.isNullOrBlank() -> time
                    statusLine.startsWith("+") -> statusLine.lowercase(Locale.ROOT)
                    else -> statusLine.ifBlank { "\u2013" }
                }
                @Suppress("USELESS_CAST")
                val fastest = result.fastestLap as com.f1tracker.data.models.FastestLap?
                @Suppress("USELESS_CAST")
                val fastestRank = fastest?.let { it.rank as String? }?.trim()
                @Suppress("USELESS_CAST")
                val fastestTime = fastest?.let { (it.time as com.f1tracker.data.models.Time?)?.time as String? }
                    ?.takeIf { it.isNotBlank() }
                @Suppress("USELESS_CAST")
                val fastestLapNumber = fastest?.let { it.lap as String? }?.toIntOrNull()
                val finishedNormally = statusLine.isBlank() || statusLine.equals("Finished", true) ||
                    statusLine.equals("Lapped", true) || statusLine.startsWith("+")
                val detail = if (classified) {
                    // A driver classified after stopping in the final laps keeps the reason visible.
                    statusLine.takeUnless { finishedNormally }
                } else {
                    statusLine.takeIf { it.isNotBlank() && it.lowercase(Locale.ROOT) !in GenericStatuses }
                }
                ClassifiedRow(
                    position = position,
                    positionLabel = position?.toString() ?: "\u2013",
                    driver = resolveDriver(result).inSeason(season),
                    gap = gap,
                    grid = grid,
                    delta = if (classified && position != null && grid != null && grid > 0) grid - position else null,
                    pitLaneStart = pitLane,
                    status = status,
                    statusDetail = detail,
                    lapsCompleted = laps?.takeIf { !classified && it > 0 },
                    fastestLap = fastestTime.takeIf { fastestRank == "1" },
                    fastestLapNumber = fastestLapNumber.takeIf { fastestRank == "1" },
                )
            }
            return RaceClassification(season = season, raceName = raceName, rows = rows, laps = winnerLaps)
        }

        /** Seconds of a lap time such as "1:23.456" or "59.812"; null when it cannot be read. */
        fun parseLapSeconds(value: String?): Double? {
            val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val parts = text.split(':')
            return when (parts.size) {
                1 -> parts[0].toDoubleOrNull()
                2 -> {
                    val minutes = parts[0].toIntOrNull() ?: return null
                    val seconds = parts[1].toDoubleOrNull() ?: return null
                    minutes * 60 + seconds
                }
                else -> null
            }
        }

        /** Gap such as "+0.208", or null when it is not a positive difference. */
        private fun lapGap(time: Double?, reference: Double?): String? {
            if (time == null || reference == null) return null
            val gap = time - reference
            if (gap <= 0.0 || gap >= 60.0) return null
            return "+%.3f".format(Locale.ROOT, gap)
        }

        /** One driver of a qualifying session before grouping: position, identity and part times. */
        private class QualifyingEntry(val position: Int?, val driver: DriverVisual, val parts: List<String?>) {
            /** Time of [part] (1 to 3), or null when the driver set none. */
            fun part(part: Int): String? = parts.getOrNull(part - 1)

            /** Furthest part in which the driver set a time. */
            fun reached(): Int = when {
                part(3) != null -> 3
                part(2) != null -> 2
                else -> 1
            }
        }

        /** Groups Jolpica qualifying results into Q3 and the two knockout groups. */
        fun groupQualifying(results: List<QualifyingResult>, season: String? = null): List<QualifyingGroup> {
            val entries = results.map { result ->
                @Suppress("USELESS_CAST")
                val parts = listOf(result.q1 as String?, result.q2 as String?, result.q3 as String?)
                    .map { time -> time?.takeIf { it.isNotBlank() } }
                @Suppress("USELESS_CAST")
                val driver = result.driver as com.f1tracker.data.models.Driver?
                @Suppress("USELESS_CAST")
                val constructor = result.constructor as com.f1tracker.data.models.Constructor?
                @Suppress("USELESS_CAST")
                val visual = resolveDriver(
                    number = (result.number as String?)?.toIntOrNull(),
                    code = driver?.safeCode(),
                    driverId = driver?.safeId(),
                    givenName = driver?.safeGivenName(),
                    familyName = driver?.safeFamilyName(),
                    teamId = constructor?.constructorId,
                    teamName = constructor?.name,
                )
                @Suppress("USELESS_CAST")
                QualifyingEntry(position = (result.position as String?)?.toIntOrNull(), driver = visual.inSeason(season), parts = parts)
            }
            return groupEntries(entries, prefix = "Q")
        }

        /**
         * Groups an OpenF1 qualifying classification, whose durations hold one lap time in seconds
         * per part, into the final part and the two knockout groups named with [prefix], such as
         * "SQ" for sprint qualifying.
         */
        fun groupOpenF1Qualifying(
            results: List<OpenF1SessionResult>,
            drivers: List<OpenF1Driver>,
            prefix: String,
        ): List<QualifyingGroup> {
            val identities = drivers.mapNotNull(RaceStoryBuilder::toSessionDriver).associateBy { it.driverNumber }
            val entries = results.mapNotNull { result ->
                val number = result.driverNumber ?: return@mapNotNull null
                val visual = identities[number]?.let(::resolveDriver) ?: resolveDriver(
                    number = number, code = null, driverId = null, givenName = null, familyName = null,
                    teamId = null, teamName = null, fallbackFullName = number.toString(),
                )
                QualifyingEntry(
                    position = result.position,
                    driver = visual,
                    parts = result.duration.lapSeconds().map(::formatLapTime),
                )
            }
            return groupEntries(entries, prefix)
        }

        /** Lap times in seconds from an OpenF1 duration: an array per part, or a single number. */
        private fun JsonElement?.lapSeconds(): List<Double?> {
            fun JsonElement.seconds(): Double? =
                if (isJsonPrimitive && asJsonPrimitive.isNumber) asDouble.takeIf { it > 0.0 } else null
            return when {
                this == null || isJsonNull -> emptyList()
                isJsonArray -> asJsonArray.map { it.seconds() }
                else -> listOf(seconds())
            }
        }

        /**
         * Groups qualifying entries into the final part and the two knockout groups. Parts are
         * named with [prefix] and their number, such as "Q3" or "SQ3".
         */
        private fun groupEntries(entries: List<QualifyingEntry>, prefix: String): List<QualifyingGroup> {
            val sorted = entries.sortedBy { it.position ?: Int.MAX_VALUE }
            val poleTime = sorted.firstOrNull { it.reached() == 3 }?.let { parseLapSeconds(it.part(3)) }
            // The cut-off of a part is the slowest time in it that still progressed to the next part.
            val q3Cut = sorted.filter { it.reached() == 3 }.mapNotNull { parseLapSeconds(it.part(2)) }.maxOrNull()
            val q2Cut = sorted.filter { it.reached() >= 2 }.mapNotNull { parseLapSeconds(it.part(1)) }.maxOrNull()
            val fastestQ1 = sorted.mapNotNull { parseLapSeconds(it.part(1)) }.minOrNull()
            val knockouts = q2Cut != null
            val rows = sorted.map { entry ->
                val reached = entry.reached()
                val earlier = (1 until reached).mapNotNull { part -> entry.part(part)?.let { "$prefix$part $it" } }
                val best = entry.part(reached)
                val gap = when (reached) {
                    3 -> lapGap(parseLapSeconds(best), poleTime)
                    2 -> lapGap(parseLapSeconds(best), q3Cut)
                    else -> lapGap(parseLapSeconds(best), if (knockouts) q2Cut else fastestQ1)
                }
                reached to QualifyingRow(
                    position = entry.position,
                    driver = entry.driver,
                    best = best,
                    earlierParts = earlier.joinToString("  ·  ").ifEmpty { null },
                    gap = gap,
                    pole = reached == 3 && entry.position == 1,
                )
            }
            val q3 = rows.filter { it.first == 3 }.map { it.second }
            val q2 = rows.filter { it.first == 2 }.map { it.second }
            val q1 = rows.filter { it.first == 1 }.map { it.second }
            return buildList {
                if (q3.isNotEmpty()) add(QualifyingGroup("${prefix}3", q3, gapLabel = "Gap to pole"))
                if (q2.isNotEmpty()) add(QualifyingGroup("Knocked out in ${prefix}2", q2, gapLabel = "Gap to ${prefix}3"))
                if (q1.isNotEmpty()) {
                    val only = q2.isEmpty() && q3.isEmpty()
                    add(
                        QualifyingGroup(
                            title = if (only) "${prefix}1" else "Knocked out in ${prefix}1",
                            rows = q1,
                            gapLabel = if (only) "Gap to fastest" else "Gap to ${prefix}2",
                        ),
                    )
                }
            }
        }

        private val CarPattern = Regex("""(?:cars? )?(\d{1,2}) \(([a-z]{3})\)""")

        /** Rewrites an upper-case race control message as a sentence with driver names. */
        fun sentenceCase(message: String, names: Map<Int, String>): String {
            val lower = message.trim().removePrefix("FIA STEWARDS: ").lowercase(Locale.ROOT)
            val named = CarPattern.replace(lower) { match ->
                val number = match.groupValues[1].toIntOrNull()
                names[number] ?: match.groupValues[2].uppercase(Locale.ROOT)
            }
            return named.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }

        /** Converts a key moment into its display row. */
        fun momentRow(index: Int, moment: RaceMoment, names: Map<Int, String>, winnerName: String?, winnerGap: Double?): MomentRow {
            val lap = moment.lap?.let { "L$it" } ?: "–"
            val parts = sentenceCase(moment.message, names).split(" - ", limit = 2)
            val main = parts[0].trim()
            val reason = parts.getOrNull(1)?.trim()?.replaceFirstChar { it.titlecase(Locale.ROOT) }
            val driverName = moment.driverNumber?.let { names[it] }
            val row = when (moment.type) {
                RaceMomentType.RED_FLAG -> MomentRow("m$index", lap, "Red flag", null, "Flag", MomentTone.Danger, RaceControlKind.RedFlag)
                RaceMomentType.CHEQUERED_FLAG -> MomentRow(
                    "m$index", lap, "Chequered flag",
                    if (winnerName != null && winnerGap != null) "$winnerName wins by ${"%.3f".format(Locale.ROOT, winnerGap)} s"
                    else winnerName?.let { "$it wins" },
                    "Finish", MomentTone.Finish, RaceControlKind.ChequeredFlag,
                )
                RaceMomentType.SAFETY_CAR_DEPLOYED ->
                    MomentRow("m$index", lap, "Safety car deployed", null, "SC", MomentTone.Caution, RaceControlKind.SafetyCar)
                RaceMomentType.SAFETY_CAR_ENDING ->
                    MomentRow("m$index", lap, "Safety car in this lap", null, "SC", MomentTone.Caution, RaceControlKind.SafetyCar)
                RaceMomentType.VSC_DEPLOYED ->
                    MomentRow("m$index", lap, "Virtual safety car deployed", null, "VSC", MomentTone.Caution, RaceControlKind.VirtualSafetyCar)
                RaceMomentType.VSC_ENDING ->
                    MomentRow("m$index", lap, "Virtual safety car ending", null, "VSC", MomentTone.Caution, RaceControlKind.VirtualSafetyCar)
                RaceMomentType.INVESTIGATION -> MomentRow(
                    "m$index", lap,
                    if (driverName != null && !main.contains(driverName)) "$driverName under investigation" else main,
                    reason, "Stewards", MomentTone.Danger, RaceControlKind.Stewards,
                )
                RaceMomentType.PENALTY -> MomentRow("m$index", lap, main, reason, "Stewards", MomentTone.Danger, RaceControlKind.Stewards)
                RaceMomentType.DECISION -> MomentRow("m$index", lap, main, reason, "Stewards", MomentTone.Neutral, RaceControlKind.Stewards)
                RaceMomentType.TIME_DELETED -> MomentRow(
                    "m$index", lap,
                    driverName?.let { "$it lap time deleted" } ?: "Lap time deleted",
                    reason ?: "Track limits", "Track limits", MomentTone.Neutral, RaceControlKind.Message,
                )
            }
            return row.copy(lap = moment.lap)
        }

        /** Assembles the Story tab from a [RaceStory] and the classification order. */
        fun assembleStory(
            story: RaceStory,
            order: Map<Int, Int>,
            lapStarts: List<Pair<Int, Instant>>,
            winnerName: String?,
            winnerGap: Double?,
            totalLapsHint: Int?,
        ): StoryData {
            val visuals = story.drivers.mapValues { (_, driver) -> resolveDriver(driver) }
            fun visual(number: Int): DriverVisual = visuals[number] ?: resolveDriver(
                number = number, code = null, driverId = null, givenName = null, familyName = null,
                teamId = null, teamName = null, fallbackFullName = number.toString(),
            )
            val names = visuals.mapValues { it.value.familyName }

            val maxStintLap = story.stintsByDriver.values.flatten().maxOfOrNull { it.lapEnd ?: it.lapStart } ?: 0
            val totalLaps = maxOf(totalLapsHint ?: 0, maxStintLap, lapStarts.lastOrNull()?.first ?: 0)

            val ranked = order.entries.sortedBy { it.value }.map { it.key }
            val strategy = ranked.filter { (order[it] ?: 99) <= 10 }.mapNotNull { number ->
                val stints = story.stintsByDriver[number].orEmpty()
                if (stints.isEmpty()) return@mapNotNull null
                StrategyRow(
                    position = order[number] ?: 0,
                    driver = visual(number),
                    stints = stints.map { stint ->
                        val end = stint.lapEnd ?: totalLaps
                        StintBar(TyreCompound.from(stint.compound), (end - stint.lapStart + 1).coerceAtLeast(1))
                    },
                )
            }
            val compounds = strategy.flatMap { row -> row.stints.map { it.compound } }
                .distinct()
                .sortedBy { it.ordinal }

            val moments = story.moments.mapIndexed { index, moment -> momentRow(index, moment, names, winnerName, winnerGap) }

            val stationary = story.pitStops.filter { (it.stopDurationSeconds ?: 0.0) > 0.0 }
            val useLane = stationary.isEmpty()
            val pitStops = (if (useLane) story.pitStops.filter { (it.laneDurationSeconds ?: 0.0) > 0.0 } else stationary)
                .sortedBy { if (useLane) it.laneDurationSeconds else it.stopDurationSeconds }
                .take(5)
                .mapIndexed { index, stop ->
                    PitRow(
                        id = "p$index-${stop.driverNumber}-${stop.lap}",
                        driver = visual(stop.driverNumber),
                        seconds = (if (useLane) stop.laneDurationSeconds else stop.stopDurationSeconds) ?: 0.0,
                        lap = stop.lap,
                    )
                }

            val chequered = story.moments.lastOrNull { it.type == RaceMomentType.CHEQUERED_FLAG }?.date?.let(::parseOpenF1Instant)
            fun contextFor(date: Instant?): String {
                if (date == null) return "Team radio"
                if (chequered != null && date.isAfter(chequered)) return "After the chequered flag"
                if (lapStarts.isEmpty()) return "Team radio"
                if (date.isBefore(lapStarts.first().second)) return "Before the start"
                val lap = lapStarts.lastOrNull { !it.second.isAfter(date) }?.first ?: return "Team radio"
                return if (totalLaps > 0 && lap >= totalLaps) "Final lap" else "Lap $lap"
            }
            val radio = story.radio.map { clip ->
                val date = parseOpenF1Instant(clip.date)
                RadioRow(
                    url = clip.url,
                    driver = visual(clip.driverNumber),
                    context = contextFor(date),
                    date = date,
                    classifiedPosition = order[clip.driverNumber],
                )
            }

            val overtakes = story.overtakesByDriver.entries
                .sortedByDescending { it.value }
                .take(5)
                .map { OvertakeRow(visual(it.key), it.value) }

            return StoryData(
                totalLaps = totalLaps,
                strategy = strategy,
                compounds = compounds,
                moments = moments,
                pitStops = pitStops,
                pitUsesLaneTime = useLane,
                radio = radio,
                overtakes = overtakes,
                totalOvertakes = story.overtakesByDriver.values.sum(),
            )
        }
    }
}
