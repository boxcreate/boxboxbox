package com.f1tracker.ui.games.pitstop

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The play field: the pit box seen from above with the car facing up the screen, a wheel station
 * (a timing meter that also carries the wheel's step) beside every wheel, and the release light in
 * front of the car. Everything is placed from [FieldGeometry], which also decides which quarter of
 * the field a touch belongs to.
 */

/** Flat colours of the field. */
internal object FieldColors {
    val asphalt = Color(0xFF141414)
    val boxFloor = Color(0xFF1A1A1A)
    val paint = Color.White.copy(alpha = 0.34f)
    val laneDash = Color.White.copy(alpha = 0.08f)
    val marker = Color(0xFFF2F2F2)
    val meterTrack = Color(0xFF2C2C2C)
    val meterDone = Color(0xFF1C4A2B)
    val lampHousing = Color(0xFF0B0B0B)
    val lampOff = Color(0xFF2A2A2A)
}

/** Where everything sits on a field of [width] by [height] pixels, with [dp] pixels per dp. */
internal class FieldGeometry(val width: Float, val height: Float, val dp: Float) {

    /** Room kept at the top for the instruction line. */
    private val topReserve: Float = 70f * dp

    /** Pixels per metre: the car stays narrow so the wheel stations beside it can be wide. */
    val scale: Float = minOf((height - topReserve) * 0.42f / CarSpec.LENGTH, width * 0.19f / (2f * CarSpec.HALF_WIDTH))

    val centerX: Float = width / 2f

    /** Metres from the front axle to the top of the release light, and to the end of the rear wing. */
    private val aboveAxle = CarSpec.NOSE + 1.3f
    private val belowAxle = CarSpec.WHEELBASE + CarSpec.TAIL + 0.1f

    /**
     * The line the front axle should stop on. The car and its light sit in the middle of the room
     * under the instruction line, with a run-up below for the car to come in on.
     */
    val markerY: Float = topReserve + ((height - topReserve) - (aboveAxle + belowAxle) * scale) * 0.5f + aboveAxle * scale

    /** The release light, in front of the nose. */
    val lightCenter: Offset = Offset(centerX, markerY - (CarSpec.NOSE + 0.95f) * scale)

    val gutter: Float = 10f * dp
    val stationHeight: Float = 42f * dp
    private val stationGap: Float = 10f * dp

    /** The screen position of a point [local] on the car (metres) when its front axle is [offsetM] past the line. */
    fun toScreen(offsetM: Double, local: Offset): Offset =
        Offset(centerX + local.x * scale, markerY - (offsetM.toFloat() + local.y) * scale)

    /** Between the front (top) and rear quarters of the screen: the middle of the wheelbase of a car [offsetM] past the line. */
    fun splitY(offsetM: Double): Float = toScreen(offsetM, Offset(0f, -CarSpec.WHEELBASE / 2f)).y

    /** The wheel station beside [corner]'s wheel, with the car's front axle [offsetM] past the line. */
    fun stationRect(corner: Corner, offsetM: Double): Rect {
        val wheelY = toScreen(offsetM, CarSpec.wheelCenter(corner)).y
        val inner = centerX - CarSpec.HALF_WIDTH * scale - stationGap
        val left = if (corner.onScreenLeft) gutter else width - inner
        val right = if (corner.onScreenLeft) inner else width - gutter
        return Rect(left, wheelY - stationHeight / 2f, right, wheelY + stationHeight / 2f)
    }

    /** The quarter of the field that fires [corner]'s gun, inset from the edges and the middle lines. */
    fun quarterRect(corner: Corner, offsetM: Double): Rect {
        val outer = 4f * dp
        val inner = 2f * dp
        val split = splitY(offsetM)
        val left = if (corner.onScreenLeft) outer else centerX + inner
        val right = if (corner.onScreenLeft) centerX - inner else width - outer
        val top = if (corner.front) outer else split + inner
        val bottom = if (corner.front) split - inner else height - outer
        return Rect(left, top, right, bottom)
    }

    /** The corner whose quarter holds [point], with the car [offsetM] past the line. */
    fun cornerAt(point: Offset, offsetM: Double): Corner =
        Corner.at(left = point.x < centerX, front = point.y < splitY(offsetM))
}

/**
 * Draws the lane, the box markings and the stop line. [emphasis] (0 to 1) fades the markings once
 * the car is on them, so the wheel stations are what the eye finds.
 */
internal fun DrawScope.drawPitBox(g: FieldGeometry, emphasis: Float) {
    drawRect(FieldColors.asphalt)
    val s = g.scale
    val boxTop = g.markerY - (CarSpec.NOSE + 0.35f) * s
    val boxBottom = g.markerY + (CarSpec.WHEELBASE + CarSpec.TAIL + 0.5f) * s
    val boxHalf = (CarSpec.HALF_WIDTH + 0.2f) * s
    drawRect(FieldColors.boxFloor, topLeft = Offset(g.centerX - boxHalf, boxTop), size = Size(boxHalf * 2f, boxBottom - boxTop))
    val a = emphasis.coerceIn(0f, 1f)
    if (a > 0f) {
        // The lane the car comes up, dashed.
        val dash = PathEffect.dashPathEffect(floatArrayOf(14f * g.dp, 12f * g.dp))
        for (x in listOf(g.centerX - boxHalf, g.centerX + boxHalf)) {
            drawLine(FieldColors.laneDash, Offset(x, boxBottom), Offset(x, g.height), 2f * g.dp, pathEffect = dash, alpha = a)
        }
        drawRect(
            FieldColors.paint,
            topLeft = Offset(g.centerX - boxHalf, boxTop),
            size = Size(boxHalf * 2f, boxBottom - boxTop),
            style = Stroke(width = 2f * g.dp),
            alpha = a,
        )
        // The tyre marks where each wheel should stand.
        Corner.entries.forEach { corner ->
            val center = g.toScreen(0.0, CarSpec.wheelCenter(corner))
            val tyre = CarSpec.tyreSize(corner)
            val w = (tyre.width + 0.12f) * s
            val h = (tyre.height + 0.12f) * s
            drawRect(
                FieldColors.paint,
                topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                size = Size(w, h),
                style = Stroke(width = 1.5f * g.dp),
                alpha = a,
            )
        }
    }
    // The stop line for the front axle, across the box.
    drawLine(
        FieldColors.marker,
        Offset(g.centerX - boxHalf, g.markerY),
        Offset(g.centerX + boxHalf, g.markerY),
        3f * g.dp,
        alpha = 0.35f + 0.65f * a,
    )
}

/** The release light: red while the crew works, green when the car may go, both dark before the stop. */
internal fun DrawScope.drawReleaseLight(g: FieldGeometry, red: Boolean, green: Boolean, redColor: Color, greenColor: Color) {
    val c = g.lightCenter
    val w = 66f * g.dp
    val h = 30f * g.dp
    drawRoundRect(FieldColors.lampHousing, topLeft = Offset(c.x - w / 2f, c.y - h / 2f), size = Size(w, h), cornerRadius = CornerRadius(h / 2f))
    val r = 9.5f * g.dp
    drawCircle(if (red) redColor else FieldColors.lampOff, radius = r, center = Offset(c.x - 15f * g.dp, c.y))
    drawCircle(if (green) greenColor else FieldColors.lampOff, radius = r, center = Offset(c.x + 15f * g.dp, c.y))
}

/** What a wheel station shows. */
internal enum class MeterMode { Hidden, Waiting, Live, Frozen, Slipped, Swap, Done }

/** Colours of the stations and their feedback, from the app's timing colours. */
internal class MeterPalette(
    val green: Color,
    val perfect: Color,
    val slip: Color,
    val lost: Color,
    val text: Color,
    val text2: Color,
)

/** A tap's verdict flashing on a station: [color] fills it with [text] for a moment, [progress] 1 when fresh. */
internal class StationFlash(val color: Color, val text: String, val progress: Float)

/**
 * One wheel's station in [rect]: the meter track with the green sweet spot around [target] and the
 * purple perfect band at its centre, the needle at [needle] (0 to 1), and the station's step
 * [label] on the left of the track, where the sweet spot never is. A fresh [flash] fills the
 * station with the verdict of the last tap; a done station shows [doneText].
 */
internal fun DrawScope.drawStation(
    g: FieldGeometry,
    rect: Rect,
    mode: MeterMode,
    target: Double,
    needle: Double,
    palette: MeterPalette,
    alpha: Float,
    measurer: TextMeasurer,
    label: String,
    labelStyle: TextStyle,
    flashStyle: TextStyle,
    flash: StationFlash? = null,
    doneText: String? = null,
) {
    if (mode == MeterMode.Hidden || alpha <= 0f) return
    val radius = CornerRadius(10f * g.dp)
    val pop = if (flash != null) 1f + 0.06f * flash.progress * flash.progress else 1f
    scale(pop, pivot = rect.center) {
        if (mode == MeterMode.Done) {
            drawRoundRect(FieldColors.meterDone, rect.topLeft, rect.size, radius, alpha = alpha)
            if (doneText != null) drawCentredText(measurer, doneText, rect.center, labelStyle.copy(color = palette.text), alpha)
        } else {
            val dim = when (mode) {
                MeterMode.Waiting, MeterMode.Swap -> 0.4f
                MeterMode.Slipped -> 0.55f
                else -> 1f
            }
            val a = alpha * dim
            drawRoundRect(FieldColors.meterTrack, rect.topLeft, rect.size, radius, alpha = alpha)
            val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(rect, radius)) }
            clipPath(shape) {
                val greenLeft = rect.left + rect.width * (target - PitStopRules.GREEN_HALF).toFloat()
                val greenRight = rect.left + rect.width * (target + PitStopRules.GREEN_HALF).toFloat()
                drawRect(palette.green, topLeft = Offset(greenLeft, rect.top), size = Size(greenRight - greenLeft, rect.height), alpha = 0.85f * a)
                val perfectLeft = rect.left + rect.width * (target - PitStopRules.PERFECT_HALF).toFloat()
                val perfectRight = rect.left + rect.width * (target + PitStopRules.PERFECT_HALF).toFloat()
                drawRect(palette.perfect, topLeft = Offset(perfectLeft, rect.top), size = Size(perfectRight - perfectLeft, rect.height), alpha = a)
            }
            val labelColor = if (mode == MeterMode.Live || mode == MeterMode.Frozen) palette.text else palette.text2
            drawEdgeText(measurer, label, rect.left + 10f * g.dp, rect.center.y, labelStyle.copy(color = labelColor), alpha = alpha)
            if (mode == MeterMode.Live || mode == MeterMode.Frozen) {
                val x = rect.left + rect.width * needle.toFloat().coerceIn(0f, 1f)
                val overhang = 6f * g.dp
                val top = Offset(x, rect.top - overhang)
                val bottom = Offset(x, rect.bottom + overhang)
                // A dark edge keeps the white needle clear over the green and the purple.
                drawLine(Color.Black, top, bottom, 8f * g.dp, cap = StrokeCap.Round, alpha = alpha)
                drawLine(palette.text, top, bottom, 4.5f * g.dp, cap = StrokeCap.Round, alpha = alpha)
            }
        }
        if (flash != null && flash.progress > 0f) {
            val strength = (flash.progress / 0.35f).coerceAtMost(1f)
            drawRoundRect(flash.color, rect.topLeft, rect.size, radius, alpha = alpha * strength)
            drawCentredText(measurer, flash.text, rect.center, flashStyle.copy(color = Color.Black), alpha * strength)
        }
    }
}

