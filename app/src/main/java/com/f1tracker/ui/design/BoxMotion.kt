package com.f1tracker.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationInstance
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Shared animation specs, so every screen moves with the same timing. */
object BoxMotion {
    /** Material emphasized easing, for elements that travel across the screen. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Tab indicators, selection pills and other short moves. */
    fun <T> indicator(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.82f, stiffness = 520f)

    /** Content that fades between loading, empty and loaded states. */
    fun <T> fade(): FiniteAnimationSpec<T> = tween(durationMillis = 220, easing = Emphasized)

    /** Size changes of cards whose content grows or shrinks. */
    fun <T> resize(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)

    internal val pressIn: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 1800f)
    internal val pressOut: AnimationSpec<Float> = spring(dampingRatio = 0.5f, stiffness = 700f)
    internal val highlightIn: AnimationSpec<Float> = tween(durationMillis = 60)
    internal val highlightOut: AnimationSpec<Float> = tween(durationMillis = 260)
}

/** A light tick for selection changes such as switching tabs. */
fun HapticFeedback.selectionTick() = performHapticFeedback(HapticFeedbackType.TextHandleMove)

/**
 * Default press feedback for every clickable in the app, installed through `LocalIndication` by
 * [BoxTheme]. The pressed element shrinks by at most 12dp across its width, dims slightly, and
 * springs back with a small overshoot on release. It replaces the Material ripple.
 *
 * The effect scales everything drawn after the clickable modifier in the chain, so `clickable`
 * must come before `clip`, `background` and `border` for a card to scale as a whole.
 */
object BoxPressIndication : Indication {
    @Composable
    override fun rememberUpdatedInstance(interactionSource: InteractionSource): IndicationInstance {
        val progress = remember(interactionSource) { Animatable(0f) }
        LaunchedEffect(interactionSource) { trackPress(interactionSource, progress, BoxMotion.pressIn, BoxMotion.pressOut) }
        return remember(progress) { PressInstance(progress) }
    }

    private class PressInstance(private val progress: Animatable<Float, *>) : IndicationInstance {
        override fun ContentDrawScope.drawIndication() {
            val p = progress.value
            if (p == 0f || size.width <= 0f) {
                drawContent()
                return
            }
            val shrink = (12.dp.toPx() / size.width).coerceAtMost(0.05f)
            val alpha = 1f - 0.18f * p.coerceIn(0f, 1f)
            scale(1f - shrink * p) {
                val canvas = drawContext.canvas
                canvas.saveLayer(Rect(0f, 0f, size.width, size.height), Paint().apply { this.alpha = alpha })
                this@drawIndication.drawContent()
                canvas.restore()
            }
        }
    }
}

/**
 * Press feedback for rows inside a grouped list: a light wash fills the row's bounds and fades out
 * on release. Rows do not scale, so a group's edges stay aligned.
 */
class BoxHighlightIndication(private val color: Color = Color.White.copy(alpha = 0.06f)) : Indication {
    @Composable
    override fun rememberUpdatedInstance(interactionSource: InteractionSource): IndicationInstance {
        val progress = remember(interactionSource) { Animatable(0f) }
        LaunchedEffect(interactionSource) { trackPress(interactionSource, progress, BoxMotion.highlightIn, BoxMotion.highlightOut) }
        return remember(progress, color) { HighlightInstance(progress, color) }
    }

    override fun equals(other: Any?): Boolean = other is BoxHighlightIndication && other.color == color
    override fun hashCode(): Int = color.hashCode()

    private class HighlightInstance(
        private val progress: Animatable<Float, *>,
        private val color: Color,
    ) : IndicationInstance {
        override fun ContentDrawScope.drawIndication() {
            drawContent()
            val p = progress.value.coerceIn(0f, 1f)
            if (p > 0f) drawRect(color.copy(alpha = color.alpha * p))
        }
    }

    companion object {
        /** The default wash for rows on card surfaces. */
        val Default = BoxHighlightIndication()
    }
}

/**
 * Runs [progress] to 1 while pressed and back to 0 on release. A tap shorter than the press-in
 * animation still plays it fully, so quick taps are visible.
 */
private suspend fun trackPress(
    interactionSource: InteractionSource,
    progress: Animatable<Float, *>,
    inSpec: AnimationSpec<Float>,
    outSpec: AnimationSpec<Float>,
) = kotlinx.coroutines.coroutineScope {
    var pressJob: Job? = null
    interactionSource.interactions.collect { interaction ->
        when (interaction) {
            is PressInteraction.Press -> {
                pressJob?.cancel()
                pressJob = launch { progress.animateTo(1f, inSpec) }
            }
            is PressInteraction.Release, is PressInteraction.Cancel -> {
                val previous = pressJob
                pressJob = launch {
                    if (interaction is PressInteraction.Release && progress.value < 0.6f) {
                        previous?.cancel()
                        progress.animateTo(1f, tween(durationMillis = 70))
                    }
                    progress.animateTo(0f, outSpec)
                }
            }
        }
    }
}

/** Clickable for list rows: uses [BoxHighlightIndication] instead of the default press scale. */
fun Modifier.rowClickable(
    onClickLabel: String? = null,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier = composed {
    clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = BoxHighlightIndication.Default,
        onClickLabel = onClickLabel,
        role = role,
        onClick = onClick,
    )
}

/** Clickable with no visual feedback, for controls that animate their own selected state. */
fun Modifier.quietClickable(
    onClickLabel: String? = null,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier = composed {
    clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClickLabel = onClickLabel,
        role = role,
        onClick = onClick,
    )
}
