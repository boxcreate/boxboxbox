package com.f1tracker.ui.games.strategy

import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/*
 * The race itself, lap by lap. Each lap every car gets a lap time from its pace, its tyres (compound,
 * wear, the cliff), the track's wetness, the fuel it has burned and a little scatter; then the
 * field is worked through from the front: a car that comes within a second of the car ahead loses
 * time in its dirty air and stays behind unless it is clearly faster. A stop costs the circuit's
 * pit loss (about half under the safety car) and the car rejoins wherever that time puts it. Under
 * the safety car the order is frozen and the field closes up.
 *
 * The player calls the tyres, the stops and the pace; the 19 AI cars follow the plans and habits
 * the seed gave them. Pure and deterministic: the same setup and the same calls give the same race.
 */

/** One stint: [compound] from the start of [fromLap] to the end of [toLap]. */
data class Stint(val compound: Compound, val fromLap: Int, val toLap: Int) {
    val laps: Int get() = toLap - fromLap + 1
}

/** A car's state during the race. */
class RaceCar internal constructor(val entrant: Entrant, start: Compound) {
    val id: Int get() = entrant.id
    val isPlayer: Boolean get() = entrant.isPlayer

    /** Race time so far, in seconds, from the start signal. */
    var time: Double = 0.0
        internal set
    var compound: Compound = start
        internal set

    /** Rubber worn on the current set, as a share of its life: drives the gradual loss of pace. */
    var wear: Double = 0.0
        internal set

    /** Share of the current set's life used: 0 new, 1 at the cliff. */
    var used: Double = 0.0
        internal set

    /** Laps on the current set. */
    var age: Int = 0
        internal set
    var stops: Int = 0
        internal set
    var lastLap: Double = 0.0
        internal set

    /** The lap at whose end the car last stopped, 0 for none. */
    var pittedLap: Int = 0
        internal set
    var position: Int = entrant.slot
        internal set

    /** Laps in a row spent held up in the dirty air of the car ahead. */
    var heldLaps: Int = 0
        internal set
    internal val stintStarts = mutableListOf(1 to start)
    internal var plan: MutableList<PlannedStop> = mutableListOf()
    internal val usedDry = mutableSetOf<Compound>().apply { if (start.dry) add(start) }
    internal var usedWet: Boolean = !start.dry

    /** Whether the car has met the rule of two dry compounds (void once it has run wet tyres). */
    val ruleMet: Boolean get() = usedWet || usedDry.size >= 2

    /** Tyre condition the player sees: 1 new, 0 at or past the cliff. */
    val condition: Double get() = (1.0 - used).coerceIn(0.0, 1.0)

    /** The car's stints, the last one running to [lastLap]. */
    fun stints(lastLap: Int): List<Stint> = stintStarts.mapIndexed { index, (from, compound) ->
        val to = if (index < stintStarts.lastIndex) stintStarts[index + 1].first - 1 else lastLap
        Stint(compound, from, to)
    }.filter { it.toLap >= it.fromLap }
}

/** A radio call shown to the player. [tone] colours it; higher [priority] wins a crowded lap. */
data class RadioCall(val from: String, val text: String, val tone: Tone, val priority: Int) {
    enum class Tone { Info, Caution, Good, Bad }
}

/** What one lap produced: the radio calls for the player and the cars that stopped. */
class LapReport(val lap: Int, val radio: List<RadioCall>, val stopped: List<Int>, val playerStopTime: Double?)

/** Where the player would rejoin after a stop at the end of the running lap. */
data class Rejoin(val position: Int, val ahead: String?, val gapAhead: Double?, val behind: String?, val gapBehind: Double?)

/** One car in the final classification. */
class Classified(
    val position: Int,
    val entrant: Entrant,
    /** Race time with penalties, in seconds. */
    val time: Double,
    val penalty: Double,
    val stops: Int,
    val stints: List<Stint>,
) {
    val points: Int get() = Points.getOrElse(position - 1) { 0 }

    companion object {
        val Points = listOf(25, 18, 15, 12, 10, 8, 6, 4, 2, 1)
    }
}

/** The finished race. */
class RaceResult(val setup: RaceSetup, val classification: List<Classified>) {
    val player: Classified get() = classification.first { it.entrant.isPlayer }
    val winner: Classified get() = classification.first()

