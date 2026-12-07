package com.f1tracker.ui.redesign.live

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.components.PillChipVariant
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipSize
import com.f1tracker.ui.design.components.RaceControlIcon
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.RadioClipCard
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.components.TimingPill
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.design.paddock.CardCarousel
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.TeamRadioCard
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.CardSectionHeader
import com.f1tracker.ui.design.paddock.cardRows
import com.f1tracker.ui.design.paddock.RowSeparator

private val MessageIconSize = 26.dp
private val MessagePadding = 16.dp
private val MessageGap = 12.dp
private val CarChipHeight = 24.dp

/**
 * Messages page: race control (newest first) as one grouped card per lap, team radio clips, and pit
 * lane times as a second grouped card. Live commentary plays from the race bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MessagesPage(
    messages: MessagesUi,
    audio: AudioClipPlayer,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val fastestStop = remember(messages.pitLane) {
        messages.pitLane
            .mapNotNull { stop -> durationSeconds(stop.duration)?.let { stop to it } }
            .minByOrNull { it.second }
            ?.first
    }
    val allStewards = remember(messages.raceControl) { stewardsLines(messages.raceControl) }
    // Only open matters are listed: unserved penalties, investigations and warnings.
    val openStewards = remember(allStewards) { allStewards.filter { it.isOpen } }
    var showAllStewards by rememberSaveable { mutableStateOf(false) }
    val stewards = if (showAllStewards) openStewards else openStewards.take(StewardsPreviewCount)
    var filter by rememberSaveable { mutableStateOf(MessageFilter.All) }
    val shown = remember(messages.raceControl, filter) { messages.raceControl.filter(filter::accepts) }
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        // Team radio first: the most human part of the race.
        if (messages.radio.isNotEmpty()) {
            item(key = "radio-header", contentType = "header") {
                CardSectionHeader(
                    title = "Team radio",
                    action = if (messages.radio.size == 1) "1 clip" else "${messages.radio.size} clips",
                    first = true,
                )
            }
            item(key = "radio-row", contentType = "radio") {
                CardCarousel(
                    items = messages.radio,
                    key = { it.url },
                    resetKey = messages.radio.firstOrNull()?.url,
                ) { clip, width ->
                    TeamRadioCard(
                        driver = rememberLiveDriver(clip.racingNumber, null, clip.teamColor, clip.headshotUrl, clip.driverName),
                        moment = clip.context ?: clip.timeLabel,
                        url = clip.url,
                        audio = audio,
                        modifier = Modifier.width(width),
                        startMs = clip.speechStartMs ?: 0L,
                        endMs = clip.speechEndMs,
                    )
                }
            }
        }

        // The stewards' open matters, one line per driver.
        if (stewards.isNotEmpty()) {
            item(key = "stewards-header", contentType = "header") {
                CardSectionHeader(
                    title = "Stewards",
                    action = when {
                        openStewards.size <= StewardsPreviewCount -> if (openStewards.size == 1) "1 open matter" else "${openStewards.size} open matters"
                        showAllStewards -> "Show fewer"
                        else -> "Show all ${openStewards.size}"
                    },
                    onAction = if (openStewards.size > StewardsPreviewCount) {
                        { showAllStewards = !showAllStewards }
                    } else {
                        null
                    },
                    first = messages.radio.isEmpty(),
                )
            }
            cardRows(
                items = stewards,
                key = { "stewards-" + it.car.code },
                contentType = "stewards-line",
                separator = RowSeparator.Hairline,
                animatePlacement = true,
            ) { line -> StewardsLineRow(line) }
        }

        item(key = "rc-header", contentType = "header") {
            CardSectionHeader(
                title = "Race control",
                action = "Newest first",
                first = messages.radio.isEmpty() && stewards.isEmpty(),
            )
        }
        item(key = "rc-filters", contentType = "filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = Gutter),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                items(MessageFilter.values().toList(), key = { it.name }) { option ->
                    PillChip(
                        text = option.label,
                        size = PillChipSize.Large,
                        variant = if (option == filter) PillChipVariant.Selected else PillChipVariant.Tonal,
                        role = Role.Tab,
                        onClick = { filter = option },
                    )
                }
            }
        }
        if (shown.isEmpty()) {
            item(key = "rc-empty", contentType = "notice") {
                LiveCard {
                    Text(
                        text = if (messages.raceControl.isEmpty()) "No messages from race control yet." else "No messages of this kind yet.",
                        style = BoxTheme.type.label,
                        color = BoxTheme.colors.textSoft,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                    )
                }
            }
        } else {
            cardRows(
                items = shown,
                key = { "rc-" + it.key },
                contentType = "timeline-row",
                separator = RowSeparator.Hairline,
                animatePlacement = true,
            ) { item -> TimelineRow(item) }
        }

        if (messages.pitLane.isNotEmpty()) {
            item(key = "pit-header", contentType = "header") {
                CardSectionHeader(title = "Pit lane", action = "Entry to exit")
            }
            cardRows(
                items = messages.pitLane,
                key = { "pit-" + it.racingNumber + "-" + (it.lap ?: it.duration) },
                contentType = "pit-lane",
                separator = RowSeparator.Hairline,
                animatePlacement = true,
            ) { stop ->
                PitLaneRow(stop = stop, fastest = stop == fastestStop && messages.pitLane.size > 1)
            }
        }
    }
}

/** Filters of the race control timeline. */
private enum class MessageFilter(val label: String) {
    All("All"),
    Stewards("Stewards"),
    Flags("Flags"),
    TrackLimits("Track limits"),
    Other("Other");

