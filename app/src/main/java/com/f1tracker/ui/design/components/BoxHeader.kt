package com.f1tracker.ui.design.components

import androidx.compose.foundation.gestures.detectTapGestures

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import kotlin.math.roundToInt

/**
 * Top bar with the centred BOX BOX· BOX wordmark.
 *
 * The pink dot pulses. [onBack] and [onShare] add plain icon buttons at the ends of the same row
 * for detail pages; the wordmark then shrinks slightly so it never meets them. When
 * [updateAvailable] is true the top-level header shows the update mark in place of the wordmark,
 * in the same row; detail pages keep the wordmark. The header does not consume status bar insets;
 * apply `statusBarsPadding()` on the caller side.
 */
@Composable
fun BoxHeader(
    modifier: Modifier = Modifier,
    updateAvailable: Boolean = false,
    onUpdateClick: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    shareContentDescription: String = "Share",
    onWordmarkLongPress: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (onBack == null && onShare == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BoxDimens.headerHeight)
                    .then(
                        if (onWordmarkLongPress != null) {
                            Modifier.pointerInput(onWordmarkLongPress) {
                                detectTapGestures(onLongPress = { onWordmarkLongPress() })
                            }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(targetState = updateAvailable, animationSpec = tween(300), label = "headerUpdate") { update ->
                    if (update) UpdateMark(onClick = onUpdateClick) else BoxWordmark()
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BoxDimens.headerHeight)
                    .padding(horizontal = HeaderEdgePadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Both ends reserve the same width so the wordmark stays centred on the screen.
                if (onBack != null) {
                    HeaderIconButton(icon = BoxIcons.Back, contentDescription = backContentDescription, onClick = onBack)
                } else {
                    Spacer(Modifier.width(HeaderButtonSize))
                }
                FitWidth(maxScale = DetailWordmarkScale, modifier = Modifier.weight(1f)) { BoxWordmark() }
                if (onShare != null) {
                    HeaderIconButton(
                        icon = BoxIcons.Share,
                        contentDescription = shareContentDescription,
                        onClick = onShare,
                        iconSize = 21.dp,
                    )
                } else {
                    Spacer(Modifier.width(HeaderButtonSize))
                }
            }
        }
    }
}

/**
 * The header while an update is waiting: the short BOX· mark and an "Update available" pill in the
 * wordmark's row. The whole row opens the update sheet.
 */
@Composable
private fun UpdateMark(onClick: () -> Unit) {
    val colors = BoxTheme.colors
    val style = BoxTheme.type.wordmark
    Row(
        modifier = Modifier
            .height(BoxDimens.headerHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = "Update available. Opens the update." }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "BOX", style = style, color = colors.pink, maxLines = 1, softWrap = false)
        Text(text = "·", style = style, color = colors.pink, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(12.dp))
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(BoxShapes.pill)
                .background(colors.raised)
                .padding(start = 12.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = BoxIcons.Download, contentDescription = null, tint = colors.pink, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Update available",
                style = BoxTheme.type.labelStrong.copy(fontSize = 14.sp),
                color = colors.text,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Touch target of a header button. */
private val HeaderButtonSize = 48.dp

/** Space between the screen edge and a header button; puts the icon on the card inset. */
private val HeaderEdgePadding = 4.dp

/** Wordmark scale on detail pages, where buttons share its row. */
private const val DetailWordmarkScale = 0.86f

/** A bare icon button for the header: no container, a 48dp touch target. */
@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    iconSize: Dp = 26.dp,
) {
    Box(
        modifier = Modifier
            .size(HeaderButtonSize)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = BoxTheme.colors.text, modifier = Modifier.size(iconSize))
    }
}

/**
 * Centres [content] in the available width at [maxScale] of its natural size, or smaller when it
 * would not fit.
 */
@Composable
private fun FitWidth(maxScale: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints())
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
        val scale = minOf(maxScale, available.toFloat() / placeable.width.coerceAtLeast(1))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else (placeable.width * scale).roundToInt()
        val height = (placeable.height * scale).roundToInt()
        layout(width, height) {
            val x = ((width - placeable.width * scale) / 2f).roundToInt()
            placeable.placeWithLayer(x, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/** The BOX BOX· BOX wordmark in Brigends, with the pulsing pink dot. */
@Composable
fun BoxWordmark(modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val style = BoxTheme.type.wordmark
    val transition = rememberInfiniteTransition(label = "wordmarkDot")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wordmarkDotAlpha",
    )
    Row(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "BOX BOX BOX"
            heading()
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(text = "BOX", style = style, color = colors.text, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(10.dp))
        Text(text = "BOX", style = style, color = colors.pink, maxLines = 1, softWrap = false)
        Text(
            text = "·",
            style = style,
            color = colors.pink,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.graphicsLayer { alpha = dotAlpha },
        )
        Spacer(Modifier.width(10.dp))
        Text(text = "BOX", style = style, color = colors.text, maxLines = 1, softWrap = false)
    }
}
