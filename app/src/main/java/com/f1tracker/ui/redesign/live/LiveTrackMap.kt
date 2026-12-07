package com.f1tracker.ui.redesign.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.data.live.TrackPlacement
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.GroupDivider
import com.f1tracker.ui.design.components.ListGroup
import com.f1tracker.ui.design.components.TeamBar
import com.f1tracker.ui.design.quietClickable
import com.f1tracker.ui.design.paddock.CardSectionHeader

private val RowLabelWidth = 92.dp
private val TokenHeight = 30.dp
private val CompactTokenHeight = 28.dp

/**
 * Live track map page: every car on the circuit, estimated from the timing feed's mini sectors,
 * with the running order, trains of cars within a second and the pit lane below. Tapping a car
 * on the map or in a list selects it; tapping a selected car's label opens its detail.
 */
@Composable
internal fun TrackMapPage(
    listState: LazyListState,
    contentPadding: PaddingValues,
    onDriverClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LiveTrackMapViewModel = hiltViewModel(),
) {
    val circuit by viewModel.circuit.collectAsStateWithLifecycle()
    val model by viewModel.model.collectAsStateWithLifecycle()
    val styles by viewModel.styles.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val board by viewModel.board.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val snapshot = remember(viewModel) { { viewModel.currentSnapshot() } }
    val toggle = remember(viewModel) { { number: String -> viewModel.toggle(number) } }
    val clear = remember(viewModel) { { viewModel.clearSelection() } }
    val selectedCars = remember(selection, board) {
        SelectedCars(selection.numbers.mapNotNull { number -> board.running.firstOrNull { it.racingNumber == number } })
    }

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        if (circuit == TrackCircuitState.NoSession && !board.hasSession) {
            item(key = "map-notice", contentType = "notice") {
                NoticeCard(
                    title = "No live session",
                    message = "The track map appears while a session is running.",
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            return@LazyColumn
        }

        // The map leads its card like a photo, on the darker map surface; the card continues with
        // how positions are estimated and the running order.
        item(key = "map", contentType = "map") {
            val colors = BoxTheme.colors
            LiveCard(modifier = Modifier.padding(top = 14.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.mapSurface)
                        .padding(vertical = 6.dp),
                ) {
                    val current = model
                    when {
                        current != null -> TrackMapPanel(
                            model = current,
                            styles = styles,
                            status = status,
                            selection = selection,
                            selected = selectedCars,
                            hasPositions = board.placedCount > 0,
                            snapshot = snapshot,
                            onCarTap = toggle,
                            onBackgroundTap = clear,
                            onOpenDriver = onDriverClick,
                        )
                        circuit == TrackCircuitState.Unavailable -> TrackMapPlaceholder(
                            message = "The circuit map could not be loaded. Positions are listed below.",
                        )
                        else -> TrackMapPlaceholder(message = "Loading the circuit")
                    }
                    if (status.label != null) {
                        TrackStatusRow(status = status, modifier = Modifier.padding(start = 12.dp, top = 6.dp))
                    }
                }
                Text(
                    text = buildString {
                        append("Positions are estimated from timing and are accurate to about one mini sector.")
                        if (board.placedCount > 0 && !board.calibrated) append(" Calibrating on the first clean laps.")
                    },
                    style = BoxTheme.type.caption,
                    color = colors.text2,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (board.running.isEmpty()) 16.dp else 12.dp),
                )
                if (board.running.isNotEmpty()) {
                    RunningOrder(
                        board = board,
                        selection = selection,
                        onToggle = toggle,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
            }
        }

        if (board.running.isNotEmpty()) {
            item(key = "map-ontrack-header", contentType = "header") {
                CardSectionHeader(title = "On track", action = "Gaps under 1 s")
            }
            item(key = "map-ontrack", contentType = "group") {
                OnTrackGroup(board = board, selection = selection, onToggle = toggle)
            }
        }
    }
}

/** Horizontally scrolling running order; each token selects its car on the map. */
@Composable
private fun RunningOrder(
    board: TrackMapBoard,
    selection: TrackSelection,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(board.running, key = { it.racingNumber }) { car ->
            CarToken(
                car = car,
                selected = car.racingNumber in selection,
                showPosition = true,
                height = TokenHeight,
                onClick = { onToggle(car.racingNumber) },
            )
        }
    }
}

