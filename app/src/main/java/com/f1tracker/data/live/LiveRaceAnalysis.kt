package com.f1tracker.data.live

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Kind of a neutralisation or caution period shown as a band on lap charts. */
enum class LapBandKind {
    YELLOW,
    VIRTUAL_SAFETY_CAR,
    SAFETY_CAR,
    RED_FLAG;

    /** Short chart label. */
    val label: String
        get() = when (this) {
            YELLOW -> "Yellow"
            VIRTUAL_SAFETY_CAR -> "VSC"
            SAFETY_CAR -> "SC"
            RED_FLAG -> "Red"
        }
}

/** Consecutive race laps [firstLap]..[lastLap] (inclusive) run under [kind]. */
data class LapBand(val kind: LapBandKind, val firstLap: Int, val lastLap: Int)

/** Straight line y = [intercept] + [slope] x fitted by least squares. */
data class LinearFit(val slope: Double, val intercept: Double) {
    fun valueAt(x: Double): Double = intercept + slope * x
}

/** Pace of one tyre stint of one driver. */
data class StintPace(
    /** Zero-based stint index within the recorded laps. */
    val index: Int,
    val compound: TyreCompound,
    val firstLap: Int,
    val lastLap: Int,
    /** Every recorded lap of the stint, in lap order. */
    val laps: List<LapRecord>,
    /** Laps used for the average and the trend: no in, out, start or neutralised laps and no outliers. */
    val cleanLaps: List<LapRecord>,
    /** Mean of the clean lap times, or null without clean laps. */
    val averageMs: Long?,
    /** Lap time trend in milliseconds against the lap number; null with fewer than [RaceAnalysis.MIN_FIT_LAPS] clean laps. */
    val trend: LinearFit?,
) {
    /** Change of lap time per lap in seconds (positive when the driver slows), or null. */
    val degradationSPerLap: Double? get() = trend?.slope?.div(1000.0)
}

/**
 * Pure calculations behind the Analysis page: parsing of timing text, stint segmentation, average
 * pace, degradation by least squares, outlier filtering, ideal laps and caution bands.
 */
object RaceAnalysis {

    /** Clean laps slower than the stint median by more than this factor are treated as outliers. */
    const val OUTLIER_FACTOR = 1.03

    /** Minimum number of clean laps for a degradation trend. */
    const val MIN_FIT_LAPS = 3

    private val LapTimePattern = Regex("""^(?:(\d+):)?(\d{1,2})(?:\.(\d{1,3}))?$""")
    private val GapPattern = Regex("""^\+?(\d+(?:\.\d+)?)$""")

