package com.f1tracker.ui.redesign.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.live.LapBand
import com.f1tracker.data.live.LapBandKind
import com.f1tracker.data.live.RaceAnalysis
import com.f1tracker.data.live.WeatherSample
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.color
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Canvas charts of the Analysis page. Every chart shares one grammar: hairline grid in the divider
 * colour, axis labels in micro text3 with tabular figures, caution bands as faint vertical washes
 * labelled above the plot, and direct labels at line ends instead of legends.
 */

private val TraceHeight = 236.dp
private val PaceHeight = 212.dp
private val WeatherHeight = 206.dp
private const val DOMAIN_MS = 520
private const val TEXT_CACHE = 96

/** Tween used for domain and range changes: a calm, emphasized ease with no overshoot. */
private fun <T> chartTween() = tween<T>(durationMillis = DOMAIN_MS, easing = BoxMotion.Emphasized)

/** Text styles shared by the charts. */
private class ChartText(colors: BoxColors, base: TextStyle, numeric: TextStyle) {
    val axis: TextStyle = base.copy(color = colors.text3, fontFeatureSettings = "tnum", lineHeight = TextUnit.Unspecified)
    val band: TextStyle = axis.copy(fontWeight = FontWeight.Bold)
    val code: TextStyle = numeric.copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, lineHeight = TextUnit.Unspecified)
    val figure: TextStyle = numeric.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = TextUnit.Unspecified, color = colors.text)
}

@Composable
private fun rememberChartText(): ChartText {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    return remember(colors, type) { ChartText(colors, type.micro, type.timingSmall) }
}

/** Measures and draws [text]; [alignX] and [alignY] place the anchor (0 start, 0.5 centre, 1 end). */
@OptIn(ExperimentalTextApi::class)
private fun DrawScope.label(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    x: Float,
    y: Float,
    alignX: Float = 0f,
    alignY: Float = 0f,
    color: Color = Color.Unspecified,
    alpha: Float = 1f,
): Size {
    val layout = measurer.measure(text = text, style = if (color.isSpecified) style.copy(color = color) else style, maxLines = 1, softWrap = false)
    val width = layout.size.width.toFloat()
    val height = layout.size.height.toFloat()
    drawText(textLayoutResult = layout, topLeft = Offset(x - width * alignX, y - height * alignY), alpha = alpha)
    return Size(width, height)
}

@OptIn(ExperimentalTextApi::class)
private fun TextMeasurer.width(text: String, style: TextStyle): Float =
    measure(text = text, style = style, maxLines = 1, softWrap = false).size.width.toFloat()

/** Step of about [target] intervals over [range], rounded to 1, 2, 2.5 or 5 times a power of ten. */
internal fun niceStep(range: Double, target: Int): Double {
    if (range <= 0.0 || target <= 0) return 1.0
    val raw = range / target
    val magnitude = 10.0.pow(floor(log10(raw)))
    val residual = raw / magnitude
    val nice = when {
        residual <= 1.0 -> 1.0
        residual <= 2.0 -> 2.0
        residual <= 2.5 -> 2.5
        residual <= 5.0 -> 5.0
        else -> 10.0
    }
    return nice * magnitude
}

/** Lap tick step from a fixed ladder, so no more than [maxTicks] labels fit on the axis. */
private fun lapStep(span: Int, maxTicks: Int): Int =
    listOf(1, 2, 5, 10, 15, 20, 25, 50).firstOrNull { span / it <= maxTicks } ?: 50

/** Draws lap labels under [plot]; the leftmost carries the word "Lap" and the current last lap is always shown. */
private fun DrawScope.lapAxis(
    measurer: TextMeasurer,
    text: ChartText,
    plot: Rect,
    first: Int,
    last: Int,
    x: (Float) -> Float,
) {
    if (last <= first) return
    val step = lapStep(last - first, 6)
    val ticks = ArrayList<Int>()
    ticks += first
    var tick = ((first / step) + 1) * step
    while (tick < last) {
        ticks += tick
        tick += step
    }
    ticks += last
    val y = plot.bottom + 5.dp.toPx()
    var rightEdge = Float.NEGATIVE_INFINITY
    val lastWidth = measurer.width(last.toString(), text.axis)
    val lastLeft = plot.right - lastWidth
    ticks.distinct().forEachIndexed { index, lap ->
        val labelText = if (index == 0) "Lap $lap" else lap.toString()
        val width = measurer.width(labelText, text.axis)
        val isLast = lap == last
        val left = when {
            index == 0 -> plot.left
            isLast -> lastLeft
            else -> x(lap.toFloat()) - width / 2f
        }
        val gap = 8.dp.toPx()
        if (left < rightEdge + gap) return@forEachIndexed
        if (!isLast && left + width > lastLeft - gap) return@forEachIndexed
        label(measurer, labelText, text.axis, left, y)
        rightEdge = left + width
    }
}

