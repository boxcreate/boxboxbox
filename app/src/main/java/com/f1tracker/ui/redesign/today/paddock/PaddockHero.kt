package com.f1tracker.ui.redesign.today.paddock

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.f1tracker.data.live.LapCount
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.TrackMap
import com.f1tracker.ui.design.components.TrackMapStyle
import com.f1tracker.ui.design.components.WeatherCondition
import com.f1tracker.ui.redesign.round.AutoShrinkText
import com.f1tracker.ui.redesign.round.DriverVisual
import com.f1tracker.ui.redesign.round.FlagImage
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.ScaleDownToFit
import com.f1tracker.ui.redesign.round.WeekendSession
import com.f1tracker.ui.redesign.round.displayRaceTitle
import com.f1tracker.ui.redesign.round.formatTime
import com.f1tracker.ui.redesign.round.trackPoints
import com.f1tracker.ui.redesign.round.valueOrNull
import com.f1tracker.ui.redesign.today.FinaleSummary
import com.f1tracker.ui.redesign.today.LiveExtras
import com.f1tracker.ui.redesign.today.SessionForecast
import com.f1tracker.ui.redesign.today.SessionReminders
import com.f1tracker.ui.redesign.today.TodayRace
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import com.f1tracker.ui.design.paddock.*

/*
 * The hero: one person full bleed on the team colour under the header, the race number and the
 * team's white logo large behind, and the type set over the lower part where the image fades into
 * the ground. In a moment with a ranking, the top three follows as a card, then the actions.
 */

/** The circuit outline across a neutral hero, for a weekend with nobody to feature yet. */
@Composable
internal fun BoxScope.CircuitBackdrop(geometry: LoadState<CircuitGeometry>) {
    val map = geometry.valueOrNull() ?: return
    TrackMap(
        points = remember(map) { map.trackPoints() },
        aspectRatio = map.aspectRatio,
        style = TrackMapStyle.Detailed,
        strokeColor = Color.White.copy(alpha = 0.22f),
        strokeWidth = 6.dp,
        startMarkerColor = null,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 28.dp, start = 40.dp, end = 40.dp)
            .fillMaxWidth()
            .height(200.dp),
    )
}

/** The flag and "Round 23 of 23" over the race title. */
@Composable
internal fun RoundKicker(race: TodayRace) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FlagImage(country = race.country, width = 27.dp, height = 18.dp)
        Text(
            text = "Round ${race.round} of ${race.totalRounds}",
            style = BoxTheme.type.label.copy(fontFeatureSettings = "tnum"),
            color = BoxTheme.colors.textSoft,
            maxLines = 1,
        )
    }
}

/** Who the countdown hero features, and the line that says why. */
internal class HeroSubject(val driver: DriverVisual, val line: String, val figure: String?)

/**
 * The next session's countdown: the featured driver, the race, why they are featured (such as
 * "Hadjar starts from pole"), the countdown to the start, the start time with the forecast, and
 * the weekend and reminder actions.
 */
@Composable
internal fun CountdownHero(
    race: TodayRace,
    session: WeekendSession,
    subject: HeroSubject?,
    forecast: SessionForecast?,
    geometry: LoadState<CircuitGeometry>,
    now: State<Instant>,
    onOpenRace: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    PhotoHero(
        subject = subject?.driver,
        description = subject?.let { "${it.driver.fullName}, ${it.driver.teamName}" },
        backdrop = { CircuitBackdrop(geometry) },
    ) {
        RoundKicker(race)
        Spacer(Modifier.height(10.dp))
        AutoShrinkText(
            text = displayRaceTitle(race.raceName),
            style = heroTitleStyle(),
            color = colors.text,
            minFontSize = 20.sp,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        if (subject != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = subject.line, style = type.buttonSecondary, color = colors.textSoft, maxLines = 1)
                if (subject.figure != null) {
                    Text(
                        text = subject.figure,
                        style = type.timing,
                        color = colors.text2,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(HeroBlockGap + 4.dp))
        val remaining = Duration.between(now.value, session.start).coerceAtLeast(Duration.ZERO)
        ScaleDownToFit(Modifier.fillMaxWidth()) { Countdown(remaining) }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (session.kind.isRace) "Lights out" else session.kind.label,
                style = type.label,
                color = colors.text2,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = startTimeText(session.start, now.value),
                style = type.clockSmall,
                color = colors.text,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.weight(1f))
            if (forecast != null) Forecast(forecast)
        }
        Spacer(Modifier.height(HeroBlockGap))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(text = "Race weekend", onClick = onOpenRace, modifier = Modifier.weight(1f))
            ReminderButton(race = race, session = session, modifier = Modifier.weight(1f))
        }
    }
}

