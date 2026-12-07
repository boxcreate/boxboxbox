package com.f1tracker.data.live

import kotlin.math.max
import kotlin.math.min

/*
 * Track map positions without GPS.
 *
 * The anonymous timing feed carries no car positions (Position.z and CarData.z are never
 * delivered), so each car is placed from its mini sectors: the index of the last completed mini
 * sector, the time that index changed, and the car's recent pace. The lap-time fraction at which
 * each mini sector ends is learned from clean laps of the session; a car is drawn at that fraction
 * plus the time elapsed since, divided by its lap time, and is never moved past the next mini
 * sector before the feed confirms it. Lap-time fractions are converted to lap-distance fractions
 * with [TrackDistanceMap]. Accuracy is about one mini sector (roughly 200 m).
 */

/** Where the track map shows a car. */
enum class TrackPlacement {
    /** Running on track; placed from its mini sectors. */
    TRACK,

    /** In the pit lane (InPit or PitOut). */
    PIT_LANE,

    /** Retired or stopped; shown greyed at its last estimated point when that point is known. */
    OUT
}

/** Timing inputs of one car for [TrackMapEstimator]. */
data class TrackCarInput(
    val racingNumber: String,
    /** Index of the last completed mini sector across all sectors of the current lap, or -1. */
    val lastSegment: Int,
    val placement: TrackPlacement,
    /** Duration of the car's last lap in seconds, when known. */
    val lastLapSeconds: Double?,
) {
    companion object {
        /** Reads the inputs of [driver] from its timing line. */
        fun from(driver: LiveTimingDriver): TrackCarInput {
            var index = -1
            var k = 0
            driver.sectors.forEach { sector ->
                sector.segments.forEach { status ->
                    if (status != SegmentStatus.NONE) index = k
                    k++
                }
            }
            val placement = when {
                driver.retired || driver.stopped -> TrackPlacement.OUT
                driver.inPit || driver.pitOut -> TrackPlacement.PIT_LANE
                else -> TrackPlacement.TRACK
            }
            return TrackCarInput(driver.racingNumber, index, placement, parseLapSeconds(driver.lastLap?.value))
        }
    }
}

/** Estimated state of one car, as published in a [TrackMapSnapshot]. */
data class TrackCarState(
    val racingNumber: String,
    /** Last completed mini sector, or -1 before the car has completed one. */
    val segment: Int,
    /** Time at which [segment] was first seen, in the clock passed to [TrackMapEstimator.update]. */
    val changedAtMs: Long,
    /** Lap time in seconds used to move the car on between mini sectors. */
    val lapSeconds: Double,
    val placement: TrackPlacement,
    /** Lap-time fraction at which a retired or stopped car came to rest, when known. */
    val restFraction: Double?,
)

/**
 * Immutable output of [TrackMapEstimator]: the learned mini-sector fractions and every car's
 * anchor. Positions at any later moment are computed with [timeFraction] without new feed data.
 */
