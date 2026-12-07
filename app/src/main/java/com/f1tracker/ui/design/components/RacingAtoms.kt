package com.f1tracker.ui.design.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import kotlin.math.abs

/** Vertical bar in a team colour that marks timing and result rows. */
@Composable
fun TeamBar(
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 26.dp,
    width: Dp = 4.dp,
) {
    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(width / 2))
            .background(color),
    )
}

/** Pirelli tyre compounds. */
enum class TyreCompound(val letter: String, val label: String) {
    Soft("S", "Soft"),
    Medium("M", "Medium"),
    Hard("H", "Hard"),
    Intermediate("I", "Intermediate"),
    Wet("W", "Wet"),
    Unknown("?", "Unknown");

    companion object {
        /** Parses timing-feed names such as "SOFT", "INTER" or a single letter. */
        fun from(value: String?): TyreCompound = when (value?.trim()?.uppercase()) {
            "SOFT", "S", "C4", "C5", "C6" -> Soft
            "MEDIUM", "M", "C3" -> Medium
            "HARD", "H", "C1", "C2" -> Hard
            "INTERMEDIATE", "INTER", "I" -> Intermediate
            "WET", "W" -> Wet
            else -> Unknown
        }
    }
}

/** Colour of a tyre compound. */
fun TyreCompound.color(colors: BoxColors): Color = when (this) {
    TyreCompound.Soft -> colors.tyreSoft
    TyreCompound.Medium -> colors.tyreMedium
    TyreCompound.Hard -> colors.tyreHard
    TyreCompound.Intermediate -> colors.tyreIntermediate
    TyreCompound.Wet -> colors.tyreWet
    TyreCompound.Unknown -> colors.text3
}

/** Tyre ring with the compound letter and, when [age] is set, the laps on the set beneath it. */
@Composable
fun TyreBadge(
    compound: TyreCompound,
    modifier: Modifier = Modifier,
    age: Int? = null,
    size: Dp = 20.dp,
) {
    val colors = BoxTheme.colors
    val description = buildString {
        append(compound.label).append(" tyre")
        if (age != null) append(", ").append(age).append(if (age == 1) " lap" else " laps")
    }
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .border(width = 3.dp, color = compound.color(colors), shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = compound.letter,
                style = BoxTheme.type.codeSmall.copy(fontSize = (size.value * 0.4f).sp, lineHeight = (size.value * 0.45f).sp),
                color = colors.text,
            )
        }
        if (age != null) {
            Text(text = age.toString(), style = BoxTheme.type.timingSmall.copy(fontSize = 9.sp, lineHeight = 11.sp), color = colors.text3)
        }
    }
}

/**
 * Places gained or lost: a green up triangle or a red down triangle with the count.
 *
 * Renders nothing when [delta] is zero. [suffix] appends text such as "from P6".
 */
@Composable
fun PositionChange(
    delta: Int,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    style: TextStyle = BoxTheme.type.timingSmall.copy(fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold),
) {
    if (delta == 0) return
    val colors = BoxTheme.colors
    val gained = delta > 0
    val color = if (gained) colors.green else colors.lost
    val description = buildString {
        append(if (gained) "Up " else "Down ").append(abs(delta))
        append(if (abs(delta) == 1) " place" else " places")
        if (suffix != null) append(", ").append(suffix)
    }
    val fontSize = style.fontSize.takeIf { it.isSpecified } ?: 9.sp
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Canvas(Modifier.size((fontSize.value * 0.75f).dp)) {
            val path = Path().apply {
                if (gained) {
                    moveTo(size.width / 2f, size.height * 0.1f)
                    lineTo(size.width, size.height * 0.9f)
                    lineTo(0f, size.height * 0.9f)
                } else {
                    moveTo(0f, size.height * 0.1f)
                    lineTo(size.width, size.height * 0.1f)
                    lineTo(size.width / 2f, size.height * 0.9f)
                }
                close()
            }
            drawPath(path, color)
        }
        Text(
            text = if (suffix != null) "${abs(delta)} $suffix" else abs(delta).toString(),
            style = style,
            color = color,
            maxLines = 1,
        )
    }
}

/** State of one mini sector. */
enum class SegmentStatus {
    /** Not yet set this lap. */
    None,

    /** Slower than the driver's personal best. */
    Yellow,

    /** Personal best. */
    Green,

    /** Overall session best. */
    Purple,

    /** Car in the pit lane. */
    Pit,
}

/** Colour of a mini sector status. */
fun SegmentStatus.color(colors: BoxColors): Color = when (this) {
    SegmentStatus.None -> colors.sectorNone
    SegmentStatus.Yellow -> colors.yellow
    SegmentStatus.Green -> colors.green
    SegmentStatus.Purple -> colors.purple
    SegmentStatus.Pit -> colors.pit
}

