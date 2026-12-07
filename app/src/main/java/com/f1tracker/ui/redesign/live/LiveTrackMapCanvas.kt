package com.f1tracker.ui.redesign.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.live.TrackMapSnapshot
import com.f1tracker.data.live.TrackPlacement
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipSize
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.components.TyreBadge
import com.f1tracker.ui.design.quietClickable
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Side margin of the map; tight so the circuit is as large as the screen allows. */
internal val MapGutter = 6.dp

private val MapInsetX = 14.dp
private val MapInsetY = 18.dp
private val TrackWidth = 9.dp
private val DotRadius = 5.5.dp
private val LeaderDotRadius = 7.dp
private val PitDotRadius = 4.5.dp
private val DotOutline = 1.75.dp
private val LabelGap = 3.dp
private val TapRadius = 24.dp
private const val FRAME_MS = 100L

/** A car at one frame of the map: where along the lap (or in which pit slot) it is drawn. */
@Immutable
internal class FrameCar(
    val racingNumber: String,
    /** Lap-distance fraction from the timing line. */
    val distance: Double,
    val placement: TrackPlacement,
    /** Order in the pit lane marker, for cars in the pit lane. */
    val pitSlot: Int,
)

/** Positions of every car at one frame. */
@Immutable
internal class TrackFrame(val cars: List<FrameCar>) {
    companion object {
        val EMPTY = TrackFrame(emptyList())
    }
}

/**
 * Turns snapshots into frames. Cars ease towards their estimated point instead of jumping when a
 * mini sector arrives earlier than expected, never step backwards by small amounts, and snap
 * when the estimate moves far (first sighting, pit exit).
 */
internal class TrackMotion {
    private val shown = HashMap<String, Double>()

    fun frame(snapshot: TrackMapSnapshot?, model: TrackMapModel?, nowMs: Long, order: List<String>): TrackFrame {
        if (snapshot == null || model == null) return TrackFrame.EMPTY
        val pitOrder = order.filter { snapshot.cars[it]?.placement == TrackPlacement.PIT_LANE }
        val cars = ArrayList<FrameCar>(snapshot.cars.size)
        snapshot.cars.values.forEach { car ->
            when (car.placement) {
                TrackPlacement.TRACK -> {
                    val fraction = snapshot.timeFraction(car, nowMs) ?: return@forEach
                    val target = model.distanceMap.distance(fraction)
                    cars += FrameCar(car.racingNumber, ease(car.racingNumber, target), car.placement, -1)
                }
                TrackPlacement.OUT -> {
                    shown.remove(car.racingNumber)
                    val fraction = car.restFraction ?: return@forEach
                    cars += FrameCar(car.racingNumber, model.distanceMap.distance(fraction), car.placement, -1)
                }
                TrackPlacement.PIT_LANE -> {
                    shown.remove(car.racingNumber)
                    cars += FrameCar(car.racingNumber, 0.0, car.placement, pitOrder.indexOf(car.racingNumber).coerceAtLeast(0))
                }
            }
        }
        return TrackFrame(cars)
    }

    private fun ease(number: String, target: Double): Double {
        val previous = shown[number]
        val next = if (previous == null) {
            target
        } else {
            var delta = target - previous
            if (delta > 0.5) delta -= 1.0
            if (delta < -0.5) delta += 1.0
            when {
                abs(delta) > SNAP_SHARE -> target
                delta < 0 -> previous
                else -> previous + delta * EASE
            }
        }
        val wrapped = next - kotlin.math.floor(next)
        shown[number] = wrapped
        return wrapped
    }

    private companion object {
        const val SNAP_SHARE = 0.05
        const val EASE = 0.5
    }
}

/**
 * Pixel geometry of the map for one size: the fitted outline, the track path, sector ticks,
 * start line, pit lane marker and sector labels. Built once per size and circuit.
 */
