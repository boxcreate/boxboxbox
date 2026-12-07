package com.f1tracker.ui.redesign.live

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f1tracker.data.live.LapBand
import com.f1tracker.data.live.LiveRaceHistory
import com.f1tracker.data.live.LiveTimingDriver
import com.f1tracker.data.live.LiveTimingRepository
import com.f1tracker.data.live.LiveTimingState
import com.f1tracker.data.live.RaceAnalysis
import com.f1tracker.data.live.RaceHistory
import com.f1tracker.data.live.SpeedTrapId
import com.f1tracker.data.live.WeatherSample
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.ui.design.components.TyreCompound
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** A driver as drawn on the analysis charts. */
@Immutable
internal data class AnalysisDriver(
    val racingNumber: String,
    val code: String,
    val color: Color,
    /** True for the team's second car, drawn with a dashed line. */
    val dashed: Boolean,
    val position: Int?,
)

/** One point of the race trace: seconds behind the leader at the end of [lap]. */
@Immutable
internal data class TracePoint(val lap: Int, val gapS: Float, val pitIn: Boolean)

/** One driver's line on the race trace. Null gaps (lapped laps) break the line. */
@Immutable
internal data class TraceSeries(val driver: AnalysisDriver, val points: List<TracePoint>)

/** Race trace: gap to the leader per lap for every driver. */
@Immutable
internal data class TraceUi(
    val series: List<TraceSeries> = emptyList(),
    val firstLap: Int = 0,
    val lastLap: Int = 0,
    /** Racing numbers of the top five, highlighted until the user picks drivers. */
    val defaultHighlight: Set<String> = emptySet(),
) {
    /** Number of laps the trace spans. */
    val lapSpan: Int get() = if (series.isEmpty()) 0 else lastLap - firstLap + 1

    /** True once the trace spans [MIN_CHART_LAPS] laps and at least one line has two points. */
    val drawable: Boolean get() = lapSpan >= MIN_CHART_LAPS && series.any { it.points.size >= 2 }
}

/** Fewest laps a lap chart needs before it draws; below this the page explains what is coming. */
internal const val MIN_CHART_LAPS = 4

/** One lap on the stint pace chart. */
@Immutable
internal data class PaceLap(
    val lap: Int,
    val timeMs: Long,
    val compound: TyreCompound,
    /** False for in, out, opening and neutralised laps and outliers, which the averages leave out. */
    val clean: Boolean,
)

/** One stint on the stint pace chart; [trendStartMs] and [trendEndMs] are the fitted line at [trendFirstLap] and [trendLastLap]. */
@Immutable
internal data class PaceStint(
    val compound: TyreCompound,
    val firstLap: Int,
    val lastLap: Int,
    val cleanLaps: Int,
    val averageMs: Long?,
    val degradationSPerLap: Double?,
    val trendFirstLap: Int?,
    val trendLastLap: Int?,
    val trendStartMs: Double?,
    val trendEndMs: Double?,
)

/** Lap times by tyre for one driver. */
@Immutable
internal data class PaceUi(
    val driver: AnalysisDriver? = null,
    val laps: List<PaceLap> = emptyList(),
    val stints: List<PaceStint> = emptyList(),
    val firstLap: Int = 0,
    val lastLap: Int = 0,
    /** Lap time range of the vertical axis, from the clean laps. */
    val fastestMs: Long = 0,
    val slowestMs: Long = 0,
)

/** One row of the fastest and ideal lap table. */
@Immutable
internal data class FastestRow(
    val driver: AnalysisDriver,
    val rank: Int,
    val bestLap: String,
    val bestLapNumber: Int?,
    val overallBest: Boolean,
    val ideal: String?,
    /** Best lap minus ideal lap, formatted "0.214", or null without an ideal lap. */
    val toIdeal: String?,
)

/** Overall best time of a sector and its holder. */
@Immutable
internal data class SectorBest(val sector: Int, val time: String, val driver: AnalysisDriver)

/** Best speed trap reading of a driver. */
@Immutable
internal data class SpeedRow(val rank: Int, val driver: AnalysisDriver, val kmh: String, val value: Double)

/** Weather trend. */
@Immutable
internal data class WeatherUi(
    val samples: List<WeatherSample> = emptyList(),
    /** Session start in epoch milliseconds, marked on the chart. */
    val startEpochMs: Long? = null,
)

