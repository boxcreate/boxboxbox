package com.f1tracker.ui.games.strategy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.CardSwitch
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.TagShape
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.design.selectionTick
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The race, built for a phone held in one hand. From the top: one status strip (the lap, the
 * weather now and to come, the safety car), the race around you (the leader, the two cars ahead,
 * you, the two behind, with the gaps that matter), one radio line, and the controls fixed at the
 * bottom (tyres, pace, the Box button). The whole order is a tap away. Laps tick on their own;
 * the race waits while a sheet or the first-race guide is open.
 */

/** Guide steps of the first race: the part of the screen each points at, and what it says. */
internal enum class GuideStep(val text: String) {
    Race(HowToPlay[0]),
    Tyres(HowToPlay[1]),
    Box(HowToPlay[2]),
}

/** The three things a first-time player needs, said the same way in the briefing and the guide. */
internal val HowToPlay = listOf(
    "Watch the leader and the cars around you, and the gaps to them.",
    "Tyres wear out as the bar runs down. Push is faster but wears them sooner; Save makes them last.",
    "Tap Box this lap to stop for new tyres. Fit tyres for the weather, and use two dry compounds.",
)

@Composable
internal fun RaceScreen(
    session: RaceSession,
    showGuide: Boolean,
    onGuideDone: () -> Unit,
    onLeave: () -> Unit,
    onFinished: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var leaving by remember { mutableStateOf(false) }
    var boxSheet by remember { mutableStateOf(false) }
    var fullOrder by remember { mutableStateOf(false) }
    var background by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(if (showGuide) GuideStep.Race else null) }
    val targets = remember { mutableStateMapOf<GuideStep, Rect>() }
    val finish by rememberUpdatedState(onFinished)

    // The race waits while the player reads, chooses or is away.
    val waiting = leaving || boxSheet || fullOrder || background || guide != null
    LaunchedEffect(waiting) { session.paused = waiting }

    // The clock: laps run on the frame clock.
    LaunchedEffect(session) {
        var last = 0L
        while (!session.finished) {
            withFrameNanos { now ->
                if (last != 0L) session.advance(((now - last) / 1_000_000_000f).coerceAtMost(0.1f))
                last = now
            }
        }
        delay(1800)
        finish()
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> background = true
                Lifecycle.Event.ON_RESUME -> background = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(session.lapTick) {
        if (session.lapTick == 0) return@LaunchedEffect
        val radio = session.radio
        when {
            radio.lap == session.view.lap && radio.call.priority >= RaceSession.UrgentRadio -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            session.lastChange != 0 -> haptics.selectionTick()
        }
    }

    BackHandler {
        when {
            guide != null -> Unit
            boxSheet -> boxSheet = false
            fullOrder -> fullOrder = false
            session.finished -> finish()
            else -> leaving = true
        }
    }

    val view = session.view
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            StatusStrip(
                view = view,
                fast = session.fast,
                progress = { session.progress },
                onFast = { session.fast = !session.fast },
                onClose = { if (session.finished) finish() else leaving = true },
            )
            Spacer(Modifier.height(8.dp))
            RaceAround(
                view = view,
                onFullOrder = { fullOrder = true },
                modifier = Modifier
                    .padding(horizontal = Gutter)
                    .onGloballyPositioned { targets[GuideStep.Race] = it.boundsInWindow() },
            )
            Spacer(Modifier.height(8.dp))
            RadioLine(item = session.radio, modifier = Modifier.padding(horizontal = Gutter))
            Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
            ControlPanel(
                session = session,
                view = view,
                onBox = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    boxSheet = true
                },
                onTyresPlaced = { targets[GuideStep.Tyres] = it },
                onBoxPlaced = { targets[GuideStep.Box] = it },
                modifier = Modifier.padding(horizontal = Gutter),
            )
            Spacer(Modifier.height(10.dp))
        }

        Sheet(visible = boxSheet, onDismiss = { boxSheet = false }) {
            BoxSheet(
                session = session,
                view = view,
                onPick = { compound ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    session.callBox(compound)
                    boxSheet = false
                },
                onClose = { boxSheet = false },
            )
        }
        Sheet(visible = fullOrder, onDismiss = { fullOrder = false }) {
            FullOrder(view = view, onClose = { fullOrder = false })
        }
        guide?.let { step ->
            Guide(
                step = step,
                target = targets[step],
                onNext = {
                    val next = GuideStep.entries.getOrNull(step.ordinal + 1)
                    guide = next
                    if (next == null) onGuideDone()
                },
                onSkip = {
                    guide = null
                    onGuideDone()
                },
            )
        }
    }

    if (leaving) {
        LeaveDialog(onStay = { leaving = false }, onLeave = onLeave)
    }
}

