package com.f1tracker.data.live

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Per-circuit calibration of the live track map.
 *
 * [sectorDistanceEnds] are the S1/S2 and S2/S3 boundaries as fractions of the lap distance from the
 * timing line, read off F1's official layout drawing. [segmentTimePrior] is the lap-time fraction
 * at the end of each mini sector, learned offline from a full session, so cars are placed well
 * before the first clean laps of a new session; it applies only when the feed has the same number
 * of mini sectors. The GeoJSON fields describe the bundled outline used when the MultiViewer
 * layout cannot be loaded: [geoJsonLineOffsetMetres] is the distance from the outline's first
 * point to the timing line (negative when the line lies before it), [geoJsonReversed] is true when
 * the outline runs against the racing direction and [geoJsonRotationDegrees] turns it clockwise to
 * F1's usual orientation.
 */
data class TrackCalibration(
    /** MultiViewer and OpenF1 circuit key. */
    val circuitKey: Int,
    /** Lower-case names matched against the session location and circuit short name. */
    val names: List<String>,
    val sectorDistanceEnds: List<Double>?,
    val segmentTimePrior: List<Double>?,
    val geoJsonAsset: String?,
    val geoJsonLineOffsetMetres: Double = 0.0,
    val geoJsonReversed: Boolean = false,
    val geoJsonRotationDegrees: Double = 0.0,
)

/** Calibration table of the live track map. Circuits without an entry use time as distance. */
object TrackCalibrations {

    /**
     * Yas Marina (5.281 km since 2021). Sector boundaries from F1's layout drawing; mini-sector
     * prior learned from 680 clean laps of the 2026 Abu Dhabi Grand Prix (5 + 9 + 10 mini sectors).
     * The bundled outline starts 170 m after the timing line and is turned 90 degrees clockwise.
     */
    private val YasMarina = TrackCalibration(
        circuitKey = 70,
        names = listOf("yas marina", "yas marina circuit", "yas island", "abu dhabi"),
        sectorDistanceEnds = listOf(0.237, 0.665),
        segmentTimePrior = listOf(
            0.0250, 0.0573, 0.1004, 0.1507, 0.2044,
            0.2313, 0.2803, 0.3267, 0.3791, 0.4150, 0.5100, 0.5304, 0.5886, 0.6218,
            0.6577, 0.6983, 0.7395, 0.7648, 0.8449, 0.8783, 0.9181, 0.9558, 0.9883, 1.0,
        ),
        geoJsonAsset = "circuits/ae-2009.geojson",
        geoJsonLineOffsetMetres = -170.0,
        geoJsonRotationDegrees = 90.0,
    )

    val all: List<TrackCalibration> = listOf(YasMarina)

    /** Finds the calibration by circuit key, then by any of [names] (location, circuit name). */
    fun find(circuitKey: Int?, vararg names: String?): TrackCalibration? {
        if (circuitKey != null) all.firstOrNull { it.circuitKey == circuitKey }?.let { return it }
        val wanted = names.mapNotNull { it?.trim()?.lowercase()?.takeIf(String::isNotEmpty) }
        return all.firstOrNull { calibration -> wanted.any { it in calibration.names } }
    }
}

/** A point of a [TrackOutline], in a box 0..1 on both axes, y growing downwards. */
data class TrackPoint(val x: Float, val y: Float)

/**
 * Closed circuit outline for the track map: [size] points evenly spaced along the lap, the first
 * at the timing line, in the racing direction. Coordinates are normalised to the outline's own
 * bounding box, whose width divided by height is [aspectRatio].
 */
