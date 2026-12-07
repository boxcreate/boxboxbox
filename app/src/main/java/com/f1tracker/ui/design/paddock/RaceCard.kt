package com.f1tracker.ui.design.paddock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.redesign.round.AutoShrinkText
import com.f1tracker.ui.redesign.round.FlagImage
import com.f1tracker.ui.redesign.round.displayRaceTitle
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Race cards: a race without a photo, as a photo card led by its [RaceImage] (the host's flag with
 * the circuit outline), and a season whose calendar is not out yet, in the same shape.
 */

/** Height of the race image on a [RaceCard] and a [SeasonPlaceholderCard]. */
internal val RaceImageHeight = 156.dp

/**
 * A race as a card: its flag and circuit as the image, then the flag and round ("Round 1 of 24"),
 * the race title in the display face, the circuit's name and the weekend's dates, with the days to
 * go against the right edge. Use it for any upcoming race shown on its own, such as a season opener
 * or a calendar entry.
 */
@Composable
internal fun RaceCard(
    round: String,
    totalRounds: Int?,
    raceName: String,
    country: String,
    raceStart: Instant,
    now: Instant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val days = Duration.between(now, raceStart).toDays().coerceAtLeast(0)
    val circuitName = rememberCircuitName(country, raceName)
    PhotoCard(
        modifier = modifier,
        photoHeight = RaceImageHeight,
        onClick = onClick,
        clickLabel = "Open $raceName",
        photo = { RaceImage(country = country, raceName = raceName) },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlagImage(country = country, width = 24.dp, height = 16.dp)
                    Text(text = totalRounds?.let { "Round $round of $it" } ?: "Round $round", style = type.label, color = colors.textSoft, maxLines = 1)
                }
                Spacer(Modifier.height(8.dp))
                AutoShrinkText(
                    text = displayRaceTitle(raceName),
                    style = cardDisplayTitle(),
                    color = colors.text,
                    minFontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                if (circuitName != null) {
                    Text(text = circuitName, style = type.label, color = colors.textSoft, maxLines = 2)
                    Spacer(Modifier.height(2.dp))
                }
                Text(text = weekendDates(raceStart), style = type.label, color = colors.text2, maxLines = 1)
            }
            Spacer(Modifier.width(16.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(text = days.toString(), style = cardDisplayFigure(), color = colors.text, maxLines = 1)
                Text(text = if (days == 1L) "day to go" else "days to go", style = type.label, color = colors.text2, maxLines = 1)
            }
        }
    }
}

/**
 * A season before its calendar is out, in the shape of a [RaceCard]: the year set large as the
 * image, then "2027 calendar / NOT OUT YET" and when the first race appears.
 */
@Composable
internal fun SeasonPlaceholderCard(season: String, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    PhotoCard(
        modifier = modifier,
        photoHeight = RaceImageHeight,
        photo = { SeasonImage(season) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Text(text = "$season calendar", style = type.label, color = colors.textSoft, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            Text(text = "NOT OUT YET", style = cardDisplayTitle(), color = colors.text, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "The opening race and its countdown show up here the day the calendar is announced.",
                style = type.label,
                color = colors.text2,
            )
        }
    }
}

/** Skeleton of a [RaceCard] at about its height. */
@Composable
internal fun RaceCardSkeleton(modifier: Modifier = Modifier) {
    CardSkeleton(RaceImageHeight + 150.dp, modifier)
}

/**
 * The race weekend's dates from Friday to the race day, such as "12–14 March 2027", or
 * "30 May – 1 June 2027" across a month.
 */
internal fun weekendDates(raceStart: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val last = raceStart.atZone(zone).toLocalDate()
    val first = last.minusDays(2)
    val month = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
    return if (first.month == last.month) {
        "${first.dayOfMonth}–${last.dayOfMonth} ${last.format(month)} ${last.year}"
    } else {
        "${first.dayOfMonth} ${first.format(month)} – ${last.dayOfMonth} ${last.format(month)} ${last.year}"
    }
}