data class TrackMapSnapshot(
    /** Mini sectors per timing sector, for example [5, 9, 10]. */
    val sectorSizes: List<Int>,
    /** Lap-time fraction at the end of each mini sector; the last value is 1.0 (the timing line). */
    val fractions: List<Double>,
    val cars: Map<String, TrackCarState>,
    /** Clean laps that contributed to [fractions]. */
    val learnedLaps: Int,
    /** True when [fractions] come from learned laps or a bundled calibration, not an even split. */
    val calibrated: Boolean,
    /** Reference lap time in seconds (session best, or the fastest clean lap seen). */
    val referenceLapSeconds: Double?,
) {
    val segmentCount: Int get() = fractions.size

    /** Lap-time fractions of the boundaries between timing sectors (two values for three sectors). */
    val sectorEndFractions: List<Double>
        get() {
            if (fractions.isEmpty()) return emptyList()
            var end = 0
            return sectorSizes.dropLast(1).map { size ->
                end += size
                fractions[(end - 1).coerceIn(0, fractions.lastIndex)]
            }
        }

    /** Number of cars that have completed at least one mini sector. */
    val placedCount: Int get() = cars.values.count { it.segment >= 0 }

    /**
     * Lap-time fraction (0 inclusive to 1 exclusive) of [car] at [nowMs]: the end of its last mini
     * sector plus the elapsed time divided by its lap time, capped just before the next mini
     * sector. Past [KNEE] of the mini sector the car eases towards [CAP] instead of stopping
     * abruptly, so cars waiting in the same mini sector keep the order in which they entered it. Null when the car has not completed a mini sector, or for a retired car whose
     * resting point is unknown.
     */
    fun timeFraction(car: TrackCarState, nowMs: Long): Double? {
        val n = fractions.size
        if (n == 0) return null
        if (car.placement == TrackPlacement.OUT) return car.restFraction
        val segment = car.segment
        if (segment < 0 || segment >= n) return null
        val atLine = segment == n - 1
        val base = if (atLine) 0.0 else fractions[segment]
        val next = if (atLine) fractions[0] else fractions[segment + 1]
        val elapsedSeconds = max(0L, nowMs - car.changedAtMs) / 1000.0
        val advance = if (car.lapSeconds > 0) elapsedSeconds / car.lapSeconds else 0.0
        val span = next - base
        val moved = if (span > 0) base + span * easedShare(advance / span) else base
        return wrapFraction(moved)
    }

    /** [timeFraction] by racing number. */
    fun timeFraction(racingNumber: String, nowMs: Long): Double? = cars[racingNumber]?.let { timeFraction(it, nowMs) }

    companion object {
        /** Share of a mini sector a car may cover before the feed confirms it has completed it. */
        const val CAP = 0.97

        /** Share of a mini sector after which the car eases towards [CAP]. */
        const val KNEE = 0.8

        /**
         * Maps the expected share [share] of a mini sector (unbounded) to the drawn share: linear
         * up to [KNEE], then an exponential approach to [CAP] with a continuous slope.
         */
        fun easedShare(share: Double): Double {
            if (share <= KNEE) return max(0.0, share)
            val room = CAP - KNEE
            return KNEE + room * (1 - kotlin.math.exp(-(share - KNEE) / room))
        }

        val EMPTY = TrackMapSnapshot(emptyList(), emptyList(), emptyMap(), 0, false, null)
    }
}

/**
 * Learns mini-sector positions from clean laps and keeps each car's anchor. Not thread safe: call
 * [update] and [snapshot] from one coroutine. Times are milliseconds of any monotonic clock shared
 * with the later [TrackMapSnapshot.timeFraction] calls (device time live, feed time in replays).
 *
 * [prior] gives the lap-time fraction at the end of each mini sector before laps are learned; it
 * is used only when its size matches the feed's mini-sector count.
 */
class TrackMapEstimator(private val prior: List<Double>? = null) {

    private var sectorSizes: List<Int> = emptyList()
    private var base = DoubleArray(0)
    private var fractions = DoubleArray(0)
    private var samples: Array<ArrayDeque<Double>> = emptyArray()
    private val cars = LinkedHashMap<String, CarTrack>()
    private var sessionBestSeconds: Double? = null
    private var fastestCleanSpan: Double? = null
    private var learnedLaps = 0
    private var priorUsed = false

    private class CarTrack(
        var segment: Int,
        var changedAtMs: Long,
        /** True once [changedAtMs] is an observed change rather than the first sighting. */
        var exact: Boolean,
        var placement: TrackPlacement,
        /** True while the car has been on track since [segment] was reached. */
        var onTrackSinceChange: Boolean,
        var paceSeconds: Double? = null,
        var lastLapSeconds: Double? = null,
        var lapStartMs: Long? = null,
        var lapMarks: LongArray = LongArray(0),
        var dirty: Boolean = true,
        var restFraction: Double? = null,
    )

