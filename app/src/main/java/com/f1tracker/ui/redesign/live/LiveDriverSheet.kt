package com.f1tracker.ui.redesign.live

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.f1tracker.data.live.TimingColor
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.BoxButtonSize
import com.f1tracker.ui.design.components.HeadshotMode
import com.f1tracker.ui.design.components.MiniSectorBar
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipSize
import com.f1tracker.ui.design.components.PillChipVariant
import com.f1tracker.ui.design.components.RadioWaveform
import com.f1tracker.ui.design.components.SecondaryButton
import com.f1tracker.ui.design.components.SectionHeader
import com.f1tracker.ui.design.components.StatTile
import com.f1tracker.ui.design.components.StatTileSize
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.components.color
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import kotlinx.coroutines.launch
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardRadius
import com.f1tracker.ui.design.paddock.DriverPhoto
import com.f1tracker.ui.design.paddock.DriverPhotoSize
import com.f1tracker.ui.design.paddock.cardDisplayFigure
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.redesign.round.AutoShrinkText
import androidx.compose.foundation.layout.Spacer

private val TileGap = 6.dp

/** Height of the driver's photo at the top of the sheet. */
private val SheetPhotoHeight = 248.dp

/** Live driver detail as a modal bottom sheet; the content follows live updates while open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DriverSheet(
    detail: DriverDetailUi,
    audio: AudioClipPlayer,
    onDismiss: () -> Unit,
) {
    val colors = BoxTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = CardRadius, topEnd = CardRadius),
        containerColor = colors.card,
        contentColor = colors.text,
        tonalElevation = 0.dp,
        scrimColor = colors.ground.copy(alpha = 0.6f),
        dragHandle = null,
    ) {
        DriverSheetContent(detail = detail, audio = audio, onClose = close)
    }
}

/**
 * The sheet as one card extending from the driver's photo: the portrait on the team colour with the
 * race number behind, then the name, place and gap, the lap figures, and the sections below.
 */
@Composable
private fun DriverSheetContent(detail: DriverDetailUi, audio: AudioClipPlayer, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 20.dp),
    ) {
        SheetPhoto(detail)
        SheetHeader(detail, Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp))
        SummaryStrip(detail = detail, modifier = Modifier.padding(top = 18.dp))
        if (detail.sectors.isNotEmpty()) {
            SheetSection(title = "Sectors", note = "Current lap") {
                SectorTiles(detail.sectors)
            }
        }
        if (detail.speedTraps.isNotEmpty()) {
            SheetSection(title = "Speed traps", note = "km/h") {
                SpeedTraps(detail.speedTraps)
            }
        }
        if (detail.positionsByLap.count { it != null } >= 2) {
            SheetSection(title = "Position by lap", note = pitCaption(detail.pitLaps)) {
                PositionChart(
                    positions = detail.positionsByLap,
                    pitLaps = detail.pitLaps,
                    teamColor = detail.teamColor.orTeamFallback(),
                )
            }
        }
        SheetSection(title = "Team radio") {
            RadioRow(radio = detail.radio, audio = audio, seed = detail.racingNumber)
        }
        CardButton(
            text = "Close",
            onClick = onClose,
            primary = false,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 24.dp)
                .fillMaxWidth(),
        )
    }
}

/** The driver on the team colour across the top of the sheet, with the drag handle over it. */
@Composable
private fun SheetPhoto(detail: DriverDetailUi) {
    val driver = remember(detail.racingNumber, detail.headshotUrl, detail.numberArtUrl, detail.teamColor) {
        val known = liveDriver(detail.racingNumber, null, detail.teamColor, detail.headshotUrl, detail.fullName)
        known.copy(
            fullName = known.fullName.ifBlank { detail.fullName },
            headshotUrl = known.headshotUrl ?: detail.headshotUrl,
            numberArtUrl = known.numberArtUrl ?: detail.numberArtUrl,
            teamColor = known.teamColor ?: detail.teamColor.takeIf { it != Color.Unspecified },
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(SheetPhotoHeight)
            .semantics { contentDescription = "${driver.fullName.ifBlank { detail.fullName }} portrait" },
    ) {
        DriverPhoto(
            driver = driver,
            size = DriverPhotoSize.Hero,
            scale = 0.92f,
            headroom = 0.08f,
            shift = 52.dp,
        )
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
                .size(width = 40.dp, height = 4.dp)
                .clip(BoxShapes.pill)
                .background(Color.White.copy(alpha = 0.55f)),
        )
    }
}