/**
 * Mini sector strip: one bar per segment, grouped into sectors by [groupSizes].
 *
 * Defaults match the live timing row (3 x 12dp bars, 1dp apart, 5dp between sectors). Missing
 * segments render as [SegmentStatus.None]; extra segments join the last group.
 */
@Composable
fun MiniSectorBar(
    segments: List<SegmentStatus>,
    groupSizes: List<Int>,
    modifier: Modifier = Modifier,
    barWidth: Dp = 3.dp,
    barHeight: Dp = 12.dp,
    gap: Dp = 1.dp,
    sectorGap: Dp = 5.dp,
    cornerRadius: Dp = 1.dp,
) {
    val colors = BoxTheme.colors
    val groups = remember(segments, groupSizes) { groupSegments(segments, groupSizes) }
    val total = groups.sumOf { it.size }
    val width = barWidth * total + gap * (total - groups.size).coerceAtLeast(0) +
        sectorGap * (groups.size - 1).coerceAtLeast(0)
    val description = remember(segments) {
        val purple = segments.count { it == SegmentStatus.Purple }
        val green = segments.count { it == SegmentStatus.Green }
        val yellow = segments.count { it == SegmentStatus.Yellow }
        "Mini sectors: $purple session best, $green personal best, $yellow slower"
    }
    Canvas(
        modifier = modifier
            .size(width = width, height = barHeight)
            .semantics { contentDescription = description },
    ) {
        val bw = barWidth.toPx()
        val g = gap.toPx()
        val sg = sectorGap.toPx()
        val radius = CornerRadius(cornerRadius.toPx())
        var x = 0f
        groups.forEachIndexed { groupIndex, group ->
            if (groupIndex > 0) x += sg - g
            group.forEachIndexed { index, status ->
                if (index > 0 || groupIndex > 0) x += g
                drawRoundRect(
                    color = status.color(colors),
                    topLeft = Offset(x, 0f),
                    size = Size(bw, size.height),
                    cornerRadius = radius,
                )
                x += bw
            }
        }
    }
}

private fun groupSegments(segments: List<SegmentStatus>, groupSizes: List<Int>): List<List<SegmentStatus>> {
    val sizes = groupSizes.filter { it > 0 }.ifEmpty { listOf(segments.size.coerceAtLeast(1)) }
    val result = mutableListOf<List<SegmentStatus>>()
    var cursor = 0
    sizes.forEachIndexed { index, count ->
        val take = if (index == sizes.lastIndex) maxOf(count, segments.size - cursor) else count
        result += List(take) { offset -> segments.getOrNull(cursor + offset) ?: SegmentStatus.None }
        cursor += take
    }
    return result
}

/** Kind of race control message. */
enum class RaceControlKind {
    GreenFlag,
    YellowFlag,
    DoubleYellowFlag,
    RedFlag,
    BlueFlag,
    ChequeredFlag,
    SafetyCar,
    VirtualSafetyCar,
    Stewards,
    Message,
}

/**
 * 22dp rounded square for a race control message: a flag glyph on the flag colour, or a text
 * badge for "SC", "VSC" and "FIA".
 */