/** The forecast as a glyph and a line, such as "25°C, dry". */
@Composable
private fun Forecast(forecast: SessionForecast) {
    val colors = BoxTheme.colors
    val (icon, tint) = when (forecast.condition) {
        WeatherCondition.Clear -> BoxIcons.Sun to colors.yellow
        WeatherCondition.Cloudy -> BoxIcons.Cloud to colors.text2
        WeatherCondition.Rain -> BoxIcons.Rain to colors.tyreWet
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(text = forecast.text, style = BoxTheme.type.label, color = colors.textSoft, maxLines = 1)
    }
}

/** "6:30 PM" today, or "Sun 6:30 PM" on another day. */
private fun startTimeText(start: Instant, now: Instant): String {
    val zone = ZoneId.systemDefault()
    val time = formatTime(start).uppercase()
    val day = start.atZone(zone).toLocalDate()
    if (day == now.atZone(zone).toLocalDate()) return time
    val weekday = day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
    return "$weekday $time"
}

/** "Remind me" for the session, 15 minutes before it starts; "Reminder on" once set. */
@Composable
private fun ReminderButton(race: TodayRace, session: WeekendSession, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val reminderId = session.id(race.season, race.round)
    var reminderSet by remember(reminderId) { mutableStateOf(SessionReminders.isScheduled(context, reminderId)) }

    fun schedule() {
        val outcome = SessionReminders.schedule(
            context = context,
            id = reminderId,
            title = race.raceName,
            text = "${session.kind.label} starts in 15 minutes.",
            sessionStartMs = session.start.toEpochMilli(),
        )
        when (outcome) {
            SessionReminders.Outcome.Scheduled -> {
                reminderSet = true
                toast(context, "Reminder set for ${formatTime(session.start.minusMillis(SessionReminders.LEAD_TIME_MS))}")
            }
            SessionReminders.Outcome.TooLate -> toast(context, "${session.kind.label} starts in less than 15 minutes")
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) schedule() else toast(context, "Allow notifications to get session reminders")
    }
    CardButton(
        text = if (reminderSet) "Reminder on" else "Remind me",
        primary = false,
        onClick = {
            when {
                reminderSet -> {
                    SessionReminders.cancel(context, reminderId)
                    reminderSet = false
                    toast(context, "Reminder removed")
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                !SessionReminders.canNotify(context) -> toast(context, "Notifications are turned off for this app")
                else -> schedule()
            }
        },
        modifier = modifier,
    )
}

private fun toast(context: Context, text: String) {
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}

/**
 * The session under way: the leader full bleed with the live tag and the lap, the track status,
 * the top three as a card (the leader, then the gaps), and the Live actions.
 */
@Composable
internal fun LiveHero(
    race: TodayRace,
    session: WeekendSession,
    top: List<TopThreeEntry>,
    lap: LapCount?,
    raceLike: Boolean,
    extras: LiveExtras?,
    fallback: DriverVisual?,
    onOpenLive: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val leader = top.firstOrNull()
    PhotoHero(
        subject = leader?.driver ?: fallback,
        description = leader?.let { "${it.name} leads" },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiveTag()
            Text(text = "${session.kind.label}, ${race.raceName}", style = type.label, color = colors.textSoft, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        // The lap sits on the name's line, its label beside the figure rather than above it, so the
        // hero keeps the same room above the navigation bar as the other moments.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AutoShrinkText(
                text = (leader?.name ?: session.kind.label).uppercase(),
                style = heroTitleStyle(),
                color = colors.text,
                maxLines = 1,
                minFontSize = 18.sp,
                modifier = Modifier.weight(1f),
            )
            if (lap != null) {
                Spacer(Modifier.width(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = lap.total?.let { "Lap ${lap.current} of $it" } ?: "Lap ${lap.current}"
                    },
                ) {
                    Text(
                        text = "LAP",
                        style = type.micro.copy(letterSpacing = 1.sp),
                        color = colors.text2,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(
                        text = buildAnnotatedString {
                            append(lap.current.toString())
                            lap.total?.let { total ->
                                withStyle(SpanStyle(color = colors.text3, fontSize = 20.sp)) { append("/$total") }
                            }
                        },
                        style = heroTitleStyle(),
                        color = colors.text,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        if (extras != null) {
            Spacer(Modifier.height(8.dp))
            StatusLine(extras)
        }
        if (top.size >= 3) {
            Spacer(Modifier.height(HeroBlockGap))
            TopThreeCard(entries = top, onClick = onOpenLive, clickLabel = if (raceLike) "Open live timing" else "Open live timing")
        }
        Spacer(Modifier.height(HeroBlockGap))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(text = "Follow live", onClick = onOpenLive, modifier = Modifier.weight(1f))
            CardButton(text = "Listen live", onClick = onOpenLive, primary = false, modifier = Modifier.weight(1f))
        }
    }
}

/** Track status, overtake mode and the fastest lap, in one line. */
@Composable
private fun StatusLine(extras: LiveExtras) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val status = extras.trackStatus.lowercase()
            val dot = when {
                extras.trackClear -> colors.green
                "red" in status -> colors.live
                else -> colors.yellow
            }
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot),
            )
            Text(text = extras.trackStatus, style = type.label, color = colors.textSoft, maxLines = 1)
        }
        if (extras.overtakeEnabled) {
            Text(text = "Overtake on", style = type.label, color = colors.textSoft, maxLines = 1)
        }
        if (extras.fastestLapCode != null && extras.fastestLapTime != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "Fastest", style = type.label, color = colors.text2, maxLines = 1)
                Text(
                    text = "${extras.fastestLapCode} ${extras.fastestLapTime}",
                    style = type.timing.copy(fontSize = 13.sp),
                    color = colors.purple,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * The chequered flag: the winner full bleed, "Verstappen wins", the race and a provisional tag,
 * the podium as a card with the gaps, and the results.
 */
@Composable
internal fun FlagHero(
    race: TodayRace,
    podium: List<TopThreeEntry>,
    provisional: Boolean,
    geometry: LoadState<CircuitGeometry>,
    onOpenResults: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val winner = podium.firstOrNull()
    PhotoHero(
        subject = winner?.driver,
        description = winner?.let { "${it.name} wins the ${race.raceName}" },
        backdrop = { CircuitBackdrop(geometry) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FlagImage(country = race.country, width = 27.dp, height = 18.dp)
            Text(text = race.raceName, style = type.label, color = colors.textSoft, maxLines = 1)
            if (provisional) Tag("Provisional")
        }
        Spacer(Modifier.height(10.dp))
        AutoShrinkText(
            text = if (winner != null) "${winner.name.uppercase()}\nWINS" else displayRaceTitle(race.raceName),
            style = heroTitleStyle(),
            color = colors.text,
            minFontSize = 20.sp,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        if (winner == null) {
            Spacer(Modifier.height(8.dp))
            Text(text = "Results follow shortly after the flag.", style = type.buttonSecondary, color = colors.textSoft, maxLines = 1)
        }
        if (podium.size >= 3) {
            Spacer(Modifier.height(HeroBlockGap))
            TopThreeCard(entries = podium, onClick = onOpenResults, clickLabel = "Open the results")
        }
        Spacer(Modifier.height(HeroBlockGap))
        CardButton(text = "See results", onClick = onOpenResults, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * The season's champion full bleed: "2026 World Champion" and the name, then the championship's
 * top three as a card when it is known (otherwise the champion's points, wins and margin as aligned
 * figures), and the final standings.
 */
@Composable
internal fun ChampionHero(
    summary: FinaleSummary,
    top: List<TopThreeEntry>?,
    onOpenStandings: () -> Unit,
    constructors: (@Composable () -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val champion = remember(summary.champion) { summary.champion.canonical() }
    PhotoHero(
        subject = champion,
        description = "${summary.season} world champion ${champion.fullName}, ${summary.points} points, ${summary.wins} wins",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(BoxIcons.Trophy, contentDescription = null, tint = colors.textSoft, modifier = Modifier.size(16.dp))
            Text(text = "${summary.season} World Champion", style = type.label, color = colors.textSoft, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        val given = champion.fullName.removeSuffix(champion.familyName).trim()
        AutoShrinkText(
            text = listOf(given, champion.familyName).filter { it.isNotBlank() }.joinToString("\n").uppercase(),
            style = heroTitleStyle(),
            color = colors.text,
            minFontSize = 20.sp,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        Spacer(Modifier.height(HeroBlockGap))
        if (top != null && top.size >= 3) {
            TopThreeCard(entries = top, onClick = onOpenStandings, clickLabel = "Open the final standings")
        } else {
            Row(Modifier.fillMaxWidth()) {
                HeroStat(summary.points, "points", Modifier.weight(1f))
                HeroStat(summary.wins, if (summary.wins == "1") "win" else "wins", Modifier.weight(1f))
                if (summary.margin != null) {
                    HeroStat(summary.margin, summary.runnerUp?.let { "over $it" } ?: "margin", Modifier.weight(1.3f))
                } else {
                    Spacer(Modifier.weight(1.3f))
                }
            }
        }
        if (constructors != null) {
            Spacer(Modifier.height(12.dp))
            constructors()
        }
        Spacer(Modifier.height(HeroBlockGap))
        CardButton(text = "Final standings", onClick = onOpenStandings, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun HeroStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = value, style = BoxTheme.type.displayMedium, color = BoxTheme.colors.text, maxLines = 1, softWrap = false)
        Text(text = label, style = BoxTheme.type.label, color = BoxTheme.colors.text2, maxLines = 1)
    }
}
