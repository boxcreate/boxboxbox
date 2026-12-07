package com.f1tracker.ui.games.strategy

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.R
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.rowClickable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/*
 * The Strategy game's drawn pieces: the race image (the host country's flag with the circuit's
 * outline in white, as on every race card in the app, drawn here from local resources), tyre
 * marks, the top bar and the figure formats.
 */

// ---------------------------------------------------------------------------------------------
// Race image

/** The race's image: its country's flag as the ground and the circuit's outline over it. */
@Composable
internal fun BoxScope.RaceArt(circuit: Circuit) {
    val flag = flagOf(circuit.key)
    BoxWithConstraints(
        Modifier
            .matchParentSize()
            .background(flag.ground)
            .clipToBounds(),
    ) {
        Canvas(Modifier.fillMaxSize()) { flag.draw(this) }
        val start = maxWidth * flag.openFrom
        val place = Modifier
            .align(Alignment.Center)
            .padding(start = start + 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp)
            .fillMaxSize()
        val drawing = circuitDrawable(circuit.key)
        Image(painter = painterResource(drawing), contentDescription = null, contentScale = ContentScale.Fit, colorFilter = UnderStroke, modifier = place)
        Image(painter = painterResource(drawing), contentDescription = null, contentScale = ContentScale.Fit, colorFilter = WhiteOutline, modifier = place)
    }
}

@DrawableRes
private fun circuitDrawable(key: String): Int = when (key) {
    "bahrain" -> R.drawable.bahrain_circuit
    "china" -> R.drawable.china_circuit
    "japan" -> R.drawable.japan_circuit
    "monaco" -> R.drawable.monaco_circuit
    "spain" -> R.drawable.spain_circuit
    "hungary" -> R.drawable.hungary_circuit
    "belgium" -> R.drawable.belgium_circuit
    "italy" -> R.drawable.italy_circuit
    "singapore" -> R.drawable.singapore_circuit
    "qatar" -> R.drawable.qatar_circuit
    else -> R.drawable.abu_dhabi_circuit
}

/** A flag drawn as shapes: its ground, where its plain area starts, and its marks. */
private class FlagArt(val ground: Color, val openFrom: Float = 0f, val draw: DrawScope.() -> Unit)

/** Black bands are lifted to a dark grey so they still read on the black ground, as elsewhere in the app. */
private val FlagBlack = Color(0xFF2B2B2B)

private fun flagOf(key: String): FlagArt = when (key) {
    "bahrain" -> serrated(Color(0xFFCE1126), 5)
    "qatar" -> serrated(Color(0xFF8A1538), 9)
    "china" -> FlagArt(Color(0xFFEE1C25)) {
        val h = size.height
        val unit = h / 20f
        star(Offset(unit * 5f, unit * 5f), unit * 3f, Color(0xFFFFFF00))
        listOf(Offset(10f, 2f), Offset(12f, 4f), Offset(12f, 7f), Offset(10f, 9f)).forEach {
            star(Offset(unit * it.x, unit * it.y), unit, Color(0xFFFFFF00))
        }
    }
    "japan" -> FlagArt(Color.White) {
        drawCircle(Color(0xFFBC002D), radius = size.height * 0.3f, center = Offset(size.width / 2f, size.height / 2f))
    }
    "monaco" -> horizontal(listOf(Color(0xFFCE1126), Color.White))
    "spain" -> FlagArt(Color(0xFFAA151B)) {
        drawRect(Color(0xFFF1BF00), Offset(0f, size.height / 4f), Size(size.width, size.height / 2f))
    }
    "hungary" -> horizontal(listOf(Color(0xFFCE2939), Color.White, Color(0xFF477050)))
    "belgium" -> vertical(listOf(FlagBlack, Color(0xFFFDDA24), Color(0xFFEF3340)))
    "italy" -> vertical(listOf(Color(0xFF009246), Color.White, Color(0xFFCE2B37)))
    "singapore" -> FlagArt(Color.White) {
        val h = size.height
        drawRect(Color(0xFFEF3340), Offset.Zero, Size(size.width, h / 2f))
        val c = Offset(h * 0.28f, h * 0.25f)
        drawCircle(Color.White, radius = h * 0.16f, center = c)
        drawCircle(Color(0xFFEF3340), radius = h * 0.16f, center = c + Offset(h * 0.06f, 0f))
        val ring = c + Offset(h * 0.17f, 0f)
        for (i in 0 until 5) {
            val a = -PI / 2 + i * 2 * PI / 5
            star(ring + Offset((cos(a) * h * 0.075f).toFloat(), (sin(a) * h * 0.075f).toFloat()), h * 0.028f, Color.White)
        }
    }
    else -> FlagArt(Color.White, openFrom = 0.25f) {
        // United Arab Emirates: red at the hoist, then green, white and black.
        val w = size.width
        val h = size.height
        val band = w * 0.25f
        drawRect(Color(0xFF00732F), Offset(band, 0f), Size(w - band, h / 3f))
        drawRect(FlagBlack, Offset(band, h * 2f / 3f), Size(w - band, h / 3f))
        drawRect(Color(0xFFFF0000), Offset.Zero, Size(band, h))
    }
}

private fun horizontal(bands: List<Color>) = FlagArt(bands.first()) {
    val h = size.height / bands.size
    bands.forEachIndexed { i, color -> drawRect(color, Offset(0f, h * i), Size(size.width, h + 1f)) }
}

private fun vertical(bands: List<Color>) = FlagArt(bands.first()) {
    val w = size.width / bands.size
    bands.forEachIndexed { i, color -> drawRect(color, Offset(w * i, 0f), Size(w + 1f, size.height)) }
}

