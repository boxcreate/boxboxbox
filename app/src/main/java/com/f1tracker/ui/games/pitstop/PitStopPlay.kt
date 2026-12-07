package com.f1tracker.ui.games.pitstop

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.Gutter
import kotlin.math.PI
import kotlin.math.sin

/** How long the car takes to leave the box after the release, before the result shows. */
private const val DRIVE_OFF_MS = 1300L

/** How long a tap's verdict fills its station. */
private const val FLASH_MS = 420L

/** How long the verdict on the stop stays under the light. */
private const val STOP_NOTE_MS = 1800L

/** How long the unsafe release banner stays up. */
private const val UNSAFE_BANNER_MS = 2200L

/** How long a quarter stays lit after a touch. */
private const val QUARTER_FLASH_MS = 180L

/**
 * One stop, from the car coming in to it leaving the box: the clock at the top, the field with its
 * instruction line, and the Stop / Go button at the bottom. A [practice] stop is the guided one: one
 * wheel first with a coach line and pointers, then the other three. [onFinished] gets the result
 * once the car has left; [onAbandon] runs when the stop is given up.
 */
@Composable
internal fun PitStopPlay(
    setup: PitStopSetup,
    team: TeamLook,
    practice: Boolean,
    onFinished: (PitStopResult) -> Unit,
    onAbandon: () -> Unit,
    onClose: () -> Unit,
) {
    val view = LocalView.current
    val engine = remember(setup) {
        PitStopEngine(setup, SystemClock.uptimeMillis(), guided = if (practice) PitStopRules.PRACTICE_CORNER else null)
    }
    var now by remember(engine) { mutableLongStateOf(engine.startMs) }
    val finished by rememberUpdatedState(onFinished)
    val abandon by rememberUpdatedState(onAbandon)
    // When each quarter was last touched, for its flash.
    val touched = remember(engine) { LongArray(Corner.entries.size) { Long.MIN_VALUE / 2 } }

    LaunchedEffect(engine) {
        while (true) {
            val frame = withFrameNanos { it / 1_000_000L }
            engine.advance(frame)
            now = maxOf(frame, engine.startMs)
            val released = engine.releasedMs
            if (released != null && frame - released >= DRIVE_OFF_MS) {
                finished(engine.result!!)
                return@LaunchedEffect
            }
            if (engine.phase == PitStopEngine.Phase.Abandoned) {
                abandon()
                return@LaunchedEffect
            }
        }
    }

    val press: (Long) -> Unit = { time ->
        when (engine.phase) {
            PitStopEngine.Phase.Arrival -> engine.tapStop(time)?.let { view.buzz(stopBuzz(it)) }
            PitStopEngine.Phase.Service -> when (engine.tapGo(time)) {
                GoOutcome.Released -> view.buzz(Buzz.Release)
                GoOutcome.UnsafeRelease -> view.buzz(Buzz.Alarm)
                GoOutcome.Ignored -> Unit
            }
            else -> Unit
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp),
        ) {
            PitStopTopBar(icon = CloseIcon, iconLabel = "Close", onIcon = onClose, modifier = Modifier.align(Alignment.TopStart))
            ClockBlock(engine = engine, now = now, team = team, practice = practice, modifier = Modifier.align(Alignment.Center))
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            PitField(
                engine = engine,
                now = now,
                team = team,
                practice = practice,
                touched = touched,
                onFieldTap = { position, time, geometry ->
                    when (engine.phase) {
                        PitStopEngine.Phase.Arrival -> engine.tapStop(time)?.let { view.buzz(stopBuzz(it)) }
                        PitStopEngine.Phase.Service -> {
                            val corner = geometry.cornerAt(position, engine.carOffset(time))
                            touched[corner.ordinal] = time
                            engine.tapCorner(corner, time)?.let { view.buzz(tapBuzz(it.grade)) }
                        }
                        else -> Unit
                    }
                },
            )
            InstructionLine(engine = engine, now = now, practice = practice, modifier = Modifier.align(Alignment.TopCenter))
            UnsafeBanner(engine = engine, now = now, modifier = Modifier.align(Alignment.BottomCenter))
        }
        ReleaseButton(engine = engine, now = now, onPress = press)
    }
}