    fun accepts(item: RaceControlItem): Boolean = when (this) {
        All -> true
        Stewards -> item.style == RaceControlStyle.Stewards
        Flags -> item.style == RaceControlStyle.Flag || item.style == RaceControlStyle.Banner
        TrackLimits -> item.style == RaceControlStyle.TrackLimits
        Other -> item.style == RaceControlStyle.Info
    }
}

/** Start of the text column of a timeline row, where its divider begins. */
private val TimelineTextStart = 16.dp + 52.dp + 10.dp + 8.dp + 10.dp

/**
 * One race control message on a single compact line: the time and lap, a dot in the message's
 * colour, the message with the cars it names, and the stewards' verdict when there is one.
 */
@Composable
private fun TimelineRow(item: RaceControlItem) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val accent = alertAccent(item)
    val time = item.timeLabel?.removeSuffix(" pm")?.removeSuffix(" am")
    val title = when (item.style) {
        RaceControlStyle.Stewards -> item.title
        else -> item.title
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (item.style == RaceControlStyle.Banner) Modifier.background(accent.copy(alpha = 0.10f)) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = describe(item) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.width(52.dp)) {
            Text(text = time.orEmpty(), style = type.timingSmall.copy(fontSize = 12.sp, lineHeight = 14.sp), color = colors.text2, maxLines = 1)
            item.lap?.let { Text(text = "Lap $it", style = type.micro, color = colors.text3, maxLines = 1) }
        }
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = buildAnnotatedString {
                    if (item.style == RaceControlStyle.Stewards) {
                        withStyle(SpanStyle(color = colors.text2)) { append("FIA · ") }
                    }
                    append(title)
                    if (item.cars.isNotEmpty()) {
                        withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.ExtraBold)) {
                            append("  " + item.cars.joinToString(" ") { it.code })
                        }
                    }
                },
                style = type.action,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            item.detail?.let { detail ->
                Text(text = detail, style = type.caption, color = colors.text3, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        item.verdict?.let { verdict ->
            val tone = verdictAccent(verdict) ?: colors.text2
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(tone.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(text = verdict.shortLabel(), style = type.tiny.copy(fontWeight = FontWeight.ExtraBold), color = tone, maxLines = 1)
            }
        }
    }
}

private fun StewardsVerdict.shortLabel(): String = when (this) {
    StewardsVerdict.Investigating -> "Investigating"
    StewardsVerdict.AfterRace -> "After race"
    StewardsVerdict.NoAction -> "No action"
    else -> label
}

/** The stewards' standing on one driver: penalties not yet served, track-limits strikes and the latest decision. */
@Immutable
private data class StewardsLine(
    val car: CarTag,
    val penaltySeconds: Int,
    val strikes: Int,
    val latest: RaceControlItem?,
) {
    /** True while something is pending: a penalty not served, an investigation or a warning. */
    val isOpen: Boolean
        get() = penaltySeconds > 0 || latest?.verdict in setOf(
            StewardsVerdict.Investigating,
            StewardsVerdict.AfterRace,
            StewardsVerdict.Warning,
        )
}

/** Stewards rows shown before "Show all". */
private const val StewardsPreviewCount = 3

private val penaltySecondsPattern = Regex("(\\d+)\\s+second", RegexOption.IGNORE_CASE)

