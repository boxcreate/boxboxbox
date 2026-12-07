package com.f1tracker.ui.games.pitstop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class PitStopEngineTest {

    /** Every corner alike: the off needle first crosses its target after 400 ms, the on needle after 480 ms. */
    private val corner = CornerSetup(
        off = NutTiming(sweepMs = 800, startPhase = 0.2, target = 0.7),
        on = NutTiming(sweepMs = 800, startPhase = 0.0, target = 0.6),
    )
    private val setup = PitStopSetup(Corner.entries.associateWith { corner }, teamIndex = 0)

    /** A run with the car called exactly on the line; returns the engine and the stop time. */
    private fun stoppedOnTheLine(): Pair<PitStopEngine, Long> {
        val engine = PitStopEngine(setup, startMs = 0L)
        val call = engine.appearMs + PitStopRules.arrivalTimeAt(0.0).roundToLong()
        val verdict = engine.tapStop(call)
        assertNotNull(verdict)
        assertEquals(StopGrade.Perfect, verdict!!.grade)
        return engine to call
    }

    @Test
    fun `a perfect stop takes par plus the jacks and the reaction`() {
        val (engine, stop) = stoppedOnTheLine()
        assertEquals(1230L, corner.parMs)
        assertEquals(stop, engine.crewReadyMs)
        Corner.entries.forEach { assertEquals(TapGrade.Perfect, engine.tapCorner(it, stop + 400)!!.grade) }
        engine.advance(stop + 749)
        assertTrue(engine.corners.values.all { it.stage == CornerStage.Swap })
        engine.advance(stop + 750)
        assertTrue(engine.corners.values.all { it.stage == CornerStage.Needle && it.nut == Nut.On })
        Corner.entries.forEach { assertEquals(TapGrade.Perfect, engine.tapCorner(it, stop + 1230)!!.grade) }
        assertEquals(stop + 1230 + PitStopRules.JACKS_DOWN_MS, engine.greenMs)
        assertEquals(GoOutcome.Released, engine.tapGo(stop + 1380 + 200))
        val result = engine.result!!
        assertEquals(1580L, result.totalMs)
        assertEquals(200L, result.reactionMs)
        assertEquals(1380L, result.greenMs)
        assertEquals(8, result.perfects)
        assertTrue(result.corners.all { it.finishMs == 1230L })
        assertEquals(1580L, engine.clockMs(stop + 5000))
    }

    @Test
    fun `the stop is limited by the slowest corner`() {
        val (engine, stop) = stoppedOnTheLine()
        Corner.entries.forEach { engine.tapCorner(it, stop + 400) }
        engine.advance(stop + 750)
        engine.tapCorner(Corner.RearRight, stop + 1230)
        engine.tapCorner(Corner.RearLeft, stop + 1230)
        engine.tapCorner(Corner.FrontRight, stop + 1230)
        // The front left waits for the needle's next pass: 0.6 back at phase 1.4, 1120 ms after it started.
        engine.advance(stop + 1500)
        assertNull(engine.greenMs)
        engine.tapCorner(Corner.FrontLeft, stop + 750 + 1120)
        assertEquals(stop + 1870 + PitStopRules.JACKS_DOWN_MS, engine.greenMs)
        engine.tapGo(stop + 2300)
        val result = engine.result!!
        assertEquals(Corner.FrontLeft, result.slowest.corner)
        assertEquals(1870L, result.slowest.finishMs)
        assertEquals(2300L, result.totalMs)
    }

    @Test
    fun `a good tap adds gun time`() {
        val (engine, stop) = stoppedOnTheLine()
        // 48 ms late on an 800 ms sweep is 0.06 of the bar from the centre.
        val event = engine.tapCorner(Corner.RearLeft, stop + 448)!!
        assertEquals(TapGrade.Good, event.grade)
        assertEquals(64L, event.costMs)
        val run = engine.corners.getValue(Corner.RearLeft)
        assertEquals(CornerStage.Working, run.stage)
        engine.advance(stop + 448 + 64)
        assertEquals(CornerStage.Swap, run.stage)
        assertEquals(stop + 448 + 64 + PitStopRules.SWAP_MS, run.untilMs)
    }

    @Test
    fun `a slip locks the gun and the needle sweeps again`() {
        val (engine, stop) = stoppedOnTheLine()
        val event = engine.tapCorner(Corner.FrontRight, stop + 100)!!
        assertEquals(TapGrade.Slipped, event.grade)
        val run = engine.corners.getValue(Corner.FrontRight)
        assertEquals(CornerStage.Slipped, run.stage)
        assertNull(engine.tapCorner(Corner.FrontRight, stop + 200))
        engine.advance(stop + 350)
        assertEquals(CornerStage.Needle, run.stage)
        assertEquals(stop + 350, run.needleStartMs)
        assertEquals(0.0, run.needlePosition(stop + 350), 1e-9)
        // From the left end, 0.7 of the bar is 560 ms away.
        assertEquals(TapGrade.Perfect, engine.tapCorner(Corner.FrontRight, stop + 910)!!.grade)
        assertEquals(CornerStage.Swap, run.stage)
    }

    @Test
    fun `the third miss on one nut cross-threads it and the crew finishes it by hand`() {
        val (engine, stop) = stoppedOnTheLine()
        assertEquals(TapGrade.Slipped, engine.tapCorner(Corner.RearRight, stop + 100)!!.grade)
        assertEquals(TapGrade.Slipped, engine.tapCorner(Corner.RearRight, stop + 360)!!.grade)
        val third = engine.tapCorner(Corner.RearRight, stop + 620)!!
        assertEquals(TapGrade.CrossThreaded, third.grade)
        val run = engine.corners.getValue(Corner.RearRight)
        assertEquals(CornerStage.Working, run.stage)
        engine.advance(stop + 620 + PitStopRules.CROSS_THREAD_MS)
        assertEquals(CornerStage.Swap, run.stage)
        engine.advance(stop + 620 + PitStopRules.CROSS_THREAD_MS + PitStopRules.SWAP_MS)
        assertEquals(Nut.On, run.nut)
        // Misses start again on the new nut.
        assertEquals(0, run.misses)
        assertEquals(TapGrade.Slipped, engine.tapCorner(Corner.RearRight, stop + 1800)!!.grade)
    }

    @Test
    fun `release before the light is an unsafe release that adds five seconds once`() {
        val (engine, stop) = stoppedOnTheLine()
        Corner.entries.forEach { engine.tapCorner(it, stop + 400) }
        assertEquals(GoOutcome.UnsafeRelease, engine.tapGo(stop + 500))
        assertEquals(500L + PitStopRules.UNSAFE_RELEASE_MS, engine.clockMs(stop + 500))
        assertEquals(GoOutcome.Ignored, engine.tapGo(stop + 600))
        engine.advance(stop + 750)
        Corner.entries.forEach { engine.tapCorner(it, stop + 1230) }
        // Between the last gun and the light turning green is still unsafe, but only counted once.
        assertEquals(GoOutcome.Ignored, engine.tapGo(stop + 1300))
        assertEquals(GoOutcome.Released, engine.tapGo(stop + 1600))
        val result = engine.result!!
        assertTrue(result.unsafeRelease)
        assertEquals(1600L + PitStopRules.UNSAFE_RELEASE_MS, result.totalMs)
    }

    @Test
    fun `go between the last gun and the green light is unsafe`() {
        val (engine, stop) = stoppedOnTheLine()
        Corner.entries.forEach { engine.tapCorner(it, stop + 400) }
        engine.advance(stop + 750)
        Corner.entries.forEach { engine.tapCorner(it, stop + 1230) }
        assertEquals(GoOutcome.UnsafeRelease, engine.tapGo(stop + 1300))
    }

    @Test
    fun `a car nobody calls rolls past its marks and is pushed back`() {
        val engine = PitStopEngine(setup, startMs = 1000L)
        val rollStop = engine.appearMs + PitStopRules.ARRIVAL_MS
        engine.advance(rollStop + 10)
        assertEquals(PitStopEngine.Phase.Service, engine.phase)
        assertEquals(rollStop, engine.stopMs)
        assertEquals(StopGrade.Overshoot, engine.arrival!!.grade)
        assertEquals(rollStop + PitStopRules.REPOSITION_MS, engine.crewReadyMs)
        assertEquals(PitStopRules.ROLL_PAST_M, engine.carOffset(rollStop), 1e-9)
        assertEquals(0.0, engine.carOffset(rollStop + PitStopRules.REPOSITION_MS), 1e-9)
        // The guns cannot start while the car is being pushed back.
        assertNull(engine.tapCorner(Corner.RearLeft, rollStop + 500))
        assertEquals(10L, engine.clockMs(rollStop + 10))
    }

    @Test
    fun `calls before the car reaches the box do not count`() {
        val engine = PitStopEngine(setup, startMs = 0L)
        assertNull(engine.tapStop(100))
        assertNull(engine.tapStop(engine.appearMs + 200))
        assertEquals(PitStopEngine.Phase.Arrival, engine.phase)
        val lateCall = engine.appearMs + PitStopRules.arrivalTimeAt(0.3).roundToLong()
        val verdict = engine.tapStop(lateCall)!!
        assertEquals(StopGrade.Poor, verdict.grade)
        assertEquals(lateCall + verdict.penaltyMs, engine.crewReadyMs)
    }

    @Test
    fun `a touch delivered after a later frame is still judged at its own time`() {
        val (engine, stop) = stoppedOnTheLine()
        engine.advance(stop + 420)
        assertEquals(TapGrade.Perfect, engine.tapCorner(Corner.RearLeft, stop + 400)!!.grade)
        assertEquals(stop + 400 + PitStopRules.SWAP_MS, engine.corners.getValue(Corner.RearLeft).untilMs)
    }

    @Test
    fun `the run is abandoned after a minute stationary`() {
        val (engine, stop) = stoppedOnTheLine()
        engine.advance(stop + PitStopRules.GIVE_UP_MS + 1)
        assertEquals(PitStopEngine.Phase.Abandoned, engine.phase)
        assertEquals(GoOutcome.Ignored, engine.tapGo(stop + PitStopRules.GIVE_UP_MS + 2))
    }
}

