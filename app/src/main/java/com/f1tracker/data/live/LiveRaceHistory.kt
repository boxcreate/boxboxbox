package com.f1tracker.data.live

import android.content.Context
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One completed lap of one driver, as observed on the live feed. */
data class LapRecord(
    /** Lap number (the driver's NumberOfLaps once the lap completed). */
    val lap: Int,
    /** Lap time in milliseconds; null when the feed sent none (the opening lap, for example). */
    val timeMs: Long?,
    /** Seconds behind the leader when the lap completed: 0 for the leader, null when lapped or unknown. */
    val gapS: Double?,
    val compound: TyreCompound,
    /** Laps on the tyre set at the end of the lap, including earlier use. */
    val tyreAge: Int?,
    /** True when the lap ended in the pit lane (in lap). */
    val pitIn: Boolean,
    /** True when the lap started in the pit lane (out lap). */
    val pitOut: Boolean,
    /** Most severe track status seen while the driver ran the lap. */
    val trackStatus: TrackStatus,
    /** Device time of the update that completed the lap. */
    val completedAtMs: Long,
)

/** Lap history of the current session, recorded from the moment the app received the feed. */
data class RaceHistory(
    val sessionKey: Int? = null,
    /** Race lap in progress when recording began, or null outside races. */
    val firstRaceLap: Int? = null,
    /** Completed laps per racing number, in lap order. */
    val laps: Map<String, List<LapRecord>> = emptyMap(),
    /** Most severe track status seen on each race lap (the leader's lap in progress). */
    val lapStatus: Map<Int, TrackStatus> = emptyMap(),
    /** Weather readings taken once a minute, for feeds that send no WeatherDataSeries. */
    val weather: List<WeatherSample> = emptyList(),
    /** Per-driver state of the lap in progress. */
    val running: Map<String, RunningLap> = emptyMap(),
)

/** What has been seen of a driver's lap in progress. */
data class RunningLap(
    val status: TrackStatus,
    val sawPitOut: Boolean,
    val pitStops: Int?,
)

/**
 * Pure reducer that folds each [LiveTimingState] into a [RaceHistory]. A lap is recorded when a
 * driver's NumberOfLaps increases; the lap time and the gap are corrected for [SETTLE_MS] after
 * that, in case the feed sends them in a later update.
 */
internal object RaceHistoryRecorder {

    /** Window after a lap completes during which late lap time and gap updates are applied. */
    const val SETTLE_MS = 3_000L

    /** Interval between recorded weather readings. */
    const val WEATHER_INTERVAL_MS = 60_000L

    private const val MAX_WEATHER_SAMPLES = 480

