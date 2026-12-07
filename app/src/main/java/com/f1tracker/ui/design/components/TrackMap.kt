package com.f1tracker.ui.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.BoxTypography
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Numbered corner marker on a [TrackMap], positioned in the same normalised space as the outline. */
@Immutable
data class TrackCorner(val number: Int, val position: Offset)

/** Rendering style of a [TrackMap]. */
enum class TrackMapStyle {
    /** Solid outline with start marker and corner numbers, fitted inside the composable. */
    Detailed,

    /**
     * Faint 13% outline drawn larger than the composable and offset to bleed past its right and top
     * edges, as behind the next-race card. Clip the parent to contain it.
     */
    Background,
}

/**
 * Circuit outline drawn from normalised points.
 *
 * [points] lie in 0..1 on both axes of a box whose width-to-height ratio is [aspectRatio]. The
 * first point is the start line. The outline is fitted and centred, keeping its aspect ratio.
 */
@OptIn(ExperimentalTextApi::class)
@Composable
fun TrackMap(
    points: List<Offset>,
    aspectRatio: Float,
    modifier: Modifier = Modifier,
    style: TrackMapStyle = TrackMapStyle.Detailed,
    strokeColor: Color = BoxTheme.colors.text,
    strokeWidth: Dp = if (style == TrackMapStyle.Background) 3.dp else 4.dp,
    startMarkerColor: Color? = BoxTheme.colors.pink,
    startMarkerRadius: Dp = 6.dp,
    corners: List<TrackCorner> = emptyList(),
    cornerRadius: Dp = 9.dp,
    closed: Boolean = true,
    contentDescription: String? = null,
) {
    val colors = BoxTheme.colors
    val typography = BoxTheme.type
    val textMeasurer = rememberTextMeasurer()
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Canvas(modifier = modifier.then(semanticsModifier)) {
        if (points.size < 2 || aspectRatio <= 0f) return@Canvas
        val background = style == TrackMapStyle.Background
        val stroke = strokeWidth.toPx()
        val bounds = if (background) {
            val width = size.width * 1.175f
            Rect(Offset(size.width * 0.235f, -size.width * 0.126f), Size(width, width / aspectRatio))
        } else {
            val inset = max(stroke / 2f, if (corners.isEmpty()) startMarkerRadius.toPx() else cornerRadius.toPx())
            fitRect(size, aspectRatio, inset)
        }
        val path = Path().apply {
            points.forEachIndexed { index, point ->
                val x = bounds.left + point.x * bounds.width
                val y = bounds.top + point.y * bounds.height
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
            if (closed) close()
        }
        drawPath(
            path = path,
            color = if (background) strokeColor.copy(alpha = strokeColor.alpha * 0.13f) else strokeColor,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        if (background) return@Canvas
        corners.forEach { corner ->
            drawCorner(
                corner = corner,
                center = Offset(bounds.left + corner.position.x * bounds.width, bounds.top + corner.position.y * bounds.height),
                radius = cornerRadius.toPx(),
                colors = colors,
                typography = typography,
                textMeasurer = textMeasurer,
            )
        }
        if (startMarkerColor != null) {
            val start = points.first()
            drawCircle(
                color = startMarkerColor,
                radius = startMarkerRadius.toPx(),
                center = Offset(bounds.left + start.x * bounds.width, bounds.top + start.y * bounds.height),
            )
        }
    }
}

private fun fitRect(available: Size, aspectRatio: Float, inset: Float): Rect {
    val width = (available.width - inset * 2).coerceAtLeast(1f)
    val height = (available.height - inset * 2).coerceAtLeast(1f)
    val fitted = if (width / height > aspectRatio) Size(height * aspectRatio, height) else Size(width, width / aspectRatio)
    val left = (available.width - fitted.width) / 2f
    val top = (available.height - fitted.height) / 2f
    return Rect(Offset(left, top), fitted)
}

@OptIn(ExperimentalTextApi::class)
private fun DrawScope.drawCorner(
    corner: TrackCorner,
    center: Offset,
    radius: Float,
    colors: BoxColors,
    typography: BoxTypography,
    textMeasurer: TextMeasurer,
) {
    drawCircle(color = colors.tile, radius = radius, center = center)
    drawCircle(color = colors.markerOutline, radius = radius, center = center, style = Stroke(width = radius * 0.1f))
    val layout = textMeasurer.measure(
        text = corner.number.toString(),
        style = typography.micro.copy(
            fontSize = radius.toSp(),
            fontWeight = FontWeight.Bold,
            color = colors.markerText,
            lineHeight = TextUnit.Unspecified,
        ),
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f),
    )
}

/**
 * Draws the next-race card background: two flag-colour washes over [base].
 *
 * The first colour runs at 150 degrees (42% to 10% at 30% to transparent at 52%); the second at 210
 * degrees (36% to 8% at 30% to transparent at 50%). Angles follow CSS linear-gradient semantics.
 */
fun Modifier.flagGlow(first: Color, second: Color, base: Color): Modifier = drawWithCache {
    val firstBrush = cssLinearGradient(
        angleDegrees = 150f,
        size = size,
        stops = arrayOf(
            0f to first.copy(alpha = 0.42f),
            0.30f to first.copy(alpha = 0.10f),
            0.52f to first.copy(alpha = 0f),
        ),
    )
    val secondBrush = cssLinearGradient(
        angleDegrees = 210f,
        size = size,
        stops = arrayOf(
            0f to second.copy(alpha = 0.36f),
            0.30f to second.copy(alpha = 0.08f),
            0.50f to second.copy(alpha = 0f),
        ),
    )
    onDrawBehind {
        drawRect(base)
        drawRect(secondBrush)
        drawRect(firstBrush)
    }
}

/** [flagGlow] over the card colour of the active theme. */
@Composable
fun Modifier.flagGlow(colors: Pair<Color, Color>): Modifier =
    flagGlow(colors.first, colors.second, BoxTheme.colors.card)

private fun cssLinearGradient(angleDegrees: Float, size: Size, stops: Array<Pair<Float, Color>>): Brush {
    val radians = Math.toRadians(angleDegrees.toDouble())
    val dx = sin(radians).toFloat()
    val dy = -cos(radians).toFloat()
    val length = abs(size.width * dx) + abs(size.height * dy)
    val center = Offset(size.width / 2f, size.height / 2f)
    val half = Offset(dx * length / 2f, dy * length / 2f)
    return Brush.linearGradient(*stops, start = center - half, end = center + half)
}

/**
 * Two characteristic flag colours that read well on black, for every 2026 host country.
 *
 * Accepts English country names, common aliases and ISO 3166 alpha-2 or alpha-3 codes. White is
 * never returned; flags that are mostly white repeat their remaining colour. Unknown input returns
 * brand pink and grey.
 */
fun flagColors(country: String?): Pair<Color, Color> {
    val key = normalizeCountry(country)
    return FlagPalette[CountryAliases[key] ?: key] ?: FallbackFlag
}

private val FallbackFlag = Color(0xFFFF0080) to Color(0xFF8A8A8A)

private val FlagPalette: Map<String, Pair<Color, Color>> = mapOf(
    "australia" to (Color(0xFFE4002B) to Color(0xFF2F5BD3)),
    "china" to (Color(0xFFEE1C25) to Color(0xFFFFDE00)),
    "japan" to (Color(0xFFBC002D) to Color(0xFFE0103F)),
    "united states" to (Color(0xFFB22234) to Color(0xFF4A5BD6)),
    "canada" to (Color(0xFFD80621) to Color(0xFFEF3340)),
    "monaco" to (Color(0xFFCE1126) to Color(0xFFE8243D)),
    "spain" to (Color(0xFFC60B1E) to Color(0xFFFFC400)),
    "austria" to (Color(0xFFC8102E) to Color(0xFFED2939)),
    "united kingdom" to (Color(0xFF2D5BD6) to Color(0xFFC8102E)),
    "belgium" to (Color(0xFFFDDA24) to Color(0xFFEF3340)),
    "hungary" to (Color(0xFFCE2939) to Color(0xFF4C9A5A)),
    "netherlands" to (Color(0xFFC8102E) to Color(0xFF2F5FD0)),
    "italy" to (Color(0xFF009246) to Color(0xFFCE2B37)),
    "azerbaijan" to (Color(0xFF00B5E2) to Color(0xFF509E2F)),
    "malaysia" to (Color(0xFFCC0001) to Color(0xFFFFCC00)),
    "singapore" to (Color(0xFFEF3340) to Color(0xFFD0102B)),
    "mexico" to (Color(0xFF00A15C) to Color(0xFFCE1126)),
    "brazil" to (Color(0xFF009C3B) to Color(0xFFFFDF00)),
    "qatar" to (Color(0xFF8A1538) to Color(0xFFB3214D)),
    "united arab emirates" to (Color(0xFFCE1126) to Color(0xFF007A3D)),
    "saudi arabia" to (Color(0xFF006C35) to Color(0xFF00A651)),
    "bahrain" to (Color(0xFFCE1126) to Color(0xFFE5173F)),
)

private val CountryAliases: Map<String, String> = mapOf(
    "au" to "australia", "aus" to "australia",
    "cn" to "china", "chn" to "china", "people's republic of china" to "china",
    "jp" to "japan", "jpn" to "japan",
    "us" to "united states", "usa" to "united states", "united states of america" to "united states",
    "america" to "united states",
    "ca" to "canada", "can" to "canada",
    "mc" to "monaco", "mco" to "monaco",
    "es" to "spain", "esp" to "spain",
    "at" to "austria", "aut" to "austria",
    "gb" to "united kingdom", "gbr" to "united kingdom", "uk" to "united kingdom",
    "great britain" to "united kingdom", "britain" to "united kingdom", "england" to "united kingdom",
    "be" to "belgium", "bel" to "belgium",
    "hu" to "hungary", "hun" to "hungary",
    "nl" to "netherlands", "nld" to "netherlands", "ned" to "netherlands", "the netherlands" to "netherlands",
    "holland" to "netherlands",
    "it" to "italy", "ita" to "italy",
    "az" to "azerbaijan", "aze" to "azerbaijan",
    "my" to "malaysia", "mys" to "malaysia", "mas" to "malaysia",
    "sg" to "singapore", "sgp" to "singapore",
    "mx" to "mexico", "mex" to "mexico",
    "br" to "brazil", "bra" to "brazil", "brasil" to "brazil",
    "qa" to "qatar", "qat" to "qatar",
    "ae" to "united arab emirates", "are" to "united arab emirates", "uae" to "united arab emirates",
    "abu dhabi" to "united arab emirates",
    "sa" to "saudi arabia", "sau" to "saudi arabia", "ksa" to "saudi arabia",
    "bh" to "bahrain", "bhr" to "bahrain",
)

private fun normalizeCountry(country: String?): String {
    if (country.isNullOrBlank()) return ""
    val stripped = Normalizer.normalize(country.trim(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
    return stripped.lowercase().replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ")
}
