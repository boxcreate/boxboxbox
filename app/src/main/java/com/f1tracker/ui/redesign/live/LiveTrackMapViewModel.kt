package com.f1tracker.ui.redesign.live

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.live.LiveSessionInfo
import com.f1tracker.data.live.LiveTimingDriver
import com.f1tracker.data.live.LiveTimingRepository
import com.f1tracker.data.live.LiveTimingState
import com.f1tracker.data.live.TrackCalibrations
import com.f1tracker.data.live.TrackCarInput
import com.f1tracker.data.live.TrackDistanceMap
import com.f1tracker.data.live.TrackMapEstimator
import com.f1tracker.data.live.TrackMapSnapshot
import com.f1tracker.data.live.TrackOutline
import com.f1tracker.data.live.TrackPlacement
import com.f1tracker.data.live.TrackStatus
import com.f1tracker.data.live.parseLapSeconds
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.data.multiviewer.CircuitRepository
import com.f1tracker.ui.design.components.TyreCompound
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Year
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import javax.inject.Inject
import javax.inject.Singleton

/** A timing state together with the track map estimate made from it. */
class TrackMapFeed(
    val state: LiveTimingState,
    val snapshot: TrackMapSnapshot,
    /** Device time at which [state] was observed; the clock of [snapshot]. */
    val observedAtMs: Long,
)

/**
 * Runs the [TrackMapEstimator] on every live timing update for as long as the app process lives,
 * so mini-sector timings and calibration survive tab and screen changes. It only observes
 * [LiveTimingRepository.state]; the Live screen owns the connection.
 */
