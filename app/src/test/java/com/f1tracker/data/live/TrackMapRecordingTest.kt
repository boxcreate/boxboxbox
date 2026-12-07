package com.f1tracker.data.live

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Replays a recorded live timing session through [LiveTimingMapper] and [TrackMapEstimator] and
 * checks the estimated running order against the official timing order.
 *
 * The recording is large and lives outside the repository, so the test runs only when the
 * environment variable TRACK_MAP_RECORDING holds the path of a live_timing.jsonl file written by
 * the live-capture recorder, for example the 2026 Abu Dhabi Grand Prix.
 */
class TrackMapRecordingTest {

    private class Stats {
        var pairs = 0
        var ordered = 0
        var gapSamples = 0
        var gapError = 0.0
        val misses = ArrayList<String>()
    }

    @Test
    fun estimatedOrderMatchesTimingOrder() {
        val path = System.getenv("TRACK_MAP_RECORDING")
        assumeTrue("TRACK_MAP_RECORDING is not set", !path.isNullOrBlank() && File(path).isFile)

        val store = LiveTopicStore()
        val calibration = TrackCalibrations.find(70)!!
        val withPrior = TrackMapEstimator(prior = calibration.segmentTimePrior)
        val learning = TrackMapEstimator()
        val priorStats = Stats()
        val learnedStats = Stats()
        var snapshotSeen = false
        var lastMapMs = 0L
        var lastCheckMs = 0L
        var pending = false
        var lastState: LiveTimingState? = null

        File(path!!).bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val record = runCatching { JsonParser.parseString(line).asJsonObject }.getOrNull() ?: return@forEach
                val message = record.get("msg")?.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                when (message.get("type")?.asInt) {
                    3 -> {
                        val result = message.get("result")?.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                        store.applySnapshot(result)
                        snapshotSeen = true
                        pending = true
                    }
                    1 -> {
                        if (!snapshotSeen || message.get("target")?.asString != "feed") return@forEach
                        val arguments = message.getAsJsonArray("arguments") ?: return@forEach
                        if (arguments.size() < 3) return@forEach
                        val topic = arguments[0].asString
                        store.applyUpdate(topic, arguments[1])
                        pending = true
                        val feedMs = LiveTimingMapper.parseFeedInstant(arguments[2].asString)?.toEpochMilli() ?: return@forEach
                        // The app publishes at most every 250 ms; replay at the same rate.
                        if (pending && feedMs - lastMapMs >= PUBLISH_MS) {
                            val state = LiveTimingMapper.map(store, 0L, feedMs)
                            val layout = layoutOf(state)
                            val inputs = state.drivers.map(TrackCarInput::from)
                            val best = state.drivers.mapNotNull { parseLapSeconds(it.bestLap?.value) }.minOrNull()
                            withPrior.update(feedMs, layout, inputs, best)
                            learning.update(feedMs, layout, inputs, best)
                            lastMapMs = feedMs
                            pending = false
                            lastState = state
                            val lap = state.lapCount?.current ?: 0
                            if (feedMs - lastCheckMs >= CHECK_MS && lap >= FIRST_CHECKED_LAP && state.trackStatus == TrackStatus.GREEN) {
                                lastCheckMs = feedMs
                                check(state, withPrior.snapshot(), feedMs, priorStats)
                                if (lap >= FIRST_LEARNED_LAP) check(state, learning.snapshot(), feedMs, learnedStats)
                            }
                        }
                    }
                }
            }
        }

        val final = withPrior.snapshot()
        val learned = learning.snapshot()
        println("Replayed to lap ${lastState?.lapCount?.current}; learned laps ${learned.learnedLaps}")
        report("Bundled prior", priorStats)
        report("Learned only", learnedStats)
        println("Learned fractions: " + learned.fractions.joinToString { "%.4f".format(it) })

        assertTrue(priorStats.pairs > 200)
        assertTrue("order ${priorStats.ordered}/${priorStats.pairs}", priorStats.ordered >= priorStats.pairs * 0.95)
        assertTrue("order ${learnedStats.ordered}/${learnedStats.pairs}", learnedStats.ordered >= learnedStats.pairs * 0.95)
        assertTrue(priorStats.gapError / priorStats.gapSamples < 1.0)
        // Fractions learned live agree with the bundled offline calibration.
        learned.fractions.zip(calibration.segmentTimePrior!!).forEach { (a, b) -> assertEquals(b, a, 0.01) }
        assertTrue(final.calibrated)
    }

    /** Compares each pair of cars adjacent in the timing order on track. */
    private fun check(state: LiveTimingState, snapshot: TrackMapSnapshot, nowMs: Long, stats: Stats) {
        val ranked = state.drivers.filter { it.position != null }.sortedBy { it.position }
        ranked.zipWithNext().forEach { (ahead, behind) ->
            val a = progress(ahead, snapshot, nowMs) ?: return@forEach
            val b = progress(behind, snapshot, nowMs) ?: return@forEach
            stats.pairs++
            if (a > b) stats.ordered++ else if (stats.misses.size < 12) {
                stats.misses += "P${ahead.position} ${ahead.code} %.3f vs ${behind.code} %.3f (interval ${behind.interval})".format(a, b)
            }
            val interval = behind.interval?.trim()?.removePrefix("+")?.toDoubleOrNull() ?: return@forEach
            val lap = snapshot.cars[behind.racingNumber]?.lapSeconds ?: return@forEach
            stats.gapSamples++
            stats.gapError += abs((a - b) * lap - interval)
        }
    }

    /** Laps completed plus the estimated share of the current lap, for cars on track. */
    private fun progress(driver: LiveTimingDriver, snapshot: TrackMapSnapshot, nowMs: Long): Double? {
        val car = snapshot.cars[driver.racingNumber] ?: return null
        if (car.placement != TrackPlacement.TRACK) return null
        val fraction = snapshot.timeFraction(car, nowMs) ?: return null
        val laps = driver.numberOfLaps ?: return null
        return laps + fraction
    }

    private fun report(label: String, stats: Stats) {
        println(
            "$label: ${stats.ordered}/${stats.pairs} adjacent pairs in timing order " +
                "(%.1f%%), mean interval error %.2f s over ${stats.gapSamples} pairs".format(
                    100.0 * stats.ordered / stats.pairs.coerceAtLeast(1),
                    stats.gapError / stats.gapSamples.coerceAtLeast(1),
                ),
        )
        stats.misses.forEach { println("  $it") }
    }

    private fun layoutOf(state: LiveTimingState): List<Int> =
        state.drivers.firstOrNull { driver -> driver.sectors.any { it.segments.isNotEmpty() } }
            ?.sectors?.map { it.segments.size }
            .orEmpty()

    private companion object {
        const val PUBLISH_MS = 250L
        const val CHECK_MS = 10_000L
        const val FIRST_CHECKED_LAP = 3
        const val FIRST_LEARNED_LAP = 6
    }
}