/** Colour of a caution band. */
internal fun LapBandKind.tint(colors: BoxColors): Color = when (this) {
    LapBandKind.RED_FLAG -> colors.live
    else -> colors.yellow
}

/** Fill opacity of a caution band. */
internal fun LapBandKind.wash(): Float = when (this) {
    LapBandKind.RED_FLAG -> 0.12f
    LapBandKind.SAFETY_CAR -> 0.10f
    LapBandKind.VIRTUAL_SAFETY_CAR -> 0.07f
    LapBandKind.YELLOW -> 0.045f
}

/**
 * Draws caution bands over [plot] with their labels in the strip above it. A band for laps a..b
 * spans from the end of lap a - 1 to the end of lap b, matching points plotted at lap ends.
 */
private fun DrawScope.cautionBands(
    measurer: TextMeasurer,
    text: ChartText,
    colors: BoxColors,
    bands: List<LapBand>,
    plot: Rect,
    labelTop: Float,
    x: (Float) -> Float,
) {
    var rightEdge = Float.NEGATIVE_INFINITY
    bands.sortedBy { it.firstLap }.forEach { band ->
        val left = max(plot.left, x(band.firstLap - 1f))
        val right = min(plot.right, x(band.lastLap.toFloat()))
        if (right <= plot.left || left >= plot.right) return@forEach
        val width = max(right - left, 1.5.dp.toPx())
        val tint = band.kind.tint(colors)
        drawRect(tint.copy(alpha = band.kind.wash()), topLeft = Offset(left, plot.top), size = Size(width, plot.height))
        val labelWidth = measurer.width(band.kind.label, text.band)
        val labelLeft = (left + width / 2f - labelWidth / 2f).coerceIn(plot.left, plot.right - labelWidth)
        if (labelLeft > rightEdge + 4.dp.toPx()) {
            label(measurer, band.kind.label, text.band, labelLeft, labelTop, color = tint.copy(alpha = 0.85f))
            rightEdge = labelLeft + labelWidth
        }
    }
}

/** Places labels at the wanted y positions without overlap, keeping them inside [top]..[bottom]. */
private fun spreadLabels(wanted: List<Float>, spacing: Float, top: Float, bottom: Float): List<Float> {
    if (wanted.isEmpty()) return emptyList()
    val order = wanted.indices.sortedBy { wanted[it] }
    val placed = FloatArray(wanted.size)
    var cursor = Float.NEGATIVE_INFINITY
    for (index in order) {
        val y = max(wanted[index].coerceIn(top, bottom), cursor + spacing)
        placed[index] = y
        cursor = y
    }
    // Pull the stack back up when it runs past the bottom.
    var limit = bottom
    for (index in order.asReversed()) {
        if (placed[index] > limit) placed[index] = limit
        limit = placed[index] - spacing
    }
    return placed.toList()
}

// Race trace.

