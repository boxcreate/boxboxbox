package com.f1tracker.ui.redesign.standings

import com.f1tracker.ui.redesign.round.ScaleDownToFit
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as RectSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Scale
import coil.size.Size
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.HeadshotCrop
import com.f1tracker.ui.design.components.HeadshotMode
import com.f1tracker.ui.design.components.PillChip
import com.f1tracker.ui.design.components.PillChipSize
import com.f1tracker.ui.design.components.PillChipVariant
import com.f1tracker.ui.design.components.SectionHeader
import com.f1tracker.ui.design.selectionTick
import com.f1tracker.ui.design.paddock.ButtonShape
import com.f1tracker.ui.design.paddock.CardShape
import kotlinx.coroutines.launch
import java.time.Year
import kotlin.math.ceil

/*
 * The season picker shared by the Standings and Calendar tabs.
 */

/** Height of the [SeasonPicker] pill. */
private val SeasonPickerHeight = 36.dp

/**
 * Season selector: a pill on the tile surface showing [season] and a chevron. Tapping it opens the
 * [SeasonSheet], which offers every season in [seasons]. [onSelect] receives every choice,
 * including the season already shown.
 *
 * [currentSeason] is the season in progress or most recently completed; it anchors the labels in
 * the sheet ("Current", "Last season", "Next season"). When it is null, the calendar year is used
 * if it is in [seasons], otherwise the newest season.
 */
@Composable
internal fun SeasonPicker(
    season: String,
    seasons: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    currentSeason: String? = null,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    var open by rememberSaveable { mutableStateOf(false) }
    val chevronTurn by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = BoxMotion.indicator(),
        label = "seasonChevron",
    )
    Row(
        modifier = modifier
            .height(SeasonPickerHeight)
            .clickable(role = Role.Button, onClickLabel = "Change season") { open = true }
            .clip(BoxShapes.pill)
            .background(colors.tile)
            .semantics { contentDescription = "Season $season" }
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = season,
            style = type.action.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = colors.text,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Icon(
            imageVector = BoxIcons.ChevronDown,
            contentDescription = null,
            tint = colors.text2,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = chevronTurn },
        )
    }
    if (open) {
        val choices = remember(seasons, currentSeason) { SeasonChoices.from(seasons, currentSeason) }
        SeasonSheet(
            selected = season.toIntOrNull(),
            choices = choices,
            onDismiss = { open = false },
            onSelect = onSelect,
        )
    }
}

/**
 * The seasons of a [SeasonPicker], arranged for the [SeasonSheet]: the current season with the
 * seasons either side of it, and every offered season grouped by decade.
 */
@Immutable
private class SeasonChoices(
    /** Every offered season. */
    val years: Set<Int>,
    /** Season in progress or most recently completed. */
    val current: Int?,
    /** The season after [current]; offered only when [nextAvailable]. */
    val next: Int?,
    val nextAvailable: Boolean,
    /** First year of each decade that has an offered season, newest first. */
    val decades: List<Int>,
) {
    val oldest: Int? get() = years.minOrNull()
    val newest: Int? get() = years.maxOrNull()

    companion object {
        fun from(seasons: List<String>, currentSeason: String?): SeasonChoices {
            val years = seasons.mapNotNull { it.trim().toIntOrNull() }.toSortedSet()
            if (years.isEmpty()) return SeasonChoices(emptySet(), null, null, false, emptyList())
            val thisYear = Year.now().value
            val current = currentSeason?.toIntOrNull()?.takeIf { it in years }
                ?: thisYear.takeIf { it in years }
                ?: years.last()
            val next = current + 1
            return SeasonChoices(
                years = years,
                current = current,
                next = next,
                nextAvailable = next in years,
                decades = years.map { decadeOf(it) }.distinct().sortedDescending(),
            )
        }
    }
}

private fun decadeOf(year: Int): Int = year / 10 * 10