// ---------------------------------------------------------------------------------------------
// Status strip

@Composable
private fun StatusStrip(view: RaceView, fast: Boolean, progress: () -> Float, onFast: () -> Unit, onClose: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(
        Modifier
            .padding(start = Gutter, end = Gutter, top = 6.dp)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(52.dp)) {
            BarButton(icon = null, label = "Leave the race", onClick = onClose)
            Spacer(Modifier.width(4.dp))
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = if (view.finished) "Race finished" else "Lap ${view.runningLap} of ${view.laps}"
                },
            ) {
                if (view.finished) {
                    Text("Finished", style = type.lapCounter, color = colors.text)
                } else {
                    Text("Lap ", style = type.label, color = colors.text2, modifier = Modifier.padding(bottom = 2.dp))
                    Text("${view.runningLap}", style = type.lapCounter.copy(fontSize = 22.sp, lineHeight = 24.sp), color = colors.text)
                    Text(" of ${view.laps}", style = type.label, color = colors.text2, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            WeatherChip(raining = view.raining, wetness = view.wetness)
            SpeedChip(fast = fast, onClick = onFast)
        }
        RaceStrip(strip = view.strip, runningLap = view.runningLap, finished = view.finished, progress = progress, modifier = Modifier.padding(horizontal = 12.dp))
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
            val rainToCome = view.forecast.startsWith("Rain likely") || view.forecast.startsWith("Rain expected")
            Text(
                text = view.forecast,
                style = type.labelStrong,
                color = if (rainToCome) colors.tyreWet else colors.textSoft,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (view.safetyCar && !view.finished) {
                Box(
                    Modifier
                        .clip(TagShape)
                        .background(colors.yellow)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text("Safety car", style = type.labelStrong, color = Color.Black, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun WeatherChip(raining: Boolean, wetness: Double) {
    val colors = BoxTheme.colors
    val text = conditions(raining, wetness)
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.tile)
            .padding(start = 8.dp, end = 10.dp)
            .clearAndSetSemantics { contentDescription = "Now: $text" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            weatherIcon(raining, wetness),
            contentDescription = null,
            tint = if (raining || wetness >= StrategyRace.Crossover) colors.tyreWet else colors.text2,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(text, style = BoxTheme.type.labelStrong, color = colors.text, maxLines = 1)
    }
}

@Composable
private fun SpeedChip(fast: Boolean, onClick: () -> Unit) {
    val colors = BoxTheme.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClickLabel = if (fast) "Normal speed" else "Double speed", onClick = onClick)
            .semantics { contentDescription = if (fast) "Double speed on" else "Double speed off" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 40.dp, height = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (fast) colors.text else colors.tile),
            contentAlignment = Alignment.Center,
        ) {
            Text("2x", style = BoxTheme.type.code.copy(fontSize = 13.sp), color = if (fast) colors.ground else colors.text2)
        }
    }
}

/** The race as a strip of laps: done laps filled, the running lap filling, rain and safety cars marked. */
@Composable
private fun RaceStrip(strip: List<StripLap>, runningLap: Int, finished: Boolean, progress: () -> Float, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Canvas(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clearAndSetSemantics { },
    ) {
        val n = strip.size
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val h = size.height
        val r = CornerRadius(2.dp.toPx())
        strip.forEachIndexed { index, lap ->
            val x = index * (w + gap)
            val base = when {
                lap.safetyCar -> colors.yellow.copy(alpha = if (lap.done) 1f else 0.5f)
                lap.wet -> colors.tyreWet
                lap.rainLikely -> colors.tyreWet.copy(alpha = 0.35f)
                else -> colors.track
            }
            drawRoundRect(base, Offset(x, 0f), Size(w, h), r)
            val fill = when {
                lap.done -> 1f
                index + 1 == runningLap && !finished -> progress().coerceIn(0f, 1f)
                else -> 0f
            }
            if (fill > 0f && !lap.safetyCar && !lap.wet) {
                drawRoundRect(colors.text.copy(alpha = if (lap.done) 0.85f else 1f), Offset(x, 0f), Size(w * fill, h), r)
            } else if (fill > 0f && !lap.done) {
                drawRoundRect(colors.text, Offset(x, h - 2.dp.toPx()), Size(w * fill, 2.dp.toPx()), r)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The race around you

/** Height of a row of the race view. */
private val AroundRowHeight = 42.dp

@Composable
private fun RaceAround(view: RaceView, onFullOrder: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val rows = view.rows
    val me = rows.first { it.player }
    val first = (me.position - 2).coerceIn(1, (rows.size - 4).coerceAtLeast(1))
    val window = rows.subList(first - 1, (first + 4).coerceAtMost(rows.size))
    val leader = rows.first()
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(44.dp)) {
            Text(
                text = "Race order",
                style = type.cardTitle,
                color = colors.text,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(44.dp)
                    .clip(ButtonShape)
                    .clickable(role = Role.Button, onClickLabel = "Show the full order", onClick = onFullOrder)
                    .padding(horizontal = 8.dp),
            ) {
                Text("Full order", style = type.action, color = colors.text2)
                Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
            }
        }
        if (window.first().position > 1) {
            AroundRow(row = leader, gap = gapText(leader, me), leader = true)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(width = 24.dp, height = 4.dp)) {
                    for (i in 0..2) drawCircle(colors.textFaint, radius = 1.6.dp.toPx(), center = Offset(size.width * (0.15f + i * 0.35f), size.height / 2f))
                }
            }
        }
        window.forEach { row ->
            AroundRow(
                row = row,
                gap = gapText(row, me),
                leader = row.position == 1,
                dirtyAir = row.player && !view.finished && view.heldLaps >= 1 && (row.interval ?: 9.0) < StrategyRace.DirtyAirRange,
            )
        }
    }
}

/** The gap that matters for [row], seen from the player's car [me]. */
private fun gapText(row: TowerRow, me: TowerRow): String {
    val diff = row.time - me.time
    return when {
        row.player && row.position == 1 -> "Leading"
        row.player -> "You"
        diff < 0 -> "%.1f s ahead".format(-diff)
        else -> "%.1f s behind".format(diff)
    }
}

@Composable
private fun AroundRow(row: TowerRow, gap: String, leader: Boolean, dirtyAir: Boolean = false) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val description = buildString {
        append("P").append(row.position).append(", ").append(if (row.player) "you" else row.code)
        append(", ").append(row.compound.label).append(" tyres, ").append(laps(row.age)).append(" old, ").append(gap)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(AroundRowHeight)
            .clip(RoundedCornerShape(12.dp))
            .background(if (row.player) colors.pink.copy(alpha = 0.22f) else Color.Transparent)
            .padding(horizontal = 8.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.position.toString(),
            style = type.rowFigure.copy(fontSize = 17.sp),
            color = if (row.player) colors.text else colors.text2,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(26.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(width = 4.dp, height = 20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(row.color)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (row.player) "YOU" else row.code,
            style = type.timingCode.copy(fontSize = 16.sp, lineHeight = 18.sp),
            color = colors.text,
            maxLines = 1,
            modifier = Modifier.width(44.dp),
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            when {
                row.pitted -> SmallTag("Pitted", colors.pit, Color.White)
                dirtyAir -> SmallTag("Dirty air", colors.yellow, Color.Black)
                leader && !row.player -> Text("Leader", style = type.caption, color = colors.text3, maxLines = 1)
            }
        }
        TyreMark(row.compound, size = 20.dp)
        Text(
            text = row.age.toString(),
            style = type.timingSmall.copy(fontSize = 12.sp, lineHeight = 14.sp),
            color = colors.text3,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp),
        )
        Text(
            text = gap,
            style = type.timing.copy(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = if (row.player) FontWeight.ExtraBold else FontWeight.Bold),
            color = if (row.player) colors.text else colors.textSoft,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(92.dp),
        )
    }
}

@Composable
private fun SmallTag(text: String, container: Color, content: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(container)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, style = BoxTheme.type.caption.copy(fontWeight = FontWeight.Bold), color = content, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Radio

@Composable
private fun RadioLine(item: RadioItem, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(CardShape)
            .background(colors.card),
    ) {
        AnimatedContent(
            targetState = item,
            transitionSpec = {
                (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(260))) togetherWith fadeOut(tween(140))
            },
            contentKey = { it.key },
            label = "radio",
        ) { shown ->
            val tone = when (shown.call.tone) {
                RadioCall.Tone.Info -> colors.text3
                RadioCall.Tone.Caution -> colors.yellow
                RadioCall.Tone.Good -> colors.green
                RadioCall.Tone.Bad -> colors.lost
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .padding(start = 14.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tone),
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (shown.lap == 0) shown.call.from else "${shown.call.from} · Lap ${shown.lap}",
                        style = BoxTheme.type.caption,
                        color = colors.text2,
                        maxLines = 1,
                    )
                    Text(
                        text = shown.call.text,
                        style = BoxTheme.type.cardTitle.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Controls

@Composable
private fun ControlPanel(
    session: RaceSession,
    view: RaceView,
    onBox: () -> Unit,
    onTyresPlaced: (Rect) -> Unit,
    onBoxPlaced: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val haptics = LocalHapticFeedback.current
    val canStop = !view.finished && view.runningLap < view.laps
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(14.dp),
    ) {
        Column(Modifier.onGloballyPositioned { onTyresPlaced(it.boundsInWindow()) }) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(40.dp)) {
                TyreMark(view.compound, size = 30.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${view.compound.label} · ${laps(view.age)} old", style = type.cardTitle, color = colors.text, maxLines = 1)
                    val left = view.lapsLeftInTyres
                    Text(
                        text = when {
                            view.condition <= 0.0 -> "Past the cliff: losing seconds a lap"
                            left <= 1 -> "About 1 lap left in them"
                            else -> "About $left laps left in them"
                        },
                        style = type.caption,
                        color = if (view.condition <= 0.3) colors.yellow else colors.text2,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "${(view.condition * 100).roundToInt()} %",
                    style = type.figureSmall,
                    color = when {
                        view.condition <= 0.0 -> colors.lost
                        view.condition <= 0.3 -> colors.yellow
                        else -> colors.text
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            ConditionBar(view.condition)
            Spacer(Modifier.height(12.dp))
            CardSwitch(
                options = PaceMode.entries.map { it.label },
                selected = session.mode.ordinal,
                onSelect = { session.setPace(PaceMode.entries[it]) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.onGloballyPositioned { onBoxPlaced(it.boundsInWindow()) }) {
            val call = session.boxCall
            when {
                call != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(BoxButtonHeight)
                            .clip(ButtonShape)
                            .background(colors.pink)
                            .drawBehind {
                                // The lap running out: the stop happens when this fills.
                                val h = 5.dp.toPx()
                                drawRect(Color.Black.copy(alpha = 0.35f), Offset(0f, size.height - h), Size(size.width * session.progress, h))
                            }
                            .padding(horizontal = 14.dp)
                            .semantics(mergeDescendants = true) { },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Boxing this lap", style = type.button.copy(fontSize = 17.sp), color = colors.onPink, maxLines = 1)
                            Text("For ${call.plural}", style = type.label, color = colors.onPink, maxLines = 1)
                        }
                    }
                    Box(
                        Modifier
                            .width(118.dp)
                            .height(BoxButtonHeight)
                            .clip(ButtonShape)
                            .background(colors.raised)
                            .clickable(role = Role.Button) {
                                session.callBox(null)
                                haptics.selectionTick()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Cancel stop", style = type.button.copy(fontSize = 16.sp), color = colors.text, maxLines = 1)
                    }
                }
                canStop -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(BoxButtonHeight)
                        .clip(ButtonShape)
                        .background(colors.pink)
                        .clickable(role = Role.Button, onClick = onBox),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Box this lap", style = type.button.copy(fontSize = 19.sp), color = colors.onPink, maxLines = 1)
                        if (view.safetyCar) Text("Safety car: a stop costs half", style = type.label, color = colors.onPink, maxLines = 1)
                    }
                }
                else -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(BoxButtonHeight)
                        .clip(ButtonShape)
                        .background(colors.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (view.finished) "Chequered flag" else "Final lap. Bring it home.", style = type.button.copy(fontSize = 17.sp), color = colors.text2)
                }
            }
        }
    }
}

/** Height of the Box this lap button. */
private val BoxButtonHeight = 60.dp

@Composable
private fun ConditionBar(condition: Double) {
    val colors = BoxTheme.colors
    val shown by animateFloatAsState(condition.toFloat(), tween(500), label = "condition")
    val fill = when {
        condition <= 0.0 -> colors.lost
        condition <= 0.3 -> colors.yellow
        else -> colors.text
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(8.dp),
    ) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(colors.track, cornerRadius = r)
        if (shown > 0f) drawRoundRect(fill, size = Size(size.width * shown.coerceIn(0f, 1f), size.height), cornerRadius = r)
    }
}

// ---------------------------------------------------------------------------------------------
// Sheets

/** A sheet over the race from the bottom edge, on a scrim; tapping the scrim closes it. */
@Composable
private fun Sheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val colors = BoxTheme.colors
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = 600f)) { it },
            exit = slideOutVertically(tween(180)) { it },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(colors.card)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            ) { content() }
        }
    }
}

