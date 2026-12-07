package com.f1tracker.ui.games.pitstop

import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.roundToLong

/**
 * Plays many stops with simulated players to check the tuning: a skilled player should stop in
 * about 1.9 to 2.3 s, a first attempt should take about 3 to 4 s, and a stop under the 1.80 s
 * record should be possible but rare.
 *
 * A simulated player calls the car with some timing error, then works the wheels with two thumbs:
 * the left thumb takes the left half of the screen and the right thumb the right half. Each thumb
 * aims at the next pass of a needle over the centre of its sweet spot, with a timing error, cannot
 * tap again too soon, and needs a moment to see a needle that has just started. It releases the car
 * some reaction time after the light turns green.
 */
class PitStopBalanceTest {

    private data class Player(
        val name: String,
        val callSigmaMs: Double,
        val callBiasMs: Double,
        val tapSigmaMs: Double,
        val thumbGapMs: Double,
        val seeNeedleMs: Double,
        val reactionMs: Double,
        val reactionSigmaMs: Double,
    )

    private val expert = Player("expert", 18.0, 0.0, 16.0, 120.0, 110.0, 150.0, 25.0)
    private val skilled = Player("skilled", 30.0, 10.0, 26.0, 150.0, 170.0, 230.0, 50.0)
    private val firstGo = Player("first attempt", 90.0, 70.0, 62.0, 260.0, 320.0, 420.0, 120.0)

    private class Plan(val corner: Corner, val crossingMs: Double, val tapAtMs: Long, val needleStartMs: Long)

    private fun play(player: Player, seed: Long): PitStopResult {
        val random = Random(seed)
        val setup = PitStopRules.newSetup(kotlin.random.Random(seed), teamCount = 11)
        val engine = PitStopEngine(setup, startMs = 0L)
        val call = engine.appearMs + PitStopRules.arrivalTimeAt(0.0) + player.callBiasMs + random.nextGaussian() * player.callSigmaMs
        val lastTap = mutableMapOf(true to Long.MIN_VALUE / 2, false to Long.MIN_VALUE / 2)
        val plans = mutableMapOf<Boolean, Plan?>(true to null, false to null)
        var goAt: Long? = null
        var t = 0L
        while (engine.result == null && t < 60_000) {
            t++
            engine.advance(t)
            if (engine.phase == PitStopEngine.Phase.Arrival) {
                if (t >= call.roundToLong()) engine.tapStop(t)
                continue
            }
            for (left in listOf(true, false)) {
                val current = plans[left]?.takeIf { plan ->
                    val run = engine.corners.getValue(plan.corner)
                    run.stage == CornerStage.Needle && run.needleStartMs == plan.needleStartMs
                }
                val best = bestPlan(engine, player, left, t, lastTap.getValue(left))
                if (best == null) {
                    plans[left] = current
                } else if (current == null || (best.first != current.corner && best.second < current.crossingMs - 50)) {
                    val aim = best.second + random.nextGaussian() * player.tapSigmaMs
                    val start = engine.corners.getValue(best.first).needleStartMs
                    plans[left] = Plan(best.first, best.second, maxOf(t, aim.roundToLong()), start)
                } else {
                    plans[left] = current
                }
                val plan = plans[left] ?: continue
                if (t >= plan.tapAtMs) {
                    engine.tapCorner(plan.corner, t)
                    lastTap[left] = t
                    plans[left] = null
                }
            }
            val green = engine.greenMs
            if (green != null && goAt == null) {
                goAt = green + maxOf(60.0, player.reactionMs + random.nextGaussian() * player.reactionSigmaMs).roundToLong()
            }
            if (goAt != null && t >= goAt) engine.tapGo(t)
        }
        return engine.result!!
    }

    /** The earliest needle pass a thumb can aim at: the corner and the time of the pass. */
    private fun bestPlan(engine: PitStopEngine, player: Player, left: Boolean, now: Long, lastTap: Long): Pair<Corner, Double>? {
        var best: Pair<Corner, Double>? = null
        for (run in engine.corners.values) {
            if (run.corner.onScreenLeft != left || run.stage != CornerStage.Needle) continue
            val earliest = maxOf(now.toDouble(), run.needleStartMs + player.seeNeedleMs, lastTap + player.thumbGapMs)
            val crossing = run.needleStartMs + Needle.nextCrossingMs(
                run.timing.sweepMs,
                run.needleStartPhase,
                run.timing.target,
                earliest - run.needleStartMs,
            )
            if (best == null || crossing < best.second) best = run.corner to crossing
        }
        return best
    }

    private fun stats(player: Player, runs: Int = 400): List<Long> =
        (1..runs).map { play(player, it.toLong() * 7919L).totalMs }.sorted()

    private fun List<Long>.percentile(p: Double): Long = this[((size - 1) * p).toInt()]

    private fun report(player: Player, times: List<Long>) {
        println(
            "${player.name}: best ${times.first()} p10 ${times.percentile(0.1)} median ${times.percentile(0.5)} " +
                "p90 ${times.percentile(0.9)} under 1.80 ${times.count { it < 1800 } * 100 / times.size}%",
        )
    }

    @Test
    fun `a skilled player stops in about two seconds`() {
        val times = stats(skilled)
        report(skilled, times)
        val median = times.percentile(0.5)
        assertTrue("skilled median $median", median in 1900L..2300L)
        assertTrue("skilled under the record ${times.count { it < 1800 }}", times.count { it < 1800 } < times.size / 10)
    }

    @Test
    fun `a first attempt takes three to four seconds`() {
        val times = stats(firstGo)
        report(firstGo, times)
        val median = times.percentile(0.5)
        assertTrue("first attempt median $median", median in 3000L..4000L)
    }

    @Test
    fun `a stop under the record is possible but rare`() {
        val times = stats(expert)
        report(expert, times)
        val under = times.count { it < 1800 }
        assertTrue("expert under the record: $under of ${times.size}", under > 0)
        assertTrue("expert under the record: $under of ${times.size}", under < times.size / 2)
        // Nobody beats the par of the slowest corner, the jacks and a 60 ms release.
        assertTrue(times.first() >= PitStopRules.LANE_PAR_MS.max() + PitStopRules.JACKS_DOWN_MS + 60)
    }
}
