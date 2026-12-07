package com.f1tracker.ui.games.pitstop

import com.f1tracker.ui.games.pitstop.PitStopRules.CROSS_THREAD_MS
import com.f1tracker.ui.games.pitstop.PitStopRules.JACKS_DOWN_MS
import com.f1tracker.ui.games.pitstop.PitStopRules.LEAD_IN_MS
import com.f1tracker.ui.games.pitstop.PitStopRules.ROLL_PAST_M
import com.f1tracker.ui.games.pitstop.PitStopRules.ARRIVAL_MS
import com.f1tracker.ui.games.pitstop.PitStopRules.GIVE_UP_MS
import com.f1tracker.ui.games.pitstop.PitStopRules.SLIP_MS
import com.f1tracker.ui.games.pitstop.PitStopRules.STOP_ZONE_M
import com.f1tracker.ui.games.pitstop.PitStopRules.SWAP_MS
import com.f1tracker.ui.games.pitstop.PitStopRules.UNSAFE_RELEASE_MS

/** What the crew at one corner is doing. */
enum class CornerStage {
    /** The car is not stopped yet, or the crew is still moving to it. */
    Waiting,

    /** The needle sweeps; a tap fires the gun. */
    Needle,

    /** The gun is running on the nut (the extra time of a good tap, or a cross-threaded nut). */
    Working,

    /** The gun slipped; the needle sweeps again when this ends. */
    Slipped,

    /** The old wheel comes off and the new one goes on. */
    Swap,

    /** The new wheel is fastened. */
    Done,
}

/** Which nut a corner is working on: taking the old wheel [Off] or fastening the new one [On]. */
enum class Nut { Off, On }

/** One judged gun tap, for the feedback on screen and the breakdown. */
data class TapEvent(val corner: Corner, val nut: Nut, val grade: TapGrade, val costMs: Long, val atMs: Long)

/** What a tap on Go did. */
enum class GoOutcome { Released, UnsafeRelease, Ignored }

/** How one corner went, with [finishMs] counted from the moment the car stopped. */
data class CornerResult(
    val corner: Corner,
    val finishMs: Long,
    val taps: List<TapEvent>,
) {
    val offGrade: TapGrade get() = taps.last { it.nut == Nut.Off }.grade
    val onGrade: TapGrade get() = taps.last { it.nut == Nut.On }.grade
    val slips: Int get() = taps.count { it.grade == TapGrade.Slipped }
    val crossThreads: Int get() = taps.count { it.grade == TapGrade.CrossThreaded }
    val perfects: Int get() = taps.count { it.grade == TapGrade.Perfect }
    val lostMs: Long get() = taps.sumOf { it.costMs }
}

/** A finished stop. [totalMs] is the stationary time, the score. */
data class PitStopResult(
    val totalMs: Long,
    val arrival: ArrivalResult,
    val corners: List<CornerResult>,
    /** When the release light turned green, from the moment the car stopped. */
    val greenMs: Long,
    /** Time from the light turning green to the release. */
    val reactionMs: Long,
    val unsafeRelease: Boolean,
) {
    val perfects: Int get() = corners.sumOf { it.perfects }
    val slowest: CornerResult get() = corners.maxBy { it.finishMs }
    val score: Long get() = PitStopRules.score(totalMs)
}

/** The crew at one corner during a run. */
class CornerRun internal constructor(val corner: Corner, val setup: CornerSetup) {
    var stage: CornerStage = CornerStage.Waiting
        private set
    var nut: Nut = Nut.Off
        private set

    /** When the current needle sweep started, and the phase it started at. */
    var needleStartMs: Long = 0L
        private set
    var needleStartPhase: Double = 0.0
        private set

    /** When the current working, slipped or swap stage ends. */
    var untilMs: Long = 0L
        private set

    /** When the current working, slipped or swap stage began. */
    var sinceMs: Long = 0L
        private set

    /** Misses on the current nut. */
    var misses: Int = 0
        private set

    /** When the new wheel was fastened. */
    var finishMs: Long? = null
        private set

    val taps = mutableListOf<TapEvent>()

    /** The timing of the nut being worked on. */
    val timing: NutTiming get() = if (nut == Nut.Off) setup.off else setup.on