private fun stopBuzz(arrival: ArrivalResult): Buzz = when (arrival.grade) {
    StopGrade.Perfect -> Buzz.Perfect
    StopGrade.Good, StopGrade.Poor -> Buzz.Good
    StopGrade.Overshoot -> Buzz.Miss
}

private fun tapBuzz(grade: TapGrade): Buzz = when (grade) {
    TapGrade.Perfect -> Buzz.Perfect
    TapGrade.Good -> Buzz.Good
    TapGrade.Slipped -> Buzz.Miss
    TapGrade.CrossThreaded -> Buzz.Alarm
}

/** The stationary clock and the line under it: the crew, then the verdict on the stop, then the clock's name. */
@Composable
private fun ClockBlock(engine: PitStopEngine, now: Long, team: TeamLook, practice: Boolean, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val stopped = engine.stopMs != null
    val released = engine.releasedMs != null
    val clock = engine.clockMs(now)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = formatStop(clock, if (released) 3 else 2),
            style = type.countdown.copy(fontSize = 50.sp, lineHeight = 56.sp),
            color = if (stopped) colors.text else colors.textFaint,
            maxLines = 1,
            modifier = Modifier.semantics { contentDescription = "Stationary time ${formatStop(clock, 2)} seconds" },
        )
        val arrival = engine.arrival
        val stopAge = engine.stopMs?.let { now - it } ?: Long.MAX_VALUE
        val (line, lineColor) = when {
            engine.unsafeAtMs != null && !released -> "Includes 5.0 s for an unsafe release" to colors.lost
            arrival != null && stopAge < STOP_NOTE_MS && !released -> stopNote(arrival, colors)
            practice -> "Practice, not scored" to colors.pinkTonalText
            stopped -> "Stationary time" to colors.text2
            else -> "${team.name} crew" to colors.text2
        }
        Text(text = line, style = type.labelStrong.copy(fontSize = 14.sp, lineHeight = 18.sp), color = lineColor, maxLines = 1)
    }
}

/** The verdict on where the car stopped, in its colour. */
private fun stopNote(arrival: ArrivalResult, colors: com.f1tracker.ui.design.BoxColors): Pair<String, Color> {
    val where = if (arrival.offsetM < 0) "short" else "long"
    return when (arrival.grade) {
        StopGrade.Perfect -> "Perfect stop" to colors.purple
        StopGrade.Good -> "Good stop, ${formatDistance(arrival.offsetM)} $where" to colors.green
        StopGrade.Poor -> "${formatDistance(arrival.offsetM)} $where ${formatCost(arrival.penaltyMs)}" to colors.yellow
        StopGrade.Overshoot -> "Overshot, push back ${formatCost(arrival.penaltyMs)}" to colors.lost
    }
}

/** The step the player is on, in words. */
private enum class Step { Arrive, CrewMoving, FirstOff, FirstOn, OtherThree, Wheels, Jacks, Go, Done }

private fun stepOf(engine: PitStopEngine, now: Long): Step {
    if (engine.releasedMs != null) return Step.Done
    if (engine.stopMs == null) return Step.Arrive
    if (engine.greenMs?.let { now >= it } == true) return Step.Go
    if (engine.greenMs != null) return Step.Jacks
    val guided = engine.guided
    if (guided != null) {
        val first = engine.corners.getValue(guided)
        return when {
            first.stage == CornerStage.Waiting -> Step.CrewMoving
            first.stage == CornerStage.Done -> Step.OtherThree
            first.nut == Nut.Off -> Step.FirstOff
            else -> Step.FirstOn
        }
    }
    return if (engine.corners.values.all { it.stage == CornerStage.Waiting }) Step.CrewMoving else Step.Wheels
}

/**
 * The one instruction line at the top of the field. It follows the phase of the stop; in the
 * practice stop it coaches one step at a time.
 */
