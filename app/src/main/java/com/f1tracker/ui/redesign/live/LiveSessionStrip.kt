package com.f1tracker.ui.redesign.live

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.live.ConnectionStatus
import com.f1tracker.data.live.LiveTimingSource
import com.f1tracker.data.live.TrackStatus
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.LiveTag
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.TagShape
import com.f1tracker.ui.design.paddock.cardDisplayFigure
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.redesign.round.AutoShrinkText

/** Inner padding of the race bar card. */
private val BarPadding = 16.dp

/** Height of the status line of the race bar. */
private val StatusLineHeight = 44.dp

/** Height of the title block of the race bar: the session line over the meeting. */
private val TitleBlockHeight = 70.dp

/** Height of the line holding the meeting and the lap counter. */
private val TitleLineHeight = 40.dp

/**
 * The race bar at the top of the Live screen, as one card: LIVE with the session and the fastest
 * lap, the meeting, the lap counter (or the session clock) against the right edge, a thin progress
 * line, and the status line with the track status, overtake mode and the live commentary button,
 * the screen's main action. [clockMs] is read only inside the clock and the progress line, so the
 * per-second tick recomposes those alone.
 */
@Composable
internal fun RaceBar(
    strip: SessionStripUi,
    connection: ConnectionStatus,
    source: LiveTimingSource,
    clockMs: () -> Long?,
    commentaryUrl: String?,
    audio: AudioClipPlayer,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val finished = strip.raceLike && !strip.isRunning && strip.currentLap != null &&
        strip.totalLaps != null && strip.currentLap >= strip.totalLaps
    Column(
        modifier = modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = BarPadding, end = BarPadding, top = 14.dp, bottom = 6.dp),
    ) {
        // The session line runs the full width, so the fastest lap is never cut; the meeting and
        // the lap counter share the line beneath.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (strip.isRunning) LiveTag()
            Text(
                text = buildAnnotatedString {
                    append(strip.sessionName)
                    if (strip.fastestLapCode != null && strip.fastestLapTime != null) {
                        withStyle(SpanStyle(color = colors.text2)) { append("  ·  Fastest ") }
                        withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.Bold)) { append(strip.fastestLapCode) }
                        append(" ")
                        withStyle(SpanStyle(color = colors.purple, fontWeight = FontWeight.Bold)) { append(strip.fastestLapTime) }
                    }
                },
                style = type.label,
                color = colors.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val counterLabel = when {
                strip.raceLike && strip.currentLap != null -> "Lap"
                else -> strip.qualifyingPart ?: "Remaining"
            }
            Text(
                text = counterLabel,
                style = if (strip.qualifyingPart != null && !strip.raceLike) type.micro.copy(fontWeight = FontWeight.Bold) else type.micro,
                color = colors.text2,
                maxLines = 1,
            )
        }
        Row(
            modifier = Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(TitleLineHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AutoShrinkText(
                text = strip.meetingName.uppercase(),
                style = cardDisplayTitle(),
                color = colors.text,
                maxLines = 1,
                minFontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            if (strip.raceLike && strip.currentLap != null) {
                LapCounter(current = strip.currentLap, total = strip.totalLaps)
            } else {
                SessionClock(part = strip.qualifyingPart, clockMs = clockMs)
            }
        }
        SessionProgress(strip = strip, clockMs = clockMs, modifier = Modifier.padding(top = 10.dp))
        Row(
            modifier = Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(StatusLineHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The statuses take the room the commentary button leaves, most important first; one
            // that does not fit is left out whole, and the button is never cut.
            FitRow(spacing = 12.dp, modifier = Modifier.weight(1f)) {
                if (finished) {
                    StatusText(label = "Chequered flag", dot = colors.text)
                } else {
                    TrackStatusMark(strip.trackStatus)
                }
                if (connection != ConnectionStatus.CONNECTED) {
                    val retry = onRetry?.takeIf { connection == ConnectionStatus.DISCONNECTED }
                    Text(
                        text = connectionLabel(connection, source, retryable = retry != null),
                        style = type.label,
                        color = if (connection == ConnectionStatus.DISCONNECTED) colors.lost else colors.text3,
                        maxLines = 1,
                        modifier = if (retry != null) Modifier.clickable(role = Role.Button, onClick = retry) else Modifier,
                    )
                }
                if (strip.raining == true) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(BoxIcons.Rain, contentDescription = null, tint = colors.tyreWet, modifier = Modifier.size(15.dp))
                        Text(text = "Rain", style = type.label, color = colors.textSoft, maxLines = 1)
                    }
                }
                if (strip.raceLike && !finished) {
                    strip.overtakeEnabled?.let { enabled ->
                        StatusText(label = if (enabled) "Overtake on" else "Overtake off", color = if (enabled) colors.textSoft else colors.text3)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            CommentaryButton(url = commentaryUrl, audio = audio)
        }
    }
}

/** Placeholder with the size and shape of [RaceBar], shown while the feed connects. */
@Composable
internal fun RaceBarSkeleton(modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Column(
        modifier = modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = BarPadding, end = BarPadding, top = 14.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TitleBlockHeight),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonBar(120.dp, 20.dp)
                SkeletonBar(180.dp, 22.dp)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBar(24.dp, 10.dp)
                SkeletonBar(84.dp, 30.dp)
            }
        }
        SkeletonBar(width = 1000.dp, height = 4.dp, modifier = Modifier.padding(top = 14.dp).fillMaxWidth())
        Row(
            modifier = Modifier
                .padding(top = 6.dp)
                .fillMaxWidth()
                .height(StatusLineHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkeletonBar(96.dp, 14.dp)
            Spacer(Modifier.weight(1f))
            SkeletonBar(118.dp, 40.dp)
        }
    }
}

