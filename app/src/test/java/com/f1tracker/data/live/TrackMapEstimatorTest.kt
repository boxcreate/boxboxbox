package com.f1tracker.data.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TrackMapEstimatorTest {

    private val layout = listOf(2, 3, 3)

    /** True end of each mini sector as a lap-time fraction, deliberately uneven. */
    private val truth = listOf(0.05, 0.20, 0.30, 0.45, 0.60, 0.70, 0.85, 1.0)

    private fun input(number: String, segment: Int, placement: TrackPlacement = TrackPlacement.TRACK, lastLap: Double? = 90.0) =
        TrackCarInput(number, segment, placement, lastLap)

    /**
     * Drives car [number] round [laps] laps of [lapSeconds] from [startMs], reporting each mini
     * sector at its true time; [placementOnLap] lets a test put the car in the pit lane on a lap.
     * Returns the time at which the last lap ends.
     */
    private fun TrackMapEstimator.drive(
        number: String,
        startMs: Long,
        lapSeconds: Double,
        laps: Int,
        best: Double = 90.0,
        placementOnLap: (Int) -> TrackPlacement = { TrackPlacement.TRACK },
    ): Long {
        update(startMs, layout, listOf(input(number, truth.lastIndex)), best)
        var end = startMs
        for (lap in 0 until laps) {
            val lapStart = startMs + (lap * lapSeconds * 1000).toLong()
            truth.forEachIndexed { k, fraction ->
                val at = lapStart + (fraction * lapSeconds * 1000).toLong()
                update(at, layout, listOf(input(number, k, placementOnLap(lap), lapSeconds)), best)
                end = at
            }
        }
        return end
    }

    @Test
    fun learnsMiniSectorFractionsFromCleanLaps() {
        val estimator = TrackMapEstimator()
        assertFalse(estimator.snapshot().calibrated)
        // The line is seen once before the first full lap.
        estimator.update(0, layout, listOf(input("1", 3)), 90.0)
        estimator.drive("1", startMs = 1_000, lapSeconds = 90.0, laps = 4)

        val snapshot = estimator.snapshot()
        assertTrue(snapshot.calibrated)
        assertTrue(snapshot.learnedLaps >= 3)
        truth.zip(snapshot.fractions).forEach { (expected, actual) -> assertEquals(expected, actual, 0.002) }
        assertEquals(listOf(0.20, 0.60), snapshot.sectorEndFractions.map { (it * 100).let(Math::round) / 100.0 })
    }

    @Test
    fun ignoresSlowLapsAndPitLaps() {
        val estimator = TrackMapEstimator()
        // Slow laps (more than 105% of the 90 s best) are not learned.
        estimator.drive("1", startMs = 0, lapSeconds = 100.0, laps = 4)
        assertEquals(0, estimator.snapshot().learnedLaps)
        // Laps with the car in the pit lane are not learned either.
        estimator.drive("2", startMs = 0, lapSeconds = 90.0, laps = 4, placementOnLap = { TrackPlacement.PIT_LANE })
        assertEquals(0, estimator.snapshot().learnedLaps)
        assertFalse(estimator.snapshot().calibrated)
    }

    @Test
    fun usesPriorOnlyWhenItMatchesTheLayout() {
        val matching = TrackMapEstimator(prior = truth)
        matching.update(0, layout, listOf(input("1", 0)), null)
        assertTrue(matching.snapshot().calibrated)
        assertEquals(truth, matching.snapshot().fractions)

        val other = TrackMapEstimator(prior = listOf(0.5, 1.0))
        other.update(0, layout, listOf(input("1", 0)), null)
        assertFalse(other.snapshot().calibrated)
        assertEquals(1.0 / 8, other.snapshot().fractions.first(), 1e-9)
    }

    @Test
    fun interpolatesFromTheLastMiniSectorAndCapsBeforeTheNext() {
        val estimator = TrackMapEstimator(prior = truth)
        estimator.update(0, layout, listOf(input("1", 1)), 90.0)
        estimator.update(10_000, layout, listOf(input("1", 2)), 90.0)
        val snapshot = estimator.snapshot()
        val car = snapshot.cars.getValue("1")
        assertEquals(10_000, car.changedAtMs)

        // At the moment of the change the car sits at the end of mini sector 2.
        assertEquals(0.30, snapshot.timeFraction(car, 10_000)!!, 1e-9)
        // Lap time 90 s: 4.5 s later it has covered 0.05 of the lap.
        assertEquals(0.35, snapshot.timeFraction(car, 14_500)!!, 1e-6)
        // It never passes the next mini sector (0.45) without the feed confirming it.
        val capped = snapshot.timeFraction(car, 60_000)!!
        assertEquals(0.30 + 0.15 * TrackMapSnapshot.CAP, capped, 1e-6)
        assertTrue(capped < 0.45)
        // Approaching the cap it slows down but keeps moving, so earlier entrants stay ahead.
        val late = snapshot.timeFraction(car, 23_000)!!
        val later = snapshot.timeFraction(car, 25_000)!!
        assertTrue(late > 0.30 + 0.15 * TrackMapSnapshot.KNEE)
        assertTrue(later > late && later - late < 2.0 / 90)
    }

    @Test
    fun movesOnFromTheLineIntoTheNextLap() {
        val estimator = TrackMapEstimator(prior = truth)
        estimator.update(0, layout, listOf(input("1", 6)), 90.0)
        estimator.update(13_500, layout, listOf(input("1", 7)), 90.0)
        val snapshot = estimator.snapshot()
        // On the line the fraction restarts from zero and is capped before mini sector 0 (0.05).
        assertEquals(0.0, snapshot.timeFraction("1", 13_500)!!, 1e-9)
        assertEquals(0.02, snapshot.timeFraction("1", 15_300)!!, 1e-6)
        assertEquals(0.05 * TrackMapSnapshot.CAP, snapshot.timeFraction("1", 40_000)!!, 1e-6)
    }

    @Test
    fun adaptsPaceToSlowRunning() {
        val estimator = TrackMapEstimator(prior = truth)
        // Safety car pace: 135 s laps against a 90 s best.
        estimator.update(0, layout, listOf(input("1", 0)), 90.0)
        var t = 0L
        for (k in 1..5) {
            t = ((truth[k] - truth[0]) * 135_000).toLong()
            estimator.update(t, layout, listOf(input("1", k)), 90.0)
        }
        val lap = estimator.snapshot().cars.getValue("1").lapSeconds
        assertEquals(135.0, lap, 3.0)
    }

    @Test
    fun keepsStoppedCarsAtTheirLastPointAndPitCarsOffTheCircuit() {
        val estimator = TrackMapEstimator(prior = truth)
        estimator.update(0, layout, listOf(input("1", 2), input("2", 4)), 90.0)
        estimator.update(1_000, layout, listOf(input("1", 3), input("2", 4, TrackPlacement.PIT_LANE)), 90.0)
        estimator.update(5_500, layout, listOf(input("1", 3, TrackPlacement.OUT), input("2", 4, TrackPlacement.OUT)), 90.0)
        val snapshot = estimator.snapshot()
        val stopped = snapshot.cars.getValue("1")
        assertEquals(TrackPlacement.OUT, stopped.placement)
        assertEquals(0.45 + 4.5 / 90.0, snapshot.timeFraction(stopped, 99_000)!!, 1e-6)
        // Retired from the pit lane: no point on the circuit.
        assertNull(snapshot.timeFraction("2", 99_000))
    }

    @Test
    fun placesNothingBeforeTheFirstMiniSector() {
        val estimator = TrackMapEstimator()
        estimator.update(0, layout, listOf(input("1", -1)), null)
        val snapshot = estimator.snapshot()
        assertEquals(0, snapshot.placedCount)
        assertNull(snapshot.timeFraction("1", 1_000))
    }

    @Test
    fun resetsWhenTheMiniSectorLayoutChanges() {
        val estimator = TrackMapEstimator()
        estimator.update(0, layout, listOf(input("1", 3)), 90.0)
        estimator.update(1_000, listOf(4, 4), listOf(input("1", 1)), 90.0)
        val snapshot = estimator.snapshot()
        assertEquals(listOf(4, 4), snapshot.sectorSizes)
        assertEquals(8, snapshot.segmentCount)
        assertEquals(1_000, snapshot.cars.getValue("1").changedAtMs)
    }

    @Test
    fun mapsTimeToDistanceBetweenSectorAnchors() {
        val map = TrackDistanceMap.of(listOf(0.2, 0.6), listOf(0.25, 0.7))
        assertEquals(0.0, map.distance(0.0), 1e-9)
        assertEquals(0.125, map.distance(0.1), 1e-9)
        assertEquals(0.25, map.distance(0.2), 1e-9)
        assertEquals(0.475, map.distance(0.4), 1e-9)
        assertEquals(0.85, map.distance(0.8), 1e-9)
        // Invalid anchors fall back to time as distance.
        assertEquals(0.4, TrackDistanceMap.of(listOf(0.6, 0.2), listOf(0.25, 0.7)).distance(0.4), 1e-9)
        assertEquals(0.4, TrackDistanceMap.of(listOf(0.2, 0.6), null).distance(0.4), 1e-9)
    }

    @Test
    fun parsesLapTimes() {
        assertEquals(89.673, parseLapSeconds("1:29.673")!!, 1e-9)
        assertEquals(59.5, parseLapSeconds("59.5")!!, 1e-9)
        assertNull(parseLapSeconds(""))
        assertNull(parseLapSeconds("1:xx"))
    }

    @Test
    fun buildsAnEvenOutlineFromTheTimingLine() {
        // A 400 m by 100 m rectangle, clockwise on screen from the top-left corner.
        val square = listOf(
            doubleArrayOf(0.0, 0.0), doubleArrayOf(400.0, 0.0), doubleArrayOf(400.0, 100.0), doubleArrayOf(0.0, 100.0),
        )
        val outline = TrackOutline.fromPoints(square, count = 100, startOffset = -50.0)
        assertNotNull(outline)
        outline!!
        assertEquals(4f, outline.aspectRatio, 1e-4f)
        // 1000 m lap; the line is 50 m before the first point, half way up the left edge.
        val start = outline.pointAt(0.0)
        assertEquals(0f, start.x, 1e-4f)
        assertEquals(0.5f, start.y, 1e-4f)
        // 50 m on, the first point (top-left corner) is reached, then the top edge.
        assertEquals(0f, outline.pointAt(0.05).x, 1e-3f)
        assertEquals(0f, outline.pointAt(0.05).y, 1e-3f)
        assertEquals(0.125f, outline.pointAt(0.1).x, 1e-3f)
        assertTrue(abs(outline.pointAt(0.999).y - start.y) < 0.05f)
    }

    @Test
    fun findsCalibrationByKeyOrName() {
        assertEquals(70, TrackCalibrations.find(70)?.circuitKey)
        assertEquals(70, TrackCalibrations.find(null, "Yas Marina Circuit")?.circuitKey)
        assertNull(TrackCalibrations.find(10, "Melbourne"))
        val prior = TrackCalibrations.find(70)!!.segmentTimePrior!!
        assertEquals(24, prior.size)
        assertTrue(prior.zipWithNext().all { (a, b) -> b > a })
    }
}