    fun reduce(previous: RaceHistory, state: LiveTimingState): RaceHistory {
        if (state.session == null && state.drivers.isEmpty()) return previous
        val key = state.session?.sessionKey
        val raceLap = state.lapCount?.current
        // A race lap below laps already recorded means the feed started over (a replay of the
        // same session), so the history starts over with it.
        val rewound = key == previous.sessionKey && raceLap != null && raceLap > 0 &&
            previous.laps.values.any { (it.lastOrNull()?.lap ?: 0) > raceLap }
        val base = if (key != previous.sessionKey || rewound) RaceHistory(sessionKey = key) else previous
        val now = state.updatedAtEpochMs
        val status = state.trackStatus
        var changed = base !== previous

        val firstRaceLap = base.firstRaceLap ?: raceLap?.takeIf { it > 0 }
        if (firstRaceLap != base.firstRaceLap) changed = true

        var lapStatus = base.lapStatus
        if (raceLap != null && raceLap > 0 && status != TrackStatus.UNKNOWN) {
            val known = lapStatus[raceLap]
            if (known == null || RaceAnalysis.severity(status) > RaceAnalysis.severity(known)) {
                lapStatus = lapStatus + (raceLap to status)
                changed = true
            }
        }

        var laps: MutableMap<String, List<LapRecord>>? = null
        var running: MutableMap<String, RunningLap>? = null
        for (driver in state.drivers) {
            val number = driver.racingNumber
            val recorded = base.laps[number].orEmpty()
            val last = recorded.lastOrNull()
            val run = base.running[number]
            val completed = driver.numberOfLaps

            // A car already out when recording starts has no lap to record.
            val firstSightOfRetiredCar = last == null && (driver.retired || driver.stopped)
            if (completed != null && completed > 0 && (last == null || completed > last.lap) && !firstSightOfRetiredCar) {
                val pitStopsUp = run?.pitStops != null && driver.numberOfPitStops != null && driver.numberOfPitStops > run.pitStops
                val lap = LapRecord(
                    lap = completed,
                    timeMs = RaceAnalysis.parseLapTimeMs(driver.lastLap?.value),
                    gapS = RaceAnalysis.parseGapSeconds(driver.gapToLeader, driver.position),
                    compound = compoundOf(driver),
                    tyreAge = driver.currentTyre?.ageLaps ?: driver.stints.lastOrNull()?.totalLaps,
                    // The pit stop count is a fallback for in laps whose InPit flag was not seen; an
                    // out lap never counts, whichever end of the stop the count changes at.
                    pitIn = driver.inPit || (pitStopsUp && last?.pitIn != true),
                    pitOut = (last?.pitIn == true && last.lap == completed - 1) || run?.sawPitOut == true,
                    trackStatus = worst(run?.status ?: status, status),
                    completedAtMs = now,
                )
                (laps ?: base.laps.toMutableMap().also { laps = it })[number] = recorded + lap
                (running ?: base.running.toMutableMap().also { running = it })[number] =
                    RunningLap(status = status, sawPitOut = false, pitStops = driver.numberOfPitStops)
                changed = true
                continue
            }

            if (last != null && completed == last.lap && now - last.completedAtMs in 0..SETTLE_MS) {
                val time = RaceAnalysis.parseLapTimeMs(driver.lastLap?.value) ?: last.timeMs
                val gap = RaceAnalysis.parseGapSeconds(driver.gapToLeader, driver.position) ?: last.gapS
                if (time != last.timeMs || gap != last.gapS) {
                    (laps ?: base.laps.toMutableMap().also { laps = it })[number] =
                        recorded.dropLast(1) + last.copy(timeMs = time, gapS = gap)
                    changed = true
                }
            } else if (last != null && completed == last.lap && last.timeMs == null) {
                val time = RaceAnalysis.parseLapTimeMs(driver.lastLap?.value)
                if (time != null && last.lap > 1) {
                    (laps ?: base.laps.toMutableMap().also { laps = it })[number] = recorded.dropLast(1) + last.copy(timeMs = time)
                    changed = true
                }
            }

            val next = RunningLap(
                status = worst(run?.status ?: status, status),
                sawPitOut = (run?.sawPitOut ?: false) || driver.pitOut,
                pitStops = run?.pitStops ?: driver.numberOfPitStops,
            )
            if (next != run) {
                (running ?: base.running.toMutableMap().also { running = it })[number] = next
                changed = true
            }
        }

        var weather = base.weather
        val reading = state.weather
        if (reading != null && now > 0 && (weather.isEmpty() || now - weather.last().epochMs >= WEATHER_INTERVAL_MS)) {
            weather = (weather + WeatherSample(
                epochMs = now,
                airTempC = reading.airTempC,
                trackTempC = reading.trackTempC,
                humidityPercent = reading.humidityPercent,
                raining = reading.raining,
                windSpeedMs = reading.windSpeedMs,
            )).takeLast(MAX_WEATHER_SAMPLES)
            changed = true
        }

        if (!changed) return previous
        return base.copy(
            firstRaceLap = firstRaceLap,
            laps = laps ?: base.laps,
            lapStatus = lapStatus,
            weather = weather,
            running = running ?: base.running,
        )
    }

    private fun worst(a: TrackStatus, b: TrackStatus): TrackStatus =
        if (RaceAnalysis.severity(b) > RaceAnalysis.severity(a)) b else a

    private fun compoundOf(driver: LiveTimingDriver): TyreCompound =
        driver.currentTyre?.compound?.takeIf { it != TyreCompound.UNKNOWN }
            ?: driver.stints.lastOrNull()?.compound
            ?: TyreCompound.UNKNOWN
}

/**
 * JSON form of a [RaceHistory], built with Gson's tree API so it does not depend on reflection
 * (and survives code shrinking). Laps and weather readings are stored as compact arrays. The
 * per-driver running state is not stored; it rebuilds from the next update.
 */
internal object RaceHistoryCodec {

    private const val VERSION = 1

    fun encode(history: RaceHistory): String {
        val root = JsonObject()
        root.addProperty("v", VERSION)
        root.addProperty("session", history.sessionKey)
        root.addProperty("firstLap", history.firstRaceLap)
        val laps = JsonObject()
        history.laps.forEach { (number, records) ->
            val array = JsonArray()
            records.forEach { lap ->
                array.add(
                    JsonArray().apply {
                        add(lap.lap)
                        add(lap.timeMs)
                        add(lap.gapS)
                        add(lap.compound.name)
                        add(lap.tyreAge)
                        add(lap.pitIn)
                        add(lap.pitOut)
                        add(lap.trackStatus.name)
                        add(lap.completedAtMs)
                    },
                )
            }
            laps.add(number, array)
        }
        root.add("laps", laps)
        val status = JsonObject()
        history.lapStatus.forEach { (lap, value) -> status.addProperty(lap.toString(), value.name) }
        root.add("status", status)
        val weather = JsonArray()
        history.weather.forEach { sample ->
            weather.add(
                JsonArray().apply {
                    add(sample.epochMs)
                    add(sample.airTempC)
                    add(sample.trackTempC)
                    add(sample.humidityPercent)
                    add(sample.raining)
                    add(sample.windSpeedMs)
                },
            )
        }
        root.add("weather", weather)
        return root.toString()
    }