internal class MapScene(
    val model: TrackMapModel,
    val width: Float,
    val height: Float,
    density: Density,
) {
    private val outline = model.circuit.outline
    private val rect: Rect
    val trackWidth: Float
    val dotRadius: Float
    val leaderRadius: Float
    val pitRadius: Float
    val outlineWidth: Float
    val labelGap: Float
    val trackPath = Path()
    val pointsX: FloatArray
    val pointsY: FloatArray
    private val centre: Offset
    val sectorTicks: List<Pair<Offset, Offset>>
    val sectorLabelPoints: List<Offset>
    val startLine: Pair<Offset, Offset>
    val chevron = Path()
    private val pitSide: Float
    private val pitOffset: Float
    private val pitSpacing: Float
    private val perimeter: Float
    val pitLabelAnchor: Offset
    val pitLinePath = Path()

    init {
        with(density) {
            trackWidth = TrackWidth.toPx()
            dotRadius = DotRadius.toPx()
            leaderRadius = LeaderDotRadius.toPx()
            pitRadius = PitDotRadius.toPx()
            outlineWidth = DotOutline.toPx()
            labelGap = LabelGap.toPx()
            val insetX = MapInsetX.toPx()
            val insetY = MapInsetY.toPx()
            val availableW = (width - insetX * 2).coerceAtLeast(1f)
            val availableH = (height - insetY * 2).coerceAtLeast(1f)
            val aspect = outline.aspectRatio
            val fitted = if (availableW / availableH > aspect) Size(availableH * aspect, availableH) else Size(availableW, availableW / aspect)
            rect = Rect(Offset((width - fitted.width) / 2f, (height - fitted.height) / 2f), fitted)
            pointsX = FloatArray(outline.size) { rect.left + outline.point(it).x * rect.width }
            pointsY = FloatArray(outline.size) { rect.top + outline.point(it).y * rect.height }
            centre = rect.center
            trackPath.moveTo(pointsX[0], pointsY[0])
            for (i in 1 until outline.size) trackPath.lineTo(pointsX[i], pointsY[i])
            trackPath.close()
            var length = 0f
            for (i in pointsX.indices) {
                val j = (i + 1) % pointsX.size
                length += hypot(pointsX[j] - pointsX[i], pointsY[j] - pointsY[i])
            }
            perimeter = length.coerceAtLeast(1f)

            val half = trackWidth / 2f + 1.5f
            sectorTicks = model.sectorEnds.map { end -> tickAt(end, half) }
            val bounds = listOf(0.0) + model.sectorEnds + 1.0
            sectorLabelPoints = if (model.sectorEnds.isEmpty()) {
                emptyList()
            } else {
                bounds.zipWithNext().map { (a, b) ->
                    val mid = (a + b) / 2
                    point(mid) + normal(mid) * (trackWidth / 2f + 10.dp.toPx())
                }
            }
            startLine = tickAt(0.0, trackWidth / 2f + 4.dp.toPx())

            // A small chevron on the track just after the line shows the direction of travel.
            val tip = point(0.018)
            val tangent = tangent(0.018)
            val side = Offset(-tangent.y, tangent.x)
            val size = 3.2.dp.toPx()
            chevron.moveTo(tip.x + tangent.x * size, tip.y + tangent.y * size)
            chevron.lineTo(tip.x - tangent.x * size + side.x * size, tip.y - tangent.y * size + side.y * size)
            chevron.lineTo(tip.x - tangent.x * size * 0.35f, tip.y - tangent.y * size * 0.35f)
            chevron.lineTo(tip.x - tangent.x * size - side.x * size, tip.y - tangent.y * size - side.y * size)
            chevron.close()

            // The pit lane marker runs beside the main straight, on the side with more room.
            pitOffset = trackWidth / 2f + 9.dp.toPx()
            pitSpacing = pitRadius * 2f + 3.dp.toPx()
            pitSide = if (clearance(1f) >= clearance(-1f)) 1f else -1f
            val first = pitPoint(0)
            pitLinePath.moveTo(first.x, first.y)
            for (slot in 1 until PIT_MARKER_SLOTS) pitPoint(slot).let { pitLinePath.lineTo(it.x, it.y) }
            pitLabelAnchor = pitPoint(PIT_MARKER_SLOTS - 1)
        }
    }

    /** Pixel point at lap-distance fraction [distance]. */
    fun point(distance: Double): Offset = outline.pointAt(distance).let { Offset(rect.left + it.x * rect.width, rect.top + it.y * rect.height) }

    /** Unit tangent in the racing direction at [distance]. */
    fun tangent(distance: Double): Offset {
        val a = point(distance - 0.003)
        val b = point(distance + 0.003)
        val length = hypot(b.x - a.x, b.y - a.y).takeIf { it > 0 } ?: return Offset(1f, 0f)
        return Offset((b.x - a.x) / length, (b.y - a.y) / length)
    }

    /** Unit normal at [distance], pointing away from the middle of the circuit. */
    fun normal(distance: Double): Offset {
        val t = tangent(distance)
        val n = Offset(-t.y, t.x)
        val p = point(distance)
        return if ((p.x - centre.x) * n.x + (p.y - centre.y) * n.y >= 0) n else Offset(-n.x, -n.y)
    }

    /** Pixel point of a car in [frame] slot terms. */
    fun position(car: FrameCar): Offset =
        if (car.placement == TrackPlacement.PIT_LANE) pitPoint(min(car.pitSlot, PIT_MARKER_SLOTS - 1)) else point(car.distance)

    /** Slot [slot] of the pit lane marker, counted back from the pit exit end. */
    fun pitPoint(slot: Int): Offset {
        val distance = PIT_MARKER_END - slot * (pitSpacing / perimeter)
        return point(distance) + normal(distance) * (pitOffset * pitSide)
    }

    /** Smallest distance from the pit marker on [side] to any far part of the track. */
    private fun clearance(side: Float): Float {
        var best = Float.MAX_VALUE
        for (k in 0 until 4) {
            val distance = PIT_MARKER_END - k * 0.012
            val p = point(distance) + normal(distance) * (pitOffset * 1.6f * side)
            if (p.x < 0 || p.y < 0 || p.x > width || p.y > height) return 0f
            for (i in pointsX.indices) {
                val share = i.toDouble() / pointsX.size
                val apart = abs(share - distance).let { min(it, 1 - it) }
                if (apart < 0.06) continue
                best = min(best, hypot(pointsX[i] - p.x, pointsY[i] - p.y))
            }
        }
        return best
    }

    private fun tickAt(distance: Double, half: Float): Pair<Offset, Offset> {
        val p = point(distance)
        val n = normal(distance)
        return (p - n * half) to (p + n * half)
    }

    /** Car under [tap], if any, from the cars of [frame]. */
    fun carAt(tap: Offset, frame: TrackFrame, radius: Float): String? =
        frame.cars
            .map { it to position(it) }
            .minByOrNull { (_, p) -> hypot(p.x - tap.x, p.y - tap.y) }
            ?.takeIf { (_, p) -> hypot(p.x - tap.x, p.y - tap.y) <= radius }
            ?.first?.racingNumber

    companion object {
        /** Lap-distance fraction at which the pit lane marker ends (shortly after the line). */
        const val PIT_MARKER_END = 0.03

        /** Slots drawn as the pit lane marker line. */
        const val PIT_MARKER_SLOTS = 6
    }
}

