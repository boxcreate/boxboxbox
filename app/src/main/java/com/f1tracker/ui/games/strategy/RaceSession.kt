package com.f1tracker.ui.games.strategy

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/*
 * One race on screen: the simulation, the clock that runs its laps, and the immutable views of it
 * that the race screen draws. The screen drives [RaceSession.advance] from the frame clock.
 */

/** One car's row in the timing tower. */
@Immutable
internal data class TowerRow(
    val id: Int,
    val code: String,
    val color: Long,
    val player: Boolean,
    val position: Int,
    /** Gap to the car ahead in seconds; null for the leader. */
    val interval: Double?,
    /** Race time so far, in seconds. */
    val time: Double,
    val compound: Compound,
    val age: Int,
    val stops: Int,
    /** Stopped at the end of the lap just run. */
    val pitted: Boolean,
    /** Places gained (positive) or lost on the lap just run. */
    val change: Int,
)

/** A lap of the race strip at the top of the race screen. */
@Immutable
internal data class StripLap(val done: Boolean, val wet: Boolean, val rainLikely: Boolean, val safetyCar: Boolean)

/** What the race screen shows after each lap. */
@Immutable
internal data class RaceView(
    val lap: Int,
    val laps: Int,
    val runningLap: Int,
    val rows: List<TowerRow>,
    val wetness: Double,
    val raining: Boolean,
    val safetyCar: Boolean,
    val compound: Compound,
    val condition: Double,
    val age: Int,
    val lapsLeftInTyres: Int,
    val position: Int,
    val ruleMet: Boolean,
    val usedDry: Set<Compound>,
    val strip: List<StripLap>,
    val finished: Boolean,
    /** The weather to come, in words: "Rain likely from lap 14", "Track drying". */
    val forecast: String,
    /** Laps in a row the player has been held up behind the car ahead. */
    val heldLaps: Int,
)

/** A radio call with the lap it came on, keyed for animation. */
@Immutable
internal data class RadioItem(val key: Int, val lap: Int, val call: RadioCall)

@Stable
internal class RaceSession(val setup: RaceSetup, start: Compound) {

    private val race = StrategyRace(setup, start)
    private val seenWet = BooleanArray(setup.laps + 1)
    private val seenSafetyCar = BooleanArray(setup.laps + 1)
    private var radioKey = 0

    var fast: Boolean by mutableStateOf(false)
    var paused: Boolean by mutableStateOf(false)
    var boxCall: Compound? by mutableStateOf(null)
        private set
    var mode: PaceMode by mutableStateOf(PaceMode.Normal)
        private set

    var view: RaceView by mutableStateOf(snapshot(emptyMap()))
        private set

    /** The radio call on screen: the most important of the last laps. */
    var radio: RadioItem by mutableStateOf(
        RadioItem(radioKey++, 0, RadioCall("Pit wall", "Lights out. P${setup.playerSlot} on ${start.plural}. Have a good race.", RadioCall.Tone.Info, 0)),
    )
        private set

    /** Share of the running lap done. */
    var progress: Float by mutableFloatStateOf(0f)
        private set

    /** Bumped on every lap; the screen keys haptics and animations on it. */
    var lapTick: Int by mutableStateOf(0)
        private set

    /** Places gained (positive) or lost on the last lap. */
    var lastChange: Int = 0
        private set

    val finished: Boolean get() = race.finished

    fun setPace(value: PaceMode) {
        mode = value
        race.mode = value
    }

    fun callBox(compound: Compound?) {
        boxCall = compound
        race.boxCall = compound
    }

    fun rejoin(): Rejoin? = race.rejoin()

    fun tyreLife(compound: Compound): Double = race.tyreLife(compound)

    /**
     * What a fresh set of [compound] would gain (negative) or lose a lap against the current set,
     * next lap, when a stop now would put it on the car: in the conditions the radar gives for that
     * lap, against the current set one lap older.
     */
    fun paceAgainstNow(compound: Compound): Double {
        val car = race.player
        val next = (race.runningLap + 1).coerceAtMost(setup.laps)
        val w = setup.weather.wet(next)
        val life = race.tyreLife(car.compound)
        val sc = race.safetyCar != null
        val nextWear = car.wear + TyreModel.wearPerLap(car.compound, life, race.wetness, mode, sc)
        val nextUsed = car.used + TyreModel.usePerLap(car.compound, life, race.wetness, mode, sc)
        val now = TyreModel.pace(car.compound, w) + TyreModel.wearLoss(car.compound, nextWear, nextUsed, life)
        return TyreModel.pace(compound, w) - now
    }