@Composable
private fun LapCounter(current: Int, total: Int?) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val description = if (total != null) "Lap $current of $total" else "Lap $current"
    Column(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.End,
    ) {
        Text(
            text = buildAnnotatedString {
                append(current.toString())
                if (total != null) {
                    withStyle(SpanStyle(color = colors.text3, fontSize = 20.sp)) { append("/$total") }
                }
            },
            style = cardDisplayFigure(),
            color = colors.text,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SessionClock(part: String?, clockMs: () -> Long?) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val remaining = clockMs()
    val description = buildString {
        if (part != null) append(part).append(", ")
        if (remaining != null) append(spokenClock(remaining)) else append("no clock")
    }
    Text(
        text = remaining?.let(::formatClock) ?: "–",
        style = type.clock,
        color = colors.text,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    )
}

/** Lap progress for races; elapsed time for practice sessions with a known schedule. */
@Composable
private fun SessionProgress(strip: SessionStripUi, clockMs: () -> Long?, modifier: Modifier = Modifier) {
    val fraction: Float? = when {
        strip.raceLike && strip.currentLap != null && strip.totalLaps != null && strip.totalLaps > 0 ->
            strip.currentLap.toFloat() / strip.totalLaps
        !strip.raceLike && strip.sessionDurationMs != null -> {
            val remaining = clockMs()
            remaining?.let { 1f - it.toFloat() / strip.sessionDurationMs }
        }
        else -> null
    }
    if (fraction == null) return
    val colors = BoxTheme.colors
    val progress by animateFloatAsState(fraction.coerceIn(0f, 1f), BoxMotion.resize(), label = "sessionProgress")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(BoxShapes.pill)
            .background(colors.track)
            .clearAndSetSemantics {},
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress)
                .fillMaxHeight()
                .clip(BoxShapes.pill)
                .background(colors.text),
        )
    }
}

/**
 * The track status: a green dot and "Track clear" while racing is green; a solid tag in the flag's
 * colour (yellow, or red for a red flag) while the track is neutralised.
 */
@Composable
private fun TrackStatusMark(status: TrackStatus) {
    val colors = BoxTheme.colors
    val (label, accent) = trackStatusChip(status) ?: return
    if (status == TrackStatus.GREEN) {
        StatusText(label = label, dot = accent)
        return
    }
    val fill by animateColorAsState(accent, BoxMotion.fade(), label = "trackStatus")
    Box(
        modifier = Modifier
            .height(26.dp)
            .clip(TagShape)
            .background(fill)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = BoxTheme.type.labelStrong,
            color = if (status == TrackStatus.RED) colors.onLive else colors.ground,
            maxLines = 1,
        )
    }
}