/** Builds one line per driver from the race control messages, oldest first, most pressing first. */
private fun stewardsLines(items: List<RaceControlItem>): List<StewardsLine> {
    val lines = LinkedHashMap<String, StewardsLine>()
    items.asReversed().forEach { item ->
        if (item.style != RaceControlStyle.Stewards && item.style != RaceControlStyle.TrackLimits) return@forEach
        item.cars.forEach { car ->
            val current = lines[car.code] ?: StewardsLine(car, 0, 0, null)
            lines[car.code] = when {
                item.style == RaceControlStyle.TrackLimits -> current.copy(strikes = current.strikes + 1)
                item.verdict == StewardsVerdict.PenaltyServed -> current.copy(penaltySeconds = 0, latest = item)
                item.verdict == StewardsVerdict.Penalty -> current.copy(
                    penaltySeconds = current.penaltySeconds +
                        (penaltySecondsPattern.find(item.title)?.groupValues?.get(1)?.toIntOrNull() ?: 0),
                    latest = item,
                )
                else -> current.copy(latest = item)
            }
        }
    }
    return lines.values.sortedWith(
        compareByDescending<StewardsLine> { it.penaltySeconds }
            .thenByDescending { it.latest?.verdict == StewardsVerdict.Investigating || it.latest?.verdict == StewardsVerdict.AfterRace }
            .thenByDescending { it.strikes },
    )
}

@Composable
private fun StewardsLineRow(line: StewardsLine) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val latest = line.latest
    val verdict = latest?.verdict
    val tone = verdict?.let { verdictAccent(it) } ?: colors.text2
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TeamBar(color = line.car.teamColor.takeIf { it != Color.Unspecified } ?: colors.raised, height = 22.dp, width = 3.dp)
        Text(text = line.car.code, style = type.timingCode.copy(fontSize = 15.sp), color = colors.text, maxLines = 1, modifier = Modifier.width(40.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = verdict?.label ?: "Track limits",
                style = type.labelStrong,
                color = tone,
                maxLines = 1,
            )
            // The reason is shown in full; it wraps rather than being cut.
            latest?.title?.takeIf { it != verdict?.label }?.let { title ->
                Text(text = title, style = type.caption, color = colors.text2)
            }
        }
        if (line.penaltySeconds > 0) StatusTag(text = "+${line.penaltySeconds}s", color = colors.lost)
        if (line.strikes > 0) StatusTag(text = "Track limits ×${line.strikes}", color = colors.text2)
    }
}

@Composable
private fun StatusTag(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(text = text, style = BoxTheme.type.timingSmall.copy(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold), color = color, maxLines = 1)
    }
}

/** One race control message, laid out according to its [RaceControlItem.style]. */
@Composable
internal fun RaceControlRow(item: RaceControlItem) {
    val description = describe(item)
    val modifier = Modifier
        .fillMaxWidth()
        .semantics(mergeDescendants = true) { contentDescription = description }
    when (item.style) {
        RaceControlStyle.Banner -> BannerRow(item, modifier)
        RaceControlStyle.Stewards -> StewardsRow(item, modifier)
        RaceControlStyle.Flag -> FlagRow(item, modifier)
        RaceControlStyle.TrackLimits -> TrackLimitsRow(item, modifier)
        RaceControlStyle.Info -> InfoRow(item, modifier)
    }
}

/** Spoken summary of a race control message for accessibility services. */
private fun describe(item: RaceControlItem): String = buildString {
    val codes = item.cars.joinToString(", ") { it.code }
    when (item.style) {
        RaceControlStyle.Stewards -> {
            append("FIA stewards")
            item.verdict?.let { append(", ").append(it.label) }
            append(". ")
        }
        RaceControlStyle.TrackLimits -> if (codes.isNotEmpty()) append(codes).append(", ")
        else -> Unit
    }
    append(item.title)
    item.detail?.let { append(". ").append(it) }
    if (item.style != RaceControlStyle.TrackLimits && codes.isNotEmpty()) {
        append(if (item.cars.size == 1) ". Car " else ". Cars ").append(codes)
    }
    item.timeLabel?.let { append(". ").append(it) }
}

/** Accent of a banner message: yellow for neutralisations, red for a red flag, white at the finish. */
@Composable
private fun bannerAccent(kind: RaceControlKind): Color {
    val colors = BoxTheme.colors
    return when (kind) {
        RaceControlKind.RedFlag -> colors.live
        RaceControlKind.ChequeredFlag -> colors.text
        RaceControlKind.GreenFlag -> colors.green
        else -> colors.yellow
    }
}