    /** The player's race time in milliseconds, the leaderboard score. */
    val scoreMillis: Long get() = (player.time * 1000).roundToLong()
    val gapToWinner: Double get() = player.time - winner.time
}

/** One race of [setup], the player starting on [playerStart]. */
class StrategyRace(val setup: RaceSetup, playerStart: Compound) {

    val laps: Int = setup.laps
    private val circuit = setup.circuit

    /** Laps completed. */
    var lap: Int = 0
        private set

    /** The player's pace mode for the running lap and after. */
    var mode: PaceMode = PaceMode.Normal

    /** The player's call to stop at the end of the running lap, onto this compound. */
    var boxCall: Compound? = null

    val cars: List<RaceCar> = setup.grid.map { entrant ->
        if (entrant.ai == null) {
            RaceCar(entrant, playerStart)
        } else {
            val plan = bestPlan(0, null, 0.0, emptySet(), false, planRandom(entrant.ai, 0), startPreference(entrant.slot))
            RaceCar(entrant, plan.start).also { car ->
                car.plan = biased(plan.stops, entrant.ai, 0)
                car.usedDry.clear()
                car.usedDry += plan.start
            }
        }
    }

    val player: RaceCar = cars.first { it.isPlayer }

    /** Cars in race order. */
    val order: List<RaceCar> get() = cars.sortedBy { it.time }

    val finished: Boolean get() = lap >= laps

    /** The lap now running (1-based), or the last lap once finished. */
    val runningLap: Int get() = min(lap + 1, laps)

    /** Track wetness on the running lap. */
    val wetness: Double get() = setup.weather.wet(runningLap)

    /** The safety car period on the running lap, if any. */
    val safetyCar: SafetyCarPeriod? get() = if (finished) null else setup.safetyCarOn(runningLap)

    private var playerLastCondition = 1.0
    private var playerWarnedRule = false

    /** The stint (by stops made) in which the pit window was last called. */
    private var playerWindowStint = -1

    init {
        // Grid: the cars cross the line a little apart, in grid order.
        cars.forEach { car -> car.time = (car.entrant.slot - 1) * GridSpacing }
    }

    fun tyreLife(compound: Compound): Double = setup.tyreLife(compound)

    // ------------------------------------------------------------------------------------------
    // Lap times

    private fun fuel(lap: Int): Double = -FuelPerLap * (lap - 1)

    /** A car's lap time on [lap] in clean air, without the scatter. */
    private fun pace(car: RaceCar, lap: Int, mode: PaceMode): Double {
        val w = setup.weather.wet(lap)
        if (setup.safetyCarOn(lap) != null) return circuit.baseLap * SafetyCarSlowdown + fuel(lap) + w * 6.0
        val life = tyreLife(car.compound)
        return circuit.baseLap + fuel(lap) + car.entrant.pace +
            TyreModel.pace(car.compound, w) +
            TyreModel.wearLoss(car.compound, car.wear, car.used, life) +
            mode.lapDelta +
            if (lap == 1) StandingStart else 0.0
    }

    private fun modeOf(car: RaceCar): PaceMode = if (car.isPlayer) mode else PaceMode.Normal

    private fun pitCost(car: RaceCar, lap: Int): Double {
        val base = if (setup.safetyCarOn(lap) != null) circuit.pitLoss * SafetyCarPitShare else circuit.pitLoss
        return base + setup.stopExtra[car.id][lap]
    }

    // ------------------------------------------------------------------------------------------
    // The lap