    fun result(): RaceResult = race.result()

    /** Seconds of real time one lap takes now. */
    private val lapSeconds: Float
        get() = (if (fast) FastLap else NormalLap) * (if (race.safetyCar != null) SafetyCarStretch else 1f)

    /** Moves the clock on by [seconds]; runs a lap when the running one is done. */
    fun advance(seconds: Float) {
        if (paused || race.finished) return
        progress += seconds / lapSeconds
        if (progress >= 1f) {
            progress = 0f
            runLap()
        }
    }

    private fun runLap() {
        val before = race.order.associate { it.id to it.position }
        val wasPosition = race.playerPosition
        val report = race.runLap()
        seenWet[report.lap] = setup.weather.wet(report.lap) >= StrategyRace.Crossover
        seenSafetyCar[report.lap] = setup.safetyCarOn(report.lap) != null
        boxCall = null
        lastChange = wasPosition - race.playerPosition
        view = snapshot(before, report.stopped.toSet())
        // One call at a time, the most important first: an urgent call stays up for two laps
        // unless something as urgent replaces it.
        val top = report.radio.firstOrNull()
        if (top != null) {
            val current = radio
            val hold = current.call.priority >= UrgentRadio && report.lap - current.lap < 2 && top.priority < current.call.priority
            if (!hold) radio = RadioItem(radioKey++, report.lap, top)
        }
        lapTick++
    }

    private fun snapshot(before: Map<Int, Int>, stopped: Set<Int> = emptySet()): RaceView {
        val order = race.order
        val rows = order.mapIndexed { index, car ->
            TowerRow(
                id = car.id,
                code = car.entrant.code,
                color = car.entrant.color,
                player = car.isPlayer,
                position = index + 1,
                interval = if (index == 0) null else car.time - order[index - 1].time,
                time = car.time,
                compound = car.compound,
                age = car.age,
                stops = car.stops,
                pitted = car.id in stopped,
                change = before[car.id]?.let { it - (index + 1) } ?: 0,
            )
        }
        val me = race.player
        val running = race.runningLap
        val weather = setup.weather
        val strip = (1..setup.laps).map { lap ->
            val done = lap <= race.lap
            StripLap(
                done = done,
                wet = done && seenWet[lap],
                rainLikely = !done && weather.forecastLap != null && lap in (weather.forecastLap - 1)..(weather.forecastLap + 3),
                safetyCar = done && seenSafetyCar[lap] || (lap == running && race.safetyCar != null),
            )
        }
        val life = race.tyreLife(me.compound)
        return RaceView(
            lap = race.lap,
            laps = setup.laps,
            runningLap = running,
            rows = rows,
            wetness = race.wetness,
            raining = weather.raining(running),
            safetyCar = race.safetyCar != null,
            compound = me.compound,
            condition = me.condition,
            age = me.age,
            lapsLeftInTyres = ((1.0 - me.used) * life / TyreModel.cliffFactor(mode)).toInt().coerceAtLeast(0),
            position = race.playerPosition,
            ruleMet = me.ruleMet,
            usedDry = me.usedDry.toSet(),
            strip = strip,
            finished = race.finished,
            forecast = forecastText(running),
            heldLaps = me.heldLaps,
        )
    }

    private fun forecastText(lap: Int): String {
        val weather = setup.weather
        val from = weather.rainFrom
        val until = weather.rainUntil
        return when {
            from == null -> if (weather.rainRisk >= 20) "Dry, small chance of rain" else "Dry all race"
            lap < from -> {
                val shown = if (from - lap <= 3) from else weather.forecastLap ?: from
                if (shown - lap <= 1) "Rain expected next lap" else "Rain likely from lap $shown"
            }
            until != null && lap <= until -> "Rain falling"
            weather.wet(lap) > 0.02 -> "Rain stopped, track drying"
            else -> "Track dry again"
        }
    }

    companion object {
        /** Radio calls from this priority up are urgent: rain, the safety car, tyres going off, the pit window. */
        const val UrgentRadio = 80
        const val NormalLap = 2.6f
        const val FastLap = 1.3f
        const val SafetyCarStretch = 1.35f
    }
}