/**
 * Gap to the leader per lap for every car, leader along the top. Highlighted drivers are drawn in
 * team colour (the team's second car dashed) with their code at the line end; the rest stay as
 * faint context. The vertical scale fits the highlighted drivers, so cars far behind run off the
 * bottom rather than flattening the fight at the front.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun RaceTraceChart(
    trace: TraceUi,
    bands: List<LapBand>,
    highlight: Set<String>,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val text = rememberChartText()
    val measurer = rememberTextMeasurer(cacheSize = TEXT_CACHE)

    val lastLap by animateFloatAsState(trace.lastLap.toFloat(), chartTween(), label = "traceLastLap")
    val maxGapTarget = remember(trace, highlight) {
        val highlighted = trace.series.filter { it.driver.racingNumber in highlight }.ifEmpty { trace.series }
        val worst = highlighted.maxOfOrNull { series -> series.points.maxOfOrNull { it.gapS } ?: 0f } ?: 0f
        val padded = max(worst * 1.08f, 2f)
        val step = niceStep(padded.toDouble(), 4)
        (ceil(padded / step) * step).toFloat()
    }
    val maxGap by animateFloatAsState(maxGapTarget, chartTween(), label = "traceMaxGap")

    // Highlight changes blend from the previous set to the new one.
    var shown by remember { mutableStateOf(highlight) }
    var previous by remember { mutableStateOf(highlight) }
    val blend = remember { Animatable(1f) }
    LaunchedEffect(highlight) {
        if (highlight == shown) return@LaunchedEffect
        previous = shown
        shown = highlight
        blend.snapTo(0f)
        blend.animateTo(1f, tween(durationMillis = 260, easing = BoxMotion.Emphasized))
    }

    val description = remember(trace, highlight) { traceDescription(trace, highlight) }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(TraceHeight)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        val left = 30.dp.toPx()
        val right = 36.dp.toPx()
        val plot = Rect(left, 18.dp.toPx(), size.width - right, size.height - 20.dp.toPx())
        val first = trace.firstLap.toFloat()
        val span = max(lastLap - first, 1f)
        val x = { lap: Float -> plot.left + (lap - first) / span * plot.width }
        val y = { gap: Float -> plot.top + gap / maxGap * plot.height }
        val hairline = 1.dp.toPx()

        cautionBands(measurer, text, colors, bands, plot, labelTop = 2.dp.toPx(), x = x)

        // Grid: one hairline per tick, labelled in the left gutter.
        val step = niceStep(maxGapTarget.toDouble(), 4).toFloat()
        var tick = 0f
        while (tick <= maxGap + 0.001f) {
            val gy = y(tick)
            if (gy <= plot.bottom + 0.5f) {
                drawRect(colors.divider, topLeft = Offset(plot.left, gy - hairline / 2f), size = Size(plot.width, hairline))
                val tickText = if (tick == 0f) "0" else "+" + formatTick(tick)
                label(measurer, tickText, text.axis, plot.left - 6.dp.toPx(), gy, alignX = 1f, alignY = 0.5f)
            }
            tick += step
        }
        lapAxis(measurer, text, plot, trace.firstLap, trace.lastLap, x)

        val weight = { number: String ->
            val from = if (number in previous) 1f else 0f
            val to = if (number in shown) 1f else 0f
            from + (to - from) * blend.value
        }
        val dim = colors.text2.copy(alpha = 0.16f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.5.dp.toPx()))
        val ordered = trace.series.sortedBy { weight(it.driver.racingNumber) }
        clipRect(plot.left - 2.dp.toPx(), plot.top - 3.dp.toPx(), plot.right + 3.dp.toPx(), plot.bottom + 1.dp.toPx()) {
            ordered.forEach { series ->
                val w = weight(series.driver.racingNumber)
                val path = tracePath(series.points, x, y)
                val team = series.driver.color.takeOrElse { colors.text3 }
                drawPath(
                    path = path,
                    color = lerp(dim, team, w),
                    style = Stroke(
                        width = (1f + w) * 1.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = if (series.driver.dashed && w > 0.5f) dash else null,
                    ),
                )
                if (w > 0.01f) {
                    val end = series.points.lastOrNull { it.lap <= lastLap + 0.01f } ?: return@forEach
                    drawCircle(team.copy(alpha = w), radius = 2.5.dp.toPx(), center = Offset(x(end.lap.toFloat()), y(end.gapS)))
                }
            }
        }

        // Codes at the line ends, spread so they never overlap.
        val labelled = trace.series.filter { weight(it.driver.racingNumber) > 0.01f }
        val ends = labelled.map { series ->
            val end = series.points.lastOrNull { it.lap <= lastLap + 0.01f } ?: series.points.last()
            min(y(end.gapS), plot.bottom)
        }
        val placed = spreadLabels(ends, spacing = 12.dp.toPx(), top = plot.top, bottom = plot.bottom)
        labelled.forEachIndexed { index, series ->
            label(
                measurer,
                series.driver.code,
                text.code,
                plot.right + 7.dp.toPx(),
                placed[index],
                alignY = 0.5f,
                color = series.driver.color.takeOrElse { colors.text2 },
                alpha = weight(series.driver.racingNumber),
            )
        }
    }
}

/** Path through the points; a missing lap (lapped, or not recorded) breaks the line. */
private fun tracePath(points: List<TracePoint>, x: (Float) -> Float, y: (Float) -> Float): Path {
    val path = Path()
    var previousLap = Int.MIN_VALUE
    points.forEach { point ->
        val px = x(point.lap.toFloat())
        val py = y(point.gapS)
        if (point.lap == previousLap + 1) path.lineTo(px, py) else path.moveTo(px, py)
        previousLap = point.lap
    }
    return path
}