@Singleton
class LiveTrackMapTracker @Inject constructor(
    private val repository: LiveTimingRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val _feed = MutableStateFlow<TrackMapFeed?>(null)

    /** Latest timing state and estimate; null until the first update. */
    val feed: StateFlow<TrackMapFeed?> = _feed.asStateFlow()

    /** Starts observing the repository; later calls do nothing. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            var estimator = TrackMapEstimator()
            var sessionId: String? = null
            repository.state.collect { state ->
                val session = state.session
                val id = session?.let { "${it.sessionKey}|${it.path}|${it.sessionName}" }
                if (id != sessionId) {
                    sessionId = id
                    val calibration = session?.let { TrackCalibrations.find(it.circuitKey, it.location, it.circuitShortName) }
                    estimator = TrackMapEstimator(prior = calibration?.segmentTimePrior)
                }
                val now = state.updatedAtEpochMs.takeIf { it > 0 } ?: System.currentTimeMillis()
                val best = state.drivers.mapNotNull { parseLapSeconds(it.bestLap?.value) }.minOrNull()
                estimator.update(now, sectorLayoutOf(state), state.drivers.map(TrackCarInput::from), best)
                _feed.value = TrackMapFeed(state, estimator.snapshot(), now)
            }
        }
    }

    private fun sectorLayoutOf(state: LiveTimingState): List<Int> =
        state.drivers.firstOrNull { driver -> driver.sectors.isNotEmpty() && driver.sectors.all { it.segments.isNotEmpty() } }
            ?.sectors?.map { it.segments.size }
            .orEmpty()
}

// UI models.

/** Circuit outline with the sector boundaries known for it. */
@Immutable
class TrackMapCircuit(
    val name: String,
    val outline: TrackOutline,
    /** S1/S2 and S2/S3 boundaries as lap-distance fractions, when calibrated. */
    val sectorDistanceEnds: List<Double>?,
)

/** Loading state of the circuit outline. */
sealed interface TrackCircuitState {
    data object Loading : TrackCircuitState
    data object NoSession : TrackCircuitState
    data object Unavailable : TrackCircuitState
    data class Ready(val circuit: TrackMapCircuit) : TrackCircuitState
}

/** Everything the map needs to turn estimates into points: outline, sector boundaries and the time-to-distance map. */
@Immutable
class TrackMapModel(
    val circuit: TrackMapCircuit,
    /** Sector boundaries drawn on the track, as distance fractions. */
    val sectorEnds: List<Double>,
    val distanceMap: TrackDistanceMap,
)

/** How a car is drawn on the map. */
@Immutable
data class TrackCarStyle(
    val racingNumber: String,
    val code: String,
    val color: Color,
    val position: Int?,
)

/** Styles of all cars, keyed by racing number, with the classification order. */
@Immutable
data class TrackMapStyles(
    val cars: Map<String, TrackCarStyle> = emptyMap(),
    val order: List<String> = emptyList(),
) {
    /** Racing number of the leader, if classified. */
    val leader: String? get() = order.firstOrNull { cars[it]?.position == 1 }
}

/** One car in the lists under the map and in a selected-car label. */
@Immutable
data class TrackMapCar(
    val racingNumber: String,
    val code: String,
    val color: Color,
    val position: Int?,
    val placement: TrackPlacement,
    /** True while the car is leaving the pit lane. */
    val pitExit: Boolean,
    /** Gap to the leader (race) or to the fastest lap (other sessions), or "Leader". */
    val gap: String?,
    val tyre: TyreCompound?,
    val tyreAge: Int?,
)

/** Cars running within [TRAIN_SECONDS] of each other, front first. */
@Immutable
data class TrackTrain(
    val label: String,
    val cars: List<TrackMapCar>,
    /** Gap in seconds from each car to the one ahead, formatted; one entry fewer than [cars]. */
    val gaps: List<String>,
)

/** Colouring of the circuit for the track status. */
enum class TrackTint { NONE, YELLOW, DOUBLE_YELLOW, SAFETY_CAR, VSC, VSC_ENDING, RED }

/** Track status shown on the map: the tint and a short label such as "Safety car". */
@Immutable
data class TrackMapStatus(val tint: TrackTint = TrackTint.NONE, val label: String? = null)

/** Data of the lists under the map. */
@Immutable
data class TrackMapBoard(
    val hasSession: Boolean = false,
    val raceLike: Boolean = false,
    /** Cars that have completed at least one mini sector. */
    val placedCount: Int = 0,
    /** False while the mini-sector positions are still an even split of the lap. */
    val calibrated: Boolean = false,
    /** Every car in classification order. */
    val running: List<TrackMapCar> = emptyList(),
    val trains: List<TrackTrain> = emptyList(),
    val pitLane: List<TrackMapCar> = emptyList(),
    val out: List<TrackMapCar> = emptyList(),
)

/** Racing numbers of the selected cars, oldest first. */
@Immutable
data class TrackSelection(val numbers: List<String> = emptyList()) {
    operator fun contains(number: String): Boolean = number in numbers
}

/** Cars closer than this, in seconds, form a train or battle. */
internal const val TRAIN_SECONDS = 1.0

/**
 * State holder of the live track map page. Positions are not published here: the page reads the
 * latest [TrackMapSnapshot] through [currentSnapshot] at its own frame rate, so feed updates do not
 * recompose the map.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveTrackMapViewModel @Inject constructor(
    private val tracker: LiveTrackMapTracker,
    private val circuits: CircuitRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    init {
        tracker.start()
    }

    private data class CircuitRequest(val circuitKey: Int?, val location: String?, val name: String?, val year: Int)

    /** Outline of the session's circuit. */
    val circuit: StateFlow<TrackCircuitState> = tracker.feed
        .map { feed -> feed?.state?.session?.let(::requestOf) }
        .distinctUntilChanged()
        .mapLatest { request -> if (request == null) TrackCircuitState.NoSession else load(request) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TrackCircuitState.Loading)

    /** Outline with sector boundaries and the time-to-distance map; changes only as calibration settles. */
    val model: StateFlow<TrackMapModel?> = combine(
        circuit,
        // Sector ends in steps of half a percent of the lap, so learning does not rebuild the map every lap.
        tracker.feed.map { feed -> feed?.snapshot?.sectorEndFractions?.map { (it * 200).roundToInt() } }.distinctUntilChanged(),
    ) { state, timeEnds -> (state as? TrackCircuitState.Ready)?.circuit?.let { modelOf(it, timeEnds.orEmpty().map { t -> t / 200.0 }) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Code, colour and position of every car; changes when positions change. */
    val styles: StateFlow<TrackMapStyles> = tracker.feed
        .map { feed -> feed?.state?.let(::stylesOf) ?: TrackMapStyles() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TrackMapStyles())

    /** Track status tint and label. */
    val status: StateFlow<TrackMapStatus> = tracker.feed
        .map { feed -> feed?.state?.let(::statusOf) ?: TrackMapStatus() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TrackMapStatus())

    /** Lists under the map. */
    val board: StateFlow<TrackMapBoard> = tracker.feed
        .map { feed -> feed?.let(::boardOf) ?: TrackMapBoard() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TrackMapBoard())

    private val _selection = MutableStateFlow(TrackSelection())

    /** Cars whose labels show position, gap and tyre. */
    val selection: StateFlow<TrackSelection> = _selection.asStateFlow()

    /** Latest estimate, read by the map at its frame rate. */
    fun currentSnapshot(): TrackMapSnapshot? = tracker.feed.value?.snapshot

    /** Selects [racingNumber], or clears it when already selected. At most [MAX_SELECTED] cars stay selected. */
    fun toggle(racingNumber: String) {
        val current = _selection.value.numbers
        _selection.value = TrackSelection(
            if (racingNumber in current) current - racingNumber else (current + racingNumber).takeLast(MAX_SELECTED),
        )
    }

    /** Clears the selection. */
    fun clearSelection() {
        _selection.value = TrackSelection()
    }

    // Circuit.

    private fun requestOf(session: LiveSessionInfo): CircuitRequest {
        val year = session.startDate?.take(4)?.toIntOrNull() ?: Year.now().value
        return CircuitRequest(session.circuitKey, session.location, session.circuitShortName, year)
    }

    /** MultiViewer layout first (correct orientation, starts at the line); bundled GeoJSON for calibrated circuits. */
    private suspend fun load(request: CircuitRequest): TrackCircuitState {
        val calibration = TrackCalibrations.find(request.circuitKey, request.location, request.name)
        val key = request.circuitKey ?: calibration?.circuitKey
        if (key != null) {
            val geometry = circuits.geometry(key, request.year).getOrNull()
            val outline = geometry?.let { g -> TrackOutline.fromNormalized(g.outline.map { it.x to it.y }, g.aspectRatio) }
            if (geometry != null && outline != null) {
                return TrackCircuitState.Ready(
                    TrackMapCircuit(geometry.circuitName.ifBlank { request.name.orEmpty() }, outline, calibration?.sectorDistanceEnds),
                )
            }
        }
        val asset = calibration?.geoJsonAsset ?: return TrackCircuitState.Unavailable
        val json = withContext(Dispatchers.IO) {
            runCatching { context.assets.open(asset).bufferedReader().use { it.readText() } }.getOrNull()
        } ?: return TrackCircuitState.Unavailable
        val outline = TrackOutline.fromGeoJson(json, calibration) ?: return TrackCircuitState.Unavailable
        return TrackCircuitState.Ready(TrackMapCircuit(request.name.orEmpty(), outline, calibration.sectorDistanceEnds))
    }

    private fun modelOf(circuit: TrackMapCircuit, timeEnds: List<Double>): TrackMapModel {
        val distanceMap = TrackDistanceMap.of(timeEnds, circuit.sectorDistanceEnds)
        val drawn = if (distanceMap === TrackDistanceMap.IDENTITY) timeEnds else circuit.sectorDistanceEnds.orEmpty()
        return TrackMapModel(circuit, drawn, distanceMap)
    }

    companion object {
        /** Selected cars kept at once. */
        const val MAX_SELECTED = 3
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}

// Mapping.

private fun colorOf(driver: LiveTimingDriver): Color {
    val hex = driver.teamColour ?: driver.teamName?.let { F1DataProvider.getTeamColorByName(it) }
    return LiveUiMapper.parseColor(hex)
}

private fun stylesOf(state: LiveTimingState): TrackMapStyles {
    val cars = LinkedHashMap<String, TrackCarStyle>()
    state.drivers.forEach { driver ->
        cars[driver.racingNumber] = TrackCarStyle(
            racingNumber = driver.racingNumber,
            code = driver.code,
            color = colorOf(driver),
            position = driver.position?.takeIf { driver.showPosition },
        )
    }
    return TrackMapStyles(cars, state.drivers.map { it.racingNumber })
}

private fun cleanGap(value: String?): String? {
    val text = value?.trim().orEmpty()
    if (text.isEmpty() || text == "-" || text.startsWith("LAP", ignoreCase = true)) return null
    return text
}

private fun carOf(driver: LiveTimingDriver, placement: TrackPlacement, raceLike: Boolean): TrackMapCar {
    val position = driver.position?.takeIf { driver.showPosition }
    val gap = when {
        position == 1 && raceLike -> "Leader"
        raceLike -> cleanGap(driver.gapToLeader)
        position == 1 -> driver.bestLap?.value?.takeIf { it.isNotBlank() }
        else -> cleanGap(driver.gapToLeader) ?: driver.bestLap?.value?.takeIf { it.isNotBlank() }
    }
    return TrackMapCar(
        racingNumber = driver.racingNumber,
        code = driver.code,
        color = colorOf(driver),
        position = position,
        placement = placement,
        pitExit = driver.pitOut && !driver.inPit,
        gap = gap,
        tyre = driver.currentTyre?.compound?.let { TyreCompound.from(it.name) },
        tyreAge = driver.currentTyre?.ageLaps,
    )
}

private fun boardOf(feed: TrackMapFeed): TrackMapBoard {
    val state = feed.state
    val snapshot = feed.snapshot
    val raceLike = state.session?.sessionType?.isRaceLike == true
    val cars = state.drivers.map { driver ->
        val placement = snapshot.cars[driver.racingNumber]?.placement ?: TrackCarInput.from(driver).placement
        carOf(driver, placement, raceLike)
    }
    return TrackMapBoard(
        hasSession = state.session != null,
        raceLike = raceLike,
        placedCount = snapshot.placedCount,
        calibrated = snapshot.calibrated,
        running = cars,
        trains = trainsOf(
            snapshot = snapshot,
            cars = cars,
            nowMs = feed.observedAtMs,
            raceLike = raceLike,
            intervals = state.drivers.associate { it.racingNumber to it.interval?.trim()?.removePrefix("+")?.toDoubleOrNull() },
            laps = state.drivers.associate { it.racingNumber to it.numberOfLaps },
        ),
        pitLane = cars.filter { it.placement == TrackPlacement.PIT_LANE },
        out = cars.filter { it.placement == TrackPlacement.OUT },
    )
}

/**
 * Groups the cars on track into trains: runs of cars each within [TRAIN_SECONDS] of the car ahead
 * on the road, lapped cars included. Gaps are estimated from the map positions; between cars that
 * are adjacent in a race classification the official interval ([intervals], seconds by racing
 * number) is used instead. [laps] holds completed laps by racing number.
 */
internal fun trainsOf(
    snapshot: TrackMapSnapshot,
    cars: List<TrackMapCar>,
    nowMs: Long,
    raceLike: Boolean,
    intervals: Map<String, Double?> = emptyMap(),
    laps: Map<String, Int?> = emptyMap(),
): List<TrackTrain> {
    val placed = cars.mapNotNull { car ->
        val estimate = snapshot.cars[car.racingNumber] ?: return@mapNotNull null
        if (estimate.placement != TrackPlacement.TRACK) return@mapNotNull null
        val fraction = snapshot.timeFraction(estimate, nowMs) ?: return@mapNotNull null
        Triple(car, fraction, estimate.lapSeconds)
    }.sortedByDescending { it.second }
    if (placed.size < 2) return emptyList()

    // Gap from each car to the car ahead of it on the road; the first car's is across the line.
    val gaps = placed.indices.map { i ->
        val (car, fraction, lap) = placed[i]
        val (ahead, aheadFraction, _) = placed[if (i == 0) placed.lastIndex else i - 1]
        val official = if (raceLike && car.position != null && ahead.position != null && car.position == ahead.position + 1) {
            intervals[car.racingNumber]
        } else {
            null
        }
        // Sorted by fraction, so only the wrap from the first car to the last crosses the line.
        val share = (aheadFraction - fraction).let { if (it < 0) it + 1 else it }
        official ?: (share * lap)
    }
    val start = gaps.indexOfFirst { it > TRAIN_SECONDS }
    val groups = ArrayList<MutableList<Int>>()
    for (k in placed.indices) {
        val i = (maxOf(start, 0) + k) % placed.size
        if (groups.isEmpty() || gaps[i] > TRAIN_SECONDS) groups += mutableListOf(i) else groups.last() += i
    }
    return groups
        .filter { it.size >= 2 }
        .map { indices ->
            val members = indices.map { placed[it].first }
            TrackTrain(
                label = trainLabel(members, indices.map { i -> (laps[placed[i].first.racingNumber] ?: 0) + placed[i].second }, raceLike),
                cars = members,
                gaps = indices.drop(1).map { String.format(Locale.ROOT, "%.1f", gaps[it]) },
            )
        }
        .sortedBy { train -> train.cars.first().position ?: Int.MAX_VALUE }
}

/** Label of a train; [progress] is each member's laps plus share of the current lap. */
private fun trainLabel(members: List<TrackMapCar>, progress: List<Double>, raceLike: Boolean): String {
    if (!raceLike) return if (members.size == 2) "Within 1 s" else "Train of ${members.size}"
    // Cars a lap or more apart but close on the road: a leader coming up to lap a slower car.
    if ((progress.maxOrNull() ?: 0.0) - (progress.minOrNull() ?: 0.0) > 0.5) return "Lapping"
    val positions = members.map { it.position }
    val consecutive = positions.all { it != null } &&
        positions.zipWithNext().all { (a, b) -> a != null && b != null && b == a + 1 }
    val front = positions.first()
    return when {
        consecutive && members.size == 2 -> "Battle for P$front"
        consecutive -> "P$front to P${positions.last()}"
        else -> "Train of ${members.size}"
    }
}

/** Track status tint, with the marshal sectors under yellow flags taken from race control. */
private fun statusOf(state: LiveTimingState): TrackMapStatus = when (state.trackStatus) {
    TrackStatus.RED -> TrackMapStatus(TrackTint.RED, "Red flag")
    TrackStatus.SAFETY_CAR -> TrackMapStatus(TrackTint.SAFETY_CAR, "Safety car")
    TrackStatus.VSC_DEPLOYED -> TrackMapStatus(TrackTint.VSC, "Virtual safety car")
    TrackStatus.VSC_ENDING -> TrackMapStatus(TrackTint.VSC_ENDING, "Virtual safety car ending")
    TrackStatus.YELLOW -> yellowStatus(state)
    else -> TrackMapStatus()
}

private fun yellowStatus(state: LiveTimingState): TrackMapStatus {
    val active = sortedMapOf<Int, Boolean>()
    state.raceControlMessages.asReversed().forEach { message ->
        val flag = message.flag?.uppercase(Locale.ROOT) ?: return@forEach
        val scope = message.scope?.uppercase(Locale.ROOT)
        when {
            scope == "SECTOR" && message.sector != null && (flag == "YELLOW" || flag == "DOUBLE YELLOW") ->
                active[message.sector] = flag == "DOUBLE YELLOW"
            scope == "SECTOR" && message.sector != null && (flag == "CLEAR" || flag == "GREEN") -> active.remove(message.sector)
            scope == "TRACK" && (flag == "CLEAR" || flag == "GREEN") -> active.clear()
        }
    }
    val double = active.values.any { it }
    val tint = if (double) TrackTint.DOUBLE_YELLOW else TrackTint.YELLOW
    val sectors = active.keys.toList()
    val flag = if (double) "Double yellow" else "Yellow flag"
    val label = when (sectors.size) {
        0 -> flag
        1 -> "$flag in sector ${sectors[0]}"
        else -> "$flag in sectors ${sectors.dropLast(1).joinToString(", ")} and ${sectors.last()}"
    }
    return TrackMapStatus(tint, label)
}