@Composable
private fun InstructionLine(engine: PitStopEngine, now: Long, practice: Boolean, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val step = stepOf(engine, now)
    val overshoot = engine.arrival?.grade == StopGrade.Overshoot
    val text = if (practice) {
        when (step) {
            Step.Arrive -> "Tap Stop when the front wheels reach the line"
            Step.CrewMoving -> if (overshoot) "Too far. The crew pushes the car back to the line" else "The crew moves to the car"
            Step.FirstOff -> "Tap the front-left wheel when its needle is in the green"
            Step.FirstOn -> "Tap it again to fit the new nut"
            Step.OtherThree, Step.Wheels -> "Now do the other three wheels. They run at the same time"
            Step.Jacks -> "When the light turns green, tap Go"
            Step.Go -> "The light is green. Tap Go"
            Step.Done -> "Practice stop done"
        }
    } else {
        when (step) {
            Step.Arrive -> "Tap Stop when the front wheels reach the line"
            Step.CrewMoving -> if (overshoot) "Too far. The crew pushes the car back" else "Tap each wheel when its needle is in the green: once to undo, once to tighten"
            Step.FirstOff, Step.FirstOn, Step.OtherThree, Step.Wheels -> "Tap each wheel when its needle is in the green: once to undo, once to tighten"
            Step.Jacks, Step.Go -> "Tap Go"
            Step.Done -> "Released"
        }
    }
    val emphasis = step == Step.Go || (practice && step != Step.Done)
    Box(
        modifier
            .padding(top = 10.dp, start = 20.dp, end = 20.dp)
            .clip(ButtonShape)
            .background(colors.raised)
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = text,
            style = type.cardTitle.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (emphasis) FontWeight.Bold else FontWeight.SemiBold),
            color = if (step == Step.Go) colors.green else colors.text,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/** The warning after an unsafe release, over the top of the field for a moment. */
@Composable
private fun UnsafeBanner(engine: PitStopEngine, now: Long, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val unsafeAt = engine.unsafeAtMs ?: return
    if (now - unsafeAt >= UNSAFE_BANNER_MS || engine.releasedMs != null) return
    Column(
        modifier
            .padding(top = 64.dp)
            .clip(ButtonShape)
            .background(colors.lost)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = "Unsafe release", style = type.cardTitle.copy(fontSize = 18.sp, lineHeight = 22.sp), color = colors.ground)
        Text(text = "Plus 5.0 s. Wait for the green light.", style = type.label, color = colors.ground)
    }
}

