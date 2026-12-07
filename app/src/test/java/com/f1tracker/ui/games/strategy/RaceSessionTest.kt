package com.f1tracker.ui.games.strategy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RaceSessionTest {

    @Test
    fun `a session runs a whole race on its clock`() {
        val setup = RaceSetup.forDay(LocalDate.of(2026, 12, 9))
        val session = RaceSession(setup, Compound.Medium)
        assertEquals(1, session.view.runningLap)
        assertEquals(20, session.view.rows.size)
        assertTrue(session.view.rows.single { it.player }.position == setup.playerSlot)

        var guard = 0
        while (!session.finished && guard++ < 10_000) {
            if (session.view.runningLap == 8 && session.boxCall == null && session.view.rows.single { it.player }.stops == 0) {
                assertNotNull(session.rejoin())
                assertTrue(session.paceAgainstNow(Compound.Hard).isFinite())
                session.callBox(Compound.Hard)
            }
            if (session.view.runningLap == 15) session.setPace(PaceMode.Push)
            session.advance(0.5f)
        }
        assertTrue(session.finished)
        assertTrue(session.view.finished)
        assertEquals(setup.laps, session.view.lap)
        assertTrue(session.radio.call.text.isNotEmpty())
        val result = session.result()
        assertEquals(1, result.player.stops)
        assertTrue(result.scoreMillis in 600_000L..36_000_000L)
    }

    @Test
    fun `a paused session does not move`() {
        val session = RaceSession(RaceSetup.forDay(LocalDate.of(2026, 12, 7)), Compound.Soft)
        session.paused = true
        repeat(100) { session.advance(1f) }
        assertEquals(0, session.view.lap)
        session.paused = false
        repeat(10) { session.advance(1f) }
        assertTrue(session.view.lap >= 3)
    }
}
