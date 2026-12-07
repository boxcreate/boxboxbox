package com.f1tracker.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.WholeWordText
import com.f1tracker.ui.redesign.feed.MediaImage
import com.f1tracker.ui.redesign.feed.MediaMeta
import com.f1tracker.ui.redesign.feed.SquareIconButton

/**
 * The full-screen podcast player: one card led by the episode's artwork, with the title, the
 * position slider and the controls (back 15 seconds, play or pause, forward 30 seconds) across the
 * card's full width beneath it. Back, the close button or a downward swipe closes it.
 */
@Composable
fun FullScreenAudioPlayer(
    episode: PodcastEpisode,
    isPlaying: Boolean,
    currentPosition: Long,
    duration: Long,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val isLoading = duration == 0L

    // Swipe down to dismiss.
    var offsetY by remember { mutableFloatStateOf(0f) }

    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (offsetY > 200f) onClose()
                        offsetY = 0f
                    },
                    onDragCancel = { offsetY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        if (dragAmount > 0) offsetY = (offsetY + dragAmount).coerceAtMost(500f)
                    },
                )
            }
            .graphicsLayer {
                translationY = offsetY
                alpha = 1f - (offsetY / 1000f).coerceIn(0f, 0.5f)
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = Gutter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SquareIconButton(
                    icon = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Close player",
                    onClick = onClose,
                    size = 44.dp,
                    iconSize = 26.dp,
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = "Now playing",
                    style = type.sectionTitle.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Column(
                modifier = Modifier
                    .padding(horizontal = Gutter)
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(colors.card),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                ) {
                    MediaImage(model = episode.imageUrl.ifBlank { null }, modifier = Modifier.fillMaxSize())
                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colors.ground.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(40.dp), color = colors.text, strokeWidth = 3.dp)
                        }
                    }
                }
                Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp)) {
                    WholeWordText(
                        text = episode.title,
                        style = type.cardTitle.copy(fontSize = 19.sp, lineHeight = 24.sp),
                        maxLines = 3,
                    )
                    Spacer(Modifier.height(6.dp))
                    MediaMeta(source = null, details = listOf(if (isLoading) "Loading" else null, episode.duration))
                    Spacer(Modifier.height(6.dp))
                    PositionSlider(
                        currentPosition = currentPosition,
                        duration = duration,
                        isLoading = isLoading,
                        fallbackDuration = episode.duration,
                        onSeek = onSeek,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ControlButton(
                            icon = Icons.Filled.Replay,
                            label = "Back 15 seconds",
                            enabled = !isLoading,
                            onClick = { onSeek((currentPosition - 15_000).coerceAtLeast(0)) },
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1.4f)
                                .height(56.dp)
                                .clip(ButtonShape)
                                .background(colors.pink)
                                .clickable(
                                    enabled = !isLoading,
                                    role = Role.Button,
                                    onClickLabel = if (isPlaying) "Pause" else "Play",
                                    onClick = onPlayPause,
                                )
                                .semantics { contentDescription = if (isPlaying) "Pause" else "Play" },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.onPink, strokeWidth = 2.5.dp)
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) BoxIcons.Pause else BoxIcons.Play,
                                    contentDescription = null,
                                    tint = colors.onPink,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        ControlButton(
                            icon = Icons.Filled.Forward30,
                            label = "Forward 30 seconds",
                            enabled = !isLoading,
                            onClick = { onSeek((currentPosition + 30_000).coerceAtMost(duration)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

/** The position slider with the elapsed and total times beneath it. */
@Composable
private fun PositionSlider(
    currentPosition: Long,
    duration: Long,
    isLoading: Boolean,
    fallbackDuration: String,
    onSeek: (Long) -> Unit,
) {
    val colors = BoxTheme.colors
    val timeStyle = BoxTheme.type.caption.copy(fontFeatureSettings = "tnum")
    var sliderPosition by remember { mutableFloatStateOf(currentPosition.toFloat()) }
    var isUserInteracting by remember { mutableStateOf(false) }
    LaunchedEffect(currentPosition) {
        if (!isUserInteracting) sliderPosition = currentPosition.toFloat()
    }
    Slider(
        value = if (isLoading) 0f else sliderPosition,
        onValueChange = {
            sliderPosition = it
            isUserInteracting = true
        },
        onValueChangeFinished = {
            onSeek(sliderPosition.toLong())
            isUserInteracting = false
        },
        enabled = !isLoading,
        valueRange = 0f..(duration.toFloat().coerceAtLeast(1f)),
        colors = SliderDefaults.colors(
            thumbColor = colors.pink,
            activeTrackColor = colors.pink,
            inactiveTrackColor = colors.raised,
            disabledThumbColor = colors.raised,
            disabledInactiveTrackColor = colors.raised,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = if (isLoading) "0:00" else formatTime(currentPosition), style = timeStyle, color = colors.text2)
        Text(text = if (isLoading) fallbackDuration else formatTime(duration), style = timeStyle, color = colors.text2)
    }
}

/** A secondary control in the button radius family, raised grey. */
@Composable
private fun ControlButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(ButtonShape)
            .background(colors.raised)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.text else colors.textFaint,
            modifier = Modifier.size(26.dp),
        )
    }
}

private fun formatTime(timeMs: Long): String {
    val totalSeconds = timeMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%d:%02d", minutes, seconds)
    }
}