/** The field: pit box, car, wheel stations and light, with the four quarters taking taps. */
@Composable
private fun PitField(
    engine: PitStopEngine,
    now: Long,
    team: TeamLook,
    practice: Boolean,
    touched: LongArray,
    onFieldTap: (Offset, Long, FieldGeometry) -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val measurer = rememberTextMeasurer(cacheSize = 48)
    val livery = remember(team) { CarLivery(carBodyColor(team.color)) }
    val palette = MeterPalette(
        green = colors.green,
        perfect = colors.purple,
        slip = colors.yellow,
        lost = colors.lost,
        text = colors.text,
        text2 = colors.text2,
    )
    val labelStyle = type.labelStrong.copy(fontSize = 13.sp, lineHeight = 16.sp)
    val flashStyle = type.cardTitle.copy(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold)
    val doneStyle = type.timing.copy(fontSize = 16.sp)
    val tap by rememberUpdatedState(onFieldTap)
    Canvas(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(engine) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            if (change.changedToDownIgnoreConsumed()) {
                                val geometry = FieldGeometry(size.width.toFloat(), size.height.toFloat(), density)
                                tap(change.position, change.uptimeMillis, geometry)
                                change.consume()
                            }
                        }
                    }
                }
            },
    ) {
        val g = FieldGeometry(size.width, size.height, density)
        val step = stepOf(engine, now)
        val pulse = (0.75f + 0.25f * sin(now / 1000f * 2f * PI.toFloat() * 1.4f)).coerceIn(0.5f, 1f)
        val bob = 4f * g.dp * sin(now / 1000f * 2f * PI.toFloat() * 1.6f)
        val released = engine.releasedMs
        val stop = engine.stopMs
        val stopped = stop != null
        // The box markings guide the stop, then step back for the wheels.
        val markings = if (stop == null) 1f else (1f - (now - stop) / 400f).coerceIn(0.25f, 1f)
        drawPitBox(g, markings)

        val baseOffset = engine.carOffset(now)
        if (stopped && released == null) {
            val guided = engine.guided
            drawQuarters(
                g,
                baseOffset,
                flash = { corner ->
                    val age = now - touched[corner.ordinal]
                    if (age in 0 until QUARTER_FLASH_MS) 1f - age / QUARTER_FLASH_MS.toFloat() else 0f
                },
                highlight = { corner ->
                    when {
                        !practice -> 0f
                        step == Step.FirstOff || step == Step.FirstOn || step == Step.CrewMoving -> if (corner == guided) pulse else 0f
                        step == Step.OtherThree -> if (engine.corners.getValue(corner).stage != CornerStage.Done) pulse * 0.7f else 0f
                        else -> 0f
                    }
                },
                accent = colors.pink,
            )
        }
        // In the practice stop, the stop line pulses until the car is called.
        if (practice && step == Step.Arrive) {
            val half = (CarSpec.HALF_WIDTH + 0.2f) * g.scale
            drawLine(colors.pink, Offset(g.centerX - half, g.markerY), Offset(g.centerX + half, g.markerY), 4f * g.dp, alpha = pulse)
        }

        val driveOff = if (released != null) {
            val dt = (now - released).coerceAtLeast(0L) / 1000.0
            16.0 * dt * dt / 2.0
        } else {
            0.0
        }
        val carOffset = baseOffset + driveOff
        drawCar(g.toScreen(carOffset, Offset.Zero), g.scale, livery) { corner -> wheelLook(engine.corners.getValue(corner), now) }

        // Guns turning on the nuts.
        engine.corners.values.forEach { run ->
            val last = run.taps.lastOrNull()
            val spinning = when {
                run.stage == CornerStage.Working -> true
                last != null && last.grade != TapGrade.Slipped && now - last.atMs in 0..160 -> true
                else -> false
            }
            if (spinning && released == null) {
                val wheel = CarSpec.wheelCenter(run.corner)
                val outward = if (run.corner.onScreenLeft) -1f else 1f
                val hub = g.toScreen(carOffset, Offset(wheel.x + outward * (CarSpec.tyreSize(run.corner).width / 2f + 0.02f), wheel.y))
                drawGunSpin(hub, 0.24f * g.scale, (now % 240L) / 240f, colors.text, 2.5f * g.dp)
            }
        }

        val green = engine.greenMs?.let { now >= it } == true
        drawReleaseLight(
            g,
            red = stopped && !green && released == null,
            green = green || released != null,
            redColor = colors.live,
            greenColor = colors.green,
        )

        // The wheel stations: each carries its step and flashes the verdict of each tap.
        if (stop != null) {
            val fadeIn = ((now - stop) / 220f).coerceIn(0f, 1f)
            val fadeOut = if (released != null) (1f - (now - released) / 260f).coerceIn(0f, 1f) else 1f
            val alpha = fadeIn * fadeOut
            engine.corners.values.forEach { run ->
                val rect = g.stationRect(run.corner, baseOffset)
                val last = run.taps.lastOrNull()
                val mode = when (run.stage) {
                    CornerStage.Waiting -> MeterMode.Waiting
                    CornerStage.Needle -> MeterMode.Live
                    CornerStage.Working -> MeterMode.Frozen
                    CornerStage.Slipped -> MeterMode.Slipped
                    CornerStage.Swap -> MeterMode.Swap
                    CornerStage.Done -> MeterMode.Done
                }
                val target = if (run.stage == CornerStage.Swap) run.setup.on.target else run.timing.target
                val needle = when (mode) {
                    MeterMode.Frozen -> last?.let { run.needlePosition(it.atMs) } ?: 0.0
                    else -> run.needlePosition(now)
                }
                val label = when (run.stage) {
                    CornerStage.Waiting -> "Wait"
                    CornerStage.Needle, CornerStage.Working, CornerStage.Slipped -> if (run.nut == Nut.Off) "Gun off" else "Gun on"
                    CornerStage.Swap -> "Changing"
                    CornerStage.Done -> "Done"
                }
                val age = last?.let { now - it.atMs } ?: Long.MAX_VALUE
                val flash = if (last != null && age in 0 until FLASH_MS && released == null) {
                    StationFlash(
                        color = gradeColor(last.grade, palette),
                        text = when (last.grade) {
                            TapGrade.Perfect -> "Perfect"
                            TapGrade.Good -> "Good +${formatStop(last.costMs, 2)}"
                            TapGrade.Slipped -> "Slip +${formatStop(last.costMs, 2)}"
                            TapGrade.CrossThreaded -> "Cross-thread"
                        },
                        progress = 1f - age / FLASH_MS.toFloat(),
                    )
                } else {
                    null
                }
                drawStation(
                    g, rect, mode, target, needle, palette, alpha, measurer,
                    label = label,
                    labelStyle = labelStyle,
                    flashStyle = flashStyle,
                    flash = flash,
                    doneText = run.finishMs?.let { "Done  ${formatStop(it - stop, 2)}" },
                )

                // In the practice stop, a pointer onto the station to tap next.
                val pointAt = practice && released == null && flash == null &&
                    (step == Step.FirstOff || step == Step.FirstOn) &&
                    run.corner == engine.guided && run.stage == CornerStage.Needle
                if (pointAt) drawPointer(Offset(rect.center.x, rect.top - 8f * g.dp + bob), colors.pink, g.dp)
            }
        }

        // In the practice stop, a pointer down to the Go button once the light is green.
        if (practice && step == Step.Go) {
            drawPointer(Offset(g.centerX, g.height - 10f * g.dp + bob), colors.pink, g.dp)
        }
    }
}