class PitStopPracticeTest {

    private val corner = CornerSetup(
        off = NutTiming(sweepMs = 800, startPhase = 0.2, target = 0.7),
        on = NutTiming(sweepMs = 800, startPhase = 0.0, target = 0.6),
    )
    private val setup = PitStopSetup(Corner.entries.associateWith { corner }, teamIndex = 0)

    @Test
    fun `the guided stop starts one corner and the others once it is done`() {
        val guided = PitStopRules.PRACTICE_CORNER
        val engine = PitStopEngine(setup, startMs = 0L, guided = guided)
        val call = engine.appearMs + PitStopRules.arrivalTimeAt(0.0).roundToLong()
        engine.tapStop(call)
        engine.advance(call + 10)
        Corner.entries.forEach { c ->
            val expected = if (c == guided) CornerStage.Needle else CornerStage.Waiting
            assertEquals(expected, engine.corners.getValue(c).stage)
        }
        val other = Corner.entries.first { it != guided }
        assertNull(engine.tapCorner(other, call + 400))
        assertEquals(TapGrade.Perfect, engine.tapCorner(guided, call + 400)!!.grade)
        engine.advance(call + 750)
        assertEquals(TapGrade.Perfect, engine.tapCorner(guided, call + 1230)!!.grade)
        engine.advance(call + 1231)
        Corner.entries.filter { it != guided }.forEach { c ->
            val run = engine.corners.getValue(c)
            assertEquals(CornerStage.Needle, run.stage)
            assertEquals(call + 1230, run.needleStartMs)
        }
    }

    @Test
    fun `practice needles run at half speed`() {
        val practice = PitStopRules.practiceSetup(kotlin.random.Random(3), teamCount = 11)
        val normal = PitStopRules.newSetup(kotlin.random.Random(3), teamCount = 11)
        Corner.entries.forEach { c ->
            assertEquals(normal.corners.getValue(c).off.sweepMs * 2, practice.corners.getValue(c).off.sweepMs)
            assertEquals(normal.corners.getValue(c).on.target, practice.corners.getValue(c).on.target, 0.0)
        }
    }
}
