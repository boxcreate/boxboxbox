package com.f1tracker.ui.games.pitstop

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.random.Random

/*
 * The rules of the pit stop, in plain Kotlin so that they can be unit-tested: how the car arrives,
 * how each wheel gun is timed and judged, what every mistake costs, and how a run is laid out.
 * Times are in milliseconds, distances in metres. Nothing here knows about Compose.
 */

/**
 * The four corners of the car as they sit on screen. The car drives in from the bottom of the
 * screen and stops facing up, so its left-hand side is on the left of the screen and its front
 * wheels are at the top: every corner sits where its name says.
 */
enum class Corner(val label: String, val onScreenLeft: Boolean, val front: Boolean) {
    FrontLeft("Front left", onScreenLeft = true, front = true),
    FrontRight("Front right", onScreenLeft = false, front = true),
    RearLeft("Rear left", onScreenLeft = true, front = false),
    RearRight("Rear right", onScreenLeft = false, front = false);

    companion object {
        /** The corner whose quarter of the screen is on the [left] or right, at the [front] (top) or rear. */
        fun at(left: Boolean, front: Boolean): Corner = entries.first { it.onScreenLeft == left && it.front == front }
    }
}

/** How well the car was stopped on its marks. */
enum class StopGrade { Perfect, Good, Poor, Overshoot }

/** How a wheel gun tap went. */
enum class TapGrade { Perfect, Good, Slipped, CrossThreaded }

/** Where the car stopped ([offsetM], positive past the line) and what it costs before the crew can start. */
data class ArrivalResult(val offsetM: Double, val grade: StopGrade, val penaltyMs: Long)

/** The verdict on one wheel gun tap and the time it adds to that corner. */
data class TapJudgement(val grade: TapGrade, val costMs: Long)

/**
 * The timing of one nut: the needle sweeps the bar once every [sweepMs] in each direction,
 * starting at [startPhase] (0 is the left end moving right, 1 the right end moving left), and the
 * sweet spot is centred on [target] (a share of the bar's width).
 */
data class NutTiming(val sweepMs: Long, val startPhase: Double, val target: Double)

/** The two nuts of one corner: [off] is the gun taking the old wheel off, [on] fastening the new one. */
data class CornerSetup(val off: NutTiming, val on: NutTiming) {
    /** The time from the crew being ready to this corner being done with perfect taps on the first passes. */
    val parMs: Long
        get() = Needle.firstCrossingMs(off) + PitStopRules.SWAP_MS + Needle.firstCrossingMs(on)
}

/** One run's layout: the timing of every corner and the team whose crew the player is. */
data class PitStopSetup(val corners: Map<Corner, CornerSetup>, val teamIndex: Int) {
    /** The fastest time the corners allow, from the crew being ready, with perfect taps on the first passes. */
    val parMs: Long get() = corners.values.maxOf { it.parMs }
}

/** The needle of a wheel gun meter: a constant-speed sweep back and forth across the bar. */
object Needle {

    /** The needle's phase after [elapsedMs]: whole numbers are the ends of the bar. */
    fun phase(timing: NutTiming, elapsedMs: Double, startPhase: Double = timing.startPhase): Double =
        startPhase + elapsedMs / timing.sweepMs

    /** The needle's position on the bar, 0 (left end) to 1 (right end), at [phase]. */
    fun position(phase: Double): Double {
        val m = phase.mod(2.0)
        return if (m <= 1.0) m else 2.0 - m
    }

    /** True while the needle moves to the right at [phase]. */
    fun movingRight(phase: Double): Boolean = phase.mod(2.0) < 1.0

    /**
     * The elapsed time, at or after [fromMs], at which a needle started at [startPhase] next crosses
     * [target]. Used for the par of a layout and by the balance tests' simulated players.
     */
    fun nextCrossingMs(sweepMs: Long, startPhase: Double, target: Double, fromMs: Double = 0.0): Double {
        val from = startPhase + fromMs / sweepMs
        val cycle = floor(from / 2.0) * 2.0
        var best = Double.MAX_VALUE
        for (k in 0..2) {
            for (crossing in doubleArrayOf(cycle + 2.0 * k + target, cycle + 2.0 * k + 2.0 - target)) {
                if (crossing >= from - 1e-9 && crossing < best) best = crossing
            }
        }
        return (best - startPhase) * sweepMs
    }

    /** The time from the start of [timing] to the needle's first pass over the centre of the sweet spot. */
    fun firstCrossingMs(timing: NutTiming): Long =
        nextCrossingMs(timing.sweepMs, timing.startPhase, timing.target).roundToLong()
}

/** Every rule and number of the game. Tuned by the balance tests (see PitStopBalanceTest). */
object PitStopRules {