/** Everything the Analysis page shows. */
@Immutable
internal data class AnalysisUi(
    val hasSession: Boolean = false,
    val raceLike: Boolean = true,
    val currentLap: Int? = null,
    val totalLaps: Int? = null,
    val carsRunning: Int = 0,
    val drivers: List<AnalysisDriver> = emptyList(),
    val trace: TraceUi = TraceUi(),
    /** Safety car, VSC and red flag bands of the race trace. */
    val bands: List<LapBand> = emptyList(),
    /** Race lap in progress when the app began recording this session. */
    val recordedFromLap: Int? = null,
    val pace: PaceUi = PaceUi(),
    val fastest: List<FastestRow> = emptyList(),
    val sectorBests: List<SectorBest> = emptyList(),
    /** Sum of the three overall best sectors. */
    val sessionIdeal: String? = null,
    val speedTrap: List<SpeedRow> = emptyList(),
    val weather: WeatherUi = WeatherUi(),
    val raining: Boolean = false,
    val windMs: Double? = null,
)

/** Builds [AnalysisUi] from the live state and the recorded history. */
internal object AnalysisMapper {

    private const val HIGHLIGHT_COUNT = 5
    private const val SPEED_ROWS = 5

    fun map(state: LiveTimingState, history: RaceHistory, paceDriver: String?): AnalysisUi {
        if (state.isEmpty) return AnalysisUi()
        val drivers = driversOf(state.drivers)
        val byNumber = drivers.associateBy { it.racingNumber }
        val raceLike = state.session?.sessionType?.isRaceLike ?: true
        val laps = if (history.sessionKey == state.session?.sessionKey) history.laps else emptyMap()
        val lapStatus = if (history.sessionKey == state.session?.sessionKey) history.lapStatus else emptyMap()
        val currentLap = state.lapCount?.current
        return AnalysisUi(
            hasSession = true,
            raceLike = raceLike,
            currentLap = currentLap,
            totalLaps = state.lapCount?.total,
            carsRunning = state.drivers.count { !it.retired && !it.stopped },
            drivers = drivers,
            trace = if (raceLike) trace(drivers, laps) else TraceUi(),
            bands = RaceAnalysis.lapBands(state.raceControlMessages, lapStatus, currentLap, includeYellow = false),
            recordedFromLap = history.firstRaceLap.takeIf { history.sessionKey == state.session?.sessionKey },
            pace = pace(byNumber[paceDriver] ?: drivers.firstOrNull(), laps),
            fastest = fastest(state.drivers, byNumber),
            sectorBests = sectorBests(state.drivers, byNumber),
            sessionIdeal = sessionIdeal(state.drivers),
            speedTrap = speedTrap(state.drivers, byNumber),
            weather = WeatherUi(
                samples = state.weatherSeries.ifEmpty { history.weather },
                startEpochMs = startEpochMs(state),
            ),
            raining = state.weather?.raining ?: false,
            windMs = state.weather?.windSpeedMs,
        )
    }

    /** Caution bands for the Tyres strategy chart, including yellow flags. */
    fun tyreBands(state: LiveTimingState, history: RaceHistory): List<LapBand> {
        if (state.isEmpty || state.session?.sessionType?.isRaceLike == false) return emptyList()
        val lapStatus = if (history.sessionKey == state.session?.sessionKey) history.lapStatus else emptyMap()
        return RaceAnalysis.lapBands(state.raceControlMessages, lapStatus, state.lapCount?.current, includeYellow = true)
    }

    private fun driversOf(source: List<LiveTimingDriver>): List<AnalysisDriver> {
        val colors = source.associate { it.racingNumber to teamColor(it) }
        // The team's second car (by racing number) is dashed; teams are grouped by name, or colour.
        val dashed = source
            .groupBy { it.teamName?.lowercase(Locale.ROOT) ?: it.teamColour ?: it.racingNumber }
            .values
            .flatMap { team -> team.sortedBy { it.racingNumber.toIntOrNull() ?: Int.MAX_VALUE }.drop(1) }
            .map { it.racingNumber }
            .toSet()
        return source.map { driver ->
            AnalysisDriver(
                racingNumber = driver.racingNumber,
                code = driver.code,
                color = colors.getValue(driver.racingNumber),
                dashed = driver.racingNumber in dashed,
                position = driver.position,
            )
        }
    }

