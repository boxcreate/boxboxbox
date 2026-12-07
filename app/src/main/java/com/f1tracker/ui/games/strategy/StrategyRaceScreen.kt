package com.f1tracker.ui.games.strategy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.CardSwitch
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.TagShape
import com.f1tracker.ui.design.paddock.cardDisplayTitle
import com.f1tracker.ui.design.selectionTick
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/*
 * The race: laps tick by on their own while the player watches the timing tower and the radio,
 * sets the pace and calls the stops. The tower is the hero; the controls sit under the thumb.
 */

/** Height of one row of the timing tower. */
private val TowerRowHeight = 23.dp

/** Inner padding of the timing tower card. */
private val TowerPadding = 6.dp

@Composable
internal fun RaceScreen(
    session: RaceSession,
    onLeave: () -> Unit,
    onFinished: () -> Unit,
) {
    val colors = BoxTheme.colors
    val haptics = LocalHapticFeedback.current
    var leaving by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val finish by rememberUpdatedState(onFinished)

    // The clock: laps run on the frame clock while the race is not paused.
    LaunchedEffect(session) {
        var last = 0L
        while (!session.finished) {
            withFrameNanos { now ->
                if (last != 0L) session.advance(((now - last) / 1_000_000_000f).coerceAtMost(0.1f))
                last = now
            }
        }
        delay(1600)
        finish()
    }
    LaunchedEffect(leaving) { session.paused = leaving }

    // Pause while the app is in the background.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, session) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> session.paused = true
                Lifecycle.Event.ON_RESUME -> session.paused = leaving
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // A tap of feedback for the moments that matter.
    LaunchedEffect(session.lapTick) {
        if (session.lapTick == 0) return@LaunchedEffect
        val top = session.radio.firstOrNull()?.takeIf { it.lap == session.view.lap }?.call
        when {
            top != null && top.priority >= 85 -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            session.lastChange != 0 -> haptics.selectionTick()
        }
    }

    BackHandler {
        if (session.finished) finish() else if (choosing) choosing = false else leaving = true
    }

    val view = session.view
    Column(Modifier.fillMaxSize()) {
        RaceTopBar(view = view, fast = session.fast, onFast = { session.fast = !session.fast }, onClose = { if (session.finished) finish() else leaving = true })
        RaceStrip(strip = view.strip, runningLap = view.runningLap, finished = view.finished, progress = { session.progress })
        Spacer(Modifier.height(10.dp))
        TimingTower(rows = view.rows, modifier = Modifier.padding(horizontal = Gutter))
        Spacer(Modifier.height(8.dp))
        RadioCard(items = session.radio, modifier = Modifier.padding(horizontal = Gutter))
        Spacer(Modifier.weight(1f, fill = true).heightIn(min = 8.dp))
        ControlCard(
            session = session,
            view = view,
            choosing = choosing,
            onChoosing = { choosing = it },
            modifier = Modifier.padding(horizontal = Gutter),
        )
        Spacer(Modifier.height(12.dp))
    }

    if (leaving) {
        LeaveDialog(onStay = { leaving = false }, onLeave = onLeave)
    }
}

// ---------------------------------------------------------------------------------------------
// Top bar and race strip

