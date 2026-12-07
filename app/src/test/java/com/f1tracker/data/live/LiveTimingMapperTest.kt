package com.f1tracker.data.live

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

class LiveTimingMapperTest {

    private lateinit var store: LiveTopicStore

    @Before
    fun setUp() {
        store = LiveTopicStore()
        store.applySnapshot(LiveFixtures.qualifyingSnapshot())
    }

    private fun json(text: String) = JsonParser.parseString(text)

    @Test
    fun mapsSessionLevelTopics() {
        val state = LiveTimingMapper.map(store)

        val session = state.session!!
        assertEquals("Abu Dhabi Grand Prix", session.meetingName)
        assertEquals(LiveSessionType.QUALIFYING, session.sessionType)
        assertEquals(70, session.circuitKey)
        assertEquals(11432, session.sessionKey)
        assertEquals("2026/2026-12-06_Abu_Dhabi_Grand_Prix/2026-12-05_Qualifying/", session.path)
        assertEquals(LiveSessionStatus.ENDS, state.sessionStatus)
        assertEquals(3, state.qualifyingPart)
        assertEquals(TrackStatus.GREEN, state.trackStatus)
        assertEquals("AllClear", state.trackStatusMessage)
        assertEquals(24.8, state.weather!!.airTempC!!, 0.001)
        assertEquals(27.8, state.weather!!.trackTempC!!, 0.001)
        assertFalse(state.weather!!.raining)
        assertEquals("https://rdio.formula1.com/rdio-prod/livetimingts/hls.m3u8", state.commentaryStreamUrl)
        assertEquals(0L, state.clock!!.remainingMs())
        assertNull(state.lapCount)
    }

    @Test
    fun ordersDriversByPositionWithQualifyingGaps() {
        val drivers = LiveTimingMapper.map(store).drivers

        assertEquals(listOf("6", "12", "1", "11"), drivers.map { it.racingNumber })

        val pole = drivers[0]
        assertEquals("HAD", pole.code)
        assertEquals("Red Bull Racing", pole.teamName)
        assertEquals("4781D7", pole.teamColour)
        assertEquals(1, pole.position)
        assertNull(pole.gapToLeader)
        assertEquals("1:23.956", pole.bestLap!!.value)
        assertTrue(pole.bestLap!!.overallBest)

        val second = drivers[1]
        assertEquals("+0.117", second.gapToLeader)
        assertEquals("+0.117", second.interval)
        assertEquals(listOf("1:25.142", "1:24.692", "1:24.073"), second.qualifyingBestLaps)

        val knockedOut = drivers[3]
        assertTrue(knockedOut.knockedOut)
        assertEquals("+2.450", knockedOut.gapToLeader)
        assertEquals("+0.143", knockedOut.interval)
        assertEquals(listOf("1:26.994", null, null), knockedOut.qualifyingBestLaps)
    }

    @Test
    fun mapsSectorsSpeedsAndTyres() {
        val norris = LiveTimingMapper.map(store).drivers.first { it.racingNumber == "1" }

        assertEquals(3, norris.sectors.size)
        assertEquals("23.448", norris.sectors[0].value)
        assertEquals(TimingColor.NORMAL, norris.sectors[0].color)
        assertEquals("17.253", norris.sectors[0].bestValue)
        assertEquals(7, norris.sectors[0].bestRank)
        assertEquals(TimingColor.NONE, norris.sectors[2].color)
        assertEquals(SegmentStatus.PIT, norris.sectors[2].segments.last())
        assertEquals(SegmentStatus.YELLOW, norris.sectors[2].segments.first())

        val speedTrap = norris.speedTraps.first { it.id == SpeedTrapId.ST }
        assertEquals("208", speedTrap.value)
        assertEquals("309", speedTrap.bestValue)
        assertEquals(14, speedTrap.bestRank)

        assertTrue(norris.inPit)
        assertEquals(20, norris.numberOfLaps)
        assertEquals(5, norris.numberOfPitStops)
        assertEquals(6, norris.stints.size)
        assertEquals(CurrentTyre(TyreCompound.SOFT, isNew = true, ageLaps = 2), norris.currentTyre)
        assertEquals(1, norris.positionsByLap.first())
        assertEquals(7, norris.positionsByLap.last())
        assertEquals("https://media.formula1.com/d_driver_fallback_image.png/content/dam/fom-website/drivers/L/LANNOR01_Lando_Norris/lannor01.png.transform/1col/image.png", norris.headshotUrl)
    }

    @Test
    fun mapsMessagesRadioAndTopThreeNewestFirst() {
        val state = LiveTimingMapper.map(store)

        assertTrue(state.raceControlMessages.first().message.contains("NO FURTHER ACTION"))
        assertEquals(6, state.raceControlMessages.size)

        val latestRadio = state.teamRadio.first()
        assertEquals("41", latestRadio.racingNumber)
        assertEquals(
            "https://livetiming.formula1.com/static/2026/2026-12-06_Abu_Dhabi_Grand_Prix/2026-12-05_Qualifying/TeamRadio/LIN_41_20261205_191302.mp3",
            latestRadio.url
        )
        assertEquals(Instant.parse("2026-12-05T15:10:04.329Z").toEpochMilli(), latestRadio.epochMs)

        assertEquals(listOf("HAD", "ANT", "RUS"), state.topThree.map { it.code })
        assertEquals("+0.117", state.topThree[1].diffToLeader)
    }

