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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The play field: the pit box seen from above, the car, a timing meter beside every wheel, and the
 * release light in front of the car. Everything is placed from [FieldGeometry], which also decides
 * which quarter of the field a touch belongs to.
 */

/** Flat colours of the field. */
internal object FieldColors {
    val asphalt = Color(0xFF151515)
    val boxFloor = Color(0xFF1B1B1B)
    val paint = Color.White.copy(alpha = 0.34f)
    val laneDash = Color.White.copy(alpha = 0.09f)
    val marker = Color(0xFFF2F2F2)
    val meterTrack = Color(0xFF2B2B2B)
    val meterDone = Color(0xFF1F3A27)
    val lampHousing = Color(0xFF0B0B0B)
    val lampOff = Color(0xFF2A2A2A)
}

/** Where everything sits on a field of [width] by [height] pixels, with [dp] pixels per dp. */
internal class FieldGeometry(val width: Float, val height: Float, val dp: Float) {

    /** Pixels per metre: the car and its meters fit both the height and the width. */
    val scale: Float = minOf(height * 0.39f / CarSpec.LENGTH, width * 0.235f / (2f * CarSpec.HALF_WIDTH))

    val centerX: Float = width / 2f

    /** The line the front axle should stop on. The car's length is centred a little below the middle. */
    val markerY: Float = height * 0.55f + (CarSpec.WHEELBASE + CarSpec.TAIL - CarSpec.NOSE) / 2f * scale

    /** Between the front and rear quarters of the screen: the middle of the wheelbase of a car [offsetM] past the line. */
    fun splitY(offsetM: Double): Float = markerY + (offsetM.toFloat() - CarSpec.WHEELBASE / 2f) * scale

    /** The release light, in front of the nose. */
    val lightCenter: Offset = Offset(centerX, markerY + (CarSpec.NOSE + 0.95f) * scale)

    val gutter: Float = 14f * dp
    val meterHeight: Float = 34f * dp
    private val meterGap: Float = 18f * dp

    /** The screen position of a point [local] on the car (metres) when its front axle is [offsetM] past the line. */
    fun toScreen(offsetM: Double, local: Offset): Offset =
        Offset(centerX + local.x * scale, markerY + (offsetM.toFloat() + local.y) * scale)

    /** The meter beside [corner]'s wheel, with the car's front axle [offsetM] past the line. */
    fun meterRect(corner: Corner, offsetM: Double): Rect {
        val wheelY = toScreen(offsetM, CarSpec.wheelCenter(corner)).y
        val inner = centerX - CarSpec.HALF_WIDTH * scale - meterGap
        val left = if (corner.onScreenLeft) gutter else width - inner
        val right = if (corner.onScreenLeft) inner else width - gutter
        return Rect(left, wheelY - meterHeight / 2f, right, wheelY + meterHeight / 2f)
    }

    /** The quarter of the field that fires [corner]'s gun, inset from the edges and the middle lines. */
    fun quarterRect(corner: Corner, offsetM: Double): Rect {
        val outer = 6f * dp
        val inner = 3f * dp
        val split = splitY(offsetM)
        val left = if (corner.onScreenLeft) outer else centerX + inner
        val right = if (corner.onScreenLeft) centerX - inner else width - outer
        val top = if (corner.front) split + inner else outer
        val bottom = if (corner.front) height - outer else split - inner
        return Rect(left, top, right, bottom)
    }

    /** The corner whose quarter holds [point], with the car [offsetM] past the line. */
    fun cornerAt(point: Offset, offsetM: Double): Corner =
        Corner.at(left = point.x < centerX, front = point.y > splitY(offsetM))
}

/** Draws the lane, the box markings and the stop line. */
internal fun DrawScope.drawPitBox(g: FieldGeometry) {
    drawRect(FieldColors.asphalt)
    val s = g.scale
    val boxTop = g.markerY - (CarSpec.WHEELBASE + CarSpec.TAIL + 0.5f) * s
    val boxBottom = g.markerY + (CarSpec.NOSE + 0.35f) * s
    val boxHalf = (CarSpec.HALF_WIDTH + 0.2f) * s
    drawRect(FieldColors.boxFloor, topLeft = Offset(g.centerX - boxHalf, boxTop), size = Size(boxHalf * 2f, boxBottom - boxTop))
    // The lane the car comes down, dashed.
    val dash = PathEffect.dashPathEffect(floatArrayOf(14f * g.dp, 12f * g.dp))
    for (x in listOf(g.centerX - boxHalf, g.centerX + boxHalf)) {
        drawLine(FieldColors.laneDash, Offset(x, 0f), Offset(x, boxTop), 2f * g.dp, pathEffect = dash)
        drawLine(FieldColors.laneDash, Offset(x, boxBottom), Offset(x, g.height), 2f * g.dp, pathEffect = dash)
    }
    // Box outline and the tyre marks where each wheel should stand.
    drawRect(
        FieldColors.paint,
        topLeft = Offset(g.centerX - boxHalf, boxTop),
        size = Size(boxHalf * 2f, boxBottom - boxTop),
        style = Stroke(width = 2f * g.dp),
    )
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
        )
    }
    // The stop line for the front axle, across the box.
    drawLine(FieldColors.marker, Offset(g.centerX - boxHalf, g.markerY), Offset(g.centerX + boxHalf, g.markerY), 3f * g.dp)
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

