package com.f1tracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardShape
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Docked podcast player shown above the floating navigation bar.
 *
 * A card led by the episode's artwork down its left side. Tapping the card expands the full-screen
 * player; the pink button toggles playback. Swiping the
 * card sideways, or the "Close player" accessibility action, stops playback via [onClose]. A 3dp
 * pink bar along the bottom edge shows progress.
 */
@Composable
fun MiniAudioPlayer(
    currentEpisode: PodcastEpisode?,
    isPlaying: Boolean,
    currentPosition: Long,
    duration: Long,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    showName: String? = null,
) {
    AnimatedVisibility(
        visible = currentEpisode != null,
        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier,
    ) {
        currentEpisode?.let { episode ->
            MiniPlayerCard(
                episode = episode,
                isPlaying = isPlaying,
                currentPosition = currentPosition,
                duration = duration,
                showName = showName,
                onPlayPause = onPlayPause,
                onClose = onClose,
                onExpand = onExpand,
            )
        }
    }
}

@Composable
private fun MiniPlayerCard(
    episode: PodcastEpisode,
    isPlaying: Boolean,
    currentPosition: Long,
    duration: Long,
    showName: String?,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    onExpand: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val shape = CardShape
    val isLoading = duration == 0L
    val progress = if (duration > 0) (currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val subtitle = buildString {
        if (!showName.isNullOrBlank()) append(showName).append(", ")
        if (isLoading) {
            append("Loading")
        } else {
            append(currentPosition / 60_000).append(" of ").append((duration + 59_999) / 60_000).append(" min")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .graphicsLayer {
                translationX = offsetX.value
                alpha = 1f - (abs(offsetX.value) / (dismissThresholdPx * 2f)).coerceIn(0f, 0.6f)
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (abs(offsetX.value) > dismissThresholdPx) {
                                onClose()
                                offsetX.snapTo(0f)
                            } else {
                                offsetX.animateTo(0f)
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f) } },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                    },
                )
            }
            .clip(shape)
            .background(colors.raised)
            .clickable(role = Role.Button, onClickLabel = "Open player", onClick = onExpand)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Close player") {
                        onClose()
                        true
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The artwork forms the left side of the card, as photos do on every card.
            AsyncImage(
                model = episode.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterStart,
                modifier = Modifier
                    .size(62.dp)
                    .background(colors.tile),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = episode.title,
                    style = type.body.copy(fontWeight = type.rowTitle.fontWeight),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = type.caption.copy(fontFeatureSettings = "tnum"),
                    color = colors.text2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(ButtonShape)
                    .background(colors.pink)
                    .clickable(
                        enabled = !isLoading,
                        role = Role.Button,
                        onClickLabel = if (isPlaying) "Pause" else "Play",
                        onClick = onPlayPause,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = colors.onPink,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) BoxIcons.Pause else BoxIcons.Play,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = colors.onPink,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(progress)
                .height(3.dp)
                .background(colors.pink),
        )
    }
}