    private fun teamColor(driver: LiveTimingDriver): Color {
        val hex = driver.teamColour ?: driver.teamName?.let { F1DataProvider.getTeamColorByName(it) }
        val digits = hex?.trim()?.removePrefix("#")?.takeIf { it.length == 6 } ?: return Color.Unspecified
        val value = digits.toLongOrNull(16) ?: return Color.Unspecified
        return Color(0xFF000000L or value)
    }

    private fun trace(drivers: List<AnalysisDriver>, laps: Map<String, List<com.f1tracker.data.live.LapRecord>>): TraceUi {
        val series = drivers.mapNotNull { driver ->
            val points = laps[driver.racingNumber].orEmpty()
                .mapNotNull { lap -> lap.gapS?.let { TracePoint(lap.lap, it.toFloat(), lap.pitIn) } }
            if (points.isEmpty()) null else TraceSeries(driver, points)
        }
        val allLaps = series.flatMap { s -> s.points.map { it.lap } }
        return TraceUi(
            series = series,
            firstLap = allLaps.minOrNull() ?: 0,
            lastLap = allLaps.maxOrNull() ?: 0,
            defaultHighlight = drivers.take(HIGHLIGHT_COUNT).map { it.racingNumber }.toSet(),
        )
    }

    private fun pace(driver: AnalysisDriver?, laps: Map<String, List<com.f1tracker.data.live.LapRecord>>): PaceUi {
        if (driver == null) return PaceUi()
        val records = laps[driver.racingNumber].orEmpty()
        val stints = RaceAnalysis.stintPace(records)
        val clean = stints.flatMap { stint -> stint.cleanLaps.map { it.lap } }.toSet()
        val compoundByLap = stints.flatMap { stint -> stint.laps.map { it.lap to stint.compound } }.toMap()
        val paceLaps = records.mapNotNull { lap ->
            val time = lap.timeMs ?: return@mapNotNull null
            PaceLap(
                lap = lap.lap,
                timeMs = time,
                compound = TyreCompound.from((compoundByLap[lap.lap] ?: lap.compound).name),
                clean = lap.lap in clean,
            )
        }
        val rangeLaps = paceLaps.filter { it.clean }.ifEmpty { paceLaps }
        return PaceUi(
            driver = driver,
            laps = paceLaps,
            stints = stints.map { stint ->
                val first = stint.cleanLaps.firstOrNull()?.lap
                val last = stint.cleanLaps.lastOrNull()?.lap
                PaceStint(
                    compound = TyreCompound.from(stint.compound.name),
                    firstLap = stint.firstLap,
                    lastLap = stint.lastLap,
                    cleanLaps = stint.cleanLaps.size,
                    averageMs = stint.averageMs,
                    degradationSPerLap = stint.degradationSPerLap,
                    trendFirstLap = first.takeIf { stint.trend != null },
                    trendLastLap = last.takeIf { stint.trend != null },
                    trendStartMs = first?.let { stint.trend?.valueAt(it.toDouble()) },
                    trendEndMs = last?.let { stint.trend?.valueAt(it.toDouble()) },
                )
            },
            firstLap = records.firstOrNull()?.lap ?: 0,
            lastLap = records.lastOrNull()?.lap ?: 0,
            fastestMs = rangeLaps.minOfOrNull { it.timeMs } ?: 0L,
            slowestMs = rangeLaps.maxOfOrNull { it.timeMs } ?: 0L,
        )
    }

    private fun fastest(source: List<LiveTimingDriver>, byNumber: Map<String, AnalysisDriver>): List<FastestRow> {
        val timed = source.mapNotNull { driver ->
            val best = RaceAnalysis.parseLapTimeMs(driver.bestLap?.value) ?: return@mapNotNull null
            Triple(driver, best, RaceAnalysis.idealLapMs(driver.sectors.map { it.bestValue }))
        }.sortedBy { it.second }
        val overall = timed.firstOrNull()?.second
        return timed.mapIndexed { index, (driver, best, ideal) ->
            // An ideal lap can only be at or below the best lap; a larger sum means stale sector bests.
            val usableIdeal = ideal?.takeIf { it <= best }
            FastestRow(
                driver = byNumber.getValue(driver.racingNumber),
                rank = index + 1,
                bestLap = RaceAnalysis.formatLapTime(best),
                bestLapNumber = driver.bestLap?.lap,
                overallBest = best == overall,
                ideal = usableIdeal?.let(RaceAnalysis::formatLapTime),
                toIdeal = usableIdeal?.let { RaceAnalysis.formatDelta(best - it) },
            )
        }
    }