    /** Runs the next lap with the player's current calls, and reports what happened. */
    fun runLap(): LapReport {
        check(!finished) { "The race is over." }
        val lapNo = lap + 1
        val radio = mutableListOf<RadioCall>()
        val sc = setup.safetyCarOn(lapNo)
        val w = setup.weather.wet(lapNo)
        val before = order
        val positionsBefore = before.associate { it.id to (before.indexOf(it) + 1) }

        // Calls: who stops at the end of this lap, and onto what.
        val calls = HashMap<Int, Compound>()
        for (car in cars) {
            val call = if (car.isPlayer) boxCall else aiCall(car, lapNo)
            if (call != null && lapNo < laps) calls[car.id] = call
        }

        // Clean-air lap times.
        val intrinsic = DoubleArray(cars.size)
        for (car in cars) intrinsic[car.id] = pace(car, lapNo, modeOf(car)) + if (sc == null) setup.noise[car.id][lapNo] else 0.0

        val newTime = DoubleArray(cars.size)
        val held = BooleanArray(cars.size)
        if (sc != null) {
            // Safety car: everyone at its pace, stops at half price, then the field closes up.
            for (car in before) {
                newTime[car.id] = car.time + intrinsic[car.id] + if (car.id in calls) pitCost(car, lapNo) else 0.0
            }
            val queue = before.sortedBy { newTime[it.id] }
            for (index in 1 until queue.size) {
                val ahead = newTime[queue[index - 1].id]
                val gap = newTime[queue[index].id] - ahead
                val spacing = SafetyCarSpacing + 0.05 * (queue[index].id % 3)
                newTime[queue[index].id] = ahead + max(spacing, gap * SafetyCarSqueeze)
            }
        } else {
            val outcome = Traffic.resolve(
                before.map { car ->
                    Traffic.Entry(
                        time = car.time,
                        lap = intrinsic[car.id],
                        stopCost = if (car.id in calls) pitCost(car, lapNo) else null,
                        holdJitter = 0.04 * (car.id % 4),
                    )
                },
                // No DRS on the first two laps: the start order is even harder to break.
                passMargin = circuit.passMargin + if (lapNo <= 2) NoDrsMargin else 0.0,
            )
            before.forEachIndexed { index, car ->
                newTime[car.id] = outcome.times[index]
                held[car.id] = outcome.held[index]
            }
        }

        val startTimes = before.map { it.id to it.time }

        // Apply: times, tyres, stops.
        val stopped = mutableListOf<Int>()
        var playerStopTime: Double? = null
        for (car in cars) {
            val life = tyreLife(car.compound)
            car.wear += TyreModel.wearPerLap(car.compound, life, w, modeOf(car), sc != null)
            car.used += TyreModel.usePerLap(car.compound, life, w, modeOf(car), sc != null)
            car.age += 1
            car.lastLap = newTime[car.id] - car.time
            car.time = newTime[car.id]
            car.heldLaps = if (held[car.id]) car.heldLaps + 1 else 0
            val call = calls[car.id]
            if (call != null) {
                if (car.isPlayer) playerStopTime = 2.0 + setup.stopExtra[car.id][lapNo]
                car.compound = call
                car.wear = 0.0
                car.used = 0.0
                car.age = 0
                car.stops += 1
                car.pittedLap = lapNo
                car.stintStarts += (lapNo + 1) to call
                if (call.dry) car.usedDry += call else car.usedWet = true
                stopped += car.id
                if (car.plan.firstOrNull()?.let { it.lap <= lapNo } == true) car.plan.removeAt(0)
            }
        }
        lap = lapNo
        boxCall = null
        lastStart = startTimes
        lastStopped = stopped.toSet()

        val after = order
        after.forEachIndexed { index, car -> car.position = index + 1 }
        if (lap >= laps) applyPenalties()

        radio += radioFor(lapNo, positionsBefore, stopped, playerStopTime)
        return LapReport(lapNo, radio.sortedByDescending { it.priority }, stopped, playerStopTime)
    }

    // ------------------------------------------------------------------------------------------
    // AI pit walls