/** Tonal accent of a stewards' verdict chip; null keeps the chip neutral. */
@Composable
private fun verdictAccent(verdict: StewardsVerdict): Color? {
    val colors = BoxTheme.colors
    return when (verdict) {
        StewardsVerdict.Investigating, StewardsVerdict.AfterRace -> colors.yellow
        StewardsVerdict.Penalty -> colors.live
        StewardsVerdict.Reprimand, StewardsVerdict.Warning -> colors.lost
        StewardsVerdict.NoAction -> colors.green
        StewardsVerdict.Noted, StewardsVerdict.PenaltyServed -> null
    }
}

/** Race control icon hidden from accessibility services, as the row describes the message. */
@Composable
private fun QuietIcon(kind: RaceControlKind, size: Dp) {
    Box(modifier = Modifier.clearAndSetSemantics {}) {
        RaceControlIcon(kind = kind, size = size)
    }
}

/** Local time of a message, shown at the end of its row. */
@Composable
private fun TimeStamp(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Text(
        text = text,
        style = BoxTheme.type.caption,
        color = BoxTheme.colors.text3,
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
    )
}

/** Pill naming a car, led by a bar in its team colour. */
@Composable
private fun CarChip(car: CarTag) {
    val colors = BoxTheme.colors
    Row(
        modifier = Modifier
            .height(CarChipHeight)
            .clip(BoxShapes.pill)
            .background(colors.tile)
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TeamBar(color = car.teamColor.takeOrElse { colors.raised }, height = 14.dp, width = 3.dp)
        Text(text = car.code, style = BoxTheme.type.timingCode, color = colors.text, maxLines = 1, softWrap = false)
    }
}

/** Car chips that wrap onto further lines when a message names many cars. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CarChips(cars: List<CarTag>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        cars.forEach { CarChip(it) }
    }
}

/** Safety car, virtual safety car, red flag or chequered flag: a full-width tinted banner. */
@Composable
private fun BannerRow(item: RaceControlItem, modifier: Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val accent = bannerAccent(item.kind)
    Row(
        modifier = modifier
            .heightIn(min = 72.dp)
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = MessagePadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MessageGap),
    ) {
        QuietIcon(kind = item.kind, size = 30.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = item.title, style = type.cardTitle, color = accent)
            item.detail?.let { Text(text = it, style = type.caption, color = colors.text2) }
        }
        TimeStamp(item.timeLabel)
    }
}

/**
 * A stewards' message: the FIA badge and verdict on top, the offence and rule beneath, and the cars
 * involved as chips.
 */
@Composable
private fun StewardsRow(item: RaceControlItem, modifier: Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(
        modifier = modifier
            .heightIn(min = 88.dp)
            .padding(MessagePadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuietIcon(kind = RaceControlKind.Stewards, size = 26.dp)
            Text(
                text = "FIA stewards",
                style = type.caption.copy(fontWeight = FontWeight.Bold),
                color = colors.text2,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            item.verdict?.let { verdict ->
                PillChip(text = verdict.label, size = PillChipSize.Small, accent = verdictAccent(verdict))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = item.title,
                    style = type.rowTitle,
                    color = colors.text,
                    modifier = Modifier
                        .weight(1f)
                        .alignByBaseline(),
                )
                TimeStamp(
                    text = item.timeLabel,
                    modifier = Modifier
                        .padding(start = MessageGap)
                        .alignByBaseline(),
                )
            }
            item.detail?.let { Text(text = it, style = type.caption, color = colors.text2) }
        }
        if (item.cars.isNotEmpty()) CarChips(item.cars)
    }
}

