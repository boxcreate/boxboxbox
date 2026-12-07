package com.f1tracker.ui.redesign.calendar

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.paddock.CardSkeleton
import com.f1tracker.ui.design.paddock.DriverPhoto
import com.f1tracker.ui.design.paddock.FitWidth
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.HeaderGap
import com.f1tracker.ui.design.paddock.LiveTag
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.RaceImage
import com.f1tracker.ui.design.paddock.SidePhotoCard
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.SquareShape
import com.f1tracker.ui.design.paddock.Tag
import com.f1tracker.ui.design.paddock.canonical
import com.f1tracker.ui.design.paddock.cardDisplayFigure
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.design.paddock.rememberCircuitName
import com.f1tracker.ui.redesign.round.AutoShrinkText
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.FlagImage
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.displayRaceTitle
import com.f1tracker.ui.redesign.round.formatTime
import com.f1tracker.ui.redesign.round.relativeDay
import com.f1tracker.ui.redesign.round.shortRaceName
import com.f1tracker.ui.redesign.feed.MediaBadge
import com.f1tracker.ui.redesign.standings.SeasonPicker
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale

/*
 * The calendar's cards. Every round is a card led by a photo: the host's flag with the circuit for
 * a race to come, the winner on the team colour for a race that has been run. The current or next
 * round leads the screen as a large card with the season's progress.
 */

/** Height of an [UpcomingRoundCard] and a [ResultRoundCard]. */
internal val RoundCardHeight = 128.dp

/** Share of a round card's width taken by its photo. */
private const val RoundPhotoFraction = 0.4f

/** Height of the race image of the [FeaturedRoundCard]. */
internal val FeaturedImageHeight = 176.dp

/** Height of the [FeaturedRoundCard] at the default font scale, for its skeleton. */
internal val FeaturedCardHeight = FeaturedImageHeight + 252.dp

/**
 * The season header on the ground: the season's state as a section title, such as "18 of 24 races
 * done", with the season picker against the right edge.
 */