private fun formatTick(value: Float): String =
    if (value % 1f == 0f) value.roundToInt().toString() + "s" else String.format(Locale.ROOT, "%.1fs", value)

private fun traceDescription(trace: TraceUi, highlight: Set<String>): String = buildString {
    append("Race trace, gap to the leader from lap ").append(trace.firstLap).append(" to ").append(trace.lastLap).append(". ")
    trace.series.filter { it.driver.racingNumber in highlight }.forEach { series ->
        val last = series.points.lastOrNull() ?: return@forEach
        append(series.driver.code).append(' ')
        append(if (last.gapS == 0f) "leading" else String.format(Locale.ROOT, "%.1f seconds behind", last.gapS))
        append(". ")
    }
}

// Lap times by tyre.

/**
 * One driver's lap times as dots in compound colour, faster laps higher. Each stint carries its
 * least-squares trend line, and above the plot its average pace and degradation per lap. Laps left
 * out of the averages (in, out, opening, neutralised, outliers) are drawn as hollow rings; laps
 * slower than the scale are pinned to the bottom edge.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun StintPaceChart(
    pace: PaceUi,
    bands: List<LapBand>,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val text = rememberChartText()
    val measurer = rememberTextMeasurer(cacheSize = TEXT_CACHE)

    val padMs = max((pace.slowestMs - pace.fastestMs) * 0.12f, 250f)
    val fastest by animateFloatAsState(pace.fastestMs - padMs, chartTween(), label = "paceFastest")
    val slowest by animateFloatAsState(pace.slowestMs + padMs, chartTween(), label = "paceSlowest")
    val firstLap by animateFloatAsState(pace.firstLap - 0.5f, chartTween(), label = "paceFirst")
    val lastLap by animateFloatAsState(pace.lastLap + 0.5f, chartTween(), label = "paceLast")

    // A different driver fades in rather than morphing out of the previous one's dots.
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(pace.driver?.racingNumber) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(durationMillis = 260, easing = BoxMotion.Emphasized))
    }

    val description = remember(pace) { paceDescription(pace) }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(PaceHeight)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        val plot = Rect(38.dp.toPx(), 40.dp.toPx(), size.width - 6.dp.toPx(), size.height - 20.dp.toPx())
        val span = max(lastLap - firstLap, 1f)
        val range = max(slowest - fastest, 1f)
        val x = { lap: Float -> plot.left + (lap - firstLap) / span * plot.width }
        val y = { ms: Float -> plot.top + (ms - fastest) / range * plot.height }
        val hairline = 1.dp.toPx()

        // Caution bands without labels: the stint labels own the strip above the plot.
        bands.forEach { band ->
            val left = max(plot.left, x(band.firstLap - 0.5f))
            val right = min(plot.right, x(band.lastLap + 0.5f))
            if (right > left) {
                drawRect(band.kind.tint(colors).copy(alpha = band.kind.wash()), Offset(left, plot.top), Size(right - left, plot.height))
            }
        }

        // Grid in whole or fractional seconds.
        val stepMs = (niceStep(range / 1000.0, 3) * 1000.0).toFloat().coerceAtLeast(100f)
        var tick = ceil(fastest / stepMs) * stepMs
        while (tick <= slowest) {
            val gy = y(tick)
            drawRect(colors.divider, Offset(plot.left, gy - hairline / 2f), Size(plot.width, hairline))
            label(measurer, formatPaceTick(tick.toLong(), stepMs), text.axis, plot.left - 6.dp.toPx(), gy, alignX = 1f, alignY = 0.5f)
            tick += stepMs
        }
        lapAxis(measurer, text, plot, pace.firstLap, pace.lastLap) { lap -> x(lap) }

        val alpha = reveal.value
        // Stint boundaries.
        pace.stints.drop(1).forEach { stint ->
            val bx = x(stint.firstLap - 0.5f)
            drawLine(
                color = colors.divider,
                start = Offset(bx, plot.top - 34.dp.toPx()),
                end = Offset(bx, plot.bottom),
                strokeWidth = hairline,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )
        }

        clipRect(plot.left, plot.top - 4.dp.toPx(), plot.right, plot.bottom + 4.dp.toPx()) {
            pace.laps.forEach { lap ->
                val px = x(lap.lap.toFloat())
                val py = min(y(lap.timeMs.toFloat()), plot.bottom)
                if (lap.clean) {
                    drawCircle(lap.compound.color(colors).copy(alpha = alpha), radius = 3.dp.toPx(), center = Offset(px, py))
                } else {
                    drawCircle(
                        colors.text3.copy(alpha = 0.9f * alpha),
                        radius = 2.6.dp.toPx(),
                        center = Offset(px, py),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            pace.stints.forEach { stint ->
                val startLap = stint.trendFirstLap ?: return@forEach
                val endLap = stint.trendLastLap ?: return@forEach
                val startMs = stint.trendStartMs ?: return@forEach
                val endMs = stint.trendEndMs ?: return@forEach
                drawLine(
                    color = stint.compound.color(colors).copy(alpha = 0.75f * alpha),
                    start = Offset(x(startLap.toFloat()), y(startMs.toFloat())),
                    end = Offset(x(endLap.toFloat()), y(endMs.toFloat())),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        // Stint summaries above the plot, left-aligned to each stint; dropped when they would collide.
        var rightEdge = Float.NEGATIVE_INFINITY
        val gap = 8.dp.toPx()
        pace.stints.forEachIndexed { index, stint ->
            val average = stint.averageMs ?: return@forEachIndexed
            val isLast = index == pace.stints.lastIndex
            val dot = 3.dp.toPx()
            val averageText = RaceAnalysis.formatLapTime(average)
            val degradation = stint.degradationSPerLap?.let(RaceAnalysis::formatDegradation)
            val averageWidth = measurer.width(averageText, text.figure) + dot * 2 + 5.dp.toPx()
            val degradationWidth = degradation?.let { measurer.width(it, text.axis) } ?: 0f
            val wanted = max(plot.left, x(stint.firstLap - 0.5f)) + 5.dp.toPx()
            val limit = pace.stints.getOrNull(index + 1)?.let { x(it.firstLap - 0.5f) - 4.dp.toPx() } ?: size.width
            val showDegradation = degradation != null && (degradationWidth <= limit - wanted + 12.dp.toPx() || isLast)
            val used = if (showDegradation) max(averageWidth, degradationWidth) else averageWidth
            // The running stint keeps its summary on the canvas, shifted left when it starts near the edge.
            val start = if (isLast) min(wanted, size.width - used) else wanted
            if (start < rightEdge + gap) return@forEachIndexed
            if (averageWidth > limit - start + 12.dp.toPx() && !isLast) return@forEachIndexed
            val top = 4.dp.toPx()
            drawCircle(stint.compound.color(colors).copy(alpha = alpha), radius = dot, center = Offset(start + dot, top + 8.dp.toPx()))
            label(measurer, averageText, text.figure, start + dot * 2 + 5.dp.toPx(), top + 8.dp.toPx(), alignY = 0.5f, alpha = alpha)
            if (showDegradation) label(measurer, degradation!!, text.axis, start, top + 17.dp.toPx(), alpha = alpha)
            rightEdge = start + used
        }
    }
}

private fun formatPaceTick(ms: Long, stepMs: Float): String {
    val minutes = ms / 60_000L
    val seconds = (ms % 60_000L) / 1000.0
    return if (stepMs >= 1000f) {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds.roundToInt())
    } else {
        String.format(Locale.ROOT, "%d:%04.1f", minutes, seconds)
    }
}

private fun paceDescription(pace: PaceUi): String = buildString {
    val driver = pace.driver ?: return@buildString
    append("Lap times of ").append(driver.code).append(". ")
    pace.stints.forEach { stint ->
        append(stint.compound.label).append(", laps ").append(stint.firstLap).append(" to ").append(stint.lastLap)
        stint.averageMs?.let { append(", average ").append(RaceAnalysis.formatLapTime(it)) }
        stint.degradationSPerLap?.let { append(", ").append(RaceAnalysis.formatDegradation(it).replace("s/lap", "seconds per lap")) }
        append(". ")
    }
}

// Weather.

/**
 * Track and air temperature over the session with direct labels at the line ends, a humidity strip
 * underneath on its own scale, rain as blue washes and the session start as a dashed marker.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun WeatherChart(
    weather: WeatherUi,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val text = rememberChartText()
    val measurer = rememberTextMeasurer(cacheSize = TEXT_CACHE)
    val samples = weather.samples
    val firstMs = samples.firstOrNull()?.epochMs ?: 0L
    val endTarget = (samples.lastOrNull()?.epochMs ?: 0L) - firstMs
    val end by animateFloatAsState(endTarget.toFloat(), chartTween(), label = "weatherEnd")
    val temps = remember(samples) { samples.flatMap { listOfNotNull(it.trackTempC, it.airTempC) } }
    val low = temps.minOrNull() ?: 0.0
    val high = temps.maxOrNull() ?: 1.0
    val tempStep = niceStep(max(high - low, 4.0), 3)
    val tempMin by animateFloatAsState((floor((low - 0.5) / tempStep) * tempStep).toFloat(), chartTween(), label = "tempMin")
    val tempMax by animateFloatAsState((ceil((high + 0.5) / tempStep) * tempStep).toFloat(), chartTween(), label = "tempMax")
    val humidity = remember(samples) { samples.mapNotNull { it.humidityPercent } }
    val humidityLow = (humidity.minOrNull() ?: 0.0).toFloat()
    val humidityHigh = max((humidity.maxOrNull() ?: 100.0).toFloat(), humidityLow + 10f)

    val trackColor = colors.lost
    val airColor = colors.text2
    val humidityColor = colors.pit
    val description = remember(samples) { weatherDescription(samples) }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(WeatherHeight)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        val gutterRight = 52.dp.toPx()
        val main = Rect(30.dp.toPx(), 18.dp.toPx(), size.width - gutterRight, size.height - 66.dp.toPx())
        val strip = Rect(main.left, main.bottom + 12.dp.toPx(), main.right, size.height - 22.dp.toPx())
        val span = max(end, 1f)
        val x = { epoch: Long -> main.left + (epoch - firstMs) / span * main.width }
        val yTemp = { value: Double -> main.bottom - ((value.toFloat() - tempMin) / max(tempMax - tempMin, 0.1f)) * main.height }
        val yHumidity = { value: Double -> strip.bottom - ((value.toFloat() - humidityLow) / (humidityHigh - humidityLow)) * strip.height }
        val hairline = 1.dp.toPx()

        // Rain washes over both plots.
        var runStart: Long? = null
        samples.forEachIndexed { index, sample ->
            if (sample.raining && runStart == null) runStart = sample.epochMs
            val endsHere = runStart != null && (!sample.raining || index == samples.lastIndex)
            if (endsHere) {
                val left = x(runStart!!)
                val right = x(sample.epochMs)
                drawRect(colors.tyreWet.copy(alpha = 0.12f), Offset(left, main.top), Size(max(right - left, 2.dp.toPx()), strip.bottom - main.top))
                label(measurer, "Rain", text.band, left, 2.dp.toPx(), color = colors.tyreWet)
                runStart = null
            }
        }

        // Temperature grid.
        var tick = tempMin.toDouble()
        while (tick <= tempMax + 0.001) {
            val gy = yTemp(tick)
            drawRect(colors.divider, Offset(main.left, gy - hairline / 2f), Size(main.width, hairline))
            label(measurer, tick.roundToInt().toString() + "°", text.axis, main.left - 6.dp.toPx(), gy, alignX = 1f, alignY = 0.5f)
            tick += tempStep
        }
        drawRect(colors.divider, Offset(strip.left, strip.bottom - hairline / 2f), Size(strip.width, hairline))

        // Session start.
        weather.startEpochMs?.takeIf { it in firstMs..(firstMs + endTarget) }?.let { start ->
            val sx = x(start)
            drawLine(
                colors.text3.copy(alpha = 0.6f),
                Offset(sx, main.top),
                Offset(sx, strip.bottom),
                strokeWidth = hairline,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
            )
            label(measurer, "Start", text.band, sx, 2.dp.toPx(), alignX = 0.5f, color = colors.text2)
        }

        // Time axis.
        timeAxis(measurer, text, strip, firstMs, firstMs + endTarget, x)

        fun series(value: (WeatherSample) -> Double?, y: (Double) -> Float): Path {
            val path = Path()
            var started = false
            samples.forEach { sample ->
                val v = value(sample) ?: return@forEach
                val px = x(sample.epochMs)
                if (started) path.lineTo(px, y(v)) else path.moveTo(px, y(v))
                started = true
            }
            return path
        }
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        clipRect(main.left, 0f, main.right + 3.dp.toPx(), size.height) {
            drawPath(series({ it.airTempC }, yTemp), airColor, style = stroke)
            drawPath(series({ it.trackTempC }, yTemp), trackColor, style = stroke)
            val humidityPath = series({ it.humidityPercent }, yHumidity)
            drawPath(humidityPath, humidityColor, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // End labels: value over name, spread so track and air never overlap.
        val latestTrack = samples.lastOrNull { it.trackTempC != null }?.trackTempC
        val latestAir = samples.lastOrNull { it.airTempC != null }?.airTempC
        val latestHumidity = samples.lastOrNull { it.humidityPercent != null }?.humidityPercent
        val labels = listOfNotNull(
            latestTrack?.let { Triple("Track", String.format(Locale.ROOT, "%.1f°", it), trackColor) to yTemp(it) },
            latestAir?.let { Triple("Air", String.format(Locale.ROOT, "%.1f°", it), airColor) to yTemp(it) },
        )
        val placed = spreadLabels(labels.map { it.second }, spacing = 27.dp.toPx(), top = main.top + 6.dp.toPx(), bottom = main.bottom - 8.dp.toPx())
        val labelX = main.right + 8.dp.toPx()
        labels.forEachIndexed { index, (info, _) ->
            val (name, value, tint) = info
            label(measurer, value, text.figure, labelX, placed[index] - 1.dp.toPx(), alignY = 1f, color = tint)
            label(measurer, name, text.axis, labelX, placed[index] - 1.dp.toPx())
        }
        latestHumidity?.let { value ->
            val cy = strip.center.y
            label(measurer, String.format(Locale.ROOT, "%.0f%%", value), text.figure, labelX, cy - 1.dp.toPx(), alignY = 1f, color = humidityColor)
            label(measurer, "Humidity", text.axis, labelX, cy - 1.dp.toPx())
        }
    }
}

private val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** Formats a device-local clock time as "6:30 pm". */
internal fun clockLabel(epochMs: Long): String =
    ClockFormat.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())).lowercase(Locale.ENGLISH)