    /** The needle's position on the bar at [timeMs], while the needle sweeps. */
    fun needlePosition(timeMs: Long): Double =
        Needle.position(needlePhase(timeMs))

    fun needlePhase(timeMs: Long): Double =
        Needle.phase(timing, (timeMs - needleStartMs).coerceAtLeast(0L).toDouble(), needleStartPhase)

    internal fun start(atMs: Long) {
        if (stage != CornerStage.Waiting) return
        nut = Nut.Off
        startNeedle(atMs, setup.off.startPhase)
    }

    private fun startNeedle(atMs: Long, phase: Double) {
        stage = CornerStage.Needle
        needleStartMs = atMs
        needleStartPhase = phase
    }

    private fun hold(stage: CornerStage, fromMs: Long, toMs: Long) {
        this.stage = stage
        sinceMs = fromMs
        untilMs = toMs
    }

    /** Moves through every stage that has ended by [nowMs]. */
    internal fun advance(nowMs: Long) {
        while (true) {
            when (stage) {
                CornerStage.Working -> if (untilMs <= nowMs) {
                    if (nut == Nut.Off) {
                        hold(CornerStage.Swap, untilMs, untilMs + SWAP_MS)
                    } else {
                        stage = CornerStage.Done
                        finishMs = untilMs
                    }
                } else return
                CornerStage.Swap -> if (untilMs <= nowMs) {
                    nut = Nut.On
                    misses = 0
                    startNeedle(untilMs, setup.on.startPhase)
                } else return
                CornerStage.Slipped -> if (untilMs <= nowMs) {
                    // The gun is reset and the needle sweeps again from the left end.
                    startNeedle(untilMs, 0.0)
                } else return
                else -> return
            }
        }
    }

    /** Fires the gun at [timeMs]; null when this corner is not ready for a tap. */
    internal fun tap(timeMs: Long): TapEvent? {
        if (stage != CornerStage.Needle || timeMs < needleStartMs) return null
        val judgement = PitStopRules.judgeTap(needlePosition(timeMs), timing.target, misses)
        val event = TapEvent(corner, nut, judgement.grade, judgement.costMs, timeMs)
        taps += event
        when (judgement.grade) {
            TapGrade.Perfect, TapGrade.Good -> hold(CornerStage.Working, timeMs, timeMs + judgement.costMs)
            TapGrade.Slipped -> {
                misses++
                hold(CornerStage.Slipped, timeMs, timeMs + SLIP_MS)
            }
            TapGrade.CrossThreaded -> {
                misses++
                // The crew re-threads the nut by hand; it is then done.
                hold(CornerStage.Working, timeMs, timeMs + CROSS_THREAD_MS)
            }
        }
        advance(timeMs)
        return event
    }
}

/**
 * One pit stop, driven by time: the screen calls [advance] every frame and the tap functions with
 * the time of each touch. Every time is in milliseconds on one clock, starting at [startMs].
 * Deterministic for a given [setup] and sequence of calls.
 *
 * With a [guided] corner (the practice stop) only that corner starts when the crew is ready; the
 * other three start once it is done, so the player learns one wheel before juggling four.
 */
class PitStopEngine(val setup: PitStopSetup, val startMs: Long, val guided: Corner? = null) {

    enum class Phase { Arrival, Service, Released, Abandoned }

    var phase: Phase = Phase.Arrival
        private set

    /** When the car appears at the top of the box. */
    val appearMs: Long = startMs + LEAD_IN_MS

    /** When the car stopped; the stationary clock starts here. */
    var stopMs: Long? = null
        private set

    var arrival: ArrivalResult? = null
        private set

    /** When the crew can start on the wheels: the stop plus the cost of a poor stop or a push back. */
    var crewReadyMs: Long? = null
        private set

    /** When an unsafe release was called, if it was. */
    var unsafeAtMs: Long? = null
        private set

    var releasedMs: Long? = null
        private set

    var result: PitStopResult? = null
        private set

    val corners: Map<Corner, CornerRun> = Corner.entries.associateWith { CornerRun(it, setup.corners.getValue(it)) }

    private var nowMs: Long = startMs

    /** When every corner is done, the moment the release light turns green; null before. */
    val greenMs: Long?
        get() {
            if (corners.values.any { it.stage != CornerStage.Done }) return null
            return corners.values.maxOf { it.finishMs!! } + JACKS_DOWN_MS
        }