@Composable
internal fun SeasonHeader(
    title: String?,
    season: String,
    seasons: List<String>,
    currentSeason: String,
    onSelectSeason: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Gutter, end = Gutter, top = 4.dp, bottom = HeaderGap)
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (title != null) {
                Text(
                    text = title,
                    style = BoxTheme.type.sectionTitle.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = BoxTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            } else {
                SkeletonBar(150.dp, 18.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        SeasonPicker(season = season, seasons = seasons, onSelect = onSelectSeason, currentSeason = currentSeason)
    }
}

/**
 * The current or next round as the screen's hero card: the host's flag with the circuit forms its
 * top, then the round, the race title, the circuit and the dates with the days to go against the
 * right edge, the next session with its local start, and the season's progress, one segment per
 * round. The whole card opens the round.
 */
@Composable
internal fun FeaturedRoundCard(
    round: CalendarRound,
    season: CalendarSeason,
    now: Instant,
    onClick: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val firstStart = round.sessions.firstOrNull()?.start ?: round.raceStart
    val thisWeekend = firstStart != null && Duration.between(now, firstStart) < Duration.ofDays(5)
    val circuitName = rememberCircuitName(round.country, round.raceName)
    val total = season.rounds.size
    PhotoCard(
        modifier = Modifier.padding(horizontal = Gutter),
        photoHeight = FeaturedImageHeight,
        onClick = onClick,
        clickLabel = "Open ${round.raceName}",
        photo = {
            RaceImage(country = round.country, raceName = round.raceName)
            if (round.isSprintWeekend) {
                MediaBadge(
                    text = "Sprint weekend",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                )
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlagImage(country = round.country, width = 24.dp, height = 16.dp)
                Text(
                    text = if (total > 0) "Round ${round.round} of $total" else "Round ${round.round}",
                    style = type.label.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSoft,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Tag(if (thisWeekend) "This weekend" else "Next race")
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    AutoShrinkText(
                        text = displayRaceTitle(round.raceName),
                        style = cardDisplayTitle(),
                        color = colors.text,
                        minFontSize = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { heading() },
                    )
                    Spacer(Modifier.height(8.dp))
                    if (circuitName != null) {
                        Text(text = circuitName, style = type.label, color = colors.textSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(
                        text = round.weekendRange()?.let { "$it ${round.raceYear()}" } ?: "Dates to be confirmed",
                        style = type.label.copy(fontFeatureSettings = "tnum"),
                        color = colors.text2,
                        maxLines = 1,
                    )
                }
                val countdown = countdownFigure(round, now)
                if (countdown != null) {
                    Spacer(Modifier.width(16.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(text = countdown.first, style = cardDisplayFigure(), color = colors.text, maxLines = 1)
                        Text(text = countdown.second, style = type.label, color = colors.text2, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            NextSessionRow(round, now)
            Spacer(Modifier.height(14.dp))
            ProgressStrip(season)
        }
    }
}

/** The days, or within a day the hours, until the race starts, with their label; null once it has. */
private fun countdownFigure(round: CalendarRound, now: Instant): Pair<String, String>? {
    val start = round.raceStart ?: return null
    if (round.sessionTimesKnown && round.sessions.any { it.isLive(now) }) return null
    val remaining = Duration.between(now, start)
    if (remaining.isNegative) return null
    val days = remaining.toDays()
    return when {
        days >= 1 -> days.toString() to if (days == 1L) "day to go" else "days to go"
        else -> remaining.toHours().coerceAtLeast(1).let { hours -> hours.toString() to if (hours == 1L) "hour to go" else "hours to go" }
    }
}

/**
 * The weekend's next session: its name and day on the left and its local start in clock figures
 * against the right edge, the live tag while one runs, or "time TBC" while the timetable is not
 * confirmed.
 */
@Composable
private fun NextSessionRow(round: CalendarRound, now: Instant) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val timed = round.sessionTimesKnown
    val live = if (timed) round.sessions.firstOrNull { it.isLive(now) } else null
    val next = round.sessions.firstOrNull { !it.isFinished(now) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            round.raceStart == null && round.sessions.isEmpty() -> Text(
                text = "Timetable to be confirmed",
                style = type.label,
                color = colors.text2,
                maxLines = 1,
            )
            live != null -> {
                Text(text = live.kind.label, style = type.rowTitle.copy(fontSize = 16.sp), color = colors.text, maxLines = 1, modifier = Modifier.weight(1f))
                LiveTag()
            }
            next == null -> Text(text = "Race finished, results soon", style = type.label, color = colors.text2, maxLines = 1)
            else -> {
                val zone = if (timed) ZoneId.systemDefault() else ZoneOffset.UTC
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.Bold)) { append(next.kind.label) }
                        append("  ")
                        append(sessionDay(next.start, now, zone))
                    },
                    style = type.label.copy(fontSize = 14.sp),
                    color = colors.text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                if (timed) {
                    Text(
                        text = formatTime(next.start).uppercase(Locale.ENGLISH),
                        style = type.clockSmall,
                        color = colors.text,
                        maxLines = 1,
                        softWrap = false,
                    )
                } else {
                    Text(text = "Time TBC", style = type.label, color = colors.text2, maxLines = 1)
                }
            }
        }
    }
}

/** "Today", "Tomorrow" or a weekday within the week, then "Sun 7 Mar" further ahead. */
private fun sessionDay(start: Instant, now: Instant, zone: ZoneId): String {
    val days = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), start.atZone(zone).toLocalDate())
    return if (days in 0..6) {
        relativeDay(start, now, zone).replaceFirstChar { it.titlecase(Locale.ENGLISH) }
    } else {
        WeekdayDateFormat.format(start.atZone(zone))
    }
}

/**
 * The season's progress: one segment per round, raced rounds in white, the featured round in pink
 * and the rest on the raised surface, with the first and last race dates beneath.
 */
@Composable
private fun ProgressStrip(data: CalendarSeason) {
    val colors = BoxTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = "${data.doneCount} of ${data.rounds.size} races done" },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            data.rounds.forEach { round ->
                val tint = when {
                    round.finished -> colors.text.copy(alpha = 0.9f)
                    round.round == data.featured?.round -> colors.pink
                    else -> colors.raised
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(BoxShapes.pill)
                        .background(tint),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            val style = BoxTheme.type.caption.copy(fontFeatureSettings = "tnum")
            Text(text = data.rounds.firstOrNull()?.raceDate().orEmpty(), style = style, color = colors.text2, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(text = data.rounds.lastOrNull()?.raceDate().orEmpty(), style = style, color = colors.text2, maxLines = 1)
        }
    }
}

/**
 * A round still to come as a card: the host's flag with the circuit forms its left side, then the
 * round and the weekend's dates, the race in the display face and the race start in your time.
 */
@Composable
internal fun UpcomingRoundCard(round: CalendarRound, onClick: () -> Unit, modifier: Modifier = Modifier) {
    RoundCardFrame(
        round = round,
        flag = false,
        kicker = listOfNotNull("Round ${round.round}", round.weekendRange()).joinToString(" · "),
        onClick = onClick,
        modifier = modifier,
        photo = { RaceImage(country = round.country, raceName = round.raceName) },
    ) { RaceStartLine(round) }
}

/**
 * A round that has been run as a card: the winner on the team colour forms its left side, then the
 * round and the race date, the race in the display face and the winner's name. While the winners
 * load the photo waits as a placeholder; without a winner the race's flag and circuit stand in.
 */
@Composable
internal fun ResultRoundCard(
    round: CalendarRound,
    winners: LoadState<Map<String, DriverVisual>>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val raw = (winners as? LoadState.Ready)?.value?.get(round.round)
    val winner = remember(raw) { raw?.canonical() }
    val loading = winners is LoadState.Loading
    RoundCardFrame(
        round = round,
        flag = true,
        kicker = listOfNotNull("Round ${round.round}", round.raceDate()).joinToString(" · "),
        onClick = onClick,
        modifier = modifier,
        photo = {
            Crossfade(
                targetState = winner to loading,
                animationSpec = BoxMotion.fade(),
                label = "winnerPhoto",
                modifier = Modifier.matchParentSize(),
            ) { (driver, waiting) ->
                Box(Modifier.fillMaxSize()) {
                    when {
                        driver != null -> DriverPhoto(driver = driver, scale = 1.12f, headroom = 0.08f)
                        waiting -> SkeletonBlock(Modifier.fillMaxSize(), shape = SquareShape)
                        else -> RaceImage(country = round.country, raceName = round.raceName)
                    }
                }
            }
        },
    ) {
        when {
            winner != null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "Won by ${winner.fullName}" },
            ) {
                Icon(BoxIcons.Trophy, contentDescription = null, tint = colors.text2, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                FitWidth(Modifier.weight(1f)) {
                    Text(text = winner.fullName, style = BoxTheme.type.rowTitle.copy(fontSize = 16.sp), color = colors.text, maxLines = 1, softWrap = false)
                }
            }
            loading -> SkeletonBar(112.dp, 14.dp)
            else -> Text(text = "Result to follow", style = BoxTheme.type.label, color = colors.text2, maxLines = 1)
        }
    }
}

