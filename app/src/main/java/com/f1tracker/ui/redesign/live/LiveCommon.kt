package com.f1tracker.ui.redesign.live

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Scale
import com.f1tracker.data.live.TimingColor
import com.f1tracker.ui.design.BoxColors
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.HeadshotCrop
import com.f1tracker.ui.design.components.HeadshotMode
import com.f1tracker.ui.design.components.SkeletonBlock
import java.util.Locale
import kotlin.math.ceil

/** Lap time colour: purple for the session best, green for a personal best, white otherwise. */
internal fun TimingColor.lapColor(colors: BoxColors): Color = when (this) {
    TimingColor.OVERALL_BEST -> colors.purple
    TimingColor.PERSONAL_BEST -> colors.green
    TimingColor.NORMAL -> colors.text
    TimingColor.NONE -> colors.text3
}

/** Sector colour: purple for the session best, green for a personal best, yellow when slower. */
internal fun TimingColor.sectorColor(colors: BoxColors): Color = when (this) {
    TimingColor.OVERALL_BEST -> colors.purple
    TimingColor.PERSONAL_BEST -> colors.green
    TimingColor.NORMAL -> colors.yellow
    TimingColor.NONE -> colors.text3
}

/** Spoken name of a timing colour, for content descriptions. */
internal fun TimingColor.spoken(): String? = when (this) {
    TimingColor.OVERALL_BEST -> "session best"
    TimingColor.PERSONAL_BEST -> "personal best"
    TimingColor.NORMAL, TimingColor.NONE -> null
}

/** Team colour from the feed, or the tertiary text colour when the team colour is unknown. */
@Composable
@ReadOnlyComposable
internal fun Color.orTeamFallback(): Color = takeOrElse { BoxTheme.colors.text3 }

/** Text colour that reads on a solid fill of [fill]: black on light fills, white on dark ones. */
@Composable
@ReadOnlyComposable
internal fun contentOn(fill: Color): Color =
    if (fill.luminance() > 0.45f) BoxTheme.colors.ground else BoxTheme.colors.text

/** Remaining time as "m:ss", or "h:mm:ss" from one hour. */
internal fun formatClock(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

/** Remaining time spoken in words, for content descriptions. */
internal fun spokenClock(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return buildString {
        if (hours > 0) append(hours).append(if (hours == 1L) " hour " else " hours ")
        append(minutes).append(if (minutes == 1L) " minute " else " minutes ")
        append(seconds).append(if (seconds == 1L) " second" else " seconds")
        append(" remaining")
    }
}

/** Initials of [name], for example "RC" for "Rafael Camara". */
internal fun initialsOf(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> ""
        words.size == 1 -> words[0].take(2).uppercase(Locale.ROOT)
        else -> (words.first().take(1) + words.last().take(1)).uppercase(Locale.ROOT)
    }
}

/**
 * Circular driver avatar with a designed fallback.
 *
 * The FACE-cropped headshot sits on a 50% team-colour disc, as in the shared avatar. Until the
 * headshot has loaded, and whenever it is missing or fails, the disc is filled with the team colour
 * and shows the car number (or the driver's initials when the number is unknown).
 */
@Composable
internal fun LiveDriverAvatar(
    url: String?,
    teamColor: Color,
    number: String?,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val colors = BoxTheme.colors
    val fill = if (teamColor.isSpecified) teamColor else colors.raised
    val label = number?.takeIf { it.isNotBlank() } ?: initialsOf(name)
    var loaded by remember(url) { mutableStateOf(false) }
    val fallbackAlpha by animateFloatAsState(if (loaded) 0f else 1f, BoxMotion.fade(), label = "avatarFallback")
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(fill.copy(alpha = 0.5f))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fallbackAlpha }
                .background(Brush.verticalGradient(listOf(fill, fill.copy(alpha = 0.72f)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = BoxTheme.type.code.copy(
                    fontSize = (size.value * (if (label.length > 2) 0.30f else 0.38f) / fontScale).sp,
                    lineHeight = (size.value * 0.5f / fontScale).sp,
                ),
                color = contentOn(fill),
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        }
        if (!url.isNullOrBlank()) {
            HeadshotPicture(
                url = url,
                mode = HeadshotMode.FACE,
                onLoaded = { loaded = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Headshot cropped with [HeadshotCrop] that reports whether it has loaded, so callers can show a
 * fallback while it is missing.
 */
@Composable
internal fun HeadshotPicture(
    url: String,
    mode: HeadshotMode,
    onLoaded: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    BoxWithConstraints(modifier) {
        val context = LocalContext.current
        val targetWidthPx = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val decodeWidth = ceil(targetWidthPx / mode.widthFraction).toInt()
        val request = remember(url, mode, decodeWidth) {
            ImageRequest.Builder(context)
                .data(url)
                .size(coil.size.Size(Dimension(decodeWidth), Dimension.Undefined))
                .scale(Scale.FIT)
                .transformations(HeadshotCrop(mode))
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            onSuccess = { onLoaded(true) },
            onError = { onLoaded(false) },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Skeleton standing in for one line of text in [style]: the block is as tall as the glyphs and sits
 * in a box as tall as the line, so a skeleton and the text it replaces take the same height.
 */
@Composable
internal fun SkeletonLine(
    style: TextStyle,
    width: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = BoxShapes.badge,
) {
    val density = LocalDensity.current
    val lineHeight = with(density) { (if (style.lineHeight.isSp) style.lineHeight else style.fontSize * 1.25f).toDp() }
    val glyphHeight = with(density) { (style.fontSize * 0.78f).toDp() }
    Box(modifier = modifier.height(lineHeight), contentAlignment = Alignment.CenterStart) {
        SkeletonBlock(
            modifier = Modifier
                .width(width)
                .height(glyphHeight),
            shape = shape,
        )
    }
}