    /**
     * Applies one timing update observed at [nowMs]. [layout] is the number of mini sectors per
     * timing sector; [sessionBestLapSeconds] is the fastest lap of the session, when known.
     */
    fun update(nowMs: Long, layout: List<Int>, inputs: List<TrackCarInput>, sessionBestLapSeconds: Double?) {
        if (layout.isEmpty() || layout.any { it <= 0 }) return
        if (layout != sectorSizes) reset(layout)
        sessionBestSeconds = sessionBestLapSeconds?.takeIf { it > MIN_LAP_SECONDS }
        val n = fractions.size
        inputs.forEach { input ->
            val index = input.lastSegment.coerceIn(-1, n - 1)
            val car = cars[input.racingNumber]
            if (car == null) {
                cars[input.racingNumber] = CarTrack(
                    segment = index,
                    changedAtMs = nowMs,
                    exact = false,
                    placement = input.placement,
                    onTrackSinceChange = input.placement == TrackPlacement.TRACK,
                    lastLapSeconds = input.lastLapSeconds,
                    lapMarks = LongArray(n) { -1L },
                    restFraction = if (input.placement == TrackPlacement.OUT && index >= 0) endOf(index) else null,
                )
                return@forEach
            }
            car.lastLapSeconds = input.lastLapSeconds ?: car.lastLapSeconds
            if (input.placement != TrackPlacement.TRACK) {
                car.dirty = true
                car.onTrackSinceChange = false
            }
            if (input.placement == TrackPlacement.OUT && car.placement != TrackPlacement.OUT) {
                // A car that stops on track rests where it was last estimated; one that retires in
                // the pit lane is not drawn on the circuit.
                car.restFraction = if (car.placement == TrackPlacement.TRACK) currentFraction(car, nowMs) else null
            } else if (input.placement != TrackPlacement.OUT) {
                car.restFraction = null
            }
            if (index != car.segment) onSegment(car, index, nowMs, input.placement)
            car.placement = input.placement
        }
    }

    /** Current immutable view of the calibration and cars. */
    fun snapshot(): TrackMapSnapshot {
        val reference = referenceLap()
        val states = LinkedHashMap<String, TrackCarState>(cars.size)
        cars.forEach { (number, car) ->
            states[number] = TrackCarState(
                racingNumber = number,
                segment = car.segment,
                changedAtMs = car.changedAtMs,
                lapSeconds = lapSecondsOf(car, reference),
                placement = car.placement,
                restFraction = car.restFraction,
            )
        }
        val learnedEverywhere = samples.isNotEmpty() && samples.all { it.size >= MIN_SAMPLES }
        return TrackMapSnapshot(
            sectorSizes = sectorSizes,
            fractions = fractions.toList(),
            cars = states,
            learnedLaps = learnedLaps,
            calibrated = learnedEverywhere || priorUsed,
            referenceLapSeconds = reference,
        )
    }

    private fun reset(layout: List<Int>) {
        sectorSizes = layout.toList()
        val n = layout.sum()
        val usable = prior?.takeIf { it.size == n && isIncreasing(it) && it.last() in 0.99..1.01 }
        priorUsed = usable != null
        base = DoubleArray(n) { k -> usable?.get(k) ?: ((k + 1).toDouble() / n) }
        base[n - 1] = 1.0
        fractions = base.copyOf()
        samples = Array(n - 1) { ArrayDeque() }
        cars.clear()
        fastestCleanSpan = null
        learnedLaps = 0
    }