class TrackOutline private constructor(
    private val xs: FloatArray,
    private val ys: FloatArray,
    val aspectRatio: Float,
) {
    val size: Int get() = xs.size

    /** Point at lap-distance fraction [fraction] from the timing line. */
    fun pointAt(fraction: Double): TrackPoint {
        val position = wrapFraction(fraction) * size
        val i = position.toInt().coerceIn(0, size - 1)
        val j = (i + 1) % size
        val t = (position - i).toFloat()
        return TrackPoint(xs[i] + (xs[j] - xs[i]) * t, ys[i] + (ys[j] - ys[i]) * t)
    }

    /** Point [index] of the outline. */
    fun point(index: Int): TrackPoint = TrackPoint(xs[index], ys[index])

    companion object {
        /** Points per outline; about 15 m apart on a 5 km circuit. */
        const val POINTS = 360

        /**
         * Builds an outline from points in metric units ([points] as x, y pairs with y downwards)
         * that start at the timing line and follow the racing direction.
         */
        fun fromPoints(points: List<DoubleArray>, count: Int = POINTS, startOffset: Double = 0.0): TrackOutline? {
            val unique = points.filterIndexed { i, p -> i == 0 || hypot(p[0] - points[i - 1][0], p[1] - points[i - 1][1]) > 1e-9 }
                .let { if (it.size > 2 && it.first().contentEquals(it.last())) it.dropLast(1) else it }
            if (unique.size < 3) return null
            val sampled = resampleClosed(unique, count, startOffset) ?: return null
            val minX = sampled.minOf { it[0] }
            val maxX = sampled.maxOf { it[0] }
            val minY = sampled.minOf { it[1] }
            val maxY = sampled.maxOf { it[1] }
            val width = maxX - minX
            val height = maxY - minY
            if (width <= 0 || height <= 0) return null
            return TrackOutline(
                FloatArray(sampled.size) { ((sampled[it][0] - minX) / width).toFloat() },
                FloatArray(sampled.size) { ((sampled[it][1] - minY) / height).toFloat() },
                (width / height).toFloat(),
            )
        }

        /**
         * Builds an outline from normalised points of a box with [aspectRatio] (as in the
         * MultiViewer circuit geometry), which already start at the line in the racing direction.
         */
        fun fromNormalized(points: List<Pair<Float, Float>>, aspectRatio: Float): TrackOutline? {
            if (aspectRatio <= 0f) return null
            return fromPoints(points.map { (x, y) -> doubleArrayOf(x.toDouble() * aspectRatio, y.toDouble()) })
        }

        /**
         * Builds an outline from a GeoJSON LineString (longitude, latitude) using the start offset,
         * direction and rotation of [calibration]. Null when the JSON holds no usable line.
         */
        fun fromGeoJson(json: String, calibration: TrackCalibration): TrackOutline? {
            val coordinates = runCatching { lineCoordinates(json) }.getOrNull() ?: return null
            if (coordinates.size < 3) return null
            val ordered = if (calibration.geoJsonReversed) listOf(coordinates.first()) + coordinates.drop(1).reversed() else coordinates
            val latitude = ordered.sumOf { it[1] } / ordered.size
            val kx = METRES_PER_DEGREE_LONGITUDE_AT_EQUATOR * cos(latitude * PI / 180)
            val theta = calibration.geoJsonRotationDegrees * PI / 180
            val metric = ordered.map { (lon, lat) ->
                val x = lon * kx
                val y = -lat * METRES_PER_DEGREE_LATITUDE
                doubleArrayOf(x * cos(theta) - y * sin(theta), x * sin(theta) + y * cos(theta))
            }
            return fromPoints(metric, startOffset = calibration.geoJsonLineOffsetMetres)
        }

        private fun lineCoordinates(json: String): List<DoubleArray>? {
            val root = JsonParser.parseString(json).asJsonObject
            val geometry = root.getAsJsonArray("features")?.firstOrNull()?.asJsonObject?.getAsJsonObject("geometry")
                ?: root.getAsJsonObject("geometry")
                ?: return null
            val coordinates: JsonArray = geometry.getAsJsonArray("coordinates") ?: return null
            return coordinates.mapNotNull { element ->
                val pair = element.takeIf { it.isJsonArray }?.asJsonArray ?: return@mapNotNull null
                if (pair.size() < 2) null else doubleArrayOf(pair[0].asDouble, pair[1].asDouble)
            }
        }

        /**
         * Resamples a closed polyline to [count] points evenly spaced by arc length, the first
         * [startOffset] metres along the line from its first point (negative values go backwards).
         */
        private fun resampleClosed(points: List<DoubleArray>, count: Int, startOffset: Double): List<DoubleArray>? {
            val closed = points + listOf(points.first())
            val cumulative = DoubleArray(closed.size)
            for (i in 1 until closed.size) {
                cumulative[i] = cumulative[i - 1] + hypot(closed[i][0] - closed[i - 1][0], closed[i][1] - closed[i - 1][1])
            }
            val total = cumulative.last()
            if (total <= 0.0) return null
            val start = ((startOffset % total) + total) % total
            var segment = 1
            val result = ArrayList<DoubleArray>(count)
            // Walk the loop from [start], wrapping once past the closing point.
            for (k in 0 until count) {
                val distance = (start + total * k / count) % total
                if (k == 0 || distance < cumulative[segment - 1]) segment = 1
                while (segment < closed.size - 1 && cumulative[segment] < distance) segment++
                val from = cumulative[segment - 1]
                val length = cumulative[segment] - from
                val t = if (length > 0) (distance - from) / length else 0.0
                val a = closed[segment - 1]
                val b = closed[segment]
                result += doubleArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
            }
            return result
        }

        private const val METRES_PER_DEGREE_LONGITUDE_AT_EQUATOR = 111_320.0
        private const val METRES_PER_DEGREE_LATITUDE = 110_540.0
    }
}