/** Trains and battles, then the pit lane and retired cars, on one grouped card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnTrackGroup(
    board: TrackMapBoard,
    selection: TrackSelection,
    onToggle: (String) -> Unit,
) {
    val colors = BoxTheme.colors
    ListGroup(modifier = Modifier.padding(horizontal = Gutter)) {
        if (board.trains.isEmpty()) {
            GroupRow(label = "Trains") {
                Text(
                    text = if (board.placedCount > 0) "No cars within a second of each other" else "None yet",
                    style = BoxTheme.type.label,
                    color = colors.text3,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
        board.trains.forEachIndexed { index, train ->
            if (index > 0) GroupDivider(start = 16.dp)
            GroupRow(label = train.label) {
                train.cars.forEachIndexed { i, car ->
                    if (i > 0) GapLabel(train.gaps.getOrNull(i - 1).orEmpty())
                    CarToken(
                        car = car,
                        selected = car.racingNumber in selection,
                        showPosition = board.raceLike,
                        height = CompactTokenHeight,
                        onClick = { onToggle(car.racingNumber) },
                    )
                }
            }
        }
        GroupDivider(start = 16.dp)
        GroupRow(label = "Pit lane", labelColor = colors.pit) {
            if (board.pitLane.isEmpty()) {
                Text("Empty", style = BoxTheme.type.label, color = colors.text3, modifier = Modifier.padding(top = 5.dp))
            }
            board.pitLane.forEach { car ->
                CarToken(
                    car = car,
                    selected = car.racingNumber in selection,
                    showPosition = false,
                    height = CompactTokenHeight,
                    suffix = if (car.pitExit) "Exit" else null,
                    onClick = { onToggle(car.racingNumber) },
                )
            }
        }
        if (board.out.isNotEmpty()) {
            GroupDivider(start = 16.dp)
            GroupRow(label = "Out") {
                board.out.forEach { car ->
                    CarToken(
                        car = car,
                        selected = car.racingNumber in selection,
                        showPosition = false,
                        height = CompactTokenHeight,
                        onClick = { onToggle(car.racingNumber) },
                    )
                }
            }
        }
    }
}

/** Row of the On track card: a label column and wrapping content. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupRow(
    label: String,
    labelColor: androidx.compose.ui.graphics.Color = BoxTheme.colors.text2,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Text(
            text = label,
            style = BoxTheme.type.labelStrong,
            color = labelColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(RowLabelWidth)
                .padding(top = 6.dp, end = 8.dp),
        )
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun GapLabel(text: String) {
    Box(modifier = Modifier.height(CompactTokenHeight), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = BoxTheme.type.timingSmall.copy(fontSize = 11.sp),
            color = BoxTheme.colors.text3,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/**
 * A car as a compact token: team bar, optional position and code. White when selected; dimmed
 * when retired; a pit-coloured note follows cars in the pit lane.
 */
@Composable
private fun CarToken(
    car: TrackMapCar,
    selected: Boolean,
    showPosition: Boolean,
    height: Dp,
    onClick: () -> Unit,
    suffix: String? = null,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val content = if (selected) colors.ground else colors.text
    val muted = if (selected) colors.ground.copy(alpha = 0.6f) else colors.text3
    Row(
        modifier = Modifier
            .quietClickable(onClickLabel = if (selected) "Clear ${car.code}" else "Show ${car.code} on the map", role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .alpha(if (car.placement == TrackPlacement.OUT) 0.45f else 1f)
            .clip(BoxShapes.pill)
            .background(if (selected) colors.text else colors.tile)
            .height(height)
            .padding(start = 9.dp, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TeamBar(color = car.color.orTeamFallback(), height = 14.dp, width = 3.dp)
        Spacer(Modifier.width(7.dp))
        if (showPosition && car.position != null) {
            Text(text = car.position.toString(), style = type.timingSmall.copy(fontSize = 11.sp), color = muted)
            Spacer(Modifier.width(5.dp))
        }
        Text(text = car.code, style = type.timingCode.copy(fontSize = 13.sp), color = content)
        val note = suffix ?: if (car.placement == TrackPlacement.PIT_LANE && showPosition) "Pit" else null
        if (note != null) {
            Spacer(Modifier.width(5.dp))
            Text(text = note, style = type.timingSmall.copy(fontSize = 11.sp), color = if (selected) muted else colors.pit)
        }
    }
}
