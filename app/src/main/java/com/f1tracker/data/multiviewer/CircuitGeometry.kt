package com.f1tracker.data.multiviewer

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A point normalised to the circuit bounding box: both coordinates lie in 0..1, y grows downwards. */
data class NormalizedPoint(val x: Float, val y: Float)

/** A corner number with its label position (offset from the track) and its apex on the track. */
data class CornerLabel(
    val number: Int,
    val letter: String?,
    val label: NormalizedPoint,
    val apex: NormalizedPoint
)

/** Pit stop time loss in seconds; any value may be missing for a circuit. */
data class PitLoss(
    val normal: Double?,
    val safetyCar: Double?,
    val virtualSafetyCar: Double?
)

/**
 * Drawable circuit map. Points are normalised so that a canvas of width W and height
 * W / [aspectRatio] shows the layout without distortion: draw at (x * W, y * H).
 */
data class CircuitGeometry(
    val circuitKey: Int,
    /** Season of the layout actually used, which may precede the requested season. */
    val year: Int,
    val circuitName: String,
    /** Width divided by height of the bounding box. */
    val aspectRatio: Float,
    /** Closed outline evenly resampled along its length, starting at the start/finish line. */
    val outline: List<NormalizedPoint>,
    val corners: List<CornerLabel>,
    val startFinish: NormalizedPoint,
    /** A point shortly after [startFinish], giving the direction of travel. */
    val startDirection: NormalizedPoint,
    val pitLoss: PitLoss?
)

/** Converts MultiViewer track coordinates into [CircuitGeometry]. */
object CircuitGeometryBuilder {

    /** Distance, in track units, between a corner apex and its label. */
    const val LABEL_OFFSET = 650.0

    /**
     * Builds the geometry: points are rotated about the bounding box centre by the circuit
     * rotation, y is negated to obtain screen orientation, the outline is resampled to
     * [targetPoints] and everything is normalised to the box enclosing outline and labels.
     * Returns null when the layout has fewer than three points.
     */
    fun build(circuit: MultiViewerCircuit, circuitKey: Int, year: Int, targetPoints: Int = 250): CircuitGeometry? {
        val xs = circuit.x ?: return null
        val ys = circuit.y ?: return null
        val count = minOf(xs.size, ys.size)
        if (count < 3) return null

        val centreX = (xs.take(count).max() + xs.take(count).min()) / 2.0
        val centreY = (ys.take(count).max() + ys.take(count).min()) / 2.0
        val theta = Math.toRadians(circuit.rotation ?: 0.0)
        val cosT = cos(theta)
        val sinT = sin(theta)

        fun transform(x: Double, y: Double): DoubleArray {
            val dx = x - centreX
            val dy = y - centreY
            return doubleArrayOf(dx * cosT - dy * sinT, -(dx * sinT + dy * cosT))
        }

        val track = (0 until count).map { transform(xs[it], ys[it]) }

        val corners = circuit.corners.orEmpty().mapNotNull { corner ->
            val number = corner.number ?: return@mapNotNull null
            val px = corner.trackPosition?.x ?: return@mapNotNull null
            val py = corner.trackPosition.y ?: return@mapNotNull null
            val angle = Math.toRadians(corner.angle ?: 0.0)
            RawCorner(
                number = number,
                letter = corner.letter?.takeIf { it.isNotBlank() },
                label = transform(px + LABEL_OFFSET * cos(angle), py + LABEL_OFFSET * sin(angle)),
                apex = transform(px, py)
            )
        }

        val allX = track.map { it[0] } + corners.map { it.label[0] }
        val allY = track.map { it[1] } + corners.map { it.label[1] }
        val minX = allX.min()
        val maxX = allX.max()
        val minY = allY.min()
        val maxY = allY.max()
        val width = (maxX - minX).takeIf { it > 0 } ?: return null
        val height = (maxY - minY).takeIf { it > 0 } ?: return null

        fun normalize(p: DoubleArray) = NormalizedPoint(
            ((p[0] - minX) / width).toFloat(),
            ((p[1] - minY) / height).toFloat()
        )

        val outline = resampleClosed(track, targetPoints).map(::normalize)

        return CircuitGeometry(
            circuitKey = circuitKey,
            year = year,
            circuitName = circuit.circuitName.orEmpty(),
            aspectRatio = (width / height).toFloat(),
            outline = outline,
            corners = corners.map { CornerLabel(it.number, it.letter, normalize(it.label), normalize(it.apex)) },
            startFinish = normalize(track.first()),
            startDirection = normalize(track[minOf(4, track.size - 1)]),
            pitLoss = circuit.pitLoss?.let {
                PitLoss(it.normal?.toDoubleOrNull(), it.sc?.toDoubleOrNull(), it.vsc?.toDoubleOrNull())
            }
        )
    }

    private class RawCorner(val number: Int, val letter: String?, val label: DoubleArray, val apex: DoubleArray)

    /** Resamples a closed polyline to [target] points spaced evenly by arc length, starting at the first point. */
    internal fun resampleClosed(points: List<DoubleArray>, target: Int): List<DoubleArray> {
        if (points.size <= target || target < 3) return points
        val closed = points + listOf(points.first())
        val cumulative = DoubleArray(closed.size)
        for (i in 1 until closed.size) {
            cumulative[i] = cumulative[i - 1] +
                hypot(closed[i][0] - closed[i - 1][0], closed[i][1] - closed[i - 1][1])
        }
        val total = cumulative.last()
        if (total <= 0.0) return points.take(target)

        val result = ArrayList<DoubleArray>(target)
        var segment = 1
        for (k in 0 until target) {
            val distance = total * k / target
            while (segment < closed.size - 1 && cumulative[segment] < distance) segment++
            val start = cumulative[segment - 1]
            val length = cumulative[segment] - start
            val t = if (length > 0) (distance - start) / length else 0.0
            val a = closed[segment - 1]
            val b = closed[segment]
            result += doubleArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
        }
        return result
    }
}