    private fun onSegment(car: CarTrack, index: Int, nowMs: Long, placement: TrackPlacement) {
        val n = fractions.size
        val old = car.segment
        val onTrack = placement == TrackPlacement.TRACK
        if (old >= 0 && index >= 0 && car.exact && car.onTrackSinceChange && onTrack) {
            updatePace(car, old, index, nowMs)
        }
        if (car.lapMarks.size != n) car.lapMarks = LongArray(n) { -1L }
        when {
            index == n - 1 -> {
                // The car has crossed the timing line: close the lap and start the next one.
                val start = car.lapStartMs
                if (start != null && !car.dirty && onTrack) learnLap(car.lapMarks, start, nowMs)
                car.lapStartMs = nowMs
                car.lapMarks.fill(-1L)
                car.dirty = !onTrack
            }
            index >= 0 -> {
                if (old in 0 until n - 1 && index < old) {
                    // The lap wrapped without the line being seen; its start is unknown.
                    car.lapStartMs = null
                    car.dirty = true
                    car.lapMarks.fill(-1L)
                }
                if (car.lapMarks[index] < 0) car.lapMarks[index] = nowMs
            }
            else -> {
                car.lapStartMs = null
                car.dirty = true
                car.lapMarks.fill(-1L)
            }
        }
        car.segment = index
        car.changedAtMs = nowMs
        car.exact = true
        car.onTrackSinceChange = onTrack
    }

    /** Blends the lap time implied by the mini sectors just covered into the car's pace. */
    private fun updatePace(car: CarTrack, from: Int, to: Int, nowMs: Long) {
        val covered = wrapFraction(endOf(to) - endOf(from)).let { if (it <= 0.0) 1.0 else it }
        val seconds = (nowMs - car.changedAtMs) / 1000.0
        if (covered < MIN_PACE_SPAN || seconds <= 0.0) return
        val implied = seconds / covered
        val reference = referenceLap()
        val bounded = reference?.let { implied.coerceIn(it * MIN_PACE_RATIO, it * MAX_PACE_RATIO) } ?: implied
        car.paceSeconds = car.paceSeconds?.let { it * (1 - PACE_BLEND) + bounded * PACE_BLEND } ?: bounded
    }

    private fun learnLap(marks: LongArray, startMs: Long, endMs: Long) {
        val span = (endMs - startMs) / 1000.0
        if (span < MIN_LAP_SECONDS) return
        val best = sessionBestSeconds
        if (best == null || span >= best * MIN_CLEAN_RATIO) {
            fastestCleanSpan = fastestCleanSpan?.let { min(it, span) } ?: span
        }
        val reference = best ?: fastestCleanSpan ?: return
        if (span > reference * CLEAN_LAP_RATIO || span < reference * MIN_CLEAN_RATIO) return
        for (k in 0 until marks.size - 1) {
            val at = marks[k]
            if (at < startMs) continue
            val fraction = (at - startMs) / 1000.0 / span
            if (fraction <= 0.0 || fraction >= 1.0) continue
            val bucket = samples[k]
            bucket.addLast(fraction)
            if (bucket.size > MAX_SAMPLES) bucket.removeFirst()
        }
        learnedLaps++
        recompute()
    }

    private fun recompute() {
        val n = fractions.size
        val next = DoubleArray(n)
        for (k in 0 until n - 1) {
            val bucket = samples[k]
            next[k] = if (bucket.size >= MIN_SAMPLES) median(bucket) else base[k]
        }
        next[n - 1] = 1.0
        // Keep the fractions strictly increasing and below the line.
        for (k in 0 until n - 1) {
            val floor = if (k == 0) MIN_GAP else next[k - 1] + MIN_GAP
            val ceiling = 1.0 - MIN_GAP * (n - 1 - k)
            next[k] = next[k].coerceIn(floor, max(floor, ceiling))
        }
        fractions = next
    }

    private fun currentFraction(car: CarTrack, nowMs: Long): Double? {
        if (car.segment < 0) return null
        val state = TrackCarState("", car.segment, car.changedAtMs, lapSecondsOf(car, referenceLap()), TrackPlacement.TRACK, null)
        return TrackMapSnapshot(sectorSizes, fractions.toList(), emptyMap(), 0, false, null).timeFraction(state, nowMs)
    }

    private fun endOf(index: Int): Double = if (index < 0) 0.0 else fractions[index]

    private fun referenceLap(): Double? = sessionBestSeconds ?: fastestCleanSpan

