package com.f1tracker.data.live

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LiveJsonMergeTest {

    private lateinit var store: LiveTopicStore

    @Before
    fun setUp() {
        store = LiveTopicStore()
        store.applySnapshot(LiveFixtures.qualifyingSnapshot())
    }

    private fun json(text: String) = JsonParser.parseString(text)

    private fun timingLine(number: String): JsonObject =
        store.obj("TimingData")!!.getAsJsonObject("Lines").getAsJsonObject(number)

    @Test
    fun objectUpdateMergesRecursivelyAndKeepsSiblings() {
        store.applyUpdate(
            "TimingData",
            json("""{"Lines":{"1":{"LastLapTime":{"Value":"1:24.000","PersonalFastest":true}}}}""")
        )

        val lastLap = timingLine("1").getAsJsonObject("LastLapTime")
        assertEquals("1:24.000", lastLap.get("Value").asString)
        assertTrue(lastLap.get("PersonalFastest").asBoolean)
        assertFalse(lastLap.get("OverallFastest").asBoolean)
        assertEquals("1:24.309", timingLine("1").getAsJsonObject("BestLapTime").get("Value").asString)
        assertEquals("7", timingLine("1").get("Position").asString)
    }

    @Test
    fun numericKeysUpdateArrayIndicesInPlace() {
        store.applyUpdate(
            "TimingData",
            json("""{"Lines":{"1":{"Sectors":{"2":{"Value":"31.001","OverallFastest":true,"Segments":{"9":{"Status":2051}}}}}}}""")
        )

        val sectors = timingLine("1").getAsJsonArray("Sectors")
        assertEquals(3, sectors.size())
        val third = sectors[2].asJsonObject
        assertEquals("31.001", third.get("Value").asString)
        assertTrue(third.get("OverallFastest").asBoolean)
        assertEquals("31.280", third.get("PreviousValue").asString)
        val segments = third.getAsJsonArray("Segments")
        assertEquals(10, segments.size())
        assertEquals(2051, segments[9].asJsonObject.get("Status").asInt)
        assertEquals(2064, segments[8].asJsonObject.get("Status").asInt)
        assertEquals("23.448", sectors[0].asJsonObject.get("Value").asString)
    }

    @Test
    fun indexEqualToSizeAppendsRaceControlMessage() {
        val before = store.obj("RaceControlMessages")!!.getAsJsonArray("Messages").size()

        store.applyUpdate(
            "RaceControlMessages",
            json("""{"Messages":{"$before":{"Utc":"2026-12-06T13:03:00","Lap":1,"Category":"Flag","Flag":"GREEN","Scope":"Track","Message":"GREEN LIGHT - PIT EXIT OPEN"}}}""")
        )

        val messages = store.obj("RaceControlMessages")!!.getAsJsonArray("Messages")
        assertEquals(before + 1, messages.size())
        assertEquals("GREEN LIGHT - PIT EXIT OPEN", messages[before].asJsonObject.get("Message").asString)
    }

    @Test
    fun teamRadioCaptureIsAppended() {
        store.applyUpdate(
            "TeamRadio",
            json("""{"Captures":{"3":{"Utc":"2026-12-06T13:10:00Z","RacingNumber":"6","Path":"TeamRadio/HAD_6_20261206_171000.mp3"}}}""")
        )

        val captures = store.obj("TeamRadio")!!.getAsJsonArray("Captures")
        assertEquals(4, captures.size())
        assertEquals("6", captures[3].asJsonObject.get("RacingNumber").asString)
    }

    @Test
    fun indexBeyondSizePadsWithNull() {
        store.applyUpdate("TeamRadio", json("""{"Captures":{"5":{"RacingNumber":"44","Path":"TeamRadio/a.mp3"}}}"""))

        val captures = store.obj("TeamRadio")!!.getAsJsonArray("Captures")
        assertEquals(6, captures.size())
        assertTrue(captures[3].isJsonNull)
        assertTrue(captures[4].isJsonNull)
        assertEquals("44", captures[5].asJsonObject.get("RacingNumber").asString)
    }

    @Test
    fun stintAppendedAndExistingStintUpdated() {
        store.applyUpdate(
            "TimingAppData",
            json("""{"Lines":{"1":{"Stints":{"5":{"TotalLaps":4},"6":{"Compound":"MEDIUM","New":"true","TotalLaps":0,"StartLaps":0}}}}}""")
        )

        val stints = store.obj("TimingAppData")!!.getAsJsonObject("Lines").getAsJsonObject("1").getAsJsonArray("Stints")
        assertEquals(7, stints.size())
        assertEquals(4, stints[5].asJsonObject.get("TotalLaps").asInt)
        assertEquals("SOFT", stints[5].asJsonObject.get("Compound").asString)
        assertEquals("MEDIUM", stints[6].asJsonObject.get("Compound").asString)
    }

    @Test
    fun deletedMarkerRemovesKeys() {
        store.applyUpdate(
            "PitLaneTimeCollection",
            json("""{"PitTimes":{"44":{"RacingNumber":"44","Duration":"22.9","Lap":"12"},"16":{"RacingNumber":"16","Duration":"23.4","Lap":"13"}}}""")
        )
        store.applyUpdate("PitLaneTimeCollection", json("""{"PitTimes":{"_deleted":["44"]}}"""))

        val pitTimes = store.obj("PitLaneTimeCollection")!!.getAsJsonObject("PitTimes")
        assertFalse(pitTimes.has("44"))
        assertTrue(pitTimes.has("16"))
        assertFalse(pitTimes.has("_deleted"))
    }

    @Test
    fun arrayValueReplacesArray() {
        store.applyUpdate("TimingData", json("""{"Lines":{"11":{"BestLapTimes":[{"Value":"1:26.000","Lap":3}]}}}"""))

        val best = timingLine("11").getAsJsonArray("BestLapTimes")
        assertEquals(1, best.size())
        assertEquals("1:26.000", best[0].asJsonObject.get("Value").asString)
    }

    @Test
    fun primitivesReplaceAndKeyFrameMarkerIsIgnored() {
        store.applyUpdate("TrackStatus", json("""{"Status":"4","Message":"SCDeployed","_kf":true}"""))

        val track = store.obj("TrackStatus")!!
        assertEquals("4", track.get("Status").asString)
        assertEquals("SCDeployed", track.get("Message").asString)
    }

    @Test
    fun updateForUnknownTopicCreatesIt() {
        store.applyUpdate("LapCount", json("""{"CurrentLap":1,"TotalLaps":58}"""))
        store.applyUpdate("LapCount", json("""{"CurrentLap":2}"""))

        val lapCount = store.obj("LapCount")!!
        assertEquals(2, lapCount.get("CurrentLap").asInt)
        assertEquals(58, lapCount.get("TotalLaps").asInt)
    }

    @Test
    fun updatesDoNotAliasTheUpdateObject() {
        val update = json("""{"Lines":{"6":{"LastLapTime":{"Value":"1:23.500"}}}}""")
        store.applyUpdate("TimingData", update)
        update.asJsonObject.getAsJsonObject("Lines").getAsJsonObject("6")
            .getAsJsonObject("LastLapTime").addProperty("Value", "changed")

        assertEquals("1:23.500", timingLine("6").getAsJsonObject("LastLapTime").get("Value").asString)
    }

    @Test
    fun snapshotIsCopiedIntoTheStore() {
        val snapshot = LiveFixtures.qualifyingSnapshot()
        val fresh = LiveTopicStore().apply { applySnapshot(snapshot) }
        fresh.applyUpdate("TrackStatus", json("""{"Status":"5"}"""))

        assertEquals("1", snapshot.getAsJsonObject("TrackStatus").get("Status").asString)
    }
}

/** Fixture access shared by the live timing tests. */
internal object LiveFixtures {
    /** Subscribe result captured after the 2026 Abu Dhabi qualifying, trimmed to four drivers. */
    fun qualifyingSnapshot(): JsonObject {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("live/qualifying_snapshot.json")) {
            "Missing test resource live/qualifying_snapshot.json"
        }
        return stream.reader().use { JsonParser.parseReader(it).asJsonObject }
    }
}
