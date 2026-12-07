package com.f1tracker.ui.design.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.selectionTick
import com.f1tracker.ui.design.BoxTheme

/** Top-level destinations shown in [BoxNavBar]. */
enum class BoxDestination(val label: String, val icon: ImageVector) {
    Today("Home", BoxIcons.Home),
    Calendar("Calendar", BoxIcons.Calendar),
    Live("Live", BoxIcons.Live),
    Standings("Standings", BoxIcons.Standings),
    Feed("Feed", BoxIcons.Feed),
}

/**
 * Docked navigation bar on the pitch-black ground, with a hairline top edge and a short fade
 * above it so content slides under cleanly.
 *
 * Items are icons, except Live, which is set as a word. The selected item turns pink over a soft glow, and a short pink line along the
 * top edge glides to it. [isLive] draws the Live icon as a red transmitting signal while the item
 * is not selected. It applies the navigation bar inset itself; scrolling content should reserve
 * [com.f1tracker.ui.design.BoxDimens.navBarClearance] at the bottom.
 */
@Composable
fun BoxNavBar(
    selected: BoxDestination,
    onSelect: (BoxDestination) -> Unit,
    modifier: Modifier = Modifier,
    isLive: Boolean = false,
) {
    val colors = BoxTheme.colors
    val haptics = LocalHapticFeedback.current
    val centres = remember { mutableStateMapOf<BoxDestination, Float>() }
    var rowLeft by remember { mutableFloatStateOf(0f) }
    val indicatorX = remember { Animatable(Float.NaN) }
    val target = centres[selected]?.minus(rowLeft)
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (indicatorX.value.isNaN()) indicatorX.snapTo(target) else indicatorX.animateTo(target, spring(dampingRatio = 0.8f, stiffness = 500f))
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(NavFadeHeight)
                .background(Brush.verticalGradient(listOf(Color.Transparent, colors.ground))),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.ground)
                .navigationBarsPadding(),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                colors.text.copy(alpha = 0.10f),
                                colors.text.copy(alpha = 0.16f),
                                colors.text.copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(NavBarHeight)
                    .onGloballyPositioned { rowLeft = it.positionInRoot().x }
                    .drawBehind {
                        val x = indicatorX.value
                        if (!x.isNaN()) {
                            val width = NavIndicatorWidth.toPx()
                            val height = 3.dp.toPx()
                            drawRoundRect(
                                color = colors.pink,
                                topLeft = Offset(x - width / 2f, 0f),
                                size = Size(width, height),
                                cornerRadius = CornerRadius(height / 2f),
                            )
                        }
                    }
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BoxDestination.entries.forEach { destination ->
                    NavItem(
                        destination = destination,
                        selected = destination == selected,
                        showLiveDot = isLive && destination == BoxDestination.Live,
                        onClick = {
                            if (destination != selected) haptics.selectionTick()
                            onSelect(destination)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { centres[destination] = it.positionInRoot().x + it.size.width / 2f },
                    )
                }
            }
        }
    }
}

@Composable
private fun NavItem(
    destination: BoxDestination,
    selected: Boolean,
    showLiveDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = BoxTheme.colors
    val iconColor by animateColorAsState(
        targetValue = if (selected) colors.pink else colors.text2,
        label = "navIcon",
    )
    val glow by animateFloatAsState(targetValue = if (selected) 1f else 0f, label = "navGlow")
    Column(
        modifier = modifier
            .fillMaxHeight()
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            )
            .semantics {
                contentDescription = destination.label
                if (showLiveDot) stateDescription = "Session live"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        if (destination == BoxDestination.Live) {
            // Live is set as a word in the wordmark face with a status dot, like the old Feed tab.
            LiveWordmark(selected = selected, live = showLiveDot, glow = glow)
        } else {
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 36.dp)
                    .drawBehind {
                        if (glow > 0f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(colors.pink.copy(alpha = 0.30f * glow), Color.Transparent),
                                    center = center,
                                    radius = size.width / 2f,
                                ),
                                radius = size.width / 2f,
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = destination.icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(25.dp),
                )
            }
        }
    }
}

/** Height of the bar's content row. */
private val NavBarHeight = 58.dp

/** Height of the fade above the bar. */
private val NavFadeHeight = 18.dp

/** Width of the selection line on the top edge. */
private val NavIndicatorWidth = 26.dp

/**
 * The Live tab as the word "LIVE" in the wordmark face followed by a status dot: pink when the
 * tab is selected, otherwise in the same grey as the other tabs with a pulsing red dot while a
 * session is live.
 */
@Composable
private fun LiveWordmark(selected: Boolean, live: Boolean, glow: Float) {
    val colors = BoxTheme.colors
    val transition = rememberInfiniteTransition(label = "liveDot")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 800, easing = LinearEasing), RepeatMode.Reverse),
        label = "liveDotPulse",
    )
    val textColor = if (selected) colors.pink else colors.text2
    val dotColor = when {
        selected -> colors.pink
        live -> colors.live
        else -> colors.text3
    }
    Row(
        modifier = Modifier
            .height(44.dp)
            .drawBehind {
                if (glow > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(colors.pink.copy(alpha = 0.28f * glow), Color.Transparent),
                            center = center,
                            radius = size.width * 0.6f,
                        ),
                        radius = size.width * 0.6f,
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "LIVE",
            style = BoxTheme.type.wordmark.copy(fontSize = 15.sp, lineHeight = 15.sp, letterSpacing = 0.6.sp),
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
        Box(
            Modifier
                .size(6.dp)
                .graphicsLayer { alpha = if (live || selected) pulse else 1f }
                .clip(CircleShape)
                .background(dotColor),
        )
    }
}