    /** Parses [text]; null when it is not a history of this version. */
    fun decode(text: String): RaceHistory? = runCatching {
        val root = JsonParser.parseString(text).asJsonObject
        if (root.get("v")?.asInt != VERSION) return null
        val laps = root.getAsJsonObject("laps").entrySet().associate { (number, value) ->
            number to value.asJsonArray.map { element ->
                val lap = element.asJsonArray
                LapRecord(
                    lap = lap[0].asInt,
                    timeMs = lap[1].orNull()?.asLong,
                    gapS = lap[2].orNull()?.asDouble,
                    compound = enumOr(lap[3].asString, TyreCompound.UNKNOWN),
                    tyreAge = lap[4].orNull()?.asInt,
                    pitIn = lap[5].asBoolean,
                    pitOut = lap[6].asBoolean,
                    trackStatus = enumOr(lap[7].asString, TrackStatus.UNKNOWN),
                    completedAtMs = lap[8].asLong,
                )
            }
        }
        val status = root.getAsJsonObject("status").entrySet().associate { (lap, value) ->
            lap.toInt() to enumOr(value.asString, TrackStatus.UNKNOWN)
        }
        val weather = root.getAsJsonArray("weather").map { element ->
            val sample = element.asJsonArray
            WeatherSample(
                epochMs = sample[0].asLong,
                airTempC = sample[1].orNull()?.asDouble,
                trackTempC = sample[2].orNull()?.asDouble,
                humidityPercent = sample[3].orNull()?.asDouble,
                raining = sample[4].asBoolean,
                windSpeedMs = sample[5].orNull()?.asDouble,
            )
        }
        RaceHistory(
            sessionKey = root.get("session").orNull()?.asInt,
            firstRaceLap = root.get("firstLap").orNull()?.asInt,
            laps = laps,
            lapStatus = status,
            weather = weather,
        )
    }.getOrNull()

    private fun JsonElement?.orNull(): JsonElement? = if (this == null || isJsonNull) null else this

    private inline fun <reified T : Enum<T>> enumOr(name: String, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}

/**
 * Records the lap history of the live session from [LiveTimingRepository.state]: lap times, gaps
 * to the leader, tyres, pit laps and track status per lap, which the timing state itself does
 * not keep. History resets when the session key changes. It does not connect the repository; it
 * only observes it.
 *
 * The history of the current session is saved to `cacheDir/live_history/<sessionKey>.json` when
 * the race moves on a lap and otherwise at most every [SAVE_INTERVAL_MS], and restored by
 * [start], so restarting the app keeps the laps already seen. Files of other sessions are deleted.
 */
@Singleton
class LiveRaceHistory @Inject constructor(
    private val repository: LiveTimingRepository,
    @ApplicationContext context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val _history = MutableStateFlow(RaceHistory())
    private val directory = File(context.cacheDir, DIRECTORY)
    private val writeLock = Mutex()
    private var lastSaveAtMs = 0L
    private var lastSavedLap = 0
    private var lastSavedSession: Int? = null

    /** History of the current session. */
    val history: StateFlow<RaceHistory> = _history.asStateFlow()

    /** Restores the saved history, then starts observing the repository. Later calls have no effect. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            withContext(Dispatchers.IO) { load() }?.let { stored ->
                _history.value = stored
                lastSavedSession = stored.sessionKey
                lastSavedLap = maxLap(stored)
                lastSaveAtMs = System.currentTimeMillis()
            }
            repository.state.collect { state ->
                val previous = _history.value
                val next = RaceHistoryRecorder.reduce(previous, state)
                if (next !== previous) {
                    _history.value = next
                    saveIfDue(next)
                }
            }
        }
    }

    private fun saveIfDue(history: RaceHistory) {
        val key = history.sessionKey ?: return
        val now = System.currentTimeMillis()
        val lap = maxLap(history)
        val lapDone = key != lastSavedSession || lap > lastSavedLap
        if (!lapDone && now - lastSaveAtMs < SAVE_INTERVAL_MS) return
        lastSaveAtMs = now
        lastSavedLap = lap
        lastSavedSession = key
        scope.launch(Dispatchers.IO) {
            writeLock.withLock { write(key, history) }
        }
    }

    private fun write(key: Int, history: RaceHistory) {
        runCatching {
            directory.mkdirs()
            val target = File(directory, "$key.json")
            val temporary = File(directory, "$key.json.tmp")
            temporary.writeText(RaceHistoryCodec.encode(history))
            if (!temporary.renameTo(target)) {
                target.delete()
                temporary.renameTo(target)
            }
            directory.listFiles()?.filter { it.name != target.name }?.forEach { it.delete() }
        }.onFailure { Log.w(TAG, "Could not save the race history", it) }
    }

    /** The most recently saved history, or null; unreadable files are removed. */
    private fun load(): RaceHistory? {
        val newest = directory.listFiles { file -> file.name.endsWith(".json") }?.maxByOrNull { it.lastModified() } ?: return null
        val history = runCatching { RaceHistoryCodec.decode(newest.readText()) }.getOrNull()
        if (history == null) newest.delete()
        return history
    }

    private fun maxLap(history: RaceHistory): Int = history.laps.values.maxOfOrNull { it.lastOrNull()?.lap ?: 0 } ?: 0

    private companion object {
        const val TAG = "LiveRaceHistory"
        const val DIRECTORY = "live_history"
        const val SAVE_INTERVAL_MS = 15_000L
    }
}