/**
 * The live map: the circuit with every car, status tint, selected-car labels and the empty state.
 * Positions come from [snapshot] at [FRAME_MS] intervals and are read only in the draw and
 * placement phases, so moving cars never recompose this composable.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun TrackMapPanel(
    model: TrackMapModel,
    styles: TrackMapStyles,
    status: TrackMapStatus,
    selection: TrackSelection,
    selected: SelectedCars,
    hasPositions: Boolean,
    snapshot: () -> TrackMapSnapshot?,
    onCarTap: (String) -> Unit,
    onBackgroundTap: () -> Unit,
    onOpenDriver: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val density = LocalDensity.current
    val frame = remember { mutableStateOf(TrackFrame.EMPTY) }
    val motion = remember { TrackMotion() }
    val currentModel by rememberUpdatedState(model)
    val currentOrder by rememberUpdatedState(styles.order)
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentCarTap by rememberUpdatedState(onCarTap)
    val currentBackgroundTap by rememberUpdatedState(onBackgroundTap)
    LaunchedEffect(Unit) {
        while (true) {
            // Waiting for a frame pauses the loop while the app is in the background.
            withFrameMillis { }
            frame.value = motion.frame(currentSnapshot(), currentModel, System.currentTimeMillis(), currentOrder)
            delay(FRAME_MS)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(horizontal = MapGutter)) {
        val widthPx = constraints.maxWidth.toFloat()
        val aspect = model.circuit.outline.aspectRatio
        val heightPx = with(density) {
            val inner = (widthPx - MapInsetX.toPx() * 2) / aspect + MapInsetY.toPx() * 2
            inner.coerceIn(widthPx * 0.5f, widthPx * 1.15f)
        }
        val heightDp = with(density) { heightPx.toDp() }
        val scene = remember(model, widthPx, heightPx, density) { MapScene(model, widthPx, heightPx, density) }
        val measurer = rememberTextMeasurer(cacheSize = 48)
        val codeStyle = type.timingCode.copy(fontSize = 10.sp, lineHeight = 12.sp, color = colors.text)
        val codes = remember(styles, measurer, codeStyle) {
            styles.cars.mapValues { (_, style) -> measurer.measure(style.code, codeStyle) }
        }
        val faintStyle = type.tiny.copy(fontSize = 9.sp, lineHeight = 11.sp, color = colors.textFaint)
        val sectorLabels = remember(measurer, faintStyle, scene) {
            scene.sectorLabelPoints.indices.map { measurer.measure("S${it + 1}", faintStyle) }
        }
        val pitStyle = faintStyle.copy(color = colors.pit)
        val labelSides = remember { HashMap<String, Int>() }
        val description = remember(styles, hasPositions) {
            if (!hasPositions) "Track map. No positions yet." else "Track map with ${styles.cars.size} cars. Tap a car to show its position, gap and tyre."
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp)
                .semantics { contentDescription = description },
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(scene) {
                        detectTapGestures { tap ->
                            val hit = scene.carAt(tap, frame.value, TapRadius.toPx())
                            if (hit != null) currentCarTap(hit) else currentBackgroundTap()
                        }
                    }
                    .drawWithCache {
                        val trackStroke = Stroke(width = scene.trackWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx()))
                        val pitStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        onDrawBehind {
                            drawTrack(scene, colors, status, trackStroke, dash)
                            // Fixed texts on the map; driver codes are kept clear of them.
                            val fixedLabels = ArrayList<Rect>(4)
                            scene.sectorLabelPoints.forEachIndexed { i, p ->
                                val text = sectorLabels.getOrNull(i) ?: return@forEachIndexed
                                val topLeft = Offset(p.x - text.size.width / 2f, p.y - text.size.height / 2f)
                                drawText(text, topLeft = topLeft)
                                fixedLabels += Rect(topLeft, Size(text.size.width.toFloat(), text.size.height.toFloat()))
                            }
                            drawPath(scene.pitLinePath, colors.raised, style = pitStroke)
                            // Pit lane cars beyond the marker's slots are counted in its label.
                            val inPit = frame.value.cars.count { it.placement == TrackPlacement.PIT_LANE }
                            val hidden = inPit - MapScene.PIT_MARKER_SLOTS
                            val pitLabel = measurer.measure(if (hidden > 0) "Pit +$hidden" else "Pit", pitStyle)
                            val pitTopLeft = scene.pitLabelAnchor + Offset(-pitLabel.size.width / 2f, scene.pitRadius + 2.dp.toPx())
                            drawText(pitLabel, topLeft = pitTopLeft)
                            fixedLabels += Rect(pitTopLeft, Size(pitLabel.size.width.toFloat(), pitLabel.size.height.toFloat()))
                            drawCars(scene, frame.value, styles, selection, codes, colors, labelSides, fixedLabels)
                        }
                    },
            )

            if (!hasPositions) {
                Text(
                    text = "The map starts when cars complete their first mini sectors.",
                    style = type.label,
                    color = colors.text2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.ground.copy(alpha = 0.82f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            selected.cars.forEach { car ->
                SelectedCarLabel(
                    car = car,
                    frame = frame,
                    scene = scene,
                    onClick = { onOpenDriver(car.racingNumber) },
                )
            }
        }
    }
}

/**
 * Track status above the map while it is not green, for example "Yellow flag in sector 15";
 * the circuit itself is tinted to match.
 */