    // Arrival.
    /** Time on the empty box before the car comes into view. */
    const val LEAD_IN_MS = 700L

    /** Time from the car appearing to it rolling to a stop by itself, when nobody calls it. */
    const val ARRIVAL_MS = 2600L

    /** Distance of the front axle before the line when the car appears. */
    const val APPROACH_M = 16.0

    /** How far past the line the car rolls when nobody calls it. */
    const val ROLL_PAST_M = 1.0

    /** A call counts once the front axle is this close to the line. */
    const val STOP_ZONE_M = 2.0

    /** Within this distance of the line the stop is perfect and costs nothing. */
    const val PERFECT_STOP_M = 0.08

    /** Within this distance the stop is good; beyond it, poor. */
    const val GOOD_STOP_M = 0.25

    /** The distance at which a poor stop costs the most. */
    const val POOR_STOP_M = 0.9

    /** The most a stop short of, or just past, the line costs: the crew moving to the car. */
    const val POOR_STOP_PENALTY_MS = 600L

    /** Past the line by more than this, the crew pushes the car back. */
    const val OVERSHOOT_M = 0.5

    /** The cost of pushing the car back onto its marks. */
    const val REPOSITION_MS = 1000L

    // Wheels.
    /** Time to pull the old wheel off and put the new one on, between the two gun taps. */
    const val SWAP_MS = 350L

    /** Half the width of the green sweet spot, as a share of the bar. */
    const val GREEN_HALF = 0.12

    /** Half the width of the perfect band, as a share of the bar. */
    const val PERFECT_HALF = 0.035

    /** The extra gun time of a tap at the inner edge of the green zone. */
    const val GOOD_MIN_COST_MS = 40L

    /** The extra gun time of a tap at the outer edge of the green zone. */
    const val GOOD_MAX_COST_MS = 120L

    /** The time lost when the gun slips off the nut, after which the needle sweeps again. */
    const val SLIP_MS = 250L

    /** The time lost re-threading a nut, on the third miss of the same nut. */
    const val CROSS_THREAD_MS = 800L

    /** The miss on one nut that cross-threads it. */
    const val CROSS_THREAD_MISS = 3

    /** Time between the last gun finishing and the release light turning green: the jacks dropping. */
    const val JACKS_DOWN_MS = 150L

    // Release.
    /** The penalty for releasing the car before the light is green. */
    const val UNSAFE_RELEASE_MS = 5000L

    /** After this long stationary the run is abandoned. */
    const val GIVE_UP_MS = 60_000L

    // Leaderboard.
    const val MIN_SCORE_MS = 1000L
    const val MAX_SCORE_MS = 60_000L

    /** The score stored on the leaderboard for a stop of [stationaryMs]. */
    fun score(stationaryMs: Long): Long = stationaryMs.coerceIn(MIN_SCORE_MS, MAX_SCORE_MS)

    // Layout of a run.
    /** Sweep times of the four corners: the needles run at slightly different speeds. */
    val LANE_SWEEP_MS = longArrayOf(640L, 700L, 760L, 820L)

    /**
     * The par of each corner, from the crew being ready to the corner done with perfect taps on the
     * first passes. Every layout keeps these, so no run is luckier than another; only the order of
     * the corners and the look of the meters change.
     */
    val LANE_PAR_MS = longArrayOf(1030L, 1130L, 1230L, 1330L)

    /** The range of the sweet spot centre on the bar. */
    const val TARGET_MIN = 0.6
    const val TARGET_MAX = 0.85

    /** The least share of the bar a needle travels before it first reaches the sweet spot. */
    const val MIN_LEAD = 0.15

    // Arrival kinematics: constant deceleration from the moment the car appears until it rolls to a stop.
    private val arrivalSeconds = ARRIVAL_MS / 1000.0
    private val arrivalDistance = APPROACH_M + ROLL_PAST_M
    private val entrySpeed = 2.0 * arrivalDistance / arrivalSeconds
    private val deceleration = entrySpeed / arrivalSeconds

    /** The front axle's distance from the line [elapsedMs] after the car appears; negative before the line. */
    fun arrivalOffset(elapsedMs: Double): Double {
        val t = (elapsedMs / 1000.0).coerceIn(0.0, arrivalSeconds)
        return -APPROACH_M + entrySpeed * t - deceleration * t * t / 2.0
    }

    /** The car's speed in metres per second [elapsedMs] after it appears. */
    fun arrivalSpeed(elapsedMs: Double): Double {
        val t = (elapsedMs / 1000.0).coerceIn(0.0, arrivalSeconds)
        return entrySpeed - deceleration * t
    }