/** Clock labels under [plot] at round 15, 30 or 60 minute marks. */
private fun DrawScope.timeAxis(
    measurer: TextMeasurer,
    text: ChartText,
    plot: Rect,
    startMs: Long,
    endMs: Long,
    x: (Long) -> Float,
) {
    if (endMs <= startMs) return
    val minute = 60_000L
    val sample = measurer.width("12:30 pm", text.axis) + 14.dp.toPx()
    val maxTicks = max(1, (plot.width / sample).toInt())
    val step = listOf(15L, 30L, 60L, 120L).firstOrNull { (endMs - startMs) / (it * minute) <= maxTicks } ?: 120L
    var tick = ((startMs / (step * minute)) + 1) * step * minute
    val y = plot.bottom + 6.dp.toPx()
    while (tick < endMs) {
        val tx = x(tick)
        val labelText = clockLabel(tick)
        val width = measurer.width(labelText, text.axis)
        if (tx - width / 2f >= plot.left && tx + width / 2f <= plot.right + 20.dp.toPx()) {
            label(measurer, labelText, text.axis, tx, y, alignX = 0.5f)
        }
        tick += step * minute
    }
}

private fun weatherDescription(samples: List<WeatherSample>): String {
    val first = samples.firstOrNull() ?: return "No weather readings yet."
    val last = samples.last()
    return buildString {
        append("Weather from ").append(clockLabel(first.epochMs)).append(" to ").append(clockLabel(last.epochMs)).append(". ")
        last.trackTempC?.let { append(String.format(Locale.ROOT, "Track %.1f degrees", it)) }
        first.trackTempC?.let { append(String.format(Locale.ROOT, ", from %.1f. ", it)) }
        last.airTempC?.let { append(String.format(Locale.ROOT, "Air %.1f degrees. ", it)) }
        last.humidityPercent?.let { append(String.format(Locale.ROOT, "Humidity %.0f percent. ", it)) }
        if (samples.any { it.raining }) append("Rain recorded.")
    }
}