@Composable
private fun SheetHeader(title: String, subtitle: String?, onClose: () -> Unit) {
    val colors = BoxTheme.colors
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp)) {
        Column(
            Modifier
                .weight(1f)
                .padding(top = 12.dp),
        ) {
            Text(title, style = BoxTheme.type.sectionTitle.copy(fontSize = 20.sp, lineHeight = 24.sp), color = colors.text)
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = BoxTheme.type.body, color = colors.textSoft)
            }
        }
        BarButton(icon = null, label = "Close", onClick = onClose)
    }
}

@Composable
private fun BoxSheet(session: RaceSession, view: RaceView, onPick: (Compound) -> Unit, onClose: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val rejoin = remember(view.lap) { session.rejoin() }
    val subtitle = buildString {
        append("You stop at the end of lap ").append(view.runningLap)
        if (rejoin != null) {
            append(" and rejoin about P").append(rejoin.position)
            if (rejoin.ahead != null && rejoin.gapAhead != null) append(", ").append("%.1f".format(rejoin.gapAhead)).append(" s behind ").append(rejoin.ahead)
        }
        append(".")
        if (view.safetyCar) append(" The safety car is out: the stop costs about half.")
    }
    Column(Modifier.padding(bottom = 20.dp)) {
        SheetHeader(title = "Box this lap", subtitle = subtitle, onClose = onClose)
        Spacer(Modifier.height(14.dp))
        if (!view.ruleMet) {
            Text(
                text = "You still need a second dry compound, or wet tyres.",
                style = type.labelStrong,
                color = colors.yellow,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(10.dp))
        }
        Text(
            text = "Pick the tyres. Figures: time a lap against your tyres now.",
            style = type.caption,
            color = colors.text2,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 14.dp)) {
            Compound.entries.forEach { compound ->
                TyreTile(
                    compound = compound,
                    delta = session.paceAgainstNow(compound),
                    life = session.tyreLife(compound).toInt(),
                    used = !view.ruleMet && compound in view.usedDry,
                    onClick = { onPick(compound) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "The race waits while you choose.",
            style = type.caption,
            color = colors.text3,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

@Composable
private fun TyreTile(compound: Compound, delta: Double, life: Int, used: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val name = if (compound == Compound.Intermediate) "Inter" else compound.label
    val faster = delta < -0.05
    Column(
        modifier = modifier
            .height(118.dp)
            .clip(ButtonShape)
            .background(colors.raised)
            .clickable(role = Role.Button, onClickLabel = "Box for ${compound.plural}", onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        TyreMark(compound, size = 30.dp)
        Text(name, style = type.labelStrong.copy(fontSize = 14.sp), color = colors.text, maxLines = 1)
        Text(
            text = (if (faster) "" else "+") + "%.1f s".format(delta),
            style = type.timing.copy(fontSize = 14.sp, lineHeight = 16.sp),
            color = if (faster) colors.green else colors.text2,
            maxLines = 1,
        )
        Text(
            text = if (used) "Used" else "~${laps(life)}",
            style = type.caption,
            color = if (used) colors.yellow else colors.text3,
            maxLines = 1,
        )
    }
}

@Composable
private fun FullOrder(view: RaceView, onClose: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val leader = view.rows.first()
    Column(Modifier.heightIn(max = 620.dp)) {
        SheetHeader(
            title = "Full order",
            subtitle = if (view.finished) "Final classification" else "Lap ${view.runningLap} of ${view.laps}. Gaps to the car ahead and to the leader.",
            onClose = onClose,
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.padding(horizontal = 10.dp)) {
            items(view.rows, key = { it.id }) { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (row.player) colors.pink.copy(alpha = 0.22f) else Color.Transparent)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${row.position}",
                        style = type.timingPosition,
                        color = if (row.player) colors.text else colors.text2,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(24.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .size(width = 3.dp, height = 16.dp)
                            .background(Color(row.color)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(if (row.player) "YOU" else row.code, style = type.timingCode, color = colors.text, modifier = Modifier.width(44.dp))
                    if (row.pitted) SmallTag("Pitted", colors.pit, Color.White)
                    Spacer(Modifier.weight(1f))
                    TyreMark(row.compound, size = 17.dp)
                    Text("${row.age}", style = type.timingSmall, color = colors.text3, textAlign = TextAlign.Center, modifier = Modifier.width(22.dp))
                    Text(
                        row.interval?.let { "+%.1f".format(it) } ?: "Leader",
                        style = type.timing.copy(fontSize = 13.sp),
                        color = colors.textSoft,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(52.dp),
                    )
                    Text(
                        if (row.position == 1) "" else "+%.1f".format(row.time - leader.time),
                        style = type.timing.copy(fontSize = 13.sp),
                        color = colors.text3,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp),
                    )
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The first-race guide

@Composable
private fun Guide(step: GuideStep, target: Rect?, onNext: () -> Unit, onSkip: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.boundsInWindow().topLeft }
            .pointerInput(Unit) { detectAllTaps() },
    ) {
        val hole = target?.translate(-origin)
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            drawRect(Color.Black.copy(alpha = 0.78f))
            if (hole != null) {
                val pad = 6.dp.toPx()
                val r = CornerRadius(24.dp.toPx())
                val topLeft = Offset(hole.left - pad, hole.top - pad)
                val holeSize = Size(hole.width + pad * 2, hole.height + pad * 2)
                drawRoundRect(Color.Transparent, topLeft, holeSize, r, blendMode = BlendMode.Clear)
                drawRoundRect(Color.White, topLeft, holeSize, r, style = Stroke(2.dp.toPx()))
            }
        }
        // The callout goes on the side of the target with more room.
        val heightPx = with(density) { maxHeight.toPx() }
        val below = hole == null || hole.center.y < heightPx / 2f
        val y = when {
            hole == null -> heightPx / 3f
            below -> hole.bottom + with(density) { 18.dp.toPx() }
            else -> hole.top - with(density) { 18.dp.toPx() }
        }
        var calloutHeight by remember(step) { mutableStateOf(0) }
        Column(
            Modifier
                .offset { IntOffset(0, (if (below) y else y - calloutHeight).roundToInt()) }
                .padding(horizontal = Gutter)
                .fillMaxWidth()
                .onGloballyPositioned { calloutHeight = it.size.height }
                .clip(CardShape)
                .background(colors.raised)
                .padding(18.dp),
        ) {
            Text("${step.ordinal + 1} of ${GuideStep.entries.size}", style = type.caption, color = colors.text2)
            Spacer(Modifier.height(6.dp))
            Text(step.text, style = type.cardTitle.copy(fontSize = 17.sp, lineHeight = 23.sp), color = colors.text)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step.ordinal < GuideStep.entries.lastIndex) {
                    CardButton(text = "Skip", onClick = onSkip, primary = false, modifier = Modifier.weight(1f))
                    CardButton(text = "Next", onClick = onNext, modifier = Modifier.weight(1f))
                } else {
                    CardButton(text = "Start racing", onClick = onNext, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Swallows every tap, so the race under the guide cannot be touched. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectAllTaps() {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Leaving

@Composable
private fun LeaveDialog(onStay: () -> Unit, onLeave: () -> Unit) {
    val colors = BoxTheme.colors
    Dialog(onDismissRequest = onStay) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(colors.card)
                .padding(20.dp),
        ) {
            Text(text = "LEAVE THE RACE?", style = cardDisplayTitle(), color = colors.text)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "The race stops here and does not count for today's board.",
                style = BoxTheme.type.label,
                color = colors.textSoft,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardButton(text = "Leave", onClick = onLeave, primary = false, modifier = Modifier.weight(1f))
                CardButton(text = "Keep racing", onClick = onStay, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Suppress("unused")
private val keepImports = listOf(abs(0), CircleShape, Path(), StrokeCap.Round)