@Composable
private fun RaceTopBar(view: RaceView, fast: Boolean, onFast: () -> Unit, onClose: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TopBarHeight)
            .padding(start = Gutter - 12.dp, end = Gutter - 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(icon = null, label = "Leave the race", onClick = onClose)
        Spacer(Modifier.width(6.dp))
        val lapText = if (view.finished) "Finish" else "Lap"
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = if (view.finished) "Race finished" else "Lap ${view.runningLap} of ${view.laps}"
            },
        ) {
            Text(lapText, style = type.label, color = colors.text2, modifier = Modifier.padding(bottom = 2.dp))
            Spacer(Modifier.width(6.dp))
            if (!view.finished) {
                Text("${view.runningLap}", style = type.lapCounter.copy(fontSize = 22.sp, lineHeight = 24.sp), color = colors.text)
                Text("/${view.laps}", style = type.lapCounter.copy(fontSize = 22.sp, lineHeight = 24.sp), color = colors.textFaint)
            }
        }
        Spacer(Modifier.weight(1f))
        if (view.safetyCar && !view.finished) {
            Box(
                Modifier
                    .height(28.dp)
                    .clip(TagShape)
                    .background(colors.yellow)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Safety car", style = type.labelStrong, color = Color.Black, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
        }
        WeatherChip(raining = view.raining, wetness = view.wetness)
        Spacer(Modifier.width(8.dp))
        SpeedChip(fast = fast, onClick = onFast)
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
            .clearAndSetSemantics { contentDescription = "Conditions: $text" },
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
                .size(width = 44.dp, height = 32.dp)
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
private fun RaceStrip(strip: List<StripLap>, runningLap: Int, finished: Boolean, progress: () -> Float) {
    val colors = BoxTheme.colors
    Canvas(
        Modifier
            .padding(horizontal = Gutter)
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
// Timing tower

@Composable
private fun TimingTower(rows: List<TowerRow>, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val density = LocalDensity.current
    val rowPx = with(density) { TowerRowHeight.toPx() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(vertical = TowerPadding, horizontal = 6.dp)
            .height(TowerRowHeight * rows.size),
    ) {
        // Rows keep their place in composition and slide to their position.
        rows.sortedBy { it.id }.forEach { row ->
            key(row.id) {
                val y by animateFloatAsState(
                    targetValue = (row.position - 1) * rowPx,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 260f),
                    label = "towerRow",
                )
                TowerRowItem(
                    row = row,
                    modifier = Modifier
                        .zIndex(if (row.player) 2f else if (row.change != 0) 1f else 0f)
                        .offset { IntOffset(0, y.roundToInt()) },
                )
            }
        }
    }
}

@Composable
private fun TowerRowItem(row: TowerRow, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val flash by animateColorAsState(
        targetValue = when {
            row.player -> colors.pink.copy(alpha = 0.2f)
            row.pitted -> colors.pit.copy(alpha = 0.16f)
            else -> Color.Transparent
        },
        animationSpec = tween(320),
        label = "rowFlash",
    )
    val description = buildString {
        append("P").append(row.position).append(", ").append(if (row.player) "your car" else row.code)
        append(", ").append(row.compound.label).append(" tyres, ").append(laps(row.age))
        row.interval?.let { append(", ").append("%.1f".format(it)).append(" seconds behind") }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TowerRowHeight)
            .clip(RoundedCornerShape(6.dp))
            .drawBehind { drawRect(flash) }
            .padding(horizontal = 6.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.position.toString(),
            style = type.timingPosition.copy(fontSize = 13.sp, lineHeight = 15.sp),
            color = if (row.player) colors.text else colors.text2,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(24.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(width = 3.dp, height = 13.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(Color(row.color)),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = row.code,
            style = type.timingCode.copy(fontSize = 13.sp, lineHeight = 15.sp),
            color = colors.text,
            maxLines = 1,
            modifier = Modifier.width(36.dp),
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            when {
                row.pitted -> PitTag()
                row.change != 0 -> ChangeMark(row.change)
            }
        }
        StopDots(row.stops)
        Spacer(Modifier.width(8.dp))
        TyreMark(row.compound, size = 16.dp)
        Text(
            text = row.age.toString(),
            style = type.timingSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
            color = colors.text3,
            textAlign = TextAlign.End,
            modifier = Modifier.width(18.dp),
        )
        Text(
            text = row.interval?.let { interval(it) } ?: "Leader",
            style = type.timing.copy(fontSize = 13.sp, lineHeight = 15.sp, fontWeight = if (row.player) FontWeight.ExtraBold else FontWeight.Bold),
            color = when {
                row.interval == null -> colors.text2
                row.interval < StrategyRace.DirtyAirRange -> colors.text
                else -> colors.text2
            },
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(52.dp),
        )
    }
}

private fun interval(seconds: Double): String = if (seconds >= 99.95) "+99.9" else "+%.1f".format(seconds)

@Composable
private fun PitTag() {
    Box(
        Modifier
            .height(15.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(BoxTheme.colors.pit)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("PIT", style = BoxTheme.type.codeSmall.copy(fontSize = 9.sp, lineHeight = 10.sp), color = Color.White)
    }
}

@Composable
private fun ChangeMark(change: Int) {
    val colors = BoxTheme.colors
    val gained = change > 0
    val color = if (gained) colors.green else colors.lost
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(7.dp)) {
            val path = androidx.compose.ui.graphics.Path().apply {
                if (gained) {
                    moveTo(size.width / 2f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height)
                } else {
                    moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height)
                }
                close()
            }
            drawPath(path, color)
        }
        Spacer(Modifier.width(2.dp))
        Text(abs(change).toString(), style = BoxTheme.type.timingSmall.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold), color = color)
    }
}