/** A section of the sheet: a hairline, the title and its note, then the content on the card. */
@Composable
private fun SheetSection(title: String, note: String? = null, content: @Composable () -> Unit) {
    val colors = BoxTheme.colors
    Box(
        Modifier
            .padding(top = 22.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.divider),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = BoxTheme.type.cardTitle,
            color = colors.text,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (note != null) Text(text = note, style = BoxTheme.type.label, color = colors.text2, maxLines = 1)
    }
    Box(Modifier.padding(horizontal = 18.dp)) { content() }
}

private fun pitCaption(pitLaps: List<Int>): String = when (pitLaps.size) {
    0 -> "No stops"
    1 -> "Stop on lap ${pitLaps[0]}"
    else -> "Stops on laps ${pitLaps.joinToString(", ")}"
}

/** The name in the display face and the team, with the place and the gap against the right edge. */
@Composable
private fun SheetHeader(detail: DriverDetailUi, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val name = remember(detail.racingNumber, detail.fullName) {
        val known = liveDriver(detail.racingNumber, null, fullName = detail.fullName)
        val full = known.fullName.ifBlank { detail.fullName }
        val family = known.familyName.ifBlank { full.substringAfterLast(' ') }
        listOf(full.removeSuffix(family).trim(), family).filter { it.isNotBlank() }.joinToString("\n").uppercase()
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                AutoShrinkText(
                    text = name,
                    style = cardDisplayTitle(),
                    color = colors.text,
                    minFontSize = 15.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { heading() },
                )
                Spacer(Modifier.height(6.dp))
                Text(text = detail.teamLine, style = type.label, color = colors.textSoft, maxLines = 2)
            }
            Spacer(Modifier.width(14.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = detail.positionLabel,
                    style = cardDisplayFigure(),
                    color = colors.text,
                    maxLines = 1,
                    softWrap = false,
                )
                if (detail.gapChip != null) {
                    Text(
                        text = detail.gapChip,
                        style = type.timing.copy(fontSize = 14.sp),
                        color = colors.textSoft,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        detail.pitRejoin?.let { rejoin ->
            Row(
                modifier = Modifier.padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.pit),
                )
                Text(text = rejoin, style = type.label, color = colors.textSoft, maxLines = 2)
            }
        }
    }
}

/** One labelled figure of a strip: the label, the figure in [color] and an optional caption. */
@Composable
private fun StripCell(label: String, value: String, modifier: Modifier = Modifier, color: Color = BoxTheme.colors.text, caption: String? = null) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(text = label, style = type.micro, color = colors.text2, maxLines = 1)
        Text(text = value, style = type.figureCompact.copy(fontSize = 16.sp, lineHeight = 19.sp), color = color, maxLines = 1, softWrap = false)
        if (caption != null) Text(text = caption, style = type.tiny, color = colors.text3, maxLines = 1)
    }
}

/** Vertical hairline between the cells of a strip. */
@Composable
private fun StripDivider() {
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .width(1.dp)
            .fillMaxHeight()
            .background(BoxTheme.colors.divider),
    )
}