/**
 * Bottom sheet for choosing a season. The current season sits in the middle of three large tiles,
 * between the last season and the next one; the next tile appears once that season's schedule is
 * published. Below, a row of decade tabs switches a five-by-two grid that
 * lays out the chosen decade in order, so any season is two taps away.
 *
 * The selected season is white wherever it appears, the current season carries a dot in the grid,
 * and the sheet opens on the decade of the selected season.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeasonSheet(
    selected: Int?,
    choices: SeasonChoices,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val colors = BoxTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val choose: (Int) -> Unit = { year ->
        haptics.selectionTick()
        onSelect(year.toString())
        scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = BoxShapes.sheet,
        containerColor = colors.card,
        contentColor = colors.text,
        tonalElevation = 0.dp,
        scrimColor = colors.ground.copy(alpha = 0.45f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(BoxShapes.pill)
                    .background(colors.markerOutline),
            )
        },
    ) {
        SeasonSheetContent(selected = selected, choices = choices, haptics = haptics, onChoose = choose)
    }
}

@Composable
private fun SeasonSheetContent(
    selected: Int?,
    choices: SeasonChoices,
    haptics: HapticFeedback,
    onChoose: (Int) -> Unit,
) {
    val oldest = choices.oldest
    val newest = choices.newest
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = 18.dp, bottom = 28.dp),
    ) {
        SectionHeader(
            title = "Choose a season",
            actionLabel = if (oldest != null && newest != null && oldest != newest) "$oldest to $newest" else null,
        )
        if (choices.current != null) {
            Spacer(Modifier.height(16.dp))
            FeaturedSeasons(selected = selected, choices = choices, onChoose = onChoose)
        }
        if (choices.decades.isNotEmpty()) {
            DecadeBrowser(selected = selected, choices = choices, haptics = haptics, onChoose = onChoose)
        }
    }
}

// Featured seasons

/** The last, current and next seasons as large tiles, in time order from left to right. */
@Composable
private fun FeaturedSeasons(selected: Int?, choices: SeasonChoices, onChoose: (Int) -> Unit) {
    val current = choices.current ?: return
    val previous = (current - 1).takeIf { it in choices.years }
    val next = choices.next
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoxDimens.cardInset)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        if (previous != null) {
            SeasonTile(
                year = previous,
                label = "Last season",
                selected = selected == previous,
                description = "$previous, last season",
                onChoose = onChoose,
            )
        }
        SeasonTile(
            year = current,
            label = "Current",
            selected = selected == current,
            description = "$current, current season",
            onChoose = onChoose,
        )
        // A season whose schedule is not published yet has nothing to show, so it is left out.
        if (next != null && choices.nextAvailable) {
            SeasonTile(
                year = next,
                label = "Next season",
                selected = selected == next,
                description = "$next, next season",
                onChoose = onChoose,
            )
        }
    }
}