private fun gradeColor(grade: TapGrade, palette: MeterPalette) = when (grade) {
    TapGrade.Perfect -> palette.perfect
    TapGrade.Good -> palette.green
    TapGrade.Slipped -> palette.slip
    TapGrade.CrossThreaded -> palette.lost
}

/** The tyre at [run]'s corner: the old one until it comes off, the new one sliding in during the swap. */
private fun wheelLook(run: CornerRun, now: Long): WheelLook = when (run.stage) {
    CornerStage.Swap -> {
        val progress = ((now - run.sinceMs).toFloat() / PitStopRules.SWAP_MS).coerceIn(0f, 1f)
        if (progress < 0.5f) {
            val p = progress / 0.5f
            WheelLook(slide = p, alpha = 1f - p, fresh = false)
        } else {
            val p = (progress - 0.5f) / 0.5f
            WheelLook(slide = 1f - p, alpha = p, fresh = true)
        }
    }
    CornerStage.Done -> WheelLook(fresh = true)
    else -> WheelLook(fresh = run.nut == Nut.On)
}

/** The Stop / Go button. It reacts on touch down, at the time of the touch. */
@Composable
private fun ReleaseButton(engine: PitStopEngine, now: Long, onPress: (Long) -> Unit) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val press by rememberUpdatedState(onPress)
    val phase = engine.phase
    val inZone = phase == PitStopEngine.Phase.Arrival && engine.carOffset(now) >= -PitStopRules.STOP_ZONE_M && now >= engine.appearMs
    val green = engine.greenMs?.let { now >= it } == true && phase == PitStopEngine.Phase.Service
    val label = if (phase == PitStopEngine.Phase.Arrival) "Stop" else "Go"
    val active = inZone || green
    val held = phase == PitStopEngine.Phase.Service && !green
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter, vertical = 12.dp)
            .height(64.dp)
            .clip(ButtonShape)
            .background(if (active) colors.pink else colors.tile)
            .semantics {
                role = Role.Button
                contentDescription = if (held) "Go, the light is red" else label
                onClick { press(SystemClock.uptimeMillis()); true }
            }
            .pointerInput(engine) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    press(down.uptimeMillis)
                    down.consume()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (held) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(colors.live),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = label,
                style = type.button.copy(fontSize = 20.sp, lineHeight = 24.sp),
                color = if (active) colors.onPink else colors.textFaint,
                textAlign = TextAlign.Center,
            )
        }
    }
}