/** Last lap, best lap, pit stops and tyre as one strip of figures. */
@Composable
private fun SummaryStrip(detail: DriverDetailUi, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val cells = buildList<@Composable (Modifier) -> Unit> {
        detail.lastLap?.let { add { m -> StripCell("Last lap", it, m, detail.lastLapColor.lapColor(colors)) } }
        detail.bestLap?.let {
            add { m ->
                StripCell(
                    "Best lap",
                    it,
                    m,
                    if (detail.bestLapColor == TimingColor.OVERALL_BEST) colors.purple else colors.green,
                    detail.bestLapCaption,
                )
            }
        }
        detail.pitStops?.let { add { m -> StripCell("Pit stops", it, m, caption = detail.pitStopsCaption) } }
        detail.tyre?.let { tyre -> add { m -> StripCell("Tyre", tyre.label, m, tyre.color(colors), detail.tyreCaption) } }
    }
    if (cells.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 6.dp),
    ) {
        cells.forEachIndexed { index, cell ->
            if (index > 0) StripDivider()
            cell(Modifier.weight(1f))
        }
    }
}

/** One cell per sector, its time in the sector colour once set, with the mini sectors beneath. */
@Composable
private fun SectorTiles(sectors: List<SectorUi>) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        sectors.forEachIndexed { index, sector ->
            if (index > 0) StripDivider()
            val description = buildString {
                append(sector.label).append(", ")
                append(sector.value ?: "running")
                sector.color.spoken()?.takeIf { sector.value != null }?.let { append(", ").append(it) }
            }
            val accent = if (sector.value != null) sector.color.sectorColor(colors) else colors.text3
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clearAndSetSemantics { contentDescription = description },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(sector.label, style = type.micro, color = colors.text2, maxLines = 1)
                Text(
                    text = sector.value ?: "Running",
                    style = type.figureCompact.copy(fontSize = 16.sp, lineHeight = 19.sp),
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                )
                if (sector.segments.isNotEmpty()) {
                    Box(Modifier.clipToBounds()) {
                        MiniSectorBar(
                            segments = sector.segments,
                            groupSizes = listOf(sector.segments.size),
                            barWidth = 5.dp,
                            barHeight = 5.dp,
                            gap = 2.dp,
                            sectorGap = 0.dp,
                            cornerRadius = 2.dp,
                        )
                    }
                }
            }
        }
    }
}

/** Speed trap readings as columns, separated by hairlines. */
@Composable
private fun SpeedTraps(traps: List<SpeedTrapUi>) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        traps.forEachIndexed { index, trap ->
            if (index > 0) StripDivider()
            val description = buildString {
                append(trap.label).append(" speed ").append(trap.value).append(" kilometres per hour")
                trap.rank?.let { append(", ").append(it).append(" fastest") }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clearAndSetSemantics { contentDescription = description }
                    .padding(start = if (index == 0) 0.dp else 12.dp, end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(trap.label, style = type.micro, color = colors.text2, maxLines = 1)
                Text(
                    text = trap.value,
                    style = type.figureCompact.copy(fontSize = 15.sp, lineHeight = 18.sp),
                    color = trap.color.lapColor(colors),
                    maxLines = 1,
                    softWrap = false,
                )
                trap.rank?.let { Text(it, style = type.tiny, color = colors.text2, maxLines = 1) }
            }
        }
    }
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun PositionChart(
    positions: List<Int?>,
    pitLaps: List<Int>,
    teamColor: Color,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val known = remember(positions) { positions.filterNotNull() }
    val best = known.min()
    val worst = known.max()
    val low = (best - 1).coerceAtLeast(1)
    val high = maxOf(low + 5, worst + 1)
    val description = buildString {
        append("Position by lap. ")
        known.firstOrNull()?.let { append("Started P").append(it).append(", ") }
        append("now P").append(known.last()).append(", ")
        append("highest P").append(best).append(", lowest P").append(worst).append(". ")
        append(pitCaption(pitLaps))
    }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(
        fontFamily = type.timingSmall.fontFamily,
        fontSize = 8.sp,
        color = colors.text3,
        fontFeatureSettings = "tnum",
    )
    val gridColor = colors.track
    val pitColor = colors.pit
    val headColor = colors.text
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp),
        ) {
            val left = 12.dp.toPx()
            val right = 6.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = 8.dp.toPx()
            val plotWidth = size.width - left - right
            val plotHeight = size.height - top - bottom
            val span = (high - low).coerceAtLeast(1)
            val lastIndex = (positions.size - 1).coerceAtLeast(1)
            fun x(lap: Int) = left + plotWidth * lap / lastIndex
            fun y(position: Int) = top + plotHeight * (position - low) / span

            val step = ((span + 1) / 6).coerceAtLeast(1)
            for (position in low..high) {
                val lineY = y(position)
                drawLine(gridColor, Offset(left, lineY), Offset(size.width - right, lineY), strokeWidth = 1.dp.toPx())
                if ((position - low) % step == 0) {
                    val layout = measurer.measure(position.toString(), labelStyle)
                    drawText(layout, topLeft = Offset(0f, lineY - layout.size.height / 2f))
                }
            }

            val path = Path()
            var drawing = false
            positions.forEachIndexed { lap, position ->
                if (position == null) {
                    drawing = false
                } else if (!drawing) {
                    path.moveTo(x(lap), y(position))
                    drawing = true
                } else {
                    path.lineTo(x(lap), y(position))
                }
            }
            drawPath(path, teamColor, style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round))

            val radius = 4.dp.toPx()
            pitLaps.forEach { lap ->
                positions.getOrNull(lap)?.let { drawCircle(pitColor, radius, Offset(x(lap), y(it))) }
            }
            val lastLap = positions.indexOfLast { it != null }
            if (lastLap >= 0) {
                drawCircle(headColor, radius, Offset(x(lastLap), y(positions[lastLap]!!)))
            }
        }
        Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 2.dp)) {
            Text(text = "Start", style = type.tiny, color = colors.text3, modifier = Modifier.weight(1f))
            if (pitLaps.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.pit),
                    )
                    Text(text = "Pit stop", style = type.tiny, color = colors.text3)
                }
                Box(Modifier.weight(1f))
            }
            Text(
                text = "Lap ${positions.size - 1}",
                style = type.tiny.copy(fontFeatureSettings = "tnum"),
                color = colors.text3,
            )
        }
    }
}

