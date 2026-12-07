package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.f1tracker.data.local.F1DataProvider
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.HeadshotImage
import com.f1tracker.ui.design.components.HeadshotMode
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.TeamVisual
import com.f1tracker.ui.redesign.round.parseHexColor
import com.f1tracker.ui.redesign.round.resolveDriver
import com.f1tracker.ui.redesign.round.resolveTeam

/*
 * Driver imagery: a driver always stands on the team colour with only the race number art behind,
 * low-contrast. Names come from the app's own driver list ([canonical]), so a driver reads the same
 * everywhere.
 */

/** The family name of a driver, or the code. */
internal fun DriverVisual.shortName(): String = familyName.ifBlank { fullName.ifBlank { code } }

/**
 * This driver with the app's own name and imagery, such as "Kimi Antonelli" where a feed says
 * "Andrea Kimi Antonelli", looked up by code or race number, so a driver is named the same in every
 * card and every state. The lookup is only taken when it is the same person: race numbers and codes
 * are reused across eras (2021's number 3, Ricciardo, is 2026's Verstappen), so a driver of an older
 * season whose number or code now belongs to someone else keeps the feed's identity. The race number
 * art is filled in when the visual lacks it, except in a season before permanent numbers.
 */
internal fun DriverVisual.canonical(): DriverVisual {
    val known = com.f1tracker.ui.redesign.round.resolveDriver(
        number = number,
        code = code.takeIf { it.length == 3 },
        driverId = null,
        givenName = null,
        familyName = null,
        teamId = null,
        teamName = null,
        fallbackFullName = fullName,
    )
    if (known.headshotUrl == null && known.numberArtUrl == null) return this
    if (!isSameDriverAs(known)) return this
    val beforePermanentNumbers = season != null && season < FirstPermanentNumberSeason
    return copy(
        fullName = known.fullName.ifBlank { fullName },
        familyName = known.familyName.ifBlank { familyName },
        numberArtUrl = if (beforePermanentNumbers) null else numberArtUrl ?: known.numberArtUrl,
        headshotUrl = headshotUrl ?: known.headshotUrl,
    )
}

/** First season in which every driver kept one race number for their career. */
internal const val FirstPermanentNumberSeason = 2014

/**
 * This driver as shown in [season] (a year such as "2012"): before permanent race numbers a driver's
 * number changed from year to year, so today's number art is left out, here and in [canonical].
 */
internal fun DriverVisual.inSeason(season: String?): DriverVisual {
    val year = season?.trim()?.take(4)?.toIntOrNull() ?: return this
    if (year >= FirstPermanentNumberSeason) return this
    return copy(numberArtUrl = null, season = year)
}

/**
 * Whether [known], found by this driver's code or number, is the same person: the same family name
 * and, where both are known, a matching given name (Mick is not Michael Schumacher). A driver known
 * only by a code matches a lookup with the same code; one known only by a number matches any.
 */
private fun DriverVisual.isSameDriverAs(known: DriverVisual): Boolean {
    val family = plainName(familyName)
    val knownFamily = plainName(known.familyName)
    val named = family.isNotEmpty() && family != plainName(code) && family != number?.toString()
    if (!named) return code.length != 3 || code.equals(known.code, ignoreCase = true)
    if (knownFamily.isEmpty()) return true
    if (family != knownFamily) return false
    val given = plainName(fullName).removeSuffix(family).trim()
    val knownGiven = plainName(known.fullName).removeSuffix(knownFamily).trim()
    return given.isEmpty() || knownGiven.isEmpty() || given.contains(knownGiven) || knownGiven.contains(given)
}

/** A name without case, accents and repeated spaces, such as "perez" for "Pérez". */
private fun plainName(value: String): String =
    java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .lowercase()
        .replace(Regex("\\s+"), " ")
        .trim()

/** The team of a driver or a standings line, for its white logo and car: by name, else by colour. */
internal fun teamOf(name: String?, color: Color?): TeamVisual? {
    if (!name.isNullOrBlank()) {
        val team = resolveTeam(null, name)
        if (team.logoUrl != null || team.carUrl != null) return team
    }
    if (color == null || color == Color.Unspecified) return null
    val info = runCatching { F1DataProvider.getAllTeams() }.getOrNull()
        ?.firstOrNull { parseHexColor(it.color) == color } ?: return null
    return resolveTeam(info.id, info.displayName)
}