    private fun sectorBests(source: List<LiveTimingDriver>, byNumber: Map<String, AnalysisDriver>): List<SectorBest> =
        (0 until 3).mapNotNull { index ->
            val best = source.mapNotNull { driver ->
                val sector = driver.sectors.getOrNull(index) ?: return@mapNotNull null
                val ms = RaceAnalysis.parseLapTimeMs(sector.bestValue) ?: return@mapNotNull null
                Triple(driver, ms, sector.bestRank)
            }.minWithOrNull(compareBy<Triple<LiveTimingDriver, Long, Int?>> { it.second }.thenBy { it.third ?: Int.MAX_VALUE })
                ?: return@mapNotNull null
            SectorBest(sector = index + 1, time = RaceAnalysis.formatLapTime(best.second), driver = byNumber.getValue(best.first.racingNumber))
        }

    private fun sessionIdeal(source: List<LiveTimingDriver>): String? {
        val sectors = (0 until 3).map { index ->
            source.mapNotNull { RaceAnalysis.parseLapTimeMs(it.sectors.getOrNull(index)?.bestValue) }.minOrNull() ?: return null
        }
        return RaceAnalysis.formatLapTime(sectors.sum())
    }

    private fun speedTrap(source: List<LiveTimingDriver>, byNumber: Map<String, AnalysisDriver>): List<SpeedRow> =
        source.mapNotNull { driver ->
            val trap = driver.speedTraps.firstOrNull { it.id == SpeedTrapId.ST } ?: return@mapNotNull null
            val text = trap.bestValue?.trim() ?: return@mapNotNull null
            val kmh = text.toDoubleOrNull() ?: return@mapNotNull null
            Triple(driver, kmh, text)
        }
            .sortedByDescending { it.second }
            .take(SPEED_ROWS)
            .mapIndexed { index, (driver, value, text) ->
                SpeedRow(rank = index + 1, driver = byNumber.getValue(driver.racingNumber), kmh = text, value = value)
            }

    /** Session start from the local start time and the GMT offset ("04:00:00" or "-05:00:00"). */
    private fun startEpochMs(state: LiveTimingState): Long? {
        val session = state.session ?: return null
        val start = session.startDate?.let { runCatching { LocalDateTime.parse(it.trim().take(19)) }.getOrNull() } ?: return null
        val offset = session.gmtOffset?.trim()?.let { text ->
            val negative = text.startsWith("-")
            val parts = text.removePrefix("-").removePrefix("+").split(":")
            val hours = parts.getOrNull(0)?.toIntOrNull() ?: return@let null
            val minutes = parts.getOrNull(1)?.toIntOrNull() ?: 0
            runCatching { ZoneOffset.ofHoursMinutes(if (negative) -hours else hours, if (negative) -minutes else minutes) }.getOrNull()
        } ?: ZoneOffset.UTC
        return start.toEpochSecond(offset) * 1000L
    }
}

/**
 * State holder of the Analysis page and of the caution bands on the Tyres page. It starts the
 * [LiveRaceHistory] recorder; it never connects or disconnects the live timing repository, which
 * the Live screen owns.
 */
@HiltViewModel
class LiveAnalysisViewModel @Inject constructor(
    repository: LiveTimingRepository,
    history: LiveRaceHistory,
) : ViewModel() {

    init {
        history.start()
    }

    private val paceDriver = MutableStateFlow<String?>(null)

    internal val state: StateFlow<AnalysisUi> = combine(repository.state, history.history, paceDriver) { state, recorded, driver ->
        AnalysisMapper.map(state, recorded, driver)
    }
        .conflate()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AnalysisUi())

    /** Safety car, VSC, red flag and yellow flag bands for the Tyres strategy chart. */
    val tyreBands: StateFlow<List<LapBand>> = combine(repository.state, history.history) { state, recorded ->
        AnalysisMapper.tyreBands(state, recorded)
    }
        .conflate()
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Shows the stint pace of the driver with [racingNumber]. */
    fun selectPaceDriver(racingNumber: String) {
        paceDriver.value = racingNumber
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
