package com.f1tracker.ui.design.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import kotlin.math.roundToInt

/**
 * Team radio clip as a full-width card row: avatar, driver name and context, waveform with
 * duration, and a 44dp play or pause button.
 *
 * Playback is owned by the caller; [isPlaying] and [progress] (0..1) only drive the visuals.
 * [waveform] holds bar levels in 0..1; when null, a stable placeholder derived from [driverName]
 * is drawn.
 */
@Composable
fun RadioClipRow(
    driverName: String,
    context: String,
    headshotUrl: String?,
    teamColor: Color,
    duration: String,
    isPlaying: Boolean,
    progress: Float,
    onPlayToggle: () -> Unit,
    modifier: Modifier = Modifier,
    waveform: List<Float>? = null,
) {
    val colors = BoxTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(BoxShapes.card)
            .background(colors.card)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DriverAvatar(url = headshotUrl, teamColor = teamColor, size = 48.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = driverName,
                    style = BoxTheme.type.rowTitle,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    text = context,
                    style = BoxTheme.type.caption,
                    color = colors.text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .alignByBaseline()
                        .weight(1f, fill = false),
                )
            }
            Row(
                modifier = Modifier.height(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioWaveform(
                    levels = waveform ?: placeholderWaveform(driverName, 30),
                    progress = progress,
                    maxHeight = 24.dp,
                )
                Text(text = duration, style = BoxTheme.type.caption.copy(fontFeatureSettings = "tnum"), color = colors.text2)
            }
        }
        PlayToggleButton(
            isPlaying = isPlaying,
            progress = progress,
            onClick = onPlayToggle,
            subject = "$driverName radio",
            size = 44.dp,
            iconSize = 18.dp,
        )
    }
}

/** Compact radio clip card for horizontal rows, as on the live Messages tab (214dp wide). */
@Composable
fun RadioClipCard(
    driverName: String,
    context: String,
    headshotUrl: String?,
    teamColor: Color,
    duration: String,
    isPlaying: Boolean,
    progress: Float,
    onPlayToggle: () -> Unit,
    modifier: Modifier = Modifier,
    waveform: List<Float>? = null,
) {
    val colors = BoxTheme.colors
    Column(
        modifier = modifier
            .width(214.dp)
            .clip(BoxShapes.clipCard)
            .background(colors.card)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DriverAvatar(url = headshotUrl, teamColor = teamColor, size = 36.dp)
            Column {
                Text(
                    text = driverName,
                    style = BoxTheme.type.labelStrong.copy(lineHeight = BoxTheme.type.caption.lineHeight),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = context,
                    style = BoxTheme.type.micro.copy(fontFeatureSettings = "tnum"),
                    color = colors.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayToggleButton(
                isPlaying = isPlaying,
                progress = progress,
                onClick = onPlayToggle,
                subject = "$driverName radio",
                size = 30.dp,
                iconSize = 12.dp,
            )
            RadioWaveform(
                levels = waveform ?: placeholderWaveform(driverName, 22),
                progress = progress,
                maxHeight = 18.dp,
            )
            Text(text = duration, style = BoxTheme.type.micro.copy(fontFeatureSettings = "tnum"), color = colors.text3)
        }
    }
}

/** Waveform of 3dp bars, 2dp apart; bars before [progress] are pink, the rest grey. */
@Composable
fun RadioWaveform(
    levels: List<Float>,
    progress: Float,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 24.dp,
    barWidth: Dp = 3.dp,
    gap: Dp = 2.dp,
) {
    val colors = BoxTheme.colors
    val count = levels.size
    val width = barWidth * count + gap * (count - 1).coerceAtLeast(0)
    Canvas(
        modifier = modifier
            .size(width = width, height = maxHeight)
            .clearAndSetSemantics {},
    ) {
        val bw = barWidth.toPx()
        val g = gap.toPx()
        val minHeight = 4.dp.toPx()
        val played = (progress.coerceIn(0f, 1f) * count).roundToInt()
        val radius = CornerRadius(minOf(2.dp.toPx(), bw / 2f))
        levels.forEachIndexed { index, level ->
            val barHeight = (minHeight + (size.height - minHeight) * level.coerceIn(0f, 1f))
            drawRoundRect(
                color = if (index < played) colors.pink else colors.waveformIdle,
                topLeft = Offset(index * (bw + g), (size.height - barHeight) / 2f),
                size = Size(bw, barHeight),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun PlayToggleButton(
    isPlaying: Boolean,
    progress: Float,
    onClick: () -> Unit,
    subject: String,
    size: Dp,
    iconSize: Dp,
) {
    val colors = BoxTheme.colors
    val label = if (isPlaying) "Pause $subject" else "Play $subject"
    val percent = (progress.coerceIn(0f, 1f) * 100).roundToInt()
    Box(
        modifier = Modifier
            .size(size)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .clip(CircleShape)
            .background(colors.pink)
            .semantics {
                contentDescription = label
                stateDescription = "$percent percent played"
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPlaying) BoxIcons.Pause else BoxIcons.Play,
            contentDescription = null,
            tint = colors.onPink,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Bar heights of the approved mockup waveform, in 24ths of the maximum height. */
private val MockupWaveform = intArrayOf(
    8, 14, 20, 12, 22, 16, 9, 18, 24, 13, 7, 15, 21, 11, 19, 8, 14, 22, 10, 17, 6, 12, 20, 15, 9, 18, 11, 7, 14, 10,
)

@Composable
private fun placeholderWaveform(seed: String, count: Int): List<Float> = remember(seed, count) {
    val shift = (seed.hashCode() and Int.MAX_VALUE) % MockupWaveform.size
    List(count) { index ->
        val height = MockupWaveform[(index + shift) % MockupWaveform.size]
        (height - 4).coerceAtLeast(0) / 20f
    }
}