@Composable
internal fun TrackStatusRow(status: TrackMapStatus, modifier: Modifier = Modifier) {
    val label = status.label ?: return
    val colors = BoxTheme.colors
    PillChip(
        text = label,
        accent = if (status.tint == TrackTint.RED) colors.live else colors.yellow,
        size = PillChipSize.Small,
        showDot = true,
        modifier = modifier,
    )
}

/** Selected cars with the data their labels show. */
@Immutable
internal data class SelectedCars(val cars: List<TrackMapCar> = emptyList())

/**
 * Label of a selected car: team bar, position, code, gap and tyre, placed above the car (below
 * when there is no room) in the placement phase so it follows the car without recomposition.
 */
@Composable
private fun SelectedCarLabel(
    car: TrackMapCar,
    frame: MutableState<TrackFrame>,
    scene: MapScene,
    onClick: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    var size by remember { mutableStateOf(IntSize.Zero) }
    val shape = RoundedCornerShape(9.dp)
    val density = LocalDensity.current
    val lift = with(density) { 10.dp.toPx() }
    val margin = with(density) { 2.dp.toPx() }
    Row(
        modifier = Modifier
            .onSizeChanged { size = it }
            .offset {
                val dot = frame.value.cars.firstOrNull { it.racingNumber == car.racingNumber }?.let(scene::position)
                if (dot == null || size == IntSize.Zero) {
                    IntOffset(-10_000, -10_000)
                } else {
                    val x = (dot.x - size.width / 2f).coerceIn(margin, max(margin, scene.width - size.width - margin))
                    val above = dot.y - lift - size.height
                    val y = if (above >= margin) above else dot.y + lift
                    IntOffset(x.roundToInt(), y.roundToInt())
                }
            }
            .quietClickable(onClickLabel = "Open ${car.code}", role = Role.Button, onClick = onClick)
            .clip(shape)
            .background(colors.raised)
            .border(1.dp, colors.markerOutline, shape)
            .height(30.dp)
            .padding(start = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TeamBar(color = car.color.orTeamFallback(), height = 18.dp, width = 3.dp)
        car.position?.let { Text("P$it", style = type.timingSmall.copy(fontSize = 11.sp), color = colors.text2) }
        Text(car.code, style = type.timingCode.copy(fontSize = 13.sp), color = colors.text)
        val gap = when (car.placement) {
            TrackPlacement.PIT_LANE -> if (car.pitExit) "Pit exit" else "In pit"
            TrackPlacement.OUT -> "Out"
            TrackPlacement.TRACK -> car.gap
        }
        gap?.let { Text(it, style = type.timingSmall.copy(fontSize = 11.sp), color = colors.text2, maxLines = 1) }
        car.tyre?.let { compound ->
            TyreBadge(compound = compound, size = 16.dp)
            car.tyreAge?.let { Text("$it", style = type.timingSmall.copy(fontSize = 11.sp), color = colors.text3) }
        }
    }
}

// Drawing.

private fun DrawScope.drawTrack(scene: MapScene, colors: BoxColors, status: TrackMapStatus, stroke: Stroke, dash: PathEffect) {
    drawPath(scene.trackPath, colors.raised, style = stroke)
    val tint: Color? = when (status.tint) {
        TrackTint.NONE -> null
        TrackTint.YELLOW -> colors.yellow.copy(alpha = 0.22f)
        TrackTint.DOUBLE_YELLOW -> colors.yellow.copy(alpha = 0.34f)
        TrackTint.SAFETY_CAR, TrackTint.VSC -> colors.yellow.copy(alpha = 0.5f)
        TrackTint.VSC_ENDING -> colors.yellow.copy(alpha = 0.3f)
        TrackTint.RED -> colors.live.copy(alpha = 0.55f)
    }
    if (tint != null) {
        val dashed = status.tint == TrackTint.VSC || status.tint == TrackTint.VSC_ENDING
        drawPath(scene.trackPath, tint, style = if (dashed) Stroke(stroke.width, cap = StrokeCap.Butt, join = StrokeJoin.Round, pathEffect = dash) else stroke)
    }
    // Sector boundaries are cut into the track; the timing line is a white bar.
    scene.sectorTicks.forEach { (a, b) -> drawLine(colors.ground, a, b, strokeWidth = 2.5.dp.toPx()) }
    drawLine(colors.text, scene.startLine.first, scene.startLine.second, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    drawPath(scene.chevron, colors.text3)
}

@OptIn(ExperimentalTextApi::class)
private fun DrawScope.drawCars(
    scene: MapScene,
    frame: TrackFrame,
    styles: TrackMapStyles,
    selection: TrackSelection,
    codes: Map<String, TextLayoutResult>,
    colors: BoxColors,
    labelSides: HashMap<String, Int>,
    fixedLabels: List<Rect>,
) {
    val leader = styles.leader
    // Leader drawn last so it sits on top; retired cars first, greyed.
    val ordered = frame.cars.filter { it.placement != TrackPlacement.PIT_LANE || it.pitSlot < MapScene.PIT_MARKER_SLOTS }.sortedWith(
        compareBy<FrameCar>({ it.placement != TrackPlacement.OUT }, { -(styles.cars[it.racingNumber]?.position ?: 99) }),
    )
    val points = ordered.map { it to scene.position(it) }
    points.forEach { (car, p) ->
        val style = styles.cars[car.racingNumber]
        val radius = when {
            car.placement == TrackPlacement.PIT_LANE -> scene.pitRadius
            car.racingNumber == leader -> scene.leaderRadius
            else -> scene.dotRadius
        }
        drawCircle(colors.ground, radius + scene.outlineWidth, p)
        if (car.placement == TrackPlacement.OUT) {
            // Retired and stopped cars are hollow, so they never read as a grey team colour.
            drawCircle(colors.textFaint, radius - scene.outlineWidth / 2f, p, style = Stroke(scene.outlineWidth))
        } else {
            drawCircle(teamColor(style, colors), radius, p)
        }
        if (car.racingNumber in selection) {
            drawCircle(colors.text, radius + scene.outlineWidth + 2.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
        }
    }
    drawLabels(scene, points, styles, selection, codes, colors, labelSides, fixedLabels)
}

/**
 * Places driver codes next to the top ten cars on track, best placed car first, so that no two
 * labels ever overlap and no label covers the sector or pit texts. Each label tries ten spots
 * around its dot (the outside of the track first), then the same spots further out with a thin
 * line back to the dot. Among the spots that are free, it takes the one that covers the fewest
 * cars and the least track, keeping its previous spot when that is still good so labels do not
 * jump. A label with no free spot is left out; only the leader's is always drawn.
 */
@OptIn(ExperimentalTextApi::class)
private fun DrawScope.drawLabels(
    scene: MapScene,
    points: List<Pair<FrameCar, Offset>>,
    styles: TrackMapStyles,
    selection: TrackSelection,
    codes: Map<String, TextLayoutResult>,
    colors: BoxColors,
    labelSides: HashMap<String, Int>,
    fixedLabels: List<Rect>,
) {
    val padX = 3.5.dp.toPx()
    val padY = 1.5.dp.toPx()
    val corner = 3.dp.toPx()
    val stripe = 2.dp.toPx()
    val stripeInset = 2.dp.toPx()
    val clearance = 2.dp.toPx()
    val farReach = 12.dp.toPx()
    val tether = 1.dp.toPx()
    val leader = styles.leader
    val candidates = points
        .filter { (car, _) ->
            val position = styles.cars[car.racingNumber]?.position
            car.placement == TrackPlacement.TRACK && car.racingNumber !in selection && position != null && position <= LABELLED_CARS
        }
        .sortedBy { (car, _) -> styles.cars[car.racingNumber]?.position ?: 99 }
    val placed = ArrayList<Rect>()
    val dots = points.map { (car, p) ->
        val radius = when {
            car.placement == TrackPlacement.PIT_LANE -> scene.pitRadius
            car.racingNumber == leader -> scene.leaderRadius
            else -> scene.dotRadius
        } + scene.outlineWidth
        car.racingNumber to Rect(p.x - radius, p.y - radius, p.x + radius, p.y + radius)
    }
    candidates.forEach { (car, p) ->
        val text = codes[car.racingNumber] ?: return@forEach
        val w = text.size.width + padX * 2 + stripe
        val h = text.size.height + padY * 2
        val n = scene.normal(car.distance)
        val t = Offset(-n.y, n.x)
        val directions = listOf(
            n, -n, n + t, n - t, -n + t, -n - t,
            Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, -1f), Offset(0f, 1f),
        )
        val dotRadius = (if (car.racingNumber == leader) scene.leaderRadius else scene.dotRadius) + scene.outlineWidth
        var bestRect: Rect? = null
        var bestCost = Float.MAX_VALUE
        var bestIndex = 0
        var fallbackRect: Rect? = null
        var fallbackCost = Float.MAX_VALUE
        for (ring in 0..1) {
            val r = dotRadius + scene.labelGap + ring * farReach
            directions.forEachIndexed { d, dir ->
                val index = ring * directions.size + d
                // Scaled so the stronger axis is ±1: the label then clears the dot's bounding
                // square on that axis whatever the angle.
                val m = max(abs(dir.x), abs(dir.y)).takeIf { it > 0f } ?: return@forEachIndexed
                val sx = dir.x / m
                val sy = dir.y / m
                val c = p + Offset(sx * (r + w / 2f), sy * (r + h / 2f))
                val rect = Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f)
                if (rect.left < 0 || rect.top < 0 || rect.right > scene.width || rect.bottom > scene.height) return@forEachIndexed
                var cost = index + ring * 20f
                dots.forEach { (number, dot) -> if (number != car.racingNumber && dot.overlaps(rect)) cost += 40f }
                for (i in scene.pointsX.indices step 2) {
                    if (rect.contains(Offset(scene.pointsX[i], scene.pointsY[i]))) cost += 3f
                }
                if (labelSides[car.racingNumber] == index) cost -= 12f
                if (cost < fallbackCost) {
                    fallbackCost = cost
                    fallbackRect = rect
                }
                val padded = rect.inflate(clearance)
                if (placed.any { it.overlaps(padded) } || fixedLabels.any { it.overlaps(padded) }) return@forEachIndexed
                if (cost < bestCost) {
                    bestCost = cost
                    bestRect = rect
                    bestIndex = index
                }
            }
        }
        val rect = bestRect ?: (if (car.racingNumber == leader) fallbackRect else null) ?: return@forEach
        labelSides[car.racingNumber] = bestIndex
        placed += rect
        val team = teamColor(styles.cars[car.racingNumber], colors)
        if (bestIndex >= directions.size) {
            // Far labels keep a thin line back to their car.
            val target = Offset(p.x.coerceIn(rect.left, rect.right), p.y.coerceIn(rect.top, rect.bottom))
            val gap = target - p
            val length = hypot(gap.x, gap.y)
            if (length > dotRadius) {
                drawLine(
                    color = team.copy(alpha = 0.7f),
                    start = p + gap * (dotRadius / length),
                    end = target,
                    strokeWidth = tether,
                    cap = StrokeCap.Round,
                )
            }
        }
        drawRoundRect(
            color = colors.ground.copy(alpha = 0.85f),
            topLeft = rect.topLeft,
            size = rect.size,
            cornerRadius = CornerRadius(corner, corner),
        )
        // A team-colour edge ties the label to its dot when cars run close together.
        drawRoundRect(
            color = team,
            topLeft = Offset(rect.left + stripeInset, rect.top + stripeInset),
            size = Size(stripe, rect.height - stripeInset * 2),
            cornerRadius = CornerRadius(stripe / 2f, stripe / 2f),
        )
        drawText(text, topLeft = Offset(rect.left + padX + stripe, rect.top + padY))
    }
}

private fun teamColor(style: TrackCarStyle?, colors: BoxColors): Color =
    style?.color?.takeIf { it != Color.Unspecified } ?: colors.text3

/** Cars on track whose codes are drawn on the map. */
private const val LABELLED_CARS = 10

/** Height reserved for the map before the circuit loads, as a share of the width. */
internal const val MAP_PLACEHOLDER_RATIO = 0.56f

/** Placeholder of the map while the circuit loads or when it is unavailable. */
@Composable
internal fun TrackMapPlaceholder(message: String, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(horizontal = MapGutter)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(maxWidth * MAP_PLACEHOLDER_RATIO),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = message, style = BoxTheme.type.label, color = colors.text3, textAlign = TextAlign.Center)
        }
    }
}
