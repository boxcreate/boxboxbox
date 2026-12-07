package com.f1tracker.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests of [RaceAnalysis] and [RaceHistoryRecorder]. The lap times are Hadjar's laps 2 to 34 of the
 * 2026 Abu Dhabi Grand Prix as recorded from the live feed: a VSC on lap 2, an in lap on lap 15
 * and an out lap on lap 16.
 */
class LiveRaceAnalysisTest {

    private val hadjar = listOf(
        "1:45.809", "1:29.606", "1:29.477", "1:29.578", "1:29.873", "1:29.777", "1:29.608", "1:29.912",
        "1:29.836", "1:29.951", "1:29.990", "1:30.317", "1:30.150", "1:31.911", "1:50.360", "1:29.022",
        "1:28.836", "1:29.100", "1:28.914", "1:29.211", "1:29.341", "1:29.989", "1:30.700", "1:32.180",
        "1:30.222", "1:30.147", "1:31.324", "1:30.826", "1:30.720", "1:30.875", "1:30.827", "1:31.148",
        "1:30.983",
    )

    private fun hadjarLaps(): List<LapRecord> {
        val opening = LapRecord(1, null, 1.411, TyreCompound.MEDIUM, 1, false, false, TrackStatus.YELLOW, 0L)
        return listOf(opening) + hadjar.mapIndexed { index, time ->
            val lap = index + 2
            LapRecord(
                lap = lap,
                timeMs = RaceAnalysis.parseLapTimeMs(time),
                gapS = null,
                compound = if (lap <= 15) TyreCompound.MEDIUM else TyreCompound.HARD,
                tyreAge = null,
                pitIn = lap == 15,
                pitOut = lap == 16,
                trackStatus = if (lap == 2) TrackStatus.VSC_DEPLOYED else TrackStatus.GREEN,
                completedAtMs = lap * 90_000L,
            )
        }
    }

    @Test
    fun parsesLapTimes() {
        assertEquals(89_615L, RaceAnalysis.parseLapTimeMs("1:29.615"))
        assertEquals(106_163L, RaceAnalysis.parseLapTimeMs("1:46.163"))
        assertEquals(29_615L, RaceAnalysis.parseLapTimeMs("29.615"))
        assertEquals(18_200L, RaceAnalysis.parseLapTimeMs("18.2"))
        assertNull(RaceAnalysis.parseLapTimeMs(""))
        assertNull(RaceAnalysis.parseLapTimeMs(null))
        assertNull(RaceAnalysis.parseLapTimeMs("DNF"))
        assertEquals("1:29.615", RaceAnalysis.formatLapTime(89_615L))
        assertEquals("29.050", RaceAnalysis.formatLapTime(29_050L))
    }

    @Test
    fun parsesGapsToTheLeader() {
        assertEquals(0.0, RaceAnalysis.parseGapSeconds("LAP 35", 1)!!, 0.0)
        assertEquals(0.0, RaceAnalysis.parseGapSeconds("LAP 35", null)!!, 0.0)
        assertEquals(0.0, RaceAnalysis.parseGapSeconds("", 1)!!, 0.0)
        assertEquals(5.279, RaceAnalysis.parseGapSeconds("+5.279", 2)!!, 1e-9)
        assertEquals(76.505, RaceAnalysis.parseGapSeconds("+76.505", 19)!!, 1e-9)
        assertNull(RaceAnalysis.parseGapSeconds("1 L", 20))
        assertNull(RaceAnalysis.parseGapSeconds("2L", 20))
        assertNull(RaceAnalysis.parseGapSeconds("", 21))
    }

    @Test
    fun fitsAStraightLine() {
        val fit = RaceAnalysis.linearFit(listOf(1.0, 2.0, 3.0, 4.0), listOf(3.0, 5.0, 7.0, 9.0))!!
        assertEquals(2.0, fit.slope, 1e-9)
        assertEquals(1.0, fit.intercept, 1e-9)
        assertNull(RaceAnalysis.linearFit(listOf(1.0), listOf(1.0)))
        assertNull(RaceAnalysis.linearFit(listOf(2.0, 2.0), listOf(1.0, 3.0)))
    }

    @Test
    fun splitsStintsAtTheInLap() {
        val stints = RaceAnalysis.splitStints(hadjarLaps())
        assertEquals(2, stints.size)
        assertEquals(1, stints[0].first().lap)
        assertEquals(15, stints[0].last().lap)
        assertEquals(16, stints[1].first().lap)
        assertEquals(34, stints[1].last().lap)
    }

    @Test
    fun stintPaceExcludesOpeningNeutralisedInAndOutLaps() {
        val pace = RaceAnalysis.stintPace(hadjarLaps())
        val first = pace[0]
        assertEquals(TyreCompound.MEDIUM, first.compound)
        assertEquals((3..14).toList(), first.cleanLaps.map { it.lap })
        assertEquals(89_840L, first.averageMs)
        assertEquals(0.0605, first.degradationSPerLap!!, 0.0005)

        val second = pace[1]
        assertEquals(TyreCompound.HARD, second.compound)
        assertEquals((17..34).toList(), second.cleanLaps.map { it.lap })
        assertEquals(90_243L, second.averageMs)
        assertEquals(0.1435, second.degradationSPerLap!!, 0.0005)
        assertEquals("+0.14 s/lap", RaceAnalysis.formatDegradation(second.degradationSPerLap!!))
    }