    private fun aiCall(car: RaceCar, lapNo: Int): Compound? {
        val traits = car.entrant.ai ?: return null
        val remaining = laps - lapNo
        if (remaining <= 0) return null
        val w = setup.weather.wet(lapNo)
        val compound = car.compound
        // The weather first.
        if (compound.dry) {
            if (w >= traits.rainCall) return if (w >= traits.wetCall) Compound.Wet else Compound.Intermediate
        } else if (compound == Compound.Intermediate) {
            if (w >= traits.wetCall && worthSwapping(Compound.Intermediate, Compound.Wet, w, remaining)) return Compound.Wet
            if (w <= traits.dryCall && !rainingSoon(lapNo)) return replan(car, lapNo, traits)
        } else {
            if (w <= traits.dryCall && !rainingSoon(lapNo)) return replan(car, lapNo, traits)
            if (w < traits.wetCall - 0.1 && worthSwapping(Compound.Wet, Compound.Intermediate, w, remaining)) return Compound.Intermediate
        }
        if (!compound.dry) {
            return if (car.used >= traits.cliffCall && remaining >= 3) compound else null
        }
        // Tyres past what this wall accepts.
        if (car.used >= traits.cliffCall && remaining >= 2) return replan(car, lapNo, traits)
        // A cheap stop under the safety car.
        val sc = setup.safetyCarOn(lapNo)
        if (sc != null && traits.safetyCarCall && car.pittedLap < sc.startLap - 1 && remaining >= 3 && !rainingSoon(lapNo, 4)) {
            val next = car.plan.firstOrNull()
            if ((next != null && next.lap - lapNo <= 12) || car.used >= 0.3 || !car.ruleMet) return replan(car, lapNo, traits)
        }
        // Cover an undercut: a car just behind stopped last lap, and our own stop is near.
        if (sc == null && remaining >= 4 && car.pittedLap < lapNo - 3) {
            val next = car.plan.firstOrNull()
            val stopNear = (next != null && next.lap - lapNo <= 6) || car.used >= 0.5
            if (stopNear && undercutBy(car) != null) return replan(car, lapNo, traits)
        }
        // The plan.
        val next = car.plan.firstOrNull() ?: return null
        if (next.lap <= lapNo) {
            // Rain due within a couple of laps: stay out and wait for it.
            if (rainingSoon(lapNo) && car.used < 0.85) {
                car.plan[0] = next.copy(lap = next.lap + 1)
                return null
            }
            return next.compound
        }
        return null
    }

    /** The order and race times at the start of the last lap run, and who stopped at its end. */
    private var lastStart: List<Pair<Int, Double>> = emptyList()
    private var lastStopped: Set<Int> = emptySet()

    /** A car up to two places behind [car], within four seconds, that stopped last lap: an undercut to cover. */
    private fun undercutBy(car: RaceCar): Int? {
        val index = lastStart.indexOfFirst { it.first == car.id }
        if (index < 0) return null
        val mine = lastStart[index].second
        return lastStart.drop(index + 1).take(2)
            .firstOrNull { (id, time) -> id in lastStopped && time - mine < UndercutRange }
            ?.first
    }

    private fun rainingSoon(lapNo: Int, within: Int = 2): Boolean {
        val weather = setup.weather
        return (lapNo + 1..min(laps, lapNo + within)).any { weather.raining(it) && weather.wet(it) > weather.wet(lapNo) }
    }

    /** Whether swapping one wet-weather tyre for the other pays back a stop in the laps left. */
    private fun worthSwapping(from: Compound, to: Compound, wetness: Double, remaining: Int): Boolean {
        val gain = TyreModel.pace(from, wetness) - TyreModel.pace(to, wetness)
        return gain * remaining * 0.6 > circuit.pitLoss
    }

    /** A new plan for [car] stopping at the end of [lapNo]; returns the compound for that stop. */
    private fun replan(car: RaceCar, lapNo: Int, traits: AiTraits): Compound {
        val plan = bestPlan(lapNo, null, 0.0, car.usedDry, car.usedWet, planRandom(traits, lapNo))
        car.plan = biased(plan.stops, traits, lapNo)
        return plan.start
    }

    /** [stops] moved by the wall's habit of stopping early or late. */
    private fun biased(stops: List<PlannedStop>, traits: AiTraits, fromLap: Int): MutableList<PlannedStop> {
        var floor = fromLap + 2
        return stops.map { stop ->
            val lap = if (floor <= laps - 2) (stop.lap + traits.stopBias).coerceIn(floor, laps - 2) else stop.lap
            floor = lap + 3
            stop.copy(lap = lap)
        }.toMutableList()
    }

    private fun planRandom(traits: AiTraits, lap: Int) = Random(traits.planSeed * 31 + lap)

    /**
     * How a grid slot leans the starting tyre, in seconds added to a plan's cost: the front of the
     * grid starts on softs and mediums for track position, the back gambles on long first stints
     * on hards.
     */
    private fun startPreference(slot: Int): (Compound) -> Double = { compound ->
        when {
            slot <= 6 -> when (compound) {
                Compound.Soft -> -1.5
                Compound.Medium -> -1.0
                else -> 5.0
            }
            slot <= 13 -> when (compound) {
                Compound.Soft -> 0.0
                Compound.Medium -> -1.0
                else -> 1.5
            }
            else -> when (compound) {
                Compound.Soft -> 3.0
                Compound.Medium -> 0.0
                else -> -2.0
            }
        }
    }