    /** The time after the car appears at which its front axle reaches [offsetM]. */
    fun arrivalTimeAt(offsetM: Double): Double {
        val remaining = (ROLL_PAST_M - offsetM).coerceAtLeast(0.0)
        // Distance still to roll = deceleration * tau^2 / 2, with tau the time left to the natural stop.
        val tau = kotlin.math.sqrt(2.0 * remaining / deceleration)
        return (arrivalSeconds - tau) * 1000.0
    }

    /** Judges a stop with the front axle [offsetM] from the line (positive past it). */
    fun judgeStop(offsetM: Double): ArrivalResult {
        if (offsetM > OVERSHOOT_M) return ArrivalResult(offsetM, StopGrade.Overshoot, REPOSITION_MS)
        val error = abs(offsetM)
        if (error <= PERFECT_STOP_M) return ArrivalResult(offsetM, StopGrade.Perfect, 0L)
        val share = ((error - PERFECT_STOP_M) / (POOR_STOP_M - PERFECT_STOP_M)).coerceIn(0.0, 1.0)
        val grade = if (error <= GOOD_STOP_M) StopGrade.Good else StopGrade.Poor
        return ArrivalResult(offsetM, grade, (POOR_STOP_PENALTY_MS * share).roundToLong())
    }

    /**
     * Judges a gun tap with the needle at [position] on a bar whose sweet spot is centred on
     * [target], when this nut has already been missed [missesBefore] times.
     */
    fun judgeTap(position: Double, target: Double, missesBefore: Int): TapJudgement {
        val distance = abs(position - target)
        return when {
            distance <= PERFECT_HALF -> TapJudgement(TapGrade.Perfect, 0L)
            distance <= GREEN_HALF -> {
                val share = (distance - PERFECT_HALF) / (GREEN_HALF - PERFECT_HALF)
                TapJudgement(TapGrade.Good, (GOOD_MIN_COST_MS + (GOOD_MAX_COST_MS - GOOD_MIN_COST_MS) * share).roundToLong())
            }
            missesBefore + 1 >= CROSS_THREAD_MISS -> TapJudgement(TapGrade.CrossThreaded, CROSS_THREAD_MS)
            else -> TapJudgement(TapGrade.Slipped, SLIP_MS)
        }
    }

    /**
     * A new layout from [random]: the four lanes in a random order around the car, each with sweet
     * spots in random places and needle phases chosen so that the lane keeps its par, and a team
     * out of [teamCount].
     */
    fun newSetup(random: Random, teamCount: Int): PitStopSetup {
        val lanes = (0 until 4).shuffled(random)
        val corners = Corner.entries.mapIndexed { index, corner -> corner to laneSetup(lanes[index], random) }.toMap()
        return PitStopSetup(corners, if (teamCount > 0) random.nextInt(teamCount) else 0)
    }

    /** How much slower the needles run in the guided practice stop. */
    const val PRACTICE_SLOWDOWN = 2L

    /** The corner the practice stop teaches first: the front left, at the top left of the screen. */
    val PRACTICE_CORNER = Corner.FrontLeft

    /** A layout for the guided practice stop: like [newSetup], with every needle at half speed. */
    fun practiceSetup(random: Random, teamCount: Int): PitStopSetup {
        val setup = newSetup(random, teamCount)
        return setup.copy(
            corners = setup.corners.mapValues { (_, corner) ->
                CornerSetup(
                    off = corner.off.copy(sweepMs = corner.off.sweepMs * PRACTICE_SLOWDOWN),
                    on = corner.on.copy(sweepMs = corner.on.sweepMs * PRACTICE_SLOWDOWN),
                )
            },
        )
    }

    /** One corner of lane [lane] with par [LANE_PAR_MS] at sweep [LANE_SWEEP_MS]. */
    fun laneSetup(lane: Int, random: Random): CornerSetup {
        val sweep = LANE_SWEEP_MS[lane]
        // Par = (off target - start phase) * sweep + swap + on target * sweep, with the "on" needle
        // starting at the left end. Pick both targets, then the start phase that keeps the par.
        val need = (LANE_PAR_MS[lane] - SWAP_MS).toDouble() / sweep
        val offTarget = TARGET_MIN + (TARGET_MAX - TARGET_MIN) * random.nextDouble()
        val onLow = maxOf(TARGET_MIN, need - offTarget)
        val onHigh = minOf(TARGET_MAX, need - MIN_LEAD)
        val onTarget = if (onHigh > onLow) onLow + (onHigh - onLow) * random.nextDouble() else onLow
        val startPhase = (offTarget + onTarget - need).coerceIn(0.0, offTarget - MIN_LEAD)
        return CornerSetup(
            off = NutTiming(sweep, startPhase, offTarget),
            on = NutTiming(sweep, 0.0, onTarget),
        )
    }
}