    @Test
    fun outliersAreLeftOutOfTheAverage() {
        val laps = (2..8).map { lap ->
            LapRecord(lap, if (lap == 5) 95_500L else 90_000L + lap, null, TyreCompound.SOFT, null, false, false, TrackStatus.GREEN, 0L)
        }
        val clean = RaceAnalysis.cleanLaps(laps)
        assertFalse(clean.any { it.lap == 5 })
        assertEquals(6, clean.size)
        assertEquals("−0.03 s/lap", RaceAnalysis.formatDegradation(-0.031))
    }

    @Test
    fun idealLapIsTheSumOfBestSectors() {
        assertEquals(89_335L, RaceAnalysis.idealLapMs(listOf("18.234", "35.100", "36.001")))
        assertNull(RaceAnalysis.idealLapMs(listOf("18.234", null, "36.001")))
        assertNull(RaceAnalysis.idealLapMs(listOf("18.234", "35.100")))
    }

    @Test
    fun cautionBandsComeFromRaceControlAndTrackStatus() {
        fun message(lap: Int, text: String, category: String = "SafetyCar", flag: String? = null) =
            RaceControlMessage("", null, category, null, flag, "Track", null, null, lap, null, text)
        // Newest first, as in the live state.
        val messages = listOf(
            message(40, "RED FLAG", category = "Flag", flag = "RED"),
            message(23, "SAFETY CAR IN THIS LAP"),
            message(20, "SAFETY CAR DEPLOYED"),
            message(2, "VSC ENDING"),
            message(2, "VSC DEPLOYED"),
        )
        val recorded = mapOf(1 to TrackStatus.YELLOW, 2 to TrackStatus.VSC_DEPLOYED, 10 to TrackStatus.GREEN)
        val bands = RaceAnalysis.lapBands(messages, recorded, currentLap = 42, includeYellow = true)
        assertEquals(
            listOf(
                LapBand(LapBandKind.YELLOW, 1, 1),
                LapBand(LapBandKind.VIRTUAL_SAFETY_CAR, 2, 2),
                LapBand(LapBandKind.SAFETY_CAR, 20, 23),
                LapBand(LapBandKind.RED_FLAG, 40, 42),
            ),
            bands,
        )
        val withoutYellow = RaceAnalysis.lapBands(messages, recorded, currentLap = 42, includeYellow = false)
        assertTrue(withoutYellow.none { it.kind == LapBandKind.YELLOW })
    }

    // Recorder.

    private fun session(key: Int) = LiveSessionInfo(
        "Abu Dhabi Grand Prix", null, null, null, null, null, null, key, "Race", LiveSessionType.RACE, null, null, null, null,
    )

    private fun driver(
        number: String,
        laps: Int?,
        last: String?,
        gap: String?,
        position: Int,
        inPit: Boolean = false,
        pitOut: Boolean = false,
        compound: TyreCompound = TyreCompound.MEDIUM,
    ) = LiveTimingDriver(
        racingNumber = number, code = "D$number", firstName = null, lastName = null, fullName = null, broadcastName = null,
        teamName = null, teamColour = null, headshotUrl = null, position = position, showPosition = true, gapToLeader = gap,
        interval = null, catching = false, lastLap = last?.let { LapTimeValue(it) }, bestLap = null, qualifyingBestLaps = emptyList(),
        knockedOut = false, cutoff = false, sectors = emptyList(), speedTraps = emptyList(), inPit = inPit, pitOut = pitOut,
        retired = false, stopped = false, numberOfLaps = laps, numberOfPitStops = 0, currentTyre = CurrentTyre(compound, true, 5),
        stints = emptyList(), gridPosition = null, positionsByLap = emptyList(), bestLapRank = null,
    )

    private fun state(key: Int, at: Long, lap: Int, status: TrackStatus, vararg drivers: LiveTimingDriver) = LiveTimingState(
        session = session(key),
        lapCount = LapCount(lap, 58),
        trackStatus = status,
        drivers = drivers.toList(),
        updatedAtEpochMs = at,
    )

