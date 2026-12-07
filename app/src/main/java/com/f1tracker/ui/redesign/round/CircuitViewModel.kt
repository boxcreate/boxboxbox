package com.f1tracker.ui.redesign.round

import androidx.lifecycle.ViewModel
import com.f1tracker.ui.design.paddock.inSeason
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.models.Race
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.data.multiviewer.CircuitRepository
import com.f1tracker.data.openf1.OpenF1Repository
import com.f1tracker.data.repository.F1Repository
import com.f1tracker.data.wikipedia.WikiSummary
import com.f1tracker.data.wikipedia.WikipediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/** Identity of the circuit shown on the circuit page. */
data class CircuitHeader(
    val circuitName: String,
    val locality: String,
    val country: String,
    /** The race held there in the round shown, such as "Qatar Grand Prix", for its race image. */
    val raceName: String = "",
)

/** Key figures of a circuit; a null figure is not shown. */
data class CircuitFacts(
    val lapLengthKm: String? = null,
    val corners: Int? = null,
    val raceLaps: Int? = null,
    val firstGrandPrix: String? = null,
)

/** Winner of one past race at a circuit. */
data class CircuitWinner(
    val season: String,
    val driver: DriverVisual,
    /** Winning race time such as "1:26:07.469", or null when not published. */
    val time: String?,
)

/** Number of past races listed under recent winners. */
private const val RecentWinnerCount = 5