/** [teamOf], remembered for the composition. */
@Composable
internal fun rememberTeam(name: String?, color: Color?): TeamVisual? = remember(name, color) { teamOf(name, color) }

/** Where the race number art goes behind a portrait. */
internal enum class DriverPhotoSize {
    /** Full-bleed hero: the number large, left of the portrait and behind the head. */
    Hero,

    /** A card photo, a column of a top three or a tile: the number behind the head. */
    Card,
}

/**
 * A driver on the team colour: the race number art behind, and the portrait scaled by [scale]
 * times the panel height, standing [headroom] (a fraction of the height) below the top and moved
 * sideways by [shift]. The panel itself is clipped by the caller.
 */
@Composable
internal fun BoxScope.DriverPhoto(
    driver: DriverVisual?,
    size: DriverPhotoSize = DriverPhotoSize.Card,
    scale: Float = 1.16f,
    headroom: Float = 0.06f,
    shift: Dp = 0.dp,
    color: Color = panelColor(driver?.teamColor),
) {
    BoxWithConstraints(
        Modifier
            .matchParentSize()
            .background(color)
            .clipToBounds(),
    ) {
        val w = maxWidth
        val h = maxHeight
        val numberArt = driver?.numberArtUrl
        if (numberArt != null) {
            // Sized by the unit's height and each image's own shape, wide enough that the digits
            // show on both sides of the head, and never so wide that a digit leaves the frame.
            when (size) {
                DriverPhotoSize.Hero -> NumberArt(
                    url = numberArt,
                    height = 232.dp,
                    minWidth = 210.dp,
                    maxWidth = w * 1.04f,
                    top = 16.dp,
                    x = (-30).dp,
                )
                DriverPhotoSize.Card -> NumberArt(
                    url = numberArt,
                    height = h * 0.92f,
                    minWidth = w * 1.0f,
                    maxWidth = w * 1.6f,
                    top = h * 0.03f,
                    x = shift * 0.5f,
                    alpha = 0.26f,
                )
            }
        }
        val portraitHeight = h * scale
        Portrait(
            driver = driver,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(x = shift, y = h * headroom)
                .wrapContentSize(align = Alignment.TopCenter, unbounded = true)
                .requiredSize(width = portraitHeight * BustAspect, height = portraitHeight),
            fallbackSize = (h.value * 0.4f),
        )
    }
}

/**
 * The race number art, white and low-contrast, at [height] and the image's own aspect ratio; its
 * width is kept between [minWidth] (so a narrow "1" still shows beside the head) and [maxWidth]
 * (so a wide "44" keeps both digits in frame), the height following the width.
 */
@Composable
private fun BoxScope.NumberArt(url: String, height: Dp, minWidth: Dp, maxWidth: Dp, top: Dp, x: Dp, alpha: Float = NumberArtAlpha) {
    var aspect by remember(url) { mutableStateOf<Float?>(null) }
    val ratio = aspect ?: 1.4f
    val width = (height * ratio).coerceIn(minWidth, maxOf(minWidth, maxWidth))
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        onSuccess = { state ->
            val size = state.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) aspect = size.width / size.height
        },
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset(x = x, y = top)
            .wrapContentSize(align = Alignment.TopCenter, unbounded = true)
            .requiredSize(width, width / ratio)
            .alpha(if (aspect == null) 0f else alpha),
    )
}

/** The portrait, or the race number (or code) set large when there is no portrait. */
@Composable
private fun Portrait(driver: DriverVisual?, modifier: Modifier, fallbackSize: Float) {
    val url = driver?.headshotUrl
    var failed by remember(url) { mutableStateOf(url.isNullOrBlank()) }
    if (failed) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                text = driver?.number?.toString() ?: driver?.code.orEmpty(),
                style = BoxTheme.type.displayLarge.copy(fontSize = fallbackSize.sp, lineHeight = fallbackSize.sp),
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                softWrap = false,
            )
        }
    } else {
        HeadshotImage(url = url, mode = HeadshotMode.BUST, onError = { failed = true }, modifier = modifier)
    }
}

/** A stand-in visual for a driver known only by code, name and colour. */
internal fun driverStandIn(code: String, name: String, color: Color?, number: Int? = null) = DriverVisual(
    fullName = name,
    familyName = name,
    code = code,
    number = number,
    teamName = "",
    teamAbbreviation = "",
    teamColor = color,
    headshotUrl = null,
    numberArtUrl = null,
)
