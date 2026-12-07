package com.f1tracker.ui.games.pitstop

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp

/*
 * A top-down Formula 1 car, drawn in metres: x across the car (0 on the centre line, the car's left
 * negative), y along it with the front axle at 0 and the nose towards positive y. The caller scales
 * one metre to pixels and says whether the nose points up the screen.
 */

/** Car dimensions in metres. */
internal object CarSpec {
    const val WHEELBASE = 3.4f
    const val NOSE = 1.06f
    const val TAIL = 0.6f
    const val FRONT_TRACK = 0.79f
    const val REAR_TRACK = 0.75f
    const val FRONT_TYRE_WIDTH = 0.32f
    const val REAR_TYRE_WIDTH = 0.40f
    const val TYRE_LENGTH = 0.70f

    /** Half the car's width over the outer faces of the tyres. */
    const val HALF_WIDTH = 0.95f

    /** Overall length, from the rear wing to the nose. */
    const val LENGTH = WHEELBASE + NOSE + TAIL

    /** The centre of a corner's tyre in car metres. */
    fun wheelCenter(corner: Corner): Offset {
        // The car faces up the screen, so its left-hand side is on the left (negative x).
        val side = if (corner.onScreenLeft) -1f else 1f
        return if (corner.front) Offset(side * FRONT_TRACK, 0f) else Offset(side * REAR_TRACK, -WHEELBASE)
    }

    fun tyreSize(corner: Corner): Size =
        Size(if (corner.front) FRONT_TYRE_WIDTH else REAR_TYRE_WIDTH, TYRE_LENGTH)
}

/** Flat colours of the car. */
internal class CarLivery(val body: Color) {
    val shade: Color = lerp(body, Color.Black, 0.28f)
    val carbon = Color(0xFF101010)
    val floor = Color(0xFF0B0B0B)
    val cockpit = Color(0xFF050505)
    val tyre = Color(0xFF060606)
    val tyreEdge = Color(0xFF333333)
    val helmet = Color(0xFFF2F2F2)
    val visor = Color(0xFF1A1A1A)
}

/** How one wheel is drawn: [slide] moves it outwards (0 in place, 1 fully off), [fresh] picks the new tyre. */
internal data class WheelLook(val slide: Float = 0f, val alpha: Float = 1f, val fresh: Boolean = false)

private val bodyOutline: Path by lazy {
    // The right half of the body (positive x), from the nose back to the gearbox, mirrored.
    val half = listOf(
        0.06f to 1.0f, 0.09f to 0.7f, 0.13f to 0.35f, 0.17f to 0.0f, 0.21f to -0.35f,
        0.24f to -0.56f, 0.42f to -0.72f, 0.63f to -0.84f, 0.68f to -1.0f, 0.68f to -1.48f,
        0.6f to -1.92f, 0.44f to -2.38f, 0.31f to -2.8f, 0.24f to -3.15f, 0.15f to -3.46f, 0.1f to -3.72f,
    )
    Path().apply {
        moveTo(half.first().first, half.first().second)
        half.drop(1).forEach { (x, y) -> lineTo(x, y) }
        half.reversed().forEach { (x, y) -> lineTo(-x, y) }
        close()
    }
}

private val floorOutline: Path by lazy {
    val half = listOf(
        0.3f to -0.5f, 0.62f to -0.62f, 0.8f to -0.78f, 0.82f to -2.05f, 0.72f to -2.7f, 0.56f to -3.02f,
    )
    Path().apply {
        moveTo(half.first().first, half.first().second)
        half.drop(1).forEach { (x, y) -> lineTo(x, y) }
        half.reversed().forEach { (x, y) -> lineTo(-x, y) }
        close()
    }
}

private val spine: Path by lazy {
    Path().apply {
        moveTo(-0.13f, -1.3f)
        lineTo(0.13f, -1.3f)
        lineTo(0.14f, -2.2f)
        lineTo(0.09f, -3.2f)
        lineTo(-0.09f, -3.2f)
        lineTo(-0.14f, -2.2f)
        close()
    }
}

private val halo: Path by lazy {
    Path().apply {
        moveTo(-0.2f, -1.22f)
        lineTo(-0.2f, -0.78f)
        quadraticBezierTo(-0.19f, -0.56f, 0f, -0.54f)
        quadraticBezierTo(0.19f, -0.56f, 0.2f, -0.78f)
        lineTo(0.2f, -1.22f)
        moveTo(0f, -0.54f)
        lineTo(0f, -0.42f)
    }
}

/**
 * Draws the car with its front axle centre at [axle], one metre = [scale] pixels, the nose up the
 * screen when [noseUp] (down otherwise), and each wheel as [wheels] says.
 */