    private class Plan(val start: Compound, val stops: List<PlannedStop>, val cost: Double)

    /**
     * The best dry plan from the end of [fromLap] to the flag, as this AI's wall sees it: every
     * sequence of up to three sets ([current] already on the car with [currentWear], or a fresh
     * set of any slick), stints split by tyre life, costed by pace and wear plus the stops, with a
     * little personal preference from [random] so the walls do not all agree.
     */
    private fun bestPlan(
        fromLap: Int,
        current: Compound?,
        currentWear: Double,
        usedDry: Set<Compound>,
        usedWet: Boolean,
        random: Random,
        preference: (Compound) -> Double = { 0.0 },
    ): Plan {
        // With rain forecast, the walls plan their slicks only as far as the rain, where wet
        // tyres will lift the rule of two compounds.
        val rainAt = setup.weather.forecastLap?.takeIf { it > fromLap + 1 }
        val horizon = rainAt ?: laps
        val wetAhead = usedWet || rainAt != null
        val remaining = horizon - fromLap
        val options = mutableListOf<Plan>()
        val slicks = Compound.Slicks
        val firsts = if (current != null) listOf(current) else slicks
        for (first in firsts) {
            val sequences = mutableListOf(listOf(first))
            for (b in slicks) {
                sequences += listOf(first, b)
                for (c in slicks) sequences += listOf(first, b, c)
            }
            for (sequence in sequences) {
                val used = usedDry + sequence
                if (!wetAhead && used.size < 2) continue
                val firstWear = if (current != null) currentWear else 0.0
                val capacities = sequence.mapIndexed { i, compound -> tyreLife(compound) * (if (i == 0) 1.0 - firstWear else 1.0) }
                val total = capacities.sum()
                if (total <= 0) continue
                val lengths = IntArray(sequence.size) { i -> max(1, (remaining * capacities[i] / total).roundToInt()) }
                lengths[lengths.lastIndex] = remaining - lengths.dropLast(1).sum()
                if (lengths.any { it < 1 }) continue
                var cost = 0.0
                var lapAt = fromLap
                val stops = mutableListOf<PlannedStop>()
                sequence.forEachIndexed { i, compound ->
                    var wear = if (i == 0) firstWear else 0.0
                    val life = tyreLife(compound)
                    repeat(lengths[i]) {
                        cost += TyreModel.pace(compound, 0.0) + TyreModel.wearLoss(compound, wear, wear, life)
                        wear += 1.0 / life
                    }
                    lapAt += lengths[i]
                    if (i < sequence.lastIndex) {
                        stops += PlannedStop(lapAt, sequence[i + 1])
                        cost += circuit.pitLoss
                    }
                }
                cost += random.nextGaussian() * PlanNoise + preference(first)
                // A fresh set fitted now is the first entry; its stop is the call itself.
                options += Plan(first, stops, cost)
            }
        }
        return options.minByOrNull { it.cost } ?: Plan(firsts.first(), emptyList(), 0.0)
    }

    // ------------------------------------------------------------------------------------------
    // The flag

    private val penalties = DoubleArray(cars.size)

    private fun applyPenalties() {
        for (car in cars) {
            if (!car.ruleMet) {
                penalties[car.id] = RulePenalty
                car.time += RulePenalty
            }
        }
        order.forEachIndexed { index, car -> car.position = index + 1 }
    }

    /** The final classification; only once [finished]. */
    fun result(): RaceResult {
        check(finished) { "The race is not over." }
        val classification = order.mapIndexed { index, car ->
            Classified(index + 1, car.entrant, car.time, penalties[car.id], car.stops, car.stints(laps))
        }
        return RaceResult(setup, classification)
    }

    // ------------------------------------------------------------------------------------------
    // What the player sees