    /** Parses "1:29.615", "29.615" or "29" into milliseconds; null for blank or malformed text. */
    fun parseLapTimeMs(text: String?): Long? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = LapTimePattern.matchEntire(trimmed) ?: return null
        val minutes = match.groupValues[1].takeIf { it.isNotEmpty() }?.toLong() ?: 0L
        val seconds = match.groupValues[2].toLong()
        val fraction = match.groupValues[3]
        val millis = if (fraction.isEmpty()) 0L else fraction.padEnd(3, '0').toLong()
        if (minutes == 0L && seconds == 0L && millis == 0L) return null
        return minutes * 60_000L + seconds * 1_000L + millis
    }

    /**
     * Seconds behind the leader from a GapToLeader text. The leader ("LAP 35", or position 1) is 0;
     * "+5.279" is 5.279; lapped cars ("1 L", "2L") and blank values give null.
     */
    fun parseGapSeconds(text: String?, position: Int?): Double? {
        if (position == 1) return 0.0
        val trimmed = text?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.startsWith("LAP")) return 0.0
        if (trimmed.endsWith("L")) return null
        return GapPattern.matchEntire(trimmed)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    /** Formats milliseconds as "1:29.615", or "29.615" under a minute. */
    fun formatLapTime(ms: Long): String {
        val minutes = ms / 60_000L
        val seconds = (ms % 60_000L) / 1_000L
        val millis = ms % 1_000L
        return if (minutes > 0) {
            String.format(Locale.ROOT, "%d:%02d.%03d", minutes, seconds, millis)
        } else {
            String.format(Locale.ROOT, "%d.%03d", seconds, millis)
        }
    }

    /** Formats a time difference in milliseconds as "0.214"; the sign is left to the caller. */
    fun formatDelta(ms: Long): String {
        val value = abs(ms)
        return String.format(Locale.ROOT, "%d.%03d", value / 1_000L, value % 1_000L)
    }

    /** Formats a degradation slope as "+0.08 s/lap" or "−0.03 s/lap". */
    fun formatDegradation(secondsPerLap: Double): String {
        val rounded = Math.round(secondsPerLap * 100.0) / 100.0
        val sign = when {
            rounded > 0.0 -> "+"
            rounded < 0.0 -> "−"
            else -> "±"
        }
        return sign + String.format(Locale.ROOT, "%.2f", abs(rounded)) + " s/lap"
    }

    /** Median of [values]; null when empty. */
    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    /** Least-squares line through ([xs], [ys]); null with fewer than two points or no spread in x. */
    fun linearFit(xs: List<Double>, ys: List<Double>): LinearFit? {
        val n = minOf(xs.size, ys.size)
        if (n < 2) return null
        val meanX = xs.take(n).average()
        val meanY = ys.take(n).average()
        var sxx = 0.0
        var sxy = 0.0
        for (i in 0 until n) {
            val dx = xs[i] - meanX
            sxx += dx * dx
            sxy += dx * (ys[i] - meanY)
        }
        if (sxx == 0.0) return null
        val slope = sxy / sxx
        return LinearFit(slope = slope, intercept = meanY - slope * meanX)
    }

    /** True for statuses under which lap times are not representative of race pace. */
    fun isNeutralised(status: TrackStatus): Boolean =
        status == TrackStatus.SAFETY_CAR ||
            status == TrackStatus.VSC_DEPLOYED ||
            status == TrackStatus.VSC_ENDING ||
            status == TrackStatus.RED

    /** Severity used to keep the most significant status seen during a lap. */
    fun severity(status: TrackStatus): Int = when (status) {
        TrackStatus.RED -> 4
        TrackStatus.SAFETY_CAR -> 3
        TrackStatus.VSC_DEPLOYED, TrackStatus.VSC_ENDING -> 2
        TrackStatus.YELLOW -> 1
        TrackStatus.GREEN, TrackStatus.UNKNOWN -> 0
    }

    /**
     * Laps that represent pace: timed, not the opening lap, not an in or out lap and not run under
     * a safety car, VSC or red flag. Of those, laps slower than [OUTLIER_FACTOR] times the median
     * (traffic, mistakes, deleted-lap recoveries) are dropped.
     */
    fun cleanLaps(laps: List<LapRecord>): List<LapRecord> {
        val candidates = laps.filter { lap ->
            lap.timeMs != null && lap.lap > 1 && !lap.pitIn && !lap.pitOut && !isNeutralised(lap.trackStatus)
        }
        val median = median(candidates.map { it.timeMs!!.toDouble() }) ?: return emptyList()
        val limit = median * OUTLIER_FACTOR
        return candidates.filter { it.timeMs!!.toDouble() <= limit }
    }

    /**
     * Splits a driver's recorded laps into stints. A stint ends with an in lap; a change of
     * compound between consecutive laps also starts a new stint.
     */
    fun splitStints(laps: List<LapRecord>): List<List<LapRecord>> {
        val sorted = laps.sortedBy { it.lap }
        val stints = ArrayList<MutableList<LapRecord>>()
        var current: MutableList<LapRecord>? = null
        var previous: LapRecord? = null
        for (lap in sorted) {
            val startsNew = current == null ||
                previous?.pitIn == true ||
                (lap.compound != previous?.compound && lap.compound != TyreCompound.UNKNOWN && previous?.compound != TyreCompound.UNKNOWN)
            if (startsNew) {
                current = ArrayList()
                stints += current
            }
            current!!.add(lap)
            previous = lap
        }
        return stints
    }

    /** Average pace and degradation of each stint of [laps]. */
    fun stintPace(laps: List<LapRecord>): List<StintPace> =
        splitStints(laps).mapIndexed { index, stint ->
            val clean = cleanLaps(stint)
            val times = clean.map { it.timeMs!!.toDouble() }
            val trend = if (clean.size >= MIN_FIT_LAPS) linearFit(clean.map { it.lap.toDouble() }, times) else null
            StintPace(
                index = index,
                compound = stint.lastOrNull { it.compound != TyreCompound.UNKNOWN }?.compound ?: TyreCompound.UNKNOWN,
                firstLap = stint.first().lap,
                lastLap = stint.last().lap,
                laps = stint,
                cleanLaps = clean,
                averageMs = if (times.isEmpty()) null else times.average().roundToLong(),
                trend = trend,
            )
        }

    /** Sum of the three best sector times, or null unless all three are known. */
    fun idealLapMs(bestSectors: List<String?>): Long? {
        if (bestSectors.size < 3) return null
        var total = 0L
        for (sector in bestSectors.take(3)) total += parseLapTimeMs(sector) ?: return null
        return total
    }

    /**
     * Caution bands per race lap. Race control messages give the safety car, VSC and red flag
     * periods for the whole race, even laps run before the app connected; [recorded] (the most
     * severe track status seen on each lap) fills in what messages miss, including yellow flags.
     * Open periods run to [currentLap]. Yellow bands are left out unless [includeYellow].
     * [messages] are newest first, as in [LiveTimingState.raceControlMessages].
     */
    fun lapBands(
        messages: List<RaceControlMessage>,
        recorded: Map<Int, TrackStatus>,
        currentLap: Int?,
        includeYellow: Boolean,
    ): List<LapBand> {
        val kinds = HashMap<Int, LapBandKind>()
        fun mark(lap: Int, kind: LapBandKind) {
            val known = kinds[lap]
            if (known == null || kind.ordinal > known.ordinal) kinds[lap] = kind
        }
        val lastLap = currentLap ?: (recorded.keys.maxOrNull() ?: 0)

        var openKind: LapBandKind? = null
        var openLap = 0
        fun close(endLap: Int) {
            val kind = openKind ?: return
            for (lap in openLap..maxOf(openLap, endLap)) mark(lap, kind)
            openKind = null
        }
        // Messages arrive newest first; periods are opened and closed in the order they were sent.
        for (message in messages.asReversed()) {
            val lap = message.lap ?: continue
            val text = (message.message + " " + message.status.orEmpty()).uppercase(Locale.ROOT)
            val category = message.category.lowercase(Locale.ROOT)
            val flag = message.flag?.uppercase(Locale.ROOT)
            when {
                category == "safetycar" -> {
                    val kind = if ("VSC" in text || "VIRTUAL" in text) LapBandKind.VIRTUAL_SAFETY_CAR else LapBandKind.SAFETY_CAR
                    when {
                        "DEPLOYED" in text -> {
                            if (openKind != null) close(lap)
                            openKind = kind
                            openLap = lap
                        }
                        "ENDING" in text || "IN THIS LAP" in text -> {
                            if (openKind == null) mark(lap, kind) else close(lap)
                        }
                    }
                }
                flag == "RED" -> {
                    if (openKind != null) close(lap)
                    openKind = LapBandKind.RED_FLAG
                    openLap = lap
                }
                openKind == LapBandKind.RED_FLAG && (flag == "GREEN" || flag == "CLEAR") && message.scope?.equals("Track", ignoreCase = true) != false -> close(lap)
            }
        }
        if (openKind != null && lastLap > 0) close(lastLap)

        for ((lap, status) in recorded) {
            val kind = when (status) {
                TrackStatus.RED -> LapBandKind.RED_FLAG
                TrackStatus.SAFETY_CAR -> LapBandKind.SAFETY_CAR
                TrackStatus.VSC_DEPLOYED, TrackStatus.VSC_ENDING -> LapBandKind.VIRTUAL_SAFETY_CAR
                TrackStatus.YELLOW -> LapBandKind.YELLOW
                else -> null
            } ?: continue
            mark(lap, kind)
        }

        val bands = ArrayList<LapBand>()
        kinds.keys.filter { it > 0 }.sorted().forEach { lap ->
            val kind = kinds.getValue(lap)
            if (kind == LapBandKind.YELLOW && !includeYellow) return@forEach
            val last = bands.lastOrNull()
            if (last != null && last.kind == kind && last.lastLap == lap - 1) {
                bands[bands.lastIndex] = last.copy(lastLap = lap)
            } else {
                bands += LapBand(kind, lap, lap)
            }
        }
        return bands
    }
}