@Composable
private fun StatusText(label: String, dot: Color? = null, color: Color = BoxTheme.colors.textSoft) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (dot != null) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot),
            )
        }
        Text(text = label, style = BoxTheme.type.label, color = color, maxLines = 1)
    }
}

/** Label and colour of the track status; null when the feed has no track status. */
@Composable
private fun trackStatusChip(status: TrackStatus): Pair<String, Color>? {
    val colors = BoxTheme.colors
    return when (status) {
        TrackStatus.GREEN -> "Track clear" to colors.green
        TrackStatus.YELLOW -> "Yellow flag" to colors.yellow
        TrackStatus.SAFETY_CAR -> "Safety car" to colors.yellow
        TrackStatus.VSC_DEPLOYED -> "Virtual safety car" to colors.yellow
        TrackStatus.VSC_ENDING -> "VSC ending" to colors.yellow
        TrackStatus.RED -> "Red flag" to colors.live
        TrackStatus.UNKNOWN -> null
    }
}

private fun connectionLabel(connection: ConnectionStatus, source: LiveTimingSource, retryable: Boolean): String = when (connection) {
    ConnectionStatus.CONNECTING -> "Connecting"
    ConnectionStatus.RECONNECTING -> "Reconnecting"
    ConnectionStatus.DISCONNECTED -> if (retryable) "Offline, tap to retry" else "Offline"
    ConnectionStatus.CONNECTED -> when (source) {
        LiveTimingSource.OFFICIAL -> "Official timing"
        LiveTimingSource.PLANETF1 -> "Backup feed"
    }
}

/** Three bars that rise and fall while audio plays. */
@Composable
internal fun LevelBars(color: Color) {
    val transition = rememberInfiniteTransition(label = "levelBars")
    val levels = listOf(0, 160, 320).map { delayMs ->
        transition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420, delayMillis = delayMs), RepeatMode.Reverse),
            label = "levelBar$delayMs",
        )
    }
    Row(
        modifier = Modifier
            .height(12.dp)
            .clearAndSetSemantics {},
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        levels.forEach { level ->
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(level.value)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color),
            )
        }
    }
}

/**
 * The live commentary button: pink with "Listen live" while it can be played, tonal pink with level
 * bars and "On air" while it plays, and grey before the session's audio exists.
 */
@Composable
internal fun CommentaryButton(url: String?, audio: AudioClipPlayer, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val playing = url != null && audio.isPlaying(url)
    val container by animateColorAsState(
        when {
            url == null -> colors.raised
            playing -> colors.pink.copy(alpha = 0.2f)
            else -> colors.pink
        },
        BoxMotion.fade(),
        label = "commentaryButton",
    )
    val content = when {
        url == null -> colors.text3
        playing -> colors.pinkTonalText
        else -> colors.onPink
    }
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(ButtonShape)
            .background(container)
            .then(
                if (url != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = if (playing) "Pause live commentary" else "Play live commentary") {
                        audio.toggle(url)
                    }
                } else {
                    Modifier
                },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "Live commentary"
                stateDescription = when {
                    url == null -> "Not available yet"
                    playing -> "Playing"
                    else -> "Paused"
                }
            }
            .padding(start = 12.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (playing) {
            LevelBars(color = colors.pink)
        } else {
            Icon(imageVector = BoxIcons.Play, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
        }
        Text(
            text = when {
                url == null -> "Commentary soon"
                playing -> "On air"
                else -> "Listen live"
            },
            style = type.button.copy(fontSize = 14.sp),
            color = content,
            maxLines = 1,
            softWrap = false,
        )
        if (playing) {
            Icon(imageVector = BoxIcons.Pause, contentDescription = null, tint = colors.pinkTonalText, modifier = Modifier.size(14.dp))
        }
    }
}
