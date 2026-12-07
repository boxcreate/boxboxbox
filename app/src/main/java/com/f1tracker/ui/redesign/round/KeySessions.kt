package com.f1tracker.ui.redesign.round

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.CardCarousel
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.CardSkeleton
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.LiveTag
import com.f1tracker.ui.design.paddock.Tag
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/*
 * The race and the sprint are the sessions most people plan around, so their local start times
 * are always shown first and highlighted, ahead of practice and qualifying.
 */

/** The race followed by the sprint, when the weekend has one. */
fun keySessions(sessions: List<WeekendSession>): List<WeekendSession> =
    listOfNotNull(
        sessions.firstOrNull { it.kind == SessionKind.RACE },
        sessions.firstOrNull { it.kind == SessionKind.SPRINT },
    )

/** Every session that is not the race or the sprint, latest first. */
fun otherSessionsLatestFirst(sessions: List<WeekendSession>): List<WeekendSession> =
    sessions.filter { !it.kind.isRace }.sortedByDescending { it.start }

/**
 * When a session starts relative to [now]: "Live now", "Finished", "Today", "Tomorrow" or
 * "In 3 days". Within six hours it gives hours and minutes, for example "In 2 h 15 min".
 */
fun startsIn(session: WeekendSession, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    if (session.isLive(now)) return "Live now"
    if (session.isFinished(now)) return "Finished"
    val remaining = Duration.between(now, session.start)
    if (remaining < Duration.ofHours(6)) {
        val hours = remaining.toHours()
        val minutes = remaining.toMinutes() % 60
        return when {
            hours == 0L -> "In $minutes min"
            minutes == 0L -> "In $hours h"
            else -> "In $hours h $minutes min"
        }
    }
    val days = Duration.between(
        LocalDate.now(zone).atStartOfDay(zone),
        session.start.atZone(zone).toLocalDate().atStartOfDay(zone),
    ).toDays()
    return when (days) {
        0L -> "Today"
        1L -> "Tomorrow"
        else -> "In $days days"
    }
}

/**
 * Compact race and sprint times for the Today hero card: the session and weekday over the local
 * start time in clock figures. Sessions that are finished or equal to [exclude] (the session the
 * card already counts down to) are left out. Nothing is drawn when no session remains.
 */