    /** Where the player would rejoin after stopping at the end of the running lap. */
    fun rejoin(): Rejoin? {
        if (finished || runningLap >= laps) return null
        val lapNo = runningLap
        val projected = cars.associate { car -> car.id to car.time + pace(car, lapNo, modeOf(car)) }.toMutableMap()
        val mine = projected.getValue(player.id) + circuit.pitLoss * (if (setup.safetyCarOn(lapNo) != null) SafetyCarPitShare else 1.0) + 0.4
        projected[player.id] = mine
        val others = cars.filter { !it.isPlayer }.sortedBy { projected.getValue(it.id) }
        val ahead = others.lastOrNull { projected.getValue(it.id) < mine }
        val behind = others.firstOrNull { projected.getValue(it.id) >= mine }
        return Rejoin(
            position = others.count { projected.getValue(it.id) < mine } + 1,
            ahead = ahead?.entrant?.code,
            gapAhead = ahead?.let { mine - projected.getValue(it.id) },
            behind = behind?.entrant?.code,
            gapBehind = behind?.let { projected.getValue(it.id) - mine },
        )
    }

    /** The player's position now. */
    val playerPosition: Int get() = order.indexOf(player) + 1

    private fun radioFor(lapNo: Int, before: Map<Int, Int>, stopped: List<Int>, stopTime: Double?): List<RadioCall> {
        val calls = mutableListOf<RadioCall>()
        val next = lapNo + 1
        val weather = setup.weather
        val order = order
        val me = player
        val myPos = order.indexOf(me) + 1
        if (lapNo >= laps) {
            val text = when (myPos) {
                1 -> "Chequered flag. You win the race."
                2, 3 -> "Chequered flag. P$myPos, on the podium."
                in 4..10 -> "Chequered flag. P$myPos, in the points."
                else -> "Chequered flag. P$myPos."
            }
            calls += RadioCall("Pit wall", text, if (myPos <= setup.playerSlot) RadioCall.Tone.Good else RadioCall.Tone.Info, 100)
            return calls
        }

        // Race control.
        val scNext = setup.safetyCarOn(next)
        val scNow = setup.safetyCarOn(lapNo)
        if (scNext != null && scNow == null) {
            calls += RadioCall("Race control", "Safety car deployed. A stop now costs half.", RadioCall.Tone.Caution, 100)
        } else if (scNext != null && next == scNext.endLap) {
            calls += RadioCall("Race control", "Safety car in this lap. Restart next lap.", RadioCall.Tone.Caution, 90)
        } else if (scNow != null && scNext == null) {
            calls += RadioCall("Race control", "Green flag. Racing resumes.", RadioCall.Tone.Info, 60)
        }

        // Weather.
        weather.rainFrom?.let { from ->
            when (from - next) {
                3 -> calls += RadioCall("Weather", "Rain in three laps.", RadioCall.Tone.Caution, 80)
                1 -> calls += RadioCall("Weather", "Rain expected next lap.", RadioCall.Tone.Caution, 82)
                else -> Unit
            }
        }
        val wNow = weather.wet(lapNo)
        val wNext = weather.wet(next)
        if (weather.raining(next) && !weather.raining(lapNo)) {
            calls += RadioCall("Weather", "Rain is falling. The track is getting wet.", RadioCall.Tone.Caution, 85)
        }
        if (me.compound.dry && wNow >= Crossover && wNow > weather.wet(lapNo - 1)) {
            calls += RadioCall("Driver", "I have no grip on these slicks. Intermediates now.", RadioCall.Tone.Bad, 88)
        } else if (me.compound.dry && wNext >= Crossover && wNow < Crossover) {
            calls += RadioCall("Strategy", "Intermediates are about to be faster.", RadioCall.Tone.Caution, 86)
        }
        if (me.compound == Compound.Intermediate && wNow >= 0.66) {
            calls += RadioCall("Strategy", "Full wets are faster in this rain.", RadioCall.Tone.Caution, 70)
        }
        if (!me.compound.dry && wNow < Crossover && weather.rains && !weather.raining(next)) {
            calls += RadioCall("Strategy", "The track is dry enough for slicks.", RadioCall.Tone.Caution, 87)
        } else if (!me.compound.dry && weather.rainUntil == lapNo) {
            calls += RadioCall("Weather", "The rain has stopped. The track will dry.", RadioCall.Tone.Info, 75)
        }

        // Our stop.
        if (stopTime != null) {
            val text = "Stop done, %.1f s. Out in P%d on %s.".format(stopTime, myPos, me.compound.plural)
            calls += RadioCall("Pit wall", text, RadioCall.Tone.Info, 95)
        }

        // Tyres.
        val condition = me.condition
        val life = tyreLife(me.compound)
        if (me.used >= 1.0 && me.age >= 1) {
            calls += RadioCall("Driver", "These tyres are gone. Box, box.", RadioCall.Tone.Bad, 92)
        } else if (playerLastCondition > 0.3 && condition <= 0.3) {
            calls += RadioCall("Pit wall", "Tyres at 30 %. About ${max(1, (condition * life).roundToInt())} laps left in them.", RadioCall.Tone.Caution, 84)
        } else if (playerLastCondition > 0.5 && condition <= 0.5) {
            calls += RadioCall("Pit wall", "Tyres at 50 %.", RadioCall.Tone.Info, 40)
        }
        playerLastCondition = condition

        // The pit window: from now a single stop reaches the flag.
        if (me.compound.dry && wNext < Crossover && scNext == null && playerWindowStint != me.stops) {
            val remainingAfter = laps - next
            val options = Compound.Slicks.filter { me.ruleMet || it !in me.usedDry }
            val fits = options.firstOrNull { tyreLife(it) * 0.97 >= remainingAfter }
            if (fits != null && remainingAfter >= 3 && me.condition < 0.75) {
                playerWindowStint = me.stops
                calls += RadioCall("Strategy", "Pit window open. ${fits.label}s would reach the flag from here.", RadioCall.Tone.Caution, 83)
            }
        }

        // The rule.
        if (!playerWarnedRule && !me.ruleMet && laps - lapNo <= 6) {
            playerWarnedRule = true
            val used = me.usedDry.firstOrNull()?.label?.lowercase() ?: "one compound"
            calls += RadioCall("Pit wall", "We have only run the $used. A second dry compound is required.", RadioCall.Tone.Bad, 89)
        }

        // Rivals stopping near us.
        val nearby = stopped.filter { it != me.id }.mapNotNull { id -> cars.firstOrNull { it.id == id } }
            .filter { abs(before.getValue(it.id) - before.getValue(me.id)) <= 2 }
        nearby.minByOrNull { before.getValue(it.id) }?.let { rival ->
            val ahead = before.getValue(rival.id) < before.getValue(me.id)
            val text = if (ahead) {
                "${rival.entrant.code} has stopped from P${before.getValue(rival.id)}. Watch the undercut."
            } else {
                "${rival.entrant.code} behind has stopped. He will be quick on new tyres."
            }
            calls += RadioCall("Strategy", text, RadioCall.Tone.Info, 65)
        }

        // A rival nearby falling off the cliff.
        order.filter { it.id != me.id && it.used >= 1.1 && it.id !in stopped }
            .filter { abs(order.indexOf(it) + 1 - myPos) <= 2 }
            .minByOrNull { abs(order.indexOf(it) + 1 - myPos) }
            ?.let { rival ->
                val ahead = order.indexOf(rival) + 1 < myPos
                val text = "${rival.entrant.code} ${if (ahead) "ahead" else "behind"} is losing time on worn ${rival.compound.plural}."
                calls += RadioCall("Strategy", text, if (ahead) RadioCall.Tone.Good else RadioCall.Tone.Info, 62)
            }

        // Places.
        val was = before.getValue(me.id)
        if (stopTime == null && myPos != was) {
            val passed = order.drop(myPos).filter { before.getValue(it.id) < was && it.id !in stopped }
            val lostTo = order.take(myPos - 1).filter { before.getValue(it.id) > was && it.id !in stopped }
            when {
                myPos < was && passed.isNotEmpty() ->
                    calls += RadioCall("Driver", "Up to P$myPos. Past ${passed.joinToString(", ") { it.entrant.code }}.", RadioCall.Tone.Good, 55)
                myPos < was -> calls += RadioCall("Pit wall", "Up to P$myPos as cars ahead stop.", RadioCall.Tone.Good, 54)
                lostTo.isNotEmpty() -> calls += RadioCall("Driver", "Lost P$was to ${lostTo.joinToString(", ") { it.entrant.code }}.", RadioCall.Tone.Bad, 58)
                else -> Unit
            }
        }

        // Dirty air.
        if (me.heldLaps == 2 && myPos > 1) {
            val ahead = order[myPos - 2].entrant.code
            calls += RadioCall("Driver", "Stuck in $ahead's dirty air. I need a big pace gap to pass: try the undercut.", RadioCall.Tone.Caution, 70)
        }

        if (next == laps) calls += RadioCall("Race control", "Final lap.", RadioCall.Tone.Info, 45)

        if (calls.isEmpty() && lapNo == 1) {
            calls += RadioCall("Driver", "P$myPos after lap one.", if (myPos <= setup.playerSlot) RadioCall.Tone.Good else RadioCall.Tone.Info, 30)
        }
        return calls
    }