/** A white band at the hoist with a serrated edge of [points] triangles, on a [field] (Bahrain, Qatar). */
private fun serrated(field: Color, points: Int) = FlagArt(field, openFrom = 0.3f) {
    val w = size.width
    val h = size.height
    val band = w * 0.18f
    val reach = band + h * 0.22f
    val path = Path().apply {
        moveTo(0f, 0f)
        lineTo(band, 0f)
        val step = h / points
        for (i in 0 until points) {
            lineTo(reach, step * i + step / 2f)
            lineTo(band, step * (i + 1))
        }
        lineTo(0f, h)
        close()
    }
    drawPath(path, Color.White)
}

private fun DrawScope.star(center: Offset, radius: Float, color: Color) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.4f
        val a = -PI / 2 + i * PI / 5
        val x = center.x + (cos(a) * r).toFloat()
        val y = center.y + (sin(a) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

/** The circuit drawing, line and outline, as a translucent black under-stroke. */
private val UnderStroke = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0.62f, 0f,
        ),
    ),
)

/** The circuit drawing's white line alone, solid white. */
private val WhiteOutline = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0f, 0f, 0f, 0f, 255f,
            0f, 0f, 0f, 0f, 255f,
            0f, 0f, 0f, 0f, 255f,
            0.5f, 0.5f, 0.5f, 1f, -300f,
        ),
    ),
)

// ---------------------------------------------------------------------------------------------
// Tyres

/** The colour of a compound, as in live timing. */
internal fun Compound.color(colors: BoxColors): Color = when (this) {
    Compound.Soft -> colors.tyreSoft
    Compound.Medium -> colors.tyreMedium
    Compound.Hard -> colors.tyreHard
    Compound.Intermediate -> colors.tyreIntermediate
    Compound.Wet -> colors.tyreWet
}

/** A tyre: a ring in the compound's colour with its letter. */
@Composable
internal fun TyreMark(compound: Compound, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .border(width = (size.value * 0.15f).coerceAtLeast(2f).dp, color = compound.color(colors), shape = CircleShape)
            .clearAndSetSemantics { contentDescription = "${compound.label} tyre" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = compound.letter,
            style = BoxTheme.type.codeSmall.copy(fontSize = (size.value * 0.42f).sp, lineHeight = (size.value * 0.46f).sp),
            color = colors.text,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Top bar

/** Height of the game's top bar. */
internal val TopBarHeight = 56.dp

/**
 * The game's top bar: the close button against the left edge, a [title], and [trailing] controls
 * against the right edge.
 */
@Composable
internal fun StrategyTopBar(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    closeLabel: String = "Close",
    back: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TopBarHeight)
            .padding(start = Gutter - 12.dp, end = Gutter - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(icon = if (back) BoxIcons.Back else null, label = closeLabel, onClick = onClose)
        Text(
            text = title,
            style = BoxTheme.type.sectionTitle.copy(fontSize = 20.sp, lineHeight = 24.sp),
            color = BoxTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        )
        trailing()
    }
}

/** A 48dp round button for the top bar: [icon], or a drawn cross when it is null. */
@Composable
internal fun BarButton(icon: ImageVector?, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .size(48.dp)
            .rowClickable(onClickLabel = label, onClick = onClick)
            .semantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(colors.tile, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = colors.text, modifier = Modifier.size(20.dp))
            } else {
                Canvas(Modifier.size(14.dp)) {
                    val stroke = 2.2.dp.toPx()
                    drawLine(colors.text, Offset(0f, 0f), Offset(size.width, size.height), stroke, StrokeCap.Round)
                    drawLine(colors.text, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Figures

/** A race time: "34:12.456", or "1:04:12.456" past the hour. */
internal fun raceTime(seconds: Double): String {
    val millis = (seconds * 1000).roundToLong()
    return raceTime(millis)
}

/** A race time in milliseconds, as [raceTime]. */
internal fun raceTime(millis: Long): String {
    val h = millis / 3_600_000
    val m = (millis / 60_000) % 60
    val s = (millis / 1000) % 60
    val ms = millis % 1000
    return if (h > 0) "%d:%02d:%02d.%03d".format(h, m, s, ms) else "%d:%02d.%03d".format(m, s, ms)
}

/** A gap in seconds with its sign: "+4.512". */
internal fun gap(seconds: Double, decimals: Int = 3): String {
    val sign = if (seconds < 0) "-" else "+"
    return sign + "%.${decimals}f".format(abs(seconds))
}

/** "1st", "2nd", "3rd", "4th" ... */
internal fun ordinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) {
        1 -> "st"
        2 -> "nd"
        3 -> "rd"
        else -> "th"
    }
    return "$n$suffix"
}

/** A count of laps: "1 lap", "6 laps". */
internal fun laps(n: Int): String = if (n == 1) "1 lap" else "$n laps"

/** Thin spacer width used between columns. */
internal val ColumnGap = 8.dp

/** Weather icon for the running conditions. */
internal fun weatherIcon(raining: Boolean, wetness: Double): ImageVector = when {
    raining -> BoxIcons.Rain
    wetness > 0.02 -> BoxIcons.Cloud
    else -> BoxIcons.Sun
}

/** The conditions in words. */
internal fun conditions(raining: Boolean, wetness: Double): String = when {
    raining && wetness >= 0.66 -> "Heavy rain"
    raining -> "Rain"
    wetness >= 0.16 -> "Wet, drying"
    wetness > 0.02 -> "Damp, drying"
    else -> "Dry"
}