@Composable
fun KeyTimesRow(
    sessions: List<WeekendSession>,
    now: Instant,
    modifier: Modifier = Modifier,
    exclude: WeekendSession? = null,
) {
    val shown = keySessions(sessions).filter { it != exclude && !it.isFinished(now) }
    if (shown.isEmpty()) return
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { session ->
            val isRace = session.kind == SessionKind.RACE
            val live = session.isLive(now)
            val weekday = session.start.atZone(ZoneId.systemDefault()).dayOfWeek
                .getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.text.copy(alpha = 0.06f))
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${session.kind.label}, ${formatWeekdayTime(session.start)}"
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "${session.kind.label} · $weekday",
                    style = type.caption.copy(fontWeight = FontWeight.Bold),
                    color = if (isRace) colors.pinkTonalText else colors.text2,
                    maxLines = 1,
                )
                if (live) {
                    Text(text = "Live now", style = type.rowTitle, color = colors.live, maxLines = 1)
                } else {
                    Text(
                        text = clockTime(session.start, meridiemSize = 10.sp, meridiemColor = colors.text2),
                        style = type.clockSmall,
                        color = colors.text,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * The race and the sprint as cards of one size at the top of a round's schedule, the race first;
 * on a sprint weekend they swipe sideways with the sprint peeking in. Each card names the session,
 * says how soon it starts, and sets the day and the local start time in clock figures against the
 * right edge.
 */
@Composable
fun KeySessionTiles(
    sessions: List<WeekendSession>,
    now: Instant,
    modifier: Modifier = Modifier,
) {
    val key = keySessions(sessions)
    if (key.isEmpty()) return
    if (key.size == 1) {
        KeySessionCard(key.first(), now, Modifier.padding(horizontal = Gutter))
    } else {
        CardCarousel(items = key, key = { it.kind.name }, modifier = modifier) { session, width ->
            KeySessionCard(session, now, Modifier.width(width))
        }
    }
}

/** Height of a key session card. */
internal val KeySessionHeight = 124.dp

@Composable
private fun KeySessionCard(session: WeekendSession, now: Instant, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val live = session.isLive(now)
    val finished = session.isFinished(now)
    val local = session.start.atZone(ZoneId.systemDefault())
    val description = "${session.kind.label}, ${formatDayTime(session.start)}, ${startsIn(session, now)}"
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(KeySessionHeight)
            .clip(CardShape)
            .background(colors.card)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (session.kind == SessionKind.RACE) "Lights out" else session.kind.label,
                style = type.labelStrong.copy(fontSize = 14.sp),
                color = colors.textSoft,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            when {
                live -> LiveTag()
                finished -> Text(text = "Finished", style = type.label, color = colors.text3, maxLines = 1)
                else -> Tag(startsIn(session, now))
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = local.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                    style = cardDisplayTitle().copy(fontSize = 20.sp, lineHeight = 22.sp),
                    color = if (finished) colors.text2 else colors.text,
                    maxLines = 1,
                )
                Text(
                    text = formatDayMonthLong(session.start),
                    style = type.label,
                    color = colors.text2,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = clockTime(session.start, meridiemSize = 13.sp, meridiemColor = colors.text2),
                style = type.clock,
                color = if (finished) colors.text2 else colors.text,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Skeleton of [KeySessionTiles] with one card, at its size. */
@Composable
internal fun KeySessionSkeleton() {
    CardSkeleton(KeySessionHeight, Modifier.padding(horizontal = Gutter))
}

/**
 * Sessions of a weekend as rows inside one card, in the order given: a date block, the session over
 * its local start and end, and the live tag, "Up next" or "Finished". The next session is worked
 * out from [all] sessions of the weekend.
 */
@Composable
internal fun ScheduleCard(sessions: List<WeekendSession>, all: List<WeekendSession> = sessions) {
    val now = Instant.now()
    val next = all.filter { !it.isFinished(now) && !it.isLive(now) }.minByOrNull { it.start }
    Column(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card)
            .padding(vertical = 6.dp),
    ) {
        sessions.forEach { session -> ScheduleRow(session = session, now = now, isNext = session == next) }
    }
}

@Composable
private fun ScheduleRow(session: WeekendSession, now: Instant, isNext: Boolean) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val live = session.isLive(now)
    val finished = session.isFinished(now)
    val local = session.start.atZone(ZoneId.systemDefault())
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.tile),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = local.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).uppercase(Locale.ENGLISH),
                style = type.tiny.copy(fontWeight = FontWeight.Bold),
                color = colors.text3,
                maxLines = 1,
            )
            Text(
                text = local.dayOfMonth.toString(),
                style = type.figureCompact.copy(fontSize = 16.sp, lineHeight = 18.sp),
                color = if (finished) colors.text2 else colors.text,
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = session.kind.label,
                style = type.rowTitle.copy(fontSize = 16.sp),
                color = if (finished) colors.text2 else colors.text,
                maxLines = 1,
            )
            Text(
                text = "${formatTime(session.start)} – ${formatTime(session.end)}",
                style = type.label.copy(fontFeatureSettings = "tnum"),
                color = colors.text2,
                maxLines = 1,
            )
        }
        when {
            live -> LiveTag()
            isNext -> Tag("Up next")
            finished -> Text(text = "Finished", style = type.label, color = colors.text3, maxLines = 1)
        }
    }
}

/** The start time as "6:30" followed by a smaller "PM", for the clock styles. */
internal fun clockTime(instant: Instant, meridiemSize: TextUnit, meridiemColor: Color): AnnotatedString {
    val parts = formatTime(instant).split(' ')
    return buildAnnotatedString {
        append(parts.first())
        if (parts.size > 1) {
            withStyle(SpanStyle(fontSize = meridiemSize, color = meridiemColor)) {
                append(" ")
                append(parts.drop(1).joinToString(" ").uppercase(Locale.ENGLISH))
            }
        }
    }
}