/** A sector flag or the track clearing, on one compact line. */
@Composable
private fun FlagRow(item: RaceControlItem, modifier: Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .padding(horizontal = MessagePadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        QuietIcon(kind = item.kind, size = 22.dp)
        Text(
            text = buildAnnotatedString {
                append(item.title)
                item.detail?.let { detail ->
                    withStyle(SpanStyle(color = colors.text2, fontWeight = FontWeight.Normal)) { append(" · $detail") }
                }
            },
            style = type.action,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TimeStamp(item.timeLabel)
    }
}

/** A lap time deleted for track limits: the car first, then the corner and the lap time. */
@Composable
private fun TrackLimitsRow(item: RaceControlItem, modifier: Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .padding(horizontal = MessagePadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MessageGap),
    ) {
        if (item.cars.isEmpty()) {
            QuietIcon(kind = item.kind, size = 24.dp)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                item.cars.forEach { CarChip(it) }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = type.action,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.detail?.let {
                Text(text = it, style = type.caption, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TimeStamp(item.timeLabel)
    }
}

/** Any other notice; blue flag runs list the cars under the title. */
@Composable
private fun InfoRow(item: RaceControlItem, modifier: Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .padding(horizontal = MessagePadding, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MessageGap),
    ) {
        QuietIcon(kind = item.kind, size = 24.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = item.title, style = type.action, color = colors.text)
            if (item.cars.isNotEmpty()) CarChips(item.cars)
            item.detail?.let { Text(text = it, style = type.caption, color = colors.text3) }
        }
        TimeStamp(item.timeLabel)
    }
}

@Composable
private fun PitLaneRow(stop: PitLaneItem, fastest: Boolean) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val description = buildString {
        append(stop.code)
        stop.lap?.let { append(", lap ").append(it) }
        append(", pit lane time ").append(stop.duration)
        if (fastest) append(", fastest")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = MessagePadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MessageGap),
    ) {
        TeamBar(color = stop.teamColor.orTeamFallback(), height = 24.dp)
        Text(stop.code, style = type.timingCode, color = colors.text, modifier = Modifier.width(40.dp), maxLines = 1)
        Text(
            text = stop.lap?.let { "Lap $it" }.orEmpty(),
            style = type.caption,
            color = colors.text3,
            modifier = Modifier.weight(1f),
        )
        if (fastest) {
            Text(text = "Fastest", style = type.micro, color = colors.purpleTonalText, maxLines = 1)
        }
        TimingPill(
            text = stop.duration,
            color = if (fastest) colors.purpleTonalText else colors.text,
            container = if (fastest) colors.purple.copy(alpha = 0.16f) else colors.tile,
        )
    }
}

/** Seconds in a pit lane time such as "21.3 s" or "1:02.4", or null when it cannot be read. */
private fun durationSeconds(text: String): Double? {
    val clean = text.trim().removeSuffix("s").trim()
    val parts = clean.split(':')
    return when (parts.size) {
        1 -> parts[0].toDoubleOrNull()
        2 -> parts[0].toDoubleOrNull()?.let { minutes -> parts[1].toDoubleOrNull()?.let { minutes * 60 + it } }
        else -> null
    }
}

/** True for messages that raise an alert over the tower: everything except blue flags and the track clearing. */
internal fun RaceControlItem.raisesAlert(): Boolean = when {
    kind == RaceControlKind.BlueFlag -> false
    style == RaceControlStyle.Flag && kind == RaceControlKind.GreenFlag -> false
    else -> true
}

/** How long a race control alert stays over the tower. */
internal fun RaceControlItem.alertMillis(): Long = if (style == RaceControlStyle.Stewards) 12_000L else 8_000L

/**
 * A new race control message shown over the tower: the same row as on the Messages page in a
 * raised card with an accent edge in the message's colour, and a bar that runs down while the
 * alert is shown. Tapping it opens the Messages page.
 */
@Composable
internal fun RaceControlAlert(
    item: RaceControlItem,
    progress: () -> Float,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val accent = alertAccent(item)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.raised)
            .clickable(role = Role.Button, onClickLabel = "Open race control messages", onClick = onOpen)
            .drawBehind {
                // The message's colour runs down the start edge, and the time left as a short line
                // along the bottom, clear of the rounded corners.
                drawRect(accent, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height))
                val inset = 22.dp.toPx()
                val height = 2.dp.toPx()
                val track = size.width - inset * 2
                val fraction = progress().coerceIn(0f, 1f)
                drawRoundRect(
                    color = accent.copy(alpha = 0.8f),
                    topLeft = androidx.compose.ui.geometry.Offset(inset, size.height - height - 5.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(track * fraction, height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(height / 2f),
                )
            },
    ) {
        RaceControlRow(item)
    }
}

@Composable
private fun alertAccent(item: RaceControlItem): Color {
    val colors = BoxTheme.colors
    item.verdict?.let { verdict -> verdictAccent(verdict)?.let { return it } }
    return when (item.kind) {
        RaceControlKind.RedFlag -> colors.live
        RaceControlKind.SafetyCar, RaceControlKind.VirtualSafetyCar,
        RaceControlKind.YellowFlag, RaceControlKind.DoubleYellowFlag -> colors.yellow
        RaceControlKind.GreenFlag -> colors.green
        RaceControlKind.Stewards -> colors.lost
        RaceControlKind.ChequeredFlag -> colors.text
        else -> colors.text2
    }
}