/** A spinning wheel gun on [center] while the gun runs: three short spokes turning at [turn] (0 to 1). */
internal fun DrawScope.drawGunSpin(center: Offset, radius: Float, turn: Float, color: Color, width: Float) {
    for (i in 0 until 3) {
        val angle = (turn + i / 3f) * 2f * PI.toFloat()
        val from = Offset(center.x + cos(angle) * radius * 0.45f, center.y + sin(angle) * radius * 0.45f)
        val to = Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
        drawLine(color, from, to, width, cap = StrokeCap.Round)
    }
}

/**
 * The four tap areas, drawn only when they help: a quarter brightens for a moment after a touch
 * ([flash], 0 to 1) and shows in [accent] while [highlight]ed (the practice stop's next wheel).
 */
internal fun DrawScope.drawQuarters(
    g: FieldGeometry,
    offsetM: Double,
    flash: (Corner) -> Float,
    highlight: (Corner) -> Float,
    accent: Color,
) {
    val radius = CornerRadius(18f * g.dp)
    Corner.entries.forEach { corner ->
        val rect = g.quarterRect(corner, offsetM)
        val touched = flash(corner)
        val lit = highlight(corner)
        if (touched > 0f) drawRoundRect(Color.White, rect.topLeft, rect.size, radius, alpha = 0.06f * touched)
        if (lit > 0f) {
            drawRoundRect(accent, rect.topLeft, rect.size, radius, alpha = 0.1f * lit)
            drawRoundRect(accent, rect.topLeft, rect.size, radius, alpha = lit, style = Stroke(width = 2.5f * g.dp))
        }
    }
}