    private fun abs(value: Int) = if (value < 0) -value else value

    companion object {
        /** Gap between grid slots at the line, in seconds. */
        const val GridSpacing = 0.32
        const val StandingStart = 2.0
        const val FuelPerLap = 0.06
        const val DirtyAirRange = Traffic.DirtyAirRange

        /** Personal preference in an AI wall's plan costing, in seconds: small, so walls stop near their best windows. */
        const val PlanNoise = 2.0

        /** How close behind a car that stops must be for the car ahead to cover the undercut. */
        const val UndercutRange = 4.0

        /** Extra pace a pass needs on the first two laps, before DRS is enabled. */
        const val NoDrsMargin = 0.4
        const val SafetyCarSlowdown = 1.32
        const val SafetyCarSqueeze = 0.35
        const val SafetyCarSpacing = 0.6
        const val SafetyCarPitShare = 0.5
        const val RulePenalty = 10.0

        /** Wetness from which intermediates beat slicks. */
        const val Crossover = 0.16
    }
}

/*
 * Traffic on a green-flag lap. The field is worked through from the front: a car that comes within
 * a second of the car ahead loses time in its dirty air and is held behind it, unless it is faster
 * by at least the circuit's pass margin for the lap. A pass costs the passer time, and the car
 * passed a little too. Cars stopping at the end of the lap are in the pit lane and race nobody.
 */