/** Loads a circuit's map, key figures, pit lane time loss, recent winners and encyclopaedia summary. */
@HiltViewModel
class CircuitViewModel @Inject constructor(
    private val repository: F1Repository,
    private val openF1: OpenF1Repository,
    private val circuits: CircuitRepository,
    private val wikipedia: WikipediaRepository,
) : ViewModel() {

    private val _header = MutableStateFlow<LoadState<CircuitHeader>>(LoadState.Loading)
    val header: StateFlow<LoadState<CircuitHeader>> = _header.asStateFlow()

    private val _geometry = MutableStateFlow<LoadState<CircuitGeometry>>(LoadState.Loading)
    val geometry: StateFlow<LoadState<CircuitGeometry>> = _geometry.asStateFlow()

    private val _facts = MutableStateFlow(CircuitFacts())
    val facts: StateFlow<CircuitFacts> = _facts.asStateFlow()

    private val _factsLoading = MutableStateFlow(true)
    val factsLoading: StateFlow<Boolean> = _factsLoading.asStateFlow()

    private val _about = MutableStateFlow<LoadState<WikiSummary>>(LoadState.Loading)
    val about: StateFlow<LoadState<WikiSummary>> = _about.asStateFlow()

    private val _winners = MutableStateFlow<LoadState<List<CircuitWinner>>>(LoadState.Loading)

    /** Winners of the most recent races held at the circuit, newest first. */
    val winners: StateFlow<LoadState<List<CircuitWinner>>> = _winners.asStateFlow()

    private var key: Pair<String, String>? = null

    /** Loads the circuit of a round once; later calls with the same round do nothing. */
    fun load(season: String, round: String) {
        if (key == season to round) return
        key = season to round
        reload()
    }

    /** Reloads every block. */
    fun reload() {
        val (season, round) = key ?: return
        _header.value = LoadState.Loading
        _geometry.value = LoadState.Loading
        _about.value = LoadState.Loading
        _winners.value = LoadState.Loading
        _facts.value = CircuitFacts()
        _factsLoading.value = true
        viewModelScope.launch {
            val result = repository.getRace(season, round)
            val race = result.getOrNull()
            val circuit = race?.safeCircuit()
            if (race == null || circuit == null) {
                _header.value = if (result.isFailure) LoadState.Failed("Could not load this circuit.") else LoadState.Empty
                _geometry.value = LoadState.Empty
                _about.value = LoadState.Empty
                _winners.value = LoadState.Empty
                _factsLoading.value = false
                return@launch
            }
            _header.value = LoadState.Ready(
                CircuitHeader(
                    circuitName = circuit.safeName(),
                    locality = circuit.safeLocality(),
                    country = circuit.safeCountry(),
                    raceName = race.safeName(),
                ),
            )
            val geometryJob = launch { loadGeometry(race) }
            val aboutJob = launch { loadAbout(race) }
            val lapsJob = launch { loadRaceLaps(season, round, race) }
            val firstJob = launch { loadFirstGrandPrix(race) }
            launch { loadWinners(season, race) }
            geometryJob.join()
            aboutJob.join()
            lapsJob.join()
            firstJob.join()
            _factsLoading.value = false
        }
    }

    private suspend fun loadGeometry(race: Race) {
        val lookup = openF1.meetingFor(race)
        val circuitKey = lookup.getOrNull()?.circuitKey
        val year = race.safeDate()?.take(4)?.toIntOrNull()
        if (circuitKey == null || year == null) {
            // A failed lookup, as while OpenF1 is closed during a live session, is not a missing layout.
            _geometry.value = if (lookup.isFailure) LoadState.Failed("The track map could not be loaded right now.") else LoadState.Empty
            return
        }
        circuits.geometry(circuitKey, year)
            .onSuccess { geometry ->
                if (geometry == null || geometry.outline.size < 2) {
                    _geometry.value = LoadState.Empty
                } else {
                    _geometry.value = LoadState.Ready(geometry)
                    _facts.value = _facts.value.copy(corners = geometry.corners.map { it.number }.distinct().size.takeIf { it > 0 })
                }
            }
            .onFailure { _geometry.value = LoadState.Failed("Could not load the circuit map.") }
    }

    private suspend fun loadAbout(race: Race) {
        val circuit = race.safeCircuit() ?: return
        wikipedia.circuitSummary(circuit)
            .onSuccess { summary ->
                if (summary == null) {
                    _about.value = LoadState.Empty
                } else {
                    _about.value = LoadState.Ready(summary)
                    RoundViewModel.parseLapLengthKm(summary.extract)?.let { length ->
                        _facts.value = _facts.value.copy(lapLengthKm = length)
                    }
                }
            }
            .onFailure { _about.value = LoadState.Failed("Could not load the circuit description.") }
    }

    private suspend fun loadRaceLaps(season: String, round: String, race: Race) {
        val thisRace = if (race.isFinished(Instant.now())) {
            repository.getRaceResultsForRound(season, round).getOrNull()?.results.orEmpty()
                .firstOrNull { it.positionInt() == 1 }?.lapsInt()
        } else {
            null
        }
        val laps = thisRace ?: run {
            val circuitId = race.safeCircuit()?.circuitId ?: return@run null
            val previous = season.toIntOrNull()?.minus(1)?.toString() ?: return@run null
            repository.getRaceResultsByCircuit(previous, circuitId).getOrNull()?.results.orEmpty()
                .firstOrNull { it.positionInt() == 1 }?.lapsInt()
        }
        if (laps != null && laps > 0) _facts.value = _facts.value.copy(raceLaps = laps)
    }

    /**
     * Loads the winners of the last [RecentWinnerCount] seasons at the circuit, including this
     * season once its race has finished. Seasons are requested one at a time to stay within the
     * results service's burst limit; a season without a race at the circuit is skipped.
     */
    private suspend fun loadWinners(season: String, race: Race) {
        val circuitId = race.safeCircuit()?.circuitId?.takeIf { it.isNotBlank() }
        val current = season.toIntOrNull()
        if (circuitId == null || current == null) {
            _winners.value = LoadState.Empty
            return
        }
        val newest = if (race.isFinished(Instant.now())) current else current - 1
        var failures = 0
        val winners = (newest downTo newest - RecentWinnerCount + 1).mapNotNull { year ->
            val result = repository.getRaceResultsByCircuit(year.toString(), circuitId)
            if (result.isFailure) failures++
            val winner = result.getOrNull()?.results.orEmpty().firstOrNull { it.positionInt() == 1 } ?: return@mapNotNull null
            @Suppress("USELESS_CAST")
            val time = (winner.time as com.f1tracker.data.models.Time?)?.let { it.time as String? }?.takeIf { it.isNotBlank() }
            CircuitWinner(season = year.toString(), driver = resolveDriver(winner).inSeason(year.toString()), time = time)
        }
        _winners.value = when {
            winners.isNotEmpty() -> LoadState.Ready(winners)
            failures == RecentWinnerCount -> LoadState.Failed("Could not load past winners.")
            else -> LoadState.Empty
        }
    }

    private suspend fun loadFirstGrandPrix(race: Race) {
        val circuitId = race.safeCircuit()?.circuitId?.takeIf { it.isNotBlank() } ?: return
        repository.getFirstRaceAtCircuit(circuitId).getOrNull()?.let { first ->
            @Suppress("USELESS_CAST")
            val season = (first.season as String?)?.takeIf { it.length == 4 } ?: first.safeDate()?.take(4)
            if (season != null) _facts.value = _facts.value.copy(firstGrandPrix = season)
        }
    }
}