@Composable
private fun StopDots(stops: Int) {
    val colors = BoxTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.width(22.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(stops.coerceAtMost(3)) {
            Box(
                Modifier
                    .size(4.dp)
                    .background(colors.text3, CircleShape),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Radio

/** Height of the radio card. */
private val RadioHeight = 62.dp

@Composable
private fun RadioCard(items: List<RadioItem>, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val latest = items.firstOrNull() ?: return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(RadioHeight)
            .clip(CardShape)
            .background(colors.card),
    ) {
        AnimatedContent(
            targetState = latest,
            transitionSpec = {
                (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(260))) togetherWith
                    (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(160)))
            },
            contentKey = { it.key },
            label = "radio",
        ) { item ->
            val tone = when (item.call.tone) {
                RadioCall.Tone.Info -> colors.text3
                RadioCall.Tone.Caution -> colors.yellow
                RadioCall.Tone.Good -> colors.green
                RadioCall.Tone.Bad -> colors.lost
            }
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(38.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(tone),
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (item.lap == 0) item.call.from else "${item.call.from} · Lap ${item.lap}",
                        style = BoxTheme.type.caption,
                        color = colors.text2,
                        maxLines = 1,
                    )
                    Text(
                        text = item.call.text,
                        style = BoxTheme.type.rowTitle.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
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

/** Height of the controls card, the same whether it shows the controls or the tyre choice. */
private val ControlHeight = 204.dp

@Composable
private fun ControlCard(
    session: RaceSession,
    view: RaceView,
    choosing: Boolean,
    onChoosing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = BoxTheme.colors
    val canStop = !view.finished && view.runningLap < view.laps
    LaunchedEffect(canStop) { if (!canStop) onChoosing(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(ControlHeight)
            .clip(CardShape)
            .background(colors.card),
    ) {
        AnimatedContent(
            targetState = choosing && canStop,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "controls",
        ) { chooser ->
            if (chooser) {
                TyreChooser(
                    session = session,
                    view = view,
                    onPick = { compound ->
                        session.callBox(compound)
                        onChoosing(false)
                    },
                    onClose = { onChoosing(false) },
                )
            } else {
                Controls(session = session, view = view, canStop = canStop, onBox = { onChoosing(true) })
            }
        }
    }
}

@Composable
private fun Controls(session: RaceSession, view: RaceView, canStop: Boolean, onBox: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val haptics = LocalHapticFeedback.current
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)) {
        // The player's tyres.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(40.dp)) {
            TyreMark(view.compound, size = 30.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(view.compound.label, style = type.cardTitle, color = colors.text, maxLines = 1)
                val left = view.lapsLeftInTyres
                val detail = when {
                    view.condition <= 0.0 -> "${laps(view.age)} old. Past the cliff."
                    else -> "${laps(view.age)} old. About ${laps(left)} left."
                }
                Text(detail, style = type.caption, color = colors.text2, maxLines = 1)
            }
            val percent = (view.condition * 100).roundToInt()
            Text(
                text = "$percent %",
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
        Spacer(Modifier.height(10.dp))
        val call = session.boxCall
        when {
            call != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(ButtonShape)
                        .border(2.dp, colors.pink, ButtonShape)
                        .drawBehind {
                            // The lap running out: the stop happens when this fills.
                            val h = 4.dp.toPx()
                            drawRect(colors.pink, Offset(0f, size.height - h), Size(size.width * session.progress, h))
                        }
                        .padding(horizontal = 14.dp)
                        .semantics(mergeDescendants = true) { },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TyreMark(call, size = 22.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Boxing for ${call.plural}",
                        style = type.button.copy(fontSize = 16.sp),
                        color = colors.text,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                CardButton(
                    text = "Cancel",
                    primary = false,
                    onClick = {
                        session.callBox(null)
                        haptics.selectionTick()
                    },
                    modifier = Modifier.width(104.dp),
                )
            }
            canStop -> CardButton(
                text = if (view.safetyCar) "Box under the safety car" else "Box this lap",
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onBox()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            else -> Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(ButtonShape)
                    .background(colors.tile),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (view.finished) "Chequered flag" else "Final lap. Bring it home.", style = type.button.copy(fontSize = 16.sp), color = colors.text2)
            }
        }
    }
}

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
            .height(6.dp),
    ) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(colors.track, cornerRadius = r)
        if (shown > 0f) drawRoundRect(fill, size = Size(size.width * shown.coerceIn(0f, 1f), size.height), cornerRadius = r)
    }
}

@Composable
private fun TyreChooser(session: RaceSession, view: RaceView, onPick: (Compound) -> Unit, onClose: () -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val haptics = LocalHapticFeedback.current
    val rejoin = remember(view.lap) { session.rejoin() }
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Box at the end of lap ${view.runningLap}", style = type.cardTitle, color = colors.text, maxLines = 1)
                val where = rejoin?.let {
                    buildString {
                        append("Rejoin about P").append(it.position)
                        if (it.ahead != null && it.gapAhead != null) append(", ").append("%.1f".format(it.gapAhead)).append(" s behind ").append(it.ahead)
                    }
                }
                if (where != null) Text(where, style = type.caption, color = colors.textSoft, maxLines = 1)
            }
            Box(
                Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Close the tyre choice", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(12.dp)) {
                    val stroke = 2.dp.toPx()
                    drawLine(colors.text2, Offset.Zero, Offset(size.width, size.height), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(colors.text2, Offset(size.width, 0f), Offset(0f, size.height), stroke, androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val needSecond = !view.ruleMet
        Text(
            text = if (needSecond) "A second dry compound is still required." else "Time a lap on new tyres against yours, next lap.",
            style = type.caption,
            color = if (needSecond) colors.yellow else colors.text2,
            maxLines = 1,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(end = 8.dp)) {
            Compound.entries.forEach { compound ->
                val delta = session.paceAgainstNow(compound)
                val used = needSecond && compound in view.usedDry
                TyreTile(
                    compound = compound,
                    delta = delta,
                    note = if (used) "Used" else null,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onPick(compound)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TyreTile(compound: Compound, delta: Double, note: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val name = if (compound == Compound.Intermediate) "Inter" else compound.label
    val faster = delta < -0.05
    Column(
        modifier = modifier
            .height(96.dp)
            .clip(ButtonShape)
            .background(colors.raised)
            .clickable(role = Role.Button, onClickLabel = "Box for ${compound.label.lowercase()} tyres", onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        TyreMark(compound, size = 26.dp)
        Text(name, style = type.labelStrong, color = colors.text, maxLines = 1)
        Text(
            text = note ?: (if (faster) "" else "+") + "%.1f".format(delta),
            style = type.timing.copy(fontSize = 13.sp, lineHeight = 15.sp),
            color = when {
                note != null -> colors.text3
                faster -> colors.green
                else -> colors.text2
            },
            maxLines = 1,
        )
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