internal fun DrawScope.drawCar(
    axle: Offset,
    scale: Float,
    livery: CarLivery,
    noseUp: Boolean = true,
    wheels: (Corner) -> WheelLook = { WheelLook() },
) {
    withTransform({
        translate(axle.x, axle.y)
        scale(scale, if (noseUp) -scale else scale, pivot = Offset.Zero)
    }) {
        val hair = 1f / scale
        drawPath(floorOutline, livery.floor)
        // Suspension arms, under the body.
        for (side in listOf(-1f, 1f)) {
            drawLine(livery.carbon, Offset(side * 0.2f, 0.14f), Offset(side * 0.66f, 0.02f), 0.035f, StrokeCap.Round)
            drawLine(livery.carbon, Offset(side * 0.24f, -0.2f), Offset(side * 0.66f, -0.04f), 0.035f, StrokeCap.Round)
            drawLine(livery.carbon, Offset(side * 0.3f, -3.22f), Offset(side * 0.58f, -3.36f), 0.035f, StrokeCap.Round)
            drawLine(livery.carbon, Offset(side * 0.22f, -3.55f), Offset(side * 0.58f, -3.46f), 0.035f, StrokeCap.Round)
        }
        Corner.entries.forEach { drawWheel(it, wheels(it), livery, hair) }
        drawPath(bodyOutline, livery.body)
        drawPath(spine, livery.shade)
        // Sidepod inlets.
        for (side in listOf(-1f, 1f)) {
            drawRoundRect(
                livery.cockpit,
                topLeft = Offset(if (side < 0) -0.66f else 0.5f, -1.02f),
                size = Size(0.16f, 0.09f),
                cornerRadius = CornerRadius(0.04f),
            )
            // Mirrors.
            drawRoundRect(
                livery.carbon,
                topLeft = Offset(if (side < 0) -0.52f else 0.38f, -0.66f),
                size = Size(0.14f, 0.07f),
                cornerRadius = CornerRadius(0.03f),
            )
        }
        // Cockpit, driver and halo.
        drawRoundRect(livery.cockpit, topLeft = Offset(-0.19f, -1.24f), size = Size(0.38f, 0.66f), cornerRadius = CornerRadius(0.16f))
        drawCircle(livery.helmet, radius = 0.125f, center = Offset(0f, -0.98f))
        drawRoundRect(livery.visor, topLeft = Offset(-0.09f, -0.9f), size = Size(0.18f, 0.045f), cornerRadius = CornerRadius(0.02f))
        drawPath(halo, livery.carbon, style = Stroke(width = 0.06f, cap = StrokeCap.Round))
        // Roll hoop intake behind the driver.
        drawRoundRect(livery.cockpit, topLeft = Offset(-0.09f, -1.42f), size = Size(0.18f, 0.12f), cornerRadius = CornerRadius(0.05f))
        // Front wing: carbon main plane, a flap in the team colour, endplates.
        drawRoundRect(livery.carbon, topLeft = Offset(-0.95f, 0.76f), size = Size(1.9f, 0.3f), cornerRadius = CornerRadius(0.06f))
        drawRect(livery.body, topLeft = Offset(-0.86f, 0.8f), size = Size(1.72f, 0.07f))
        drawRect(livery.body, topLeft = Offset(-0.97f, 0.7f), size = Size(0.06f, 0.4f))
        drawRect(livery.body, topLeft = Offset(0.91f, 0.7f), size = Size(0.06f, 0.4f))
        drawPath(bodyNoseTip, livery.body)
        // Rear wing.
        drawRoundRect(livery.carbon, topLeft = Offset(-0.56f, -4.0f), size = Size(1.12f, 0.36f), cornerRadius = CornerRadius(0.05f))
        drawRect(livery.body, topLeft = Offset(-0.5f, -3.95f), size = Size(1.0f, 0.08f))
        drawRect(livery.body, topLeft = Offset(-0.6f, -4.04f), size = Size(0.07f, 0.46f))
        drawRect(livery.body, topLeft = Offset(0.53f, -4.04f), size = Size(0.07f, 0.46f))
        drawLine(livery.shade, Offset(0f, -3.72f), Offset(0f, -3.64f), 0.12f)
    }
}

private val bodyNoseTip: Path by lazy {
    Path().apply {
        moveTo(-0.07f, 0.98f)
        lineTo(0.07f, 0.98f)
        lineTo(0.06f, 1.06f)
        lineTo(-0.06f, 1.06f)
        close()
    }
}

private fun DrawScope.drawWheel(corner: Corner, look: WheelLook, livery: CarLivery, hair: Float) {
    if (look.alpha <= 0f) return
    val center = CarSpec.wheelCenter(corner)
    val size = CarSpec.tyreSize(corner)
    val outward = if (corner.onScreenLeft) -1f else 1f
    val x = center.x + outward * look.slide * 1.3f
    val topLeft = Offset(x - size.width / 2f, center.y - size.height / 2f)
    val radius = CornerRadius(0.07f)
    drawRoundRect(livery.tyre, topLeft, size, radius, alpha = look.alpha)
    drawRoundRect(livery.tyreEdge, topLeft, size, radius, alpha = look.alpha, style = Stroke(width = 1.5f * hair))
    // The compound stripe on the outer shoulder: soft (red) on the new set, medium (yellow) on the old.
    val stripe = if (look.fresh) Color(0xFFFF453A) else Color(0xFFFFD60A)
    val stripeX = if (outward > 0) topLeft.x + size.width - 0.075f else topLeft.x + 0.035f
    drawRect(stripe, topLeft = Offset(stripeX, topLeft.y + 0.09f), size = Size(0.04f, size.height - 0.18f), alpha = look.alpha)
    // Wheel nut on the outer face.
    if (look.slide == 0f) {
        val nutX = center.x + outward * (size.width / 2f + 0.02f)
        drawCircle(Color(0xFF8C8C8C), radius = 0.07f, center = Offset(nutX, center.y), alpha = look.alpha)
    }
}