@Composable
private fun RadioRow(radio: RadioItem?, audio: AudioClipPlayer, seed: String) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (radio != null) {
            val playing = audio.isPlaying(radio.url)
            val label = if (playing) "Pause team radio" else "Play team radio"
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(ButtonShape)
                    .background(colors.pink)
                    .clickable(role = Role.Button, onClickLabel = label) { audio.toggle(radio.url) }
                    .semantics {
                        contentDescription = label
                        stateDescription = if (playing) "Playing" else "Paused"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (playing) BoxIcons.Pause else BoxIcons.Play,
                    contentDescription = null,
                    tint = colors.onPink,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(ButtonShape)
                    .background(colors.raised),
                contentAlignment = Alignment.Center,
            ) {
                Icon(imageVector = BoxIcons.Play, contentDescription = null, tint = colors.text3, modifier = Modifier.size(16.dp))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (radio != null) "Latest clip" else "No clips yet",
                style = type.labelStrong,
                color = if (radio != null) colors.text else colors.text2,
            )
            Text(
                text = buildAnnotatedString {
                    when {
                        radio == null -> append("Radio from this driver appears here")
                        radio.timeLabel.isNotEmpty() -> append(radio.timeLabel)
                        else -> append("Team radio")
                    }
                    if (radio != null && audio.isPlaying(radio.url)) {
                        withStyle(SpanStyle(color = colors.pink, fontWeight = FontWeight.Bold)) { append(", playing") }
                    }
                },
                style = type.micro.copy(fontFeatureSettings = "tnum"),
                color = colors.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (radio != null) {
            RadioWaveform(
                levels = remember(seed) { waveformFor(seed) },
                progress = if (audio.currentUrl == radio.url) audio.progress else 0f,
                maxHeight = 20.dp,
            )
        }
    }
}

/** Stable decorative waveform derived from [seed], 18 bars between 0.2 and 1. */
private fun waveformFor(seed: String): List<Float> {
    val base = (seed.hashCode() and Int.MAX_VALUE)
    return List(18) { index ->
        val wave = ((base shr (index % 16)) and 7) / 7f
        0.2f + 0.8f * ((wave + (index % 5) / 5f) / 2f)
    }
}