    @Test
    fun feedUpdatesChangeTheMappedState() {
        store.applyUpdate("TrackStatus", json("""{"Status":"6","Message":"VSCDeployed"}"""))
        store.applyUpdate("LapCount", json("""{"CurrentLap":12,"TotalLaps":58}"""))
        store.applyUpdate("WeatherData", json("""{"Rainfall":"1"}"""))
        store.applyUpdate("PitLaneTimeCollection", json("""{"PitTimes":{"12":{"RacingNumber":"12","Duration":"21.8","Lap":"12"}}}"""))
        store.applyUpdate(
            "TimingData",
            json("""{"Lines":{"1":{"Position":"2","Line":2},"12":{"Position":"3","Line":3}}}""")
        )

        val state = LiveTimingMapper.map(store)
        assertEquals(TrackStatus.VSC_DEPLOYED, state.trackStatus)
        assertEquals(LapCount(12, 58), state.lapCount)
        assertTrue(state.weather!!.raining)
        assertEquals(listOf(PitLaneTime("12", "21.8", 12)), state.pitLaneTimes)
        assertEquals(listOf("6", "1", "12", "11"), state.drivers.map { it.racingNumber })
    }

    @Test
    fun raceSessionsUseGapToLeaderAndInterval() {
        store.applyUpdate("SessionInfo", json("""{"Type":"Race","Name":"Race","Path":"2026/2026-12-06_Abu_Dhabi_Grand_Prix/2026-12-06_Race/"}"""))
        store.applyUpdate(
            "TimingData",
            json("""{"Lines":{"12":{"GapToLeader":"+1.234","IntervalToPositionAhead":{"Value":"+0.456","Catching":true}}}}""")
        )
        store.applyUpdate("TimingAppData", json("""{"Lines":{"12":{"GridPos":"2"}}}"""))

        val state = LiveTimingMapper.map(store)
        assertEquals(LiveSessionType.RACE, state.session!!.sessionType)
        assertNull(state.qualifyingPart)
        val driver = state.drivers.first { it.racingNumber == "12" }
        assertEquals("+1.234", driver.gapToLeader)
        assertEquals("+0.456", driver.interval)
        assertTrue(driver.catching)
        assertEquals(2, driver.gridPosition)
        assertTrue(driver.qualifyingBestLaps.isEmpty())
    }

    @Test
    fun clockExtrapolatesWhileRunning() {
        store.applyUpdate(
            "ExtrapolatedClock",
            json("""{"Utc":"2026-12-06T13:05:00.000Z","Remaining":"01:00:00","Extrapolating":true}""")
        )
        val clock = LiveTimingMapper.map(store).clock!!
        val reference = Instant.parse("2026-12-06T13:05:00Z").toEpochMilli()

        assertEquals(3_600_000L, clock.remainingAtReferenceMs)
        assertEquals(3_539_000L, clock.remainingMs(reference + 61_000L))
        assertEquals(0L, clock.remainingMs(reference + 4_000_000L))

        val offset = clock.copy(serverOffsetMs = 1_000L)
        assertEquals(3_538_000L, offset.remainingMs(reference + 61_000L))
    }

    @Test
    fun capturesSentAsIndexedObjectsAreMappedWhenTopicWasMissing() {
        val fresh = LiveTopicStore()
        fresh.applySnapshot(LiveFixtures.qualifyingSnapshot().apply { remove("TeamRadio") })
        fresh.applyUpdate("TeamRadio", json("""{"Captures":{"0":{"Utc":"2026-12-06T13:10:00Z","RacingNumber":"6","Path":"TeamRadio/HAD_6.mp3"}}}"""))

        val radio = LiveTimingMapper.map(fresh).teamRadio
        assertEquals(1, radio.size)
        assertTrue(radio[0].url.endsWith("2026-12-05_Qualifying/TeamRadio/HAD_6.mp3"))
    }

    @Test
    fun segmentAndTrackCodes() {
        assertEquals(SegmentStatus.NONE, SegmentStatus.fromCode(0))
        assertEquals(SegmentStatus.YELLOW, SegmentStatus.fromCode(2048))
        assertEquals(SegmentStatus.GREEN, SegmentStatus.fromCode(2049))
        assertEquals(SegmentStatus.YELLOW, SegmentStatus.fromCode(2050))
        assertEquals(SegmentStatus.PURPLE, SegmentStatus.fromCode(2051))
        assertEquals(SegmentStatus.PIT, SegmentStatus.fromCode(2064))
        assertEquals(TrackStatus.SAFETY_CAR, TrackStatus.fromCode("4"))
        assertEquals(TrackStatus.VSC_ENDING, TrackStatus.fromCode("7"))
        assertEquals(TrackStatus.UNKNOWN, TrackStatus.fromCode("3"))
        assertEquals(LiveSessionType.SPRINT_QUALIFYING, LiveTimingMapper.sessionTypeOf("Qualifying", "Sprint Qualifying"))
        assertEquals(LiveSessionType.SPRINT, LiveTimingMapper.sessionTypeOf("Race", "Sprint"))
    }

    @Test
    fun planetF1RowsMapToReducedState() {
        val state = LiveTimingMapper.fromPlanetF1(
            rows = listOf(
                LiveDriver(position = "2", positionDisplay = "2", firstName = "Kimi", lastName = "Antonelli", tla = "ANT", gap = "+1.2", laps = "10", pits = "1"),
                LiveDriver(position = "1", positionDisplay = "1", firstName = "Isack", lastName = "Hadjar", tla = "HAD", laps = "10", pits = "1")
            ),
            sessionName = "Abu Dhabi Grand Prix",
            currentLap = 10,
            totalLaps = 58
        )

        assertEquals(LiveTimingSource.PLANETF1, state.source)
        assertEquals(listOf("HAD", "ANT"), state.drivers.map { it.code })
        assertEquals("+1.2", state.drivers[1].gapToLeader)
        assertEquals(1, state.drivers[1].numberOfPitStops)
        assertEquals(LapCount(10, 58), state.lapCount)
    }
}
