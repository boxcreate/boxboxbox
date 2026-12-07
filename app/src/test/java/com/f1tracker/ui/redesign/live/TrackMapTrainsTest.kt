package com.f1tracker.ui.redesign.live

import androidx.compose.ui.graphics.Color
import com.f1tracker.data.live.TrackCarState
import com.f1tracker.data.live.TrackMapSnapshot
import com.f1tracker.data.live.TrackPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMapTrainsTest {

    /** Ten even mini sectors; every car sits exactly at the end of its mini sector at time 0. */
    private val fractions = (1..10).map { it / 10.0 }

    private fun car(number: String, position: Int, placement: TrackPlacement = TrackPlacement.TRACK) = TrackMapCar(
        racingNumber = number,
        code = "C$number",
        color = Color.Red,
        position = position,
        placement = placement,
        pitExit = false,
        gap = null,
        tyre = null,
        tyreAge = null,
    )

    private fun snapshot(
        vararg segments: Pair<String, Int>,
        placements: Map<String, TrackPlacement> = emptyMap(),
        changedAt: Map<String, Long> = emptyMap(),
    ) = TrackMapSnapshot(
        sectorSizes = listOf(3, 3, 4),
        fractions = fractions,
        cars = segments.associate { (number, segment) ->
            number to TrackCarState(number, segment, changedAt[number] ?: 0L, 100.0, placements[number] ?: TrackPlacement.TRACK, null)
        },
        learnedLaps = 5,
        calibrated = true,
        referenceLapSeconds = 100.0,
    )

    @Test
    fun groupsCarsWithinOneSecondOnTheRoad() {
        // Lap of 100 s, so a tenth of a lap is 10 s: cars in the same mini sector are 0 s apart.
        val cars = listOf(car("1", 1), car("2", 2), car("3", 3), car("4", 4))
        val trains = trainsOf(snapshot("1" to 5, "2" to 5, "3" to 3, "4" to 3), cars, nowMs = 0, raceLike = true)
        assertEquals(2, trains.size)
        assertEquals(listOf("1", "2"), trains[0].cars.map { it.racingNumber })
        assertEquals("Battle for P1", trains[0].label)
        assertEquals(listOf("0.0"), trains[0].gaps)
        assertEquals("Battle for P3", trains[1].label)
    }

    @Test
    fun usesOfficialIntervalsBetweenAdjacentPositionsAndSplitsOnThem() {
        val cars = listOf(car("1", 1), car("2", 2), car("3", 3))
        val trains = trainsOf(
            snapshot("1" to 5, "2" to 5, "3" to 4),
            cars,
            nowMs = 0,
            raceLike = true,
            intervals = mapOf("2" to 0.4, "3" to 1.6),
        )
        assertEquals(1, trains.size)
        assertEquals(listOf("1", "2"), trains.single().cars.map { it.racingNumber })
        assertEquals(listOf("0.4"), trains.single().gaps)
    }

    @Test
    fun joinsTrainsAcrossTheTimingLineAndLabelsLapping() {
        // Car 1 has just crossed the line; car 9, a lap down, is under a second behind it.
        val cars = listOf(car("1", 1), car("9", 9), car("5", 5))
        val trains = trainsOf(
            snapshot("1" to 9, "9" to 8, "5" to 4, changedAt = mapOf("1" to 9_900L)),
            cars,
            nowMs = 10_000,
            raceLike = true,
            laps = mapOf("1" to 20, "9" to 18, "5" to 19),
        )
        val lapping = trains.single()
        assertEquals(listOf("1", "9"), lapping.cars.map { it.racingNumber })
        assertEquals("Lapping", lapping.label)
        assertEquals(listOf("0.9"), lapping.gaps)
    }

    @Test
    fun leavesOutCarsInThePitLane() {
        val cars = listOf(car("1", 1), car("2", 2, TrackPlacement.PIT_LANE))
        val trains = trainsOf(
            snapshot("1" to 5, "2" to 5, placements = mapOf("2" to TrackPlacement.PIT_LANE)),
            cars,
            nowMs = 0,
            raceLike = false,
        )
        assertTrue(trains.isEmpty())
    }
}
