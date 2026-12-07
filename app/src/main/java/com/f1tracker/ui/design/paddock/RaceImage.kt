package com.f1tracker.ui.design.paddock

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.f1tracker.R
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.redesign.round.countryIsoCode
import org.json.JSONObject

/*
 * The race image: for a race card without a photo, the host country's flag fills the image area
 * and the circuit's outline is drawn large in white over it, on a dark under-stroke so it reads on
 * light and busy flags alike. Bahrain and Qatar are drawn as shapes, with the outline over their
 * open field; every other country shows its real flag.
 */

/**
 * A race's image for the top of a card: its flag ([country]) as the ground and its circuit's
 * outline, picked by the race ([raceName]) rather than the country, in white over it. A race
 * without a bundled outline shows its flag alone.
 */
@Composable
internal fun BoxScope.RaceImage(country: String, raceName: String) {
    val flag = flagOf(country)
    val iso = countryIsoCode(country)
    BoxWithConstraints(
        Modifier
            .matchParentSize()
            .background(flag?.ground ?: BoxTheme.colors.tile)
            .clipToBounds(),
    ) {
        if (flag != null) {
            Canvas(Modifier.fillMaxSize()) { flag.draw(this) }
        } else if (iso != null) {
            AsyncImage(
                model = "https://flagcdn.com/w1280/$iso.png",
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = FlagLift,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val circuit = raceCircuit(raceName, country)?.drawable
        if (circuit != null) {
            // Over a drawn flag the outline sits in its plain field, clear of the band.
            val start = maxWidth * (flag?.openFrom ?: 0f)
            val place = Modifier
                .align(Alignment.Center)
                .padding(start = start + 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)
                .fillMaxSize()
            // The drawing's own dark outline, darkened, becomes the under-stroke; the white line
            // goes on top of it.
            Image(painter = painterResource(circuit), contentDescription = null, contentScale = ContentScale.Fit, colorFilter = UnderStroke, modifier = place)
            Image(painter = painterResource(circuit), contentDescription = null, contentScale = ContentScale.Fit, colorFilter = WhiteOutline, modifier = place)
        }
    }
}

/**
 * The image of a season without a calendar yet: its year set large in the display face on the
 * neutral ground, as wide as the image allows.
 */
@Composable
internal fun BoxScope.SeasonImage(season: String) {
    Box(
        Modifier
            .matchParentSize()
            .background(BoxTheme.colors.tile)
            .clipToBounds(),
        contentAlignment = Alignment.CenterStart,
    ) {
        FitWidth(
            Modifier
                .padding(horizontal = 18.dp)
                .fillMaxWidth(),
        ) {
            androidx.compose.material3.Text(
                text = season,
                style = BoxTheme.type.displayLarge.copy(fontSize = 104.sp, lineHeight = 104.sp),
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** A flag drawn as shapes: its field colour, where its plain area starts, and its marks. */
private class FlagArt(val ground: Color, val openFrom: Float, val draw: DrawScope.() -> Unit)

/** The flags the race image can draw exactly; null for others. */
private fun flagOf(country: String): FlagArt? = when (countryIsoCode(country)) {
    "bh" -> serratedFlag(field = Color(0xFFCE1126), points = 5)
    "qa" -> serratedFlag(field = Color(0xFF8A1538), points = 9)
    else -> null
}

/**
 * A white band at the hoist with a serrated edge of [points] triangles, on a [field] of colour:
 * Bahrain (five points, red) and Qatar (nine points, maroon). The band runs to a quarter of the
 * width and the points reach a little further, scaled to the image's height.
 */
private fun serratedFlag(field: Color, points: Int) = FlagArt(ground = field, openFrom = 0.3f) {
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

/**
 * Lifts a flag's blacks to a dark grey, so a black band (Belgium, the UAE, Germany) still reads as
 * part of the image against the black ground and the card; whites stay white.
 */
private val FlagLift = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.9f, 0f, 0f, 0f, 30f,
            0f, 0.9f, 0f, 0f, 30f,
            0f, 0f, 0.9f, 0f, 30f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** The whole circuit drawing, line and outline, as a translucent black under-stroke. */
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

/**
 * Turns the app's circuit drawings (a white line with a dark outline) into a solid white line:
 * the white keeps full opacity and the dark outline disappears.
 */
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

/** The circuit's name from the app's bundled circuit outlines, such as "Bahrain International Circuit". */
@Composable
internal fun rememberCircuitName(country: String, raceName: String): String? {
    val context = LocalContext.current
    return remember(country, raceName) { circuitNameOf(context, country, raceName) }
}

private fun circuitNameOf(context: Context, country: String, raceName: String): String? = runCatching {
    val file = raceCircuit(raceName, country)?.outline ?: return null
    val json = context.assets.open("circuits/$file").bufferedReader().use { it.readText() }
    JSONObject(json).getJSONArray("features").getJSONObject(0).getJSONObject("properties").optString("Name")
}.getOrNull()?.takeIf { it.isNotBlank() }

/** A race's circuit in the app's bundled drawings ([drawable]) and outlines ([outline], a geojson file). */
internal class RaceCircuit(val drawable: Int, val outline: String)

/**
 * The circuit a race is held on, by the race first (the USA, Italy and Spain host several), then by
 * the country where it has only one; null where the app has no drawing of it, such as Madrid,
 * Portimão or Istanbul.
 */
internal fun raceCircuit(raceName: String, country: String): RaceCircuit? {
    val race = raceName.lowercase()
    val place = country.lowercase()
    fun has(vararg words: String) = words.any { it in race }
    return when {
        has("miami") -> RaceCircuit(R.drawable.miami_circuit, "us-2022.geojson")
        has("las vegas") -> RaceCircuit(R.drawable.las_vegas_circuit, "us-2023.geojson")
        has("united states") -> RaceCircuit(R.drawable.usa_circuit, "us-2012.geojson")
        has("emilia", "imola") -> RaceCircuit(R.drawable.emilia_romagna_circuit, "it-1953.geojson")
        has("italian", "monza") -> RaceCircuit(R.drawable.italy_circuit, "it-1922.geojson")
        has("barcelona", "catalunya") -> RaceCircuit(R.drawable.spain_circuit, "es-1991.geojson")
        has("spanish", "madrid", "portug", "turk", "istanbul") -> null
        has("bahrain") || place == "bahrain" -> RaceCircuit(R.drawable.bahrain_circuit, "bh-2002.geojson")
        has("saudi") || place == "saudi arabia" -> RaceCircuit(R.drawable.saudi_arabia_circuit, "sa-2021.geojson")
        has("australia") || place == "australia" -> RaceCircuit(R.drawable.australia_circuit, "au-1953.geojson")
        has("japan") || place == "japan" -> RaceCircuit(R.drawable.japan_circuit, "jp-1962.geojson")
        has("chin") || place == "china" -> RaceCircuit(R.drawable.china_circuit, "cn-2004.geojson")
        has("canad") || place == "canada" -> RaceCircuit(R.drawable.canada_circuit, "ca-1978.geojson")
        has("monaco") || place == "monaco" -> RaceCircuit(R.drawable.monaco_circuit, "mc-1929.geojson")
        has("british") || place == "uk" || place == "great britain" -> RaceCircuit(R.drawable.great_britain_circuit, "gb-1948.geojson")
        has("austria") || place == "austria" -> RaceCircuit(R.drawable.austria_circuit, "at-1969.geojson")
        has("belgi") || place == "belgium" -> RaceCircuit(R.drawable.belgium_circuit, "be-1925.geojson")
        has("hungar") || place == "hungary" -> RaceCircuit(R.drawable.hungary_circuit, "hu-1986.geojson")
        has("dutch") || place == "netherlands" -> RaceCircuit(R.drawable.netherlands_circuit, "nl-1948.geojson")
        has("azerbaijan") || place == "azerbaijan" -> RaceCircuit(R.drawable.azerbaijan_circuit, "az-2016.geojson")
        has("singapore") || place == "singapore" -> RaceCircuit(R.drawable.singapore_circuit, "sg-2008.geojson")
        has("mexic") || place == "mexico" -> RaceCircuit(R.drawable.mexico_circuit, "mx-1962.geojson")
        has("são paulo", "sao paulo", "brazil") || place == "brazil" -> RaceCircuit(R.drawable.brazil_circuit, "br-1940.geojson")
        has("qatar") || place == "qatar" -> RaceCircuit(R.drawable.qatar_circuit, "qa-2004.geojson")
        has("abu dhabi") || place == "uae" -> RaceCircuit(R.drawable.abu_dhabi_circuit, "ae-2009.geojson")
        else -> null
    }
}