    private fun lapSecondsOf(car: CarTrack, reference: Double?): Double {
        val last = car.lastLapSeconds?.takeIf { lap -> reference == null || lap in reference * MIN_PACE_RATIO..reference * MAX_PACE_RATIO }
        return car.paceSeconds ?: last ?: reference ?: DEFAULT_LAP_SECONDS
    }

    companion object {
        /** A lap counts as clean when it is within this ratio of the reference lap. */
        const val CLEAN_LAP_RATIO = 1.05

        /** Spans shorter than this share of the reference lap are treated as timing glitches. */
        const val MIN_CLEAN_RATIO = 0.9

        /** Mini sector fractions use learned values once a mini sector has this many samples. */
        const val MIN_SAMPLES = 3

        /** Recent samples kept per mini sector. */
        const val MAX_SAMPLES = 200

        /** Weight of the newest mini sector in the pace estimate. */
        const val PACE_BLEND = 0.5

        /** Pace is kept between these multiples of the reference lap. */
        const val MIN_PACE_RATIO = 0.9
        const val MAX_PACE_RATIO = 3.5

        /** Smallest lap share over which a pace sample is taken. */
        const val MIN_PACE_SPAN = 0.005

        /** Lap time used before any lap time is known. */
        const val DEFAULT_LAP_SECONDS = 90.0

        private const val MIN_LAP_SECONDS = 20.0
        private const val MIN_GAP = 0.001
    }
}

/**
 * Converts lap-time fractions to lap-distance fractions, linearly within each timing sector. The
 * anchors are the sector boundaries as time fractions (learned) and as distance fractions (from
 * the circuit layout). Without distance anchors time is used as distance.
 */
class TrackDistanceMap private constructor(private val times: DoubleArray, private val distances: DoubleArray) {

    /** Distance fraction (0 inclusive to 1 exclusive) at [timeFraction]. */
    fun distance(timeFraction: Double): Double {
        val t = wrapFraction(timeFraction)
        for (i in 1 until times.size) {
            if (t <= times[i]) {
                val span = times[i] - times[i - 1]
                val share = if (span > 0) (t - times[i - 1]) / span else 0.0
                return wrapFraction(distances[i - 1] + share * (distances[i] - distances[i - 1]))
            }
        }
        return t
    }

    companion object {
        val IDENTITY = TrackDistanceMap(doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0))

        /**
         * Builds the map from sector boundaries; falls back to [IDENTITY] unless both lists have
         * the same size and are strictly increasing inside (0, 1).
         */
        fun of(timeEnds: List<Double>, distanceEnds: List<Double>?): TrackDistanceMap {
            if (distanceEnds == null || distanceEnds.size != timeEnds.size || timeEnds.isEmpty()) return IDENTITY
            val valid = { values: List<Double> -> values.all { it > 0.0 && it < 1.0 } && isIncreasing(values) }
            if (!valid(timeEnds) || !valid(distanceEnds)) return IDENTITY
            return TrackDistanceMap(
                (listOf(0.0) + timeEnds + 1.0).toDoubleArray(),
                (listOf(0.0) + distanceEnds + 1.0).toDoubleArray(),
            )
        }
    }
}

/** Parses "1:29.673" or "89.673" into seconds; null for blank or malformed values. */
fun parseLapSeconds(value: String?): Double? {
    val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parts = text.split(":")
    return when (parts.size) {
        1 -> parts[0].toDoubleOrNull()
        2 -> {
            val minutes = parts[0].toIntOrNull() ?: return null
            val seconds = parts[1].toDoubleOrNull() ?: return null
            minutes * 60 + seconds
        }
        else -> null
    }?.takeIf { it > 0 }
}

/** Wraps [value] into 0 inclusive to 1 exclusive. */
internal fun wrapFraction(value: Double): Double {
    val wrapped = value - kotlin.math.floor(value)
    return if (wrapped >= 1.0) 0.0 else wrapped
}

private fun isIncreasing(values: List<Double>): Boolean = values.zipWithNext().all { (a, b) -> b > a }

private fun median(values: Collection<Double>): Double {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
}