/** What a meter shows. */
internal enum class MeterMode { Hidden, Waiting, Live, Frozen, Slipped, Swap, Done }

/** Colours of the meter and its feedback, from the app's timing colours. */
internal class MeterPalette(
    val green: Color,
    val perfect: Color,
    val slip: Color,
    val lost: Color,
    val text: Color,
    val text2: Color,
)

/**
 * One wheel's meter in [rect]: the track, the green sweet spot around [target] with the perfect band
 * at its centre, and the needle at [needle] (0 to 1), as [mode] says. [alpha] fades it in.
 */
internal fun DrawScope.drawMeter(
    g: FieldGeometry,
    rect: Rect,
    mode: MeterMode,
    target: Double,
    needle: Double,
    palette: MeterPalette,
    alpha: Float,
    flash: Color? = null,
    flashAlpha: Float = 0f,
) {
    if (mode == MeterMode.Hidden || alpha <= 0f) return
    val radius = CornerRadius(8f * g.dp)
    val dim = when (mode) {
        MeterMode.Waiting, MeterMode.Swap -> 0.45f
        MeterMode.Slipped -> 0.6f
        else -> 1f
    }
    val a = alpha * dim
    if (mode == MeterMode.Done) {
        drawRoundRect(FieldColors.meterDone, rect.topLeft, rect.size, radius, alpha = alpha)
        return
    }
    drawRoundRect(FieldColors.meterTrack, rect.topLeft, rect.size, radius, alpha = a)
    clipRect(rect.left, rect.top, rect.right, rect.bottom) {
        val greenLeft = rect.left + rect.width * (target - PitStopRules.GREEN_HALF).toFloat()
        val greenRight = rect.left + rect.width * (target + PitStopRules.GREEN_HALF).toFloat()
        drawRect(palette.green.copy(alpha = 0.6f), topLeft = Offset(greenLeft, rect.top), size = Size(greenRight - greenLeft, rect.height), alpha = a)
        val perfectLeft = rect.left + rect.width * (target - PitStopRules.PERFECT_HALF).toFloat()
        val perfectRight = rect.left + rect.width * (target + PitStopRules.PERFECT_HALF).toFloat()
        drawRect(palette.perfect, topLeft = Offset(perfectLeft, rect.top), size = Size(perfectRight - perfectLeft, rect.height), alpha = a)
        if (mode == MeterMode.Slipped) {
            drawRect(palette.slip.copy(alpha = 0.12f), rect.topLeft, rect.size, alpha = alpha)
        }
    }
    if (flash != null && flashAlpha > 0f) {
        drawRoundRect(flash, rect.topLeft, rect.size, radius, alpha = flashAlpha * alpha, style = Stroke(width = 2.5f * g.dp))
    }
    if (mode == MeterMode.Live || mode == MeterMode.Frozen) {
        val x = rect.left + rect.width * needle.toFloat().coerceIn(0f, 1f)
        val overhang = 5f * g.dp
        val top = Offset(x, rect.top - overhang)
        val bottom = Offset(x, rect.bottom + overhang)
        // A dark edge keeps the white needle clear over the green and the purple.
        drawLine(Color.Black, top, bottom, 6f * g.dp, cap = StrokeCap.Round, alpha = alpha)
        drawLine(palette.text, top, bottom, 3f * g.dp, cap = StrokeCap.Round, alpha = alpha)
        val head = Path().apply {
            moveTo(x - 7f * g.dp, rect.top - overhang - 8f * g.dp)
            lineTo(x + 7f * g.dp, rect.top - overhang - 8f * g.dp)
            lineTo(x, rect.top - overhang + 1f * g.dp)
            close()
        }
        drawPath(head, Color.Black, alpha = alpha, style = Stroke(width = 3f * g.dp))
        drawPath(head, palette.text, alpha = alpha)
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

/** Draws [text] centred on [center]. */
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

/**
 * The four tap areas: each quarter of the field faintly outlined, brighter for a moment after a
 * touch ([flash], 0 to 1) and in [accent] while [highlight]ed (the practice stop's next wheel).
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
        val lit = highlight(corner)
        drawRoundRect(Color.White, rect.topLeft, rect.size, radius, alpha = 0.025f + 0.07f * flash(corner))
        if (lit > 0f) drawRoundRect(accent, rect.topLeft, rect.size, radius, alpha = 0.12f * lit)
        drawRoundRect(Color.White, rect.topLeft, rect.size, radius, alpha = 0.08f, style = Stroke(width = 1f * g.dp))
        if (lit > 0f) drawRoundRect(accent, rect.topLeft, rect.size, radius, alpha = lit, style = Stroke(width = 2.5f * g.dp))
    }
}

/** A pointer for the practice stop: a triangle pointing down with its tip on [tip]. */
internal fun DrawScope.drawPointer(tip: Offset, color: Color, dp: Float) {
    val arrow = Path().apply {
        moveTo(tip.x - 11f * dp, tip.y - 14f * dp)
        lineTo(tip.x + 11f * dp, tip.y - 14f * dp)
        lineTo(tip.x, tip.y)
        close()
    }
    drawPath(arrow, Color.Black, style = Stroke(width = 3f * dp))
    drawPath(arrow, color)
}
