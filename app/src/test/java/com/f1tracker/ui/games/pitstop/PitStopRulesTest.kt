package com.f1tracker.ui.games.pitstop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class PitStopRulesTest {

    @Test
    fun `car appears before the line and rolls past it when nobody calls it`() {
        assertEquals(-PitStopRules.APPROACH_M, PitStopRules.arrivalOffset(0.0), 1e-9)
        assertEquals(PitStopRules.ROLL_PAST_M, PitStopRules.arrivalOffset(PitStopRules.ARRIVAL_MS.toDouble()), 1e-9)
        assertEquals(PitStopRules.ROLL_PAST_M, PitStopRules.arrivalOffset(PitStopRules.ARRIVAL_MS + 5000.0), 1e-9)
        var previous = Double.NEGATIVE_INFINITY
        for (ms in 0..PitStopRules.ARRIVAL_MS.toInt() step 10) {
            val offset = PitStopRules.arrivalOffset(ms.toDouble())
            assertTrue(offset >= previous)
            previous = offset
        }
        assertEquals(0.0, PitStopRules.arrivalSpeed(PitStopRules.ARRIVAL_MS.toDouble()), 1e-9)
    }

    @Test
    fun `arrival time at an offset inverts the arrival offset`() {
        for (offset in listOf(-10.0, -1.0, 0.0, 0.3, 0.9)) {
            val ms = PitStopRules.arrivalTimeAt(offset)
            assertEquals(offset, PitStopRules.arrivalOffset(ms), 1e-6)
        }
    }

    @Test
    fun `a stop on the line is perfect and costs nothing`() {
        assertEquals(StopGrade.Perfect, PitStopRules.judgeStop(0.0).grade)
        assertEquals(0L, PitStopRules.judgeStop(0.08).penaltyMs)
        assertEquals(0L, PitStopRules.judgeStop(-0.08).penaltyMs)
    }

    @Test
    fun `stop penalty grows with the distance and is capped short of the line`() {
        val good = PitStopRules.judgeStop(-0.2)
        assertEquals(StopGrade.Good, good.grade)
        val poor = PitStopRules.judgeStop(-0.5)
        assertEquals(StopGrade.Poor, poor.grade)
        assertTrue(good.penaltyMs in 1 until poor.penaltyMs)
        assertEquals(307L, poor.penaltyMs)
        assertEquals(PitStopRules.POOR_STOP_PENALTY_MS, PitStopRules.judgeStop(-0.9).penaltyMs)
        assertEquals(PitStopRules.POOR_STOP_PENALTY_MS, PitStopRules.judgeStop(-3.5).penaltyMs)
        // Just past the line is judged like the same distance short of it.
        assertEquals(PitStopRules.judgeStop(-0.4).penaltyMs, PitStopRules.judgeStop(0.4).penaltyMs)
    }

    @Test
    fun `overshooting the limit costs a crew reposition`() {
        val verdict = PitStopRules.judgeStop(0.51)
        assertEquals(StopGrade.Overshoot, verdict.grade)
        assertEquals(PitStopRules.REPOSITION_MS, verdict.penaltyMs)
        assertEquals(StopGrade.Overshoot, PitStopRules.judgeStop(PitStopRules.ROLL_PAST_M).grade)
        assertFalse(PitStopRules.judgeStop(0.5).grade == StopGrade.Overshoot)
    }

    @Test
    fun `needle sweeps back and forth at constant speed`() {
        assertEquals(0.0, Needle.position(0.0), 1e-9)
        assertEquals(0.25, Needle.position(0.25), 1e-9)
        assertEquals(1.0, Needle.position(1.0), 1e-9)
        assertEquals(0.75, Needle.position(1.25), 1e-9)
        assertEquals(0.0, Needle.position(2.0), 1e-9)
        assertEquals(0.5, Needle.position(4.5), 1e-9)
        assertTrue(Needle.movingRight(0.4))
        assertFalse(Needle.movingRight(1.4))
        val timing = NutTiming(sweepMs = 800, startPhase = 0.2, target = 0.7)
        assertEquals(0.2 + 400.0 / 800, Needle.phase(timing, 400.0), 1e-9)
    }

    @Test
    fun `next crossing finds every pass over the target`() {
        // Starts at 0.2 moving right; target 0.7: first pass at 0.5 sweeps, back pass at 1.1, then 2.5.
        assertEquals(400.0, Needle.nextCrossingMs(800, 0.2, 0.7, 0.0), 1e-6)
        assertEquals(880.0, Needle.nextCrossingMs(800, 0.2, 0.7, 401.0), 1e-6)
        assertEquals(2000.0, Needle.nextCrossingMs(800, 0.2, 0.7, 881.0), 1e-6)
        // A needle that starts moving left (phase 1.5) first crosses 0.3 on the way back.
        assertEquals(160.0, Needle.nextCrossingMs(800, 1.5, 0.3, 0.0), 1e-6)
        for (from in listOf(0.0, 123.0, 999.0, 4321.0)) {
            val crossing = Needle.nextCrossingMs(700, 0.37, 0.66, from)
            assertTrue(crossing >= from - 1e-6)
            assertEquals(0.66, Needle.position(0.37 + crossing / 700), 1e-9)
        }
    }

    @Test
    fun `taps are judged by the distance from the centre of the sweet spot`() {
        assertEquals(TapJudgement(TapGrade.Perfect, 0), PitStopRules.judgeTap(0.70, 0.70, 0))
        assertEquals(TapGrade.Perfect, PitStopRules.judgeTap(0.70 + 0.034, 0.70, 0).grade)
        val innerGood = PitStopRules.judgeTap(0.70 - 0.036, 0.70, 0)
        assertEquals(TapGrade.Good, innerGood.grade)
        assertTrue(abs(innerGood.costMs - PitStopRules.GOOD_MIN_COST_MS) <= 2)
        val outerGood = PitStopRules.judgeTap(0.70 + 0.1199, 0.70, 0)
        assertEquals(TapGrade.Good, outerGood.grade)
        assertTrue(abs(outerGood.costMs - PitStopRules.GOOD_MAX_COST_MS) <= 2)
        assertEquals(TapJudgement(TapGrade.Slipped, PitStopRules.SLIP_MS), PitStopRules.judgeTap(0.5, 0.70, 0))
        assertEquals(TapJudgement(TapGrade.Slipped, PitStopRules.SLIP_MS), PitStopRules.judgeTap(0.95, 0.70, 1))
        assertEquals(TapJudgement(TapGrade.CrossThreaded, PitStopRules.CROSS_THREAD_MS), PitStopRules.judgeTap(0.1, 0.70, 2))
    }

    @Test
    fun `every layout keeps the par of its lanes and fits its sweet spots on the bar`() {
        repeat(500) { seed ->
            val setup = PitStopRules.newSetup(Random(seed), teamCount = 11)
            assertTrue(setup.teamIndex in 0 until 11)
            val pars = setup.corners.values.map { it.parMs }.sorted()
            PitStopRules.LANE_PAR_MS.sorted().zip(pars).forEach { (expected, actual) ->
                assertTrue("seed $seed: par $actual, expected $expected", abs(expected - actual) <= 1)
            }
            val sweeps = setup.corners.values.map { it.off.sweepMs }.sorted()
            assertEquals(PitStopRules.LANE_SWEEP_MS.sorted(), sweeps)
            setup.corners.values.forEach { corner ->
                for (nut in listOf(corner.off, corner.on)) {
                    assertTrue(nut.target in PitStopRules.TARGET_MIN..PitStopRules.TARGET_MAX + 1e-9)
                    assertTrue(nut.target - PitStopRules.GREEN_HALF >= 0.0)
                    assertTrue(nut.target + PitStopRules.GREEN_HALF <= 1.0)
                }
                assertTrue(corner.off.startPhase >= 0.0)
                assertTrue(corner.off.startPhase <= corner.off.target - PitStopRules.MIN_LEAD + 1e-9)
                assertEquals(0.0, corner.on.startPhase, 0.0)
            }
            assertTrue(abs(PitStopRules.LANE_PAR_MS.max() - setup.parMs) <= 1)
        }
    }

    @Test
    fun `scores are clamped to what the leaderboard accepts`() {
        assertEquals(1000L, PitStopRules.score(400))
        assertEquals(2134L, PitStopRules.score(2134))
        assertEquals(60_000L, PitStopRules.score(75_000))
    }

    @Test
    fun `corners map to the quarters of the screen of a car that faces the player`() {
        assertEquals(Corner.RearRight, Corner.at(left = true, front = false))
        assertEquals(Corner.RearLeft, Corner.at(left = false, front = false))
        assertEquals(Corner.FrontRight, Corner.at(left = true, front = true))
        assertEquals(Corner.FrontLeft, Corner.at(left = false, front = true))
    }
}