@Composable
fun RaceControlIcon(
    kind: RaceControlKind,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
) {
    val colors = BoxTheme.colors
    val (background, content) = when (kind) {
        RaceControlKind.GreenFlag -> colors.green to colors.ground
        RaceControlKind.YellowFlag, RaceControlKind.DoubleYellowFlag -> colors.yellow to colors.ground
        RaceControlKind.RedFlag -> colors.live to colors.ground
        RaceControlKind.BlueFlag -> colors.pit to colors.ground
        RaceControlKind.ChequeredFlag -> colors.text to colors.ground
        RaceControlKind.SafetyCar, RaceControlKind.VirtualSafetyCar -> colors.yellow to colors.ground
        RaceControlKind.Stewards -> colors.lost to colors.ground
        RaceControlKind.Message -> colors.raised to colors.text
    }
    val badgeText = when (kind) {
        RaceControlKind.SafetyCar -> "SC"
        RaceControlKind.VirtualSafetyCar -> "VSC"
        RaceControlKind.Stewards -> "FIA"
        else -> null
    }
    val description = when (kind) {
        RaceControlKind.GreenFlag -> "Green flag"
        RaceControlKind.YellowFlag -> "Yellow flag"
        RaceControlKind.DoubleYellowFlag -> "Double yellow flag"
        RaceControlKind.RedFlag -> "Red flag"
        RaceControlKind.BlueFlag -> "Blue flag"
        RaceControlKind.ChequeredFlag -> "Chequered flag"
        RaceControlKind.SafetyCar -> "Safety car"
        RaceControlKind.VirtualSafetyCar -> "Virtual safety car"
        RaceControlKind.Stewards -> "Stewards"
        RaceControlKind.Message -> "Race control"
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(BoxShapes.badge)
            .background(background)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (badgeText != null) {
            Text(
                text = badgeText,
                style = BoxTheme.type.codeSmall.copy(fontSize = (size.value * 0.36f).sp, lineHeight = (size.value * 0.45f).sp),
                color = content,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        } else {
            Icon(
                imageVector = BoxIcons.Flag,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(size * 0.57f),
            )
        }
    }
}

/** Red "LIVE" pill with a pulsing white dot. */
@Composable
fun LiveBadge(
    modifier: Modifier = Modifier,
    text: String = "LIVE",
    pulse: Boolean = true,
) {
    val colors = BoxTheme.colors
    val dotAlpha: State<Float> = if (pulse) {
        rememberInfiniteTransition(label = "liveDot").animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "liveDotAlpha",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
    Row(
        modifier = modifier
            .height(24.dp)
            .clip(BoxShapes.pill)
            .background(colors.live)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .graphicsLayer { alpha = dotAlpha.value }
                .clip(CircleShape)
                .background(colors.onLive),
        )
        Text(
            text = text,
            style = BoxTheme.type.labelStrong.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.4.sp,
            ),
            color = colors.onLive,
            maxLines = 1,
        )
    }
}

/**
 * Race countdown: three large clock numerals separated by dim colons, unit labels beneath, and
 * the seconds in brand pink. [days] adds a leading unit when set above zero.
 */
@Composable
fun CountdownDisplay(
    hours: Int,
    minutes: Int,
    seconds: Int,
    modifier: Modifier = Modifier,
    days: Int? = null,
) {
    val colors = BoxTheme.colors
    val description = buildString {
        if (days != null && days > 0) append(plural(days, "day")).append(", ")
        append(plural(hours, "hour")).append(", ")
        append(plural(minutes, "minute")).append(", ")
        append(plural(seconds, "second"))
    }
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.Top,
    ) {
        if (days != null && days > 0) {
            CountdownUnit(value = days, label = if (days == 1) "day" else "days", color = colors.text)
            CountdownSeparator()
        }
        CountdownUnit(value = hours, label = if (hours == 1) "hour" else "hours", color = colors.text)
        CountdownSeparator()
        CountdownUnit(value = minutes, label = if (minutes == 1) "minute" else "minutes", color = colors.text)
        CountdownSeparator()
        CountdownUnit(value = seconds, label = if (seconds == 1) "second" else "seconds", color = colors.pink)
    }
}

private fun plural(value: Int, unit: String): String = if (value == 1) "1 $unit" else "$value ${unit}s"

@OptIn(ExperimentalTextApi::class)
@Composable
private fun CountdownUnit(value: Int, label: String, color: Color) {
    val style = BoxTheme.type.countdown
    // Clock digits differ slightly in width, so each unit is as wide as its widest pair. The
    // countdown then keeps its position as the seconds tick.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digitsWidth = remember(style, density) {
        with(density) { measurer.measure("44", style).size.width.toDp() }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = value.coerceAtLeast(0).toString().padStart(2, '0'),
            style = style,
            color = color,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(digitsWidth),
        )
        Text(text = label, style = BoxTheme.type.micro, color = BoxTheme.colors.text3)
    }
}

@Composable
private fun CountdownSeparator() {
    Text(
        text = ":",
        style = BoxTheme.type.countdownSeparator,
        color = BoxTheme.colors.separatorGlyph,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(22.dp),
    )
}

/** Sky condition shown by [WeatherPill]. */
enum class WeatherCondition { Clear, Cloudy, Rain }

/** Neutral 30dp pill with a weather glyph and a short forecast such as "27°C, dry". */
@Composable
fun WeatherPill(
    text: String,
    modifier: Modifier = Modifier,
    condition: WeatherCondition = WeatherCondition.Clear,
) {
    val colors = BoxTheme.colors
    val (icon: ImageVector, tint: Color) = when (condition) {
        WeatherCondition.Clear -> BoxIcons.Sun to colors.yellow
        WeatherCondition.Cloudy -> BoxIcons.Cloud to colors.text2
        WeatherCondition.Rain -> BoxIcons.Rain to colors.tyreWet
    }
    PillChip(
        text = text,
        modifier = modifier,
        size = PillChipSize.Medium,
        contentColor = colors.textSoft,
        leadingIcon = icon,
        leadingIconTint = tint,
        fontWeight = FontWeight.Normal,
    )
}