    @Test
    fun recorderRecordsLapsPitsAndStatus() {
        var history = RaceHistory()
        history = RaceHistoryRecorder.reduce(history, state(1, 1_000, 3, TrackStatus.GREEN, driver("6", 2, "1:45.809", "+2.356", 2)))
        assertEquals(listOf(2), history.laps.getValue("6").map { it.lap })

        // A VSC during lap 3, then the lap completes under green.
        history = RaceHistoryRecorder.reduce(history, state(1, 30_000, 3, TrackStatus.VSC_DEPLOYED, driver("6", 2, "1:45.809", "+2.356", 2)))
        history = RaceHistoryRecorder.reduce(history, state(1, 91_000, 4, TrackStatus.GREEN, driver("6", 3, "1:29.606", "+2.614", 2)))
        val third = history.laps.getValue("6").last()
        assertEquals(3, third.lap)
        assertEquals(89_606L, third.timeMs)
        assertEquals(2.614, third.gapS!!, 1e-9)
        assertEquals(TrackStatus.VSC_DEPLOYED, third.trackStatus)
        assertEquals(TrackStatus.VSC_DEPLOYED, history.lapStatus[3])

        // A late gap update inside the settle window replaces the recorded gap.
        history = RaceHistoryRecorder.reduce(history, state(1, 92_000, 4, TrackStatus.GREEN, driver("6", 3, "1:29.606", "+2.700", 2)))
        assertEquals(2.7, history.laps.getValue("6").last().gapS!!, 1e-9)

        // In lap, then out lap on a new compound.
        history = RaceHistoryRecorder.reduce(history, state(1, 181_000, 5, TrackStatus.GREEN, driver("6", 4, "1:31.911", "+4.467", 2, inPit = true)))
        history = RaceHistoryRecorder.reduce(history, state(1, 200_000, 5, TrackStatus.GREEN, driver("6", 4, "1:31.911", "", 9, pitOut = true, compound = TyreCompound.HARD)))
        history = RaceHistoryRecorder.reduce(history, state(1, 290_000, 6, TrackStatus.GREEN, driver("6", 5, "1:50.360", "+21.643", 9, compound = TyreCompound.HARD)))
        val laps = history.laps.getValue("6")
        assertTrue(laps[2].pitIn)
        assertFalse(laps[2].pitOut)
        assertTrue(laps[3].pitOut)
        assertEquals(TyreCompound.HARD, laps[3].compound)

        // The leader's gap is zero; a lapped car has none.
        history = RaceHistoryRecorder.reduce(
            history,
            state(1, 300_000, 6, TrackStatus.GREEN, driver("44", 5, "1:29.955", "LAP 6", 1), driver("11", 4, "1:32.544", "1 L", 20)),
        )
        assertEquals(0.0, history.laps.getValue("44").last().gapS!!, 0.0)
        assertNull(history.laps.getValue("11").last().gapS)

        // A new session starts a new history.
        history = RaceHistoryRecorder.reduce(history, state(2, 400_000, 1, TrackStatus.GREEN, driver("6", null, null, null, 1)))
        assertEquals(2, history.sessionKey)
        assertTrue(history.laps.isEmpty())
    }

    @Test
    fun recorderIgnoresRepeatedStates() {
        val first = RaceHistoryRecorder.reduce(RaceHistory(), state(1, 1_000, 3, TrackStatus.GREEN, driver("6", 2, "1:45.809", "+2.356", 2)))
        val again = RaceHistoryRecorder.reduce(first, state(1, 9_000, 3, TrackStatus.GREEN, driver("6", 2, "1:45.809", "+2.356", 2)))
        assertTrue(first === again)
    }

    @Test
    fun recorderStartsOverWhenTheFeedRewinds() {
        var history = RaceHistoryRecorder.reduce(RaceHistory(), state(1, 1_000, 47, TrackStatus.GREEN, driver("6", 46, "1:28.000", "+2.0", 2)))
        assertEquals(47, history.firstRaceLap)
        // A replay of the same session starts again from lap 1.
        history = RaceHistoryRecorder.reduce(history, state(1, 2_000, 2, TrackStatus.GREEN, driver("6", 1, "", "+1.4", 2)))
        assertEquals(listOf(1), history.laps.getValue("6").map { it.lap })
        assertEquals(2, history.firstRaceLap)
    }

    @Test
    fun recorderSkipsCarsAlreadyRetired() {
        val retired = driver("77", 23, "1:36.380", "", 21).copy(retired = true)
        val history = RaceHistoryRecorder.reduce(RaceHistory(), state(1, 1_000, 35, TrackStatus.GREEN, retired, driver("44", 34, "1:29.955", "LAP 35", 1)))
        assertNull(history.laps["77"])
        assertEquals(listOf(34), history.laps.getValue("44").map { it.lap })
    }

    @Test
    fun historySurvivesASaveAndLoad() {
        var history = RaceHistoryRecorder.reduce(RaceHistory(), state(9, 1_000, 3, TrackStatus.GREEN, driver("6", 2, "1:45.809", "+2.356", 2)))
        history = RaceHistoryRecorder.reduce(history, state(9, 91_000, 4, TrackStatus.SAFETY_CAR, driver("6", 3, "1:29.606", "1 L", 2, inPit = true)))
        history = history.copy(weather = listOf(WeatherSample(5_000L, 25.6, null, 71.0, false, 1.0)))
        val restored = RaceHistoryCodec.decode(RaceHistoryCodec.encode(history))!!
        assertEquals(history.sessionKey, restored.sessionKey)
        assertEquals(history.firstRaceLap, restored.firstRaceLap)
        assertEquals(history.laps, restored.laps)
        assertEquals(history.lapStatus, restored.lapStatus)
        assertEquals(history.weather, restored.weather)
        assertTrue(restored.running.isEmpty())
        assertNull(RaceHistoryCodec.decode("{\"v\":0}"))
        assertNull(RaceHistoryCodec.decode("not json"))
    }
}