    /** Moves the stop on to [timeMs]. */
    fun advance(timeMs: Long) {
        if (timeMs < nowMs) return
        nowMs = timeMs
        when (phase) {
            Phase.Arrival -> if (timeMs >= appearMs + ARRIVAL_MS) {
                // Nobody called the car: it rolls past its marks.
                stopAt(appearMs + ARRIVAL_MS, ROLL_PAST_M)
                advance(timeMs)
            }
            Phase.Service -> {
                val ready = crewReadyMs!!
                if (timeMs >= ready) {
                    if (guided == null) {
                        corners.values.forEach { it.start(ready) }
                    } else {
                        val first = corners.getValue(guided)
                        first.start(ready)
                        first.advance(timeMs)
                        first.finishMs?.let { done -> corners.values.forEach { it.start(done) } }
                    }
                }
                corners.values.forEach { it.advance(timeMs) }
                if (timeMs - stopMs!! > GIVE_UP_MS) phase = Phase.Abandoned
            }
            else -> Unit
        }
    }

    /** The front axle's distance from the line at [timeMs] (negative before it). */
    fun carOffset(timeMs: Long): Double {
        val stop = stopMs ?: return PitStopRules.arrivalOffset((timeMs - appearMs).toDouble())
        val arrival = arrival!!
        if (arrival.grade != StopGrade.Overshoot) return arrival.offsetM
        // Pushed back onto the marks while the crew repositions the car.
        val share = ((timeMs - stop).toDouble() / PitStopRules.REPOSITION_MS).coerceIn(0.0, 1.0)
        val eased = share * share * (3 - 2 * share)
        return arrival.offsetM * (1 - eased)
    }

    /** The stationary clock at [timeMs], penalties included. */
    fun clockMs(timeMs: Long): Long {
        val stop = stopMs ?: return 0L
        val end = releasedMs ?: timeMs
        return (end - stop).coerceAtLeast(0L) + if (unsafeAtMs != null) UNSAFE_RELEASE_MS else 0L
    }

    /** Calls the car to a stop at [timeMs]. Returns the verdict, or null when the call does not count. */
    fun tapStop(timeMs: Long): ArrivalResult? {
        advance(timeMs)
        if (phase != Phase.Arrival || timeMs < appearMs) return null
        val offset = PitStopRules.arrivalOffset((timeMs - appearMs).toDouble())
        if (offset < -STOP_ZONE_M) return null
        stopAt(timeMs, offset)
        return arrival
    }

    private fun stopAt(timeMs: Long, offsetM: Double) {
        val verdict = PitStopRules.judgeStop(offsetM)
        arrival = verdict
        stopMs = timeMs
        crewReadyMs = timeMs + verdict.penaltyMs
        phase = Phase.Service
    }

    /** Fires the gun at [corner] at [timeMs]. Returns the verdict, or null when the tap does not count. */
    fun tapCorner(corner: Corner, timeMs: Long): TapEvent? {
        advance(timeMs)
        if (phase != Phase.Service) return null
        return corners.getValue(corner).tap(timeMs)?.also { advance(maxOf(timeMs, nowMs)) }
    }

    /** Releases the car at [timeMs]: safe once the light is green, an unsafe release before. */
    fun tapGo(timeMs: Long): GoOutcome {
        advance(timeMs)
        if (phase != Phase.Service) return GoOutcome.Ignored
        val green = greenMs
        if (green != null && timeMs >= green) {
            releasedMs = timeMs
            phase = Phase.Released
            result = buildResult(timeMs, green)
            return GoOutcome.Released
        }
        if (unsafeAtMs != null) return GoOutcome.Ignored
        unsafeAtMs = timeMs
        return GoOutcome.UnsafeRelease
    }

    private fun buildResult(releaseMs: Long, green: Long): PitStopResult {
        val stop = stopMs!!
        return PitStopResult(
            totalMs = clockMs(releaseMs),
            arrival = arrival!!,
            corners = Corner.entries.map { corner ->
                val run = corners.getValue(corner)
                CornerResult(corner, run.finishMs!! - stop, run.taps.toList())
            },
            greenMs = green - stop,
            reactionMs = releaseMs - green,
            unsafeRelease = unsafeAtMs != null,
        )
    }
}