/**
 * The shared shape of a round card: the [photo] forms the left side, with a sprint badge in its
 * corner on a sprint weekend, and the card continues with the [kicker] (with the host's flag when
 * the photo is not the flag), the race's short name in the display face, and the [bottom] line.
 */
@Composable
private fun RoundCardFrame(
    round: CalendarRound,
    flag: Boolean,
    kicker: String,
    onClick: () -> Unit,
    modifier: Modifier,
    photo: @Composable BoxScope.() -> Unit,
    bottom: @Composable () -> Unit,
) {
    val colors = BoxTheme.colors
    SidePhotoCard(
        height = RoundCardHeight,
        photoFraction = RoundPhotoFraction,
        onClick = onClick,
        clickLabel = "Open ${round.raceName}",
        modifier = modifier.padding(horizontal = Gutter),
        photo = {
            photo()
            if (round.isSprintWeekend) {
                MediaBadge(
                    text = "Sprint",
                    compact = true,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (flag) {
                    FlagImage(country = round.country, width = 21.dp, height = 14.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = kicker,
                    style = BoxTheme.type.label.copy(fontFeatureSettings = "tnum"),
                    color = colors.textSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                AutoShrinkText(
                    text = shortRaceName(round.raceName).uppercase(Locale.ROOT),
                    style = cardDisplayTitle().copy(fontSize = 22.sp, lineHeight = 24.sp),
                    color = colors.text,
                    minFontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                contentAlignment = Alignment.CenterStart,
            ) { bottom() }
        }
    }
}

/** "Race SUN 4:00 PM" in your time, "Race Sun 7 Mar, time TBC", or "Date TBC". */
@Composable
private fun RaceStartLine(round: CalendarRound) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val start = round.raceStart
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = "Race", style = type.label, color = colors.text2, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        when {
            start == null -> Text(text = "Date TBC", style = type.label, color = colors.textSoft, maxLines = 1)
            round.raceTimeKnown -> {
                val weekday = start.atZone(ZoneId.systemDefault()).dayOfWeek
                    .getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).uppercase(Locale.ENGLISH)
                Text(
                    text = "$weekday ${formatTime(start).uppercase(Locale.ENGLISH)}",
                    style = type.clockSmall.copy(fontSize = 14.sp),
                    color = colors.text,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            else -> Text(text = "${round.raceDay()}, time TBC", style = type.label, color = colors.textSoft, maxLines = 1)
        }
    }
}

/** Skeleton of a round card at its size. */
@Composable
internal fun RoundCardSkeleton(modifier: Modifier = Modifier) {
    CardSkeleton(RoundCardHeight, modifier.padding(horizontal = Gutter))
}

/** Skeleton of the [FeaturedRoundCard] at its size. */
@Composable
internal fun FeaturedRoundSkeleton() {
    CardSkeleton(FeaturedCardHeight, Modifier.padding(horizontal = Gutter))
}

/** The race's year, such as "2027", in the zone its date is shown in. */
private fun CalendarRound.raceYear(): String = raceStart?.atZone(dateZone())?.year?.toString().orEmpty()