/** A pointer for the practice stop: a triangle with its tip on [tip], pointing down (or up when [up]). */
internal fun DrawScope.drawPointer(tip: Offset, color: Color, dp: Float, up: Boolean = false) {
    val d = if (up) -1f else 1f
    val arrow = Path().apply {
        moveTo(tip.x - 11f * dp, tip.y - d * 14f * dp)
        lineTo(tip.x + 11f * dp, tip.y - d * 14f * dp)
        lineTo(tip.x, tip.y)
        close()
    }
    drawPath(arrow, Color.Black, style = Stroke(width = 3f * dp))
    drawPath(arrow, color)
}

/** Draws [text] centred on [center], kept between [minX] and [maxX]. */
internal fun DrawScope.drawCentredText(
    measurer: TextMeasurer,
    text: String,
    center: Offset,
    style: TextStyle,
    alpha: Float = 1f,
    minX: Float = Float.NEGATIVE_INFINITY,
    maxX: Float = Float.POSITIVE_INFINITY,
) {
    if (alpha <= 0f || text.isEmpty()) return
    val layout = measurer.measure(text, style.copy(textAlign = TextAlign.Center), maxLines = 1)
    val left = (center.x - layout.size.width / 2f).coerceAtMost(maxX - layout.size.width).coerceAtLeast(minX)
    drawText(
        layout,
        topLeft = Offset(left, center.y - layout.size.height / 2f),
        alpha = alpha,
    )
}

/** Draws [text] with its left edge on [x] ([alignRight] puts its right edge there), centred on [y]. */
internal fun DrawScope.drawEdgeText(
    measurer: TextMeasurer,
    text: String,
    x: Float,
    y: Float,
    style: TextStyle,
    alignRight: Boolean = false,
    alpha: Float = 1f,
) {
    if (alpha <= 0f || text.isEmpty()) return
    val layout = measurer.measure(text, style, maxLines = 1)
    val left = if (alignRight) x - layout.size.width else x
    drawText(layout, topLeft = Offset(left, y - layout.size.height / 2f), alpha = alpha)
}