/** Large season tile: [label] above the year in Display figures. The selected tile turns white. */
@Composable
private fun RowScope.SeasonTile(
    year: Int,
    label: String,
    selected: Boolean,
    description: String,
    onChoose: (Int) -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(
        modifier = Modifier
            .weight(1f)
            .height(TileHeight)
            .selectable(selected = selected, role = Role.RadioButton) { onChoose(year) }
            .clip(CardShape)
            .background(if (selected) colors.text else colors.tile)
            .semantics { contentDescription = description }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = label,
            style = type.label.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) colors.ground.copy(alpha = 0.62f) else colors.text2,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(Modifier.weight(1f))
        ScaleDownToFit(Modifier.fillMaxWidth()) {
            Text(
                text = year.toString(),
                style = type.figure.copy(fontSize = TileFigureSize, lineHeight = TileFigureSize),
                color = if (selected) colors.ground else colors.text,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

// Decades

/**
 * Decade tabs over a grid of that decade's ten years. Tabs run from the newest decade to the oldest;
 * a tab with a dot holds the selected season while another decade is shown.
 */
@Composable
private fun DecadeBrowser(
    selected: Int?,
    choices: SeasonChoices,
    haptics: HapticFeedback,
    onChoose: (Int) -> Unit,
) {
    val selectedDecade = selected?.let { decadeOf(it) }?.takeIf { it in choices.decades }
    var decade by rememberSaveable { mutableStateOf(selectedDecade ?: choices.decades.first()) }
    val tabs = rememberLazyListState(
        initialFirstVisibleItemIndex = (choices.decades.indexOf(decade) - 1).coerceAtLeast(0),
    )
    Text(
        text = "By decade",
        style = BoxTheme.type.labelStrong,
        color = BoxTheme.colors.text2,
        maxLines = 1,
        modifier = Modifier
            .padding(start = BoxDimens.contentInset, end = BoxDimens.contentInset, top = 26.dp, bottom = 10.dp)
            .semantics { heading() },
    )
    LazyRow(
        state = tabs,
        contentPadding = PaddingValues(horizontal = BoxDimens.contentInset),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        items(choices.decades, key = { it }) { start ->
            PillChip(
                text = "${start}s",
                size = PillChipSize.Medium,
                variant = if (start == decade) PillChipVariant.Selected else PillChipVariant.Tonal,
                showDot = start != decade && start == selectedDecade,
                role = Role.Tab,
                onClick = {
                    if (start != decade) haptics.selectionTick()
                    decade = start
                },
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    AnimatedContent(
        targetState = decade,
        transitionSpec = {
            // Older decades sit to the right of the tab row, so their grid enters from the right.
            val direction = if (targetState < initialState) 1 else -1
            (slideInHorizontally(BoxMotion.indicator()) { width -> direction * width / 10 } + fadeIn(BoxMotion.fade()))
                .togetherWith(fadeOut(BoxMotion.fade()))
        },
        label = "decadeGrid",
    ) { start ->
        YearGrid(decade = start, selected = selected, choices = choices, onChoose = onChoose)
    }
}

/** The ten years of [decade] in two rows of five; years that are not offered are faint and inert. */
@Composable
private fun YearGrid(decade: Int, selected: Int?, choices: SeasonChoices, onChoose: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoxDimens.cardInset)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(TileGap),
    ) {
        repeat(2) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                repeat(5) { column ->
                    val year = decade + row * 5 + column
                    YearCell(
                        year = year,
                        available = year in choices.years,
                        selected = year == selected,
                        current = year == choices.current,
                        onChoose = onChoose,
                    )
                }
            }
        }
    }
}

/** One year of the grid; the current season carries a small dot under its figures. */
@Composable
private fun RowScope.YearCell(
    year: Int,
    available: Boolean,
    selected: Boolean,
    current: Boolean,
    onChoose: (Int) -> Unit,
) {
    val colors = BoxTheme.colors
    val description = when {
        !available -> "$year, not available"
        current -> "$year, current season"
        else -> year.toString()
    }
    Box(
        modifier = Modifier
            .weight(1f)
            .height(YearCellHeight)
            .selectable(selected = selected, enabled = available, role = Role.RadioButton) { onChoose(year) }
            .clip(ButtonShape)
            .background(
                when {
                    selected -> colors.text
                    available -> colors.tile
                    else -> Color.Transparent
                },
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = year.toString(),
            style = BoxTheme.type.timingPosition,
            color = when {
                selected -> colors.ground
                available -> colors.text
                else -> colors.textFaint
            },
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (current && available) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 7.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.ground.copy(alpha = 0.5f) else colors.text2),
            )
        }
    }
}

private val TileHeight = 92.dp
private val TileFigureSize = 24.sp
private val TileGap = 8.dp
private val YearCellHeight = 48.dp

@Preview(widthDp = 436, heightDp = 460, backgroundColor = 0xFF121212, showBackground = true)
@Composable
private fun SeasonSheetPreview() {
    BoxTheme {
        val seasons = (2026 downTo 1950).map { it.toString() }
        SeasonSheetContent(
            selected = 2026,
            choices = SeasonChoices.from(seasons, currentSeason = "2026"),
            haptics = LocalHapticFeedback.current,
            onChoose = {},
        )
    }
}