internal object Traffic {

    /** A car going into the lap: its race time so far, its clean-air lap, and the cost of its stop if it stops. */
    class Entry(val time: Double, val lap: Double, val stopCost: Double? = null, val holdJitter: Double = 0.0)

    /** Race times after the lap, and which cars were held up, in the order of the entries. */
    class Outcome(val times: DoubleArray, val held: BooleanArray)

    /** Within this gap at the line a car is in the dirty air of the car ahead, in seconds. */
    const val DirtyAirRange = 1.0

    /** Time a car loses in the dirty air of the car ahead, in seconds a lap. */
    const val DirtyAirLoss = 0.25

    /** How far behind the car ahead a car that cannot pass crosses the line. */
    const val HoldGap = 0.4

    /** Time a pass costs the passer. */
    const val PassCost = 0.4

    /** How far ahead of the car passed the passer crosses the line. */
    const val PassGap = 0.25

    /** Two cars never cross the line closer than this. */
    const val MinGap = 0.15

    /** Runs one green-flag lap for [entries] in race order on a circuit of [passMargin]. */
    fun resolve(entries: List<Entry>, passMargin: Double): Outcome {
        val times = DoubleArray(entries.size)
        val held = BooleanArray(entries.size)
        for ((index, car) in entries.withIndex()) {
            var candidate = car.time + car.lap
            if (car.stopCost != null) {
                times[index] = candidate + car.stopCost
                continue
            }
            var q = index - 1
            while (q >= 0) {
                val rival = entries[q]
                if (rival.stopCost != null) {
                    q--
                    continue
                }
                val gap = candidate - times[q]
                if (gap >= DirtyAirRange) break
                val advantage = rival.lap - car.lap
                if (advantage >= passMargin && gap <= 0.0) {
                    // Clearly faster and alongside by the line: through, at a cost to both.
                    candidate += PassCost
                    if (candidate > times[q] - PassGap) times[q] = candidate + PassGap
                    q--
                    continue
                }
                // Not fast enough to pass, or not yet close enough: held in the dirty air.
                candidate = max(candidate + DirtyAirLoss, times[q] + HoldGap + car.holdJitter)
                held[index] = true
                break
            }
            times[index] = candidate
        }
        // Two cars cannot cross the line together: a car right on another's gearbox drops in a
        // little behind it.
        val crossing = entries.indices.sortedBy { times[it] }
        for (k in 1 until crossing.size) {
            val ahead = times[crossing[k - 1]]
            if (times[crossing[k]] - ahead < MinGap) times[crossing[k]] = ahead + MinGap
        }
        return Outcome(times, held)
    }
}
