package com.f1tracker.ui.redesign.round

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.data.multiviewer.PitLoss
import com.f1tracker.data.wikipedia.WikiSummary
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.RaceControlIcon
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.components.TrackMap
import com.f1tracker.ui.design.components.ValueBar
import com.f1tracker.ui.design.paddock.*
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.CardSkeleton
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.RaceImage
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.SquareShape
import com.f1tracker.ui.design.paddock.cardDisplayTitle

/** Height of the circuit map that forms the top of the circuit card. */
private val MapHeight = 252.dp

/**
 * Circuit page: one card led by the track map with numbered corners, holding the circuit's name,
 * place and key figures; then the pit-stop time loss, the recent winners and a short description,
 * each as a card under its section header.
 */
@Composable
fun CircuitScreen(
    season: String,
    round: String,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val viewModel: CircuitViewModel = hiltViewModel(key = "circuit-$season-$round")
    LaunchedEffect(season, round) { viewModel.load(season, round) }

    val header by viewModel.header.collectAsStateWithLifecycle()
    val geometry by viewModel.geometry.collectAsStateWithLifecycle()
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val factsLoading by viewModel.factsLoading.collectAsStateWithLifecycle()
    val about by viewModel.about.collectAsStateWithLifecycle()
    val winners by viewModel.winners.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val listPadding = PaddingValues(
        top = contentPadding.calculateTopPadding() + 8.dp,
        bottom = contentPadding.calculateBottomPadding() + 24.dp,
    )

    StateFade(
        targetState = header,
        contentKey = { it.kindKey() },
        modifier = modifier
            .fillMaxSize()
            .background(BoxTheme.colors.ground),
    ) { state ->
        when (state) {
            LoadState.Loading -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = listPadding,
                userScrollEnabled = false,
            ) {
                item(key = "skeleton") { CircuitSkeleton() }
            }
            is LoadState.Failed -> PageMessage(contentPadding) {
                NoticeCard(message = state.message, actionLabel = "Try again", onAction = viewModel::reload)
            }
            LoadState.Empty -> PageMessage(contentPadding) {
                NoticeCard(message = "Round $round of the $season season has no circuit information.")
            }
            is LoadState.Ready -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = listPadding,
            ) {
                val info = state.value
                item(key = "circuit") {
                    CircuitCard(info = info, season = season, geometry = geometry, facts = facts, factsLoading = factsLoading)
                }
                pitLossItems(geometry)
                winnerItems(winners)
                aboutItems(about = about, context = context, onRetry = viewModel::reload)
            }
        }
    }
}

private fun CircuitFacts.hasAny(): Boolean = listOfNotNull(lapLengthKm, corners, raceLaps, firstGrandPrix).isNotEmpty()

/**
 * The circuit as one card: the track map forms its top (the race image, the flag with the circuit
 * drawn over it, where no map is published), then the place, the circuit's name in the display
 * face and its key figures in one row.
 */
@Composable
private fun CircuitCard(
    info: CircuitHeader,
    season: String,
    geometry: LoadState<CircuitGeometry>,
    facts: CircuitFacts,
    factsLoading: Boolean,
) {
    val colors = BoxTheme.colors
    PhotoCard(
        modifier = Modifier.padding(horizontal = Gutter),
        photoHeight = MapHeight,
        photo = { CircuitMap(info = info, season = season, geometry = geometry) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Row(
                modifier = Modifier.height(22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlagImage(country = info.country, width = 24.dp, height = 16.dp)
                val location = listOf(info.locality, countryDisplayName(info.country)).filter { it.isNotBlank() }.joinToString(", ")
                Text(text = location, style = BoxTheme.type.label, color = colors.textSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            AutoShrinkText(
                text = info.circuitName.uppercase(),
                style = cardDisplayTitle(),
                color = colors.text,
                minFontSize = 16.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
            )
            if (factsLoading || facts.hasAny()) {
                Spacer(Modifier.height(18.dp))
                FactsRow(facts = facts, loading = factsLoading)
            }
        }
    }
}

/** The track map on its panel with numbered corners and the start marker legend. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CircuitMap(info: CircuitHeader, season: String, geometry: LoadState<CircuitGeometry>) {
    val colors = BoxTheme.colors
    Box(
        Modifier
            .matchParentSize()
            .background(colors.tile),
    ) {
        StateFade(targetState = geometry, contentKey = { it.kindKey() }, modifier = Modifier.fillMaxSize()) { state ->
            when (state) {
                LoadState.Loading -> SkeletonBlock(Modifier.fillMaxSize(), shape = SquareShape)
                is LoadState.Ready -> Box(Modifier.fillMaxSize()) {
                    val map = state.value
                    TrackMap(
                        points = remember(map) { map.trackPoints() },
                        aspectRatio = map.aspectRatio,
                        corners = remember(map) { map.trackCorners() },
                        strokeWidth = 4.dp,
                        cornerRadius = 9.dp,
                        contentDescription = "${info.circuitName} layout, ${map.corners.size} corners",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 40.dp),
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(colors.pink),
                        )
                        Text(
                            text = "Start and finish",
                            style = BoxTheme.type.caption,
                            color = colors.text2,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        if (map.year.toString() != season) {
                            Text(text = "${map.year} layout", style = BoxTheme.type.caption, color = colors.text2, maxLines = 1)
                        }
                    }
                }
                else -> Box(Modifier.fillMaxSize()) { RaceImage(country = info.country, raceName = info.raceName.ifBlank { info.circuitName }) }
            }
        }
    }
}

/** One key figure; [value] is null while it loads. */
private data class FactSlot(val label: String, val value: String?, val unit: String? = null)

/**
 * The key figures in one row of equal columns, each a display figure over its label. While they
 * load every slot keeps its place with a placeholder; afterwards unknown figures are left out and
 * the rest share the width.
 */
@Composable
private fun FactsRow(facts: CircuitFacts, loading: Boolean) {
    val colors = BoxTheme.colors
    val slots = listOf(
        FactSlot("Lap length", facts.lapLengthKm, "km"),
        FactSlot("Corners", facts.corners?.toString()),
        FactSlot("Race laps", facts.raceLaps?.toString()),
        FactSlot("First race", facts.firstGrandPrix),
    )
    val visible = if (loading) slots else slots.filter { it.value != null }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(BoxMotion.resize()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        visible.forEach { slot ->
            key(slot.label) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.height(26.dp), contentAlignment = Alignment.CenterStart) {
                        Crossfade(targetState = slot.value, animationSpec = BoxMotion.fade(), label = "fact") { value ->
                            if (value == null) {
                                Box(Modifier.height(26.dp), contentAlignment = Alignment.CenterStart) { SkeletonBar(44.dp, 18.dp) }
                            } else {
                                ScaleDownToFit {
                                    Text(
                                        text = buildAnnotatedString {
                                            append(value)
                                            if (slot.unit != null) {
                                                withStyle(SpanStyle(fontSize = 11.sp, color = colors.text2)) { append(" ${slot.unit}") }
                                            }
                                        },
                                        style = BoxTheme.type.figureSmall.copy(fontSize = 21.sp, lineHeight = 26.sp),
                                        color = colors.text,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                    Text(text = slot.label, style = BoxTheme.type.label, color = colors.text2, maxLines = 1)
                }
            }
        }
    }
}

// Pit lane time loss.

private data class PitLossLine(val kind: RaceControlKind, val label: String, val seconds: Double, val color: Color)

private fun LazyListScope.pitLossItems(geometry: LoadState<CircuitGeometry>) {
    val pitLoss = (geometry as? LoadState.Ready)?.value?.pitLoss
        ?.takeIf { loss -> listOfNotNull(loss.normal, loss.virtualSafetyCar, loss.safetyCar).any { it > 0 } }
    if (geometry !is LoadState.Loading && pitLoss == null) return
    cardSection("pits-header", "Time lost in the pits", action = "Per stop")
    item(key = "pits") {
        StateFade(targetState = pitLoss, contentKey = { it != null }) { loss ->
            if (loss == null) {
                RowsCardSkeleton(rows = 3, photo = false)
            } else {
                PitLossCard(loss)
            }
        }
    }
}

/** Time lost per stop under green, virtual safety car and safety car, as rows inside one card. */
@Composable
private fun PitLossCard(pitLoss: PitLoss) {
    val colors = BoxTheme.colors
    val lines = listOfNotNull(
        pitLoss.normal?.takeIf { it > 0 }?.let { PitLossLine(RaceControlKind.GreenFlag, "Green flag", it, colors.green) },
        pitLoss.virtualSafetyCar?.takeIf { it > 0 }?.let {
            PitLossLine(RaceControlKind.VirtualSafetyCar, "Virtual safety car", it, colors.yellow)
        },
        pitLoss.safetyCar?.takeIf { it > 0 }?.let { PitLossLine(RaceControlKind.SafetyCar, "Safety car", it, colors.yellow) },
    )
    if (lines.isEmpty()) return
    val max = lines.maxOf { it.seconds }
    Column(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(vertical = 6.dp),
    ) {
        lines.forEach { line ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${line.label}, ${formatSeconds(line.seconds)} seconds"
                    }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RaceControlIcon(kind = line.kind, size = 30.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = line.label,
                        style = BoxTheme.type.rowTitle.copy(fontSize = 16.sp),
                        color = colors.text,
                        maxLines = 1,
                    )
                    ValueBar(fraction = (line.seconds / max).toFloat(), color = line.color)
                }
                TrailingSlot(minWidth = 56.dp) { SecondsFigure(seconds = line.seconds) }
            }
        }
    }
}

// Recent winners.

private fun LazyListScope.winnerItems(winners: LoadState<List<CircuitWinner>>) {
    if (winners is LoadState.Empty) return
    val count = winners.valueOrNull()?.size
    cardSection(
        key = "winners-header",
        title = "Recent winners",
        action = when (count) {
            null -> null
            1 -> "Last race"
            else -> "Last $count races"
        },
    )
    item(key = "winners") {
        StateFade(targetState = winners, contentKey = { it.kindKey() }) { state ->
            when (state) {
                is LoadState.Ready -> WinnersCard(state.value)
                is LoadState.Failed -> NoticeCard(message = state.message)
                else -> RowsCardSkeleton(rows = 5)
            }
        }
    }
}

/** The winners of the last races at the circuit as rows inside one card, newest first. */
@Composable
private fun WinnersCard(winners: List<CircuitWinner>) {
    val colors = BoxTheme.colors
    RowsCard {
        winners.forEach { winner ->
            val driver = remember(winner.driver) { winner.driver.canonical() }
            val time = winner.time
            RankingRow(
                photo = RowPhoto.Driver(driver),
                title = driver.fullName,
                subtitle = rowSubtitle(driver.teamName),
                lead = winner.season,
                leadWidth = 66.dp,
                trailing = if (time != null) {
                    { Text(text = time, style = BoxTheme.type.timing, color = colors.textSoft, maxLines = 1, softWrap = false) }
                } else {
                    null
                },
            )
        }
    }
}

// About.

private fun LazyListScope.aboutItems(about: LoadState<WikiSummary>, context: Context, onRetry: () -> Unit) {
    if (about is LoadState.Empty) return
    val pageUrl = about.valueOrNull()?.pageUrl
    cardSection(
        key = "about-header",
        title = "About",
        action = if (pageUrl != null) "Wikipedia" else null,
        onAction = pageUrl?.let { url ->
            {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: ActivityNotFoundException) {
                    // Without a browser the link has no target, so the tap has no effect.
                }
            }
        },
    )
    item(key = "about") {
        StateFade(targetState = about, contentKey = { it.kindKey() }) { state ->
            when (state) {
                is LoadState.Ready -> AboutCard { Text(text = state.value.extract, style = BoxTheme.type.body.copy(fontSize = 15.sp, lineHeight = 23.sp), color = BoxTheme.colors.textSoft) }
                is LoadState.Failed -> NoticeCard(message = state.message, actionLabel = "Try again", onAction = onRetry)
                else -> AboutCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(3) {
                            SkeletonBlock(
                                Modifier
                                    .fillMaxWidth()
                                    .height(12.dp),
                            )
                        }
                        SkeletonBlock(
                            Modifier
                                .fillMaxWidth(0.6f)
                                .height(12.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The description of the circuit, set inside a card. */
@Composable
private fun AboutCard(content: @Composable () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card)
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
    ) { content() }
}

/** Placeholder of the top of the circuit page: the circuit card at its size. */
@Composable
private fun CircuitSkeleton() {
    Column(
        Modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(BoxTheme.colors.card),
    ) {
        SkeletonBlock(
            Modifier
                .fillMaxWidth()
                .height(MapHeight),
            shape = SquareShape,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp),
        ) {
            Row(Modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                SkeletonBar(24.dp, 16.dp)
                Spacer(Modifier.width(10.dp))
                SkeletonBar(130.dp, 12.dp)
            }
            Spacer(Modifier.height(10.dp))
            SkeletonBar(230.dp, 22.dp)
            Spacer(Modifier.height(8.dp))
            SkeletonBar(160.dp, 22.dp)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(4) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBar(44.dp, 18.dp)
                        SkeletonBar(52.dp, 10.dp)
                    }
                }
            }
        }
    }
}

@Preview(widthDp = 390, heightDp = 600, backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun CircuitFactsPreview() {
    BoxTheme {
        Column {
            FactsRow(CircuitFacts("5.281", 16, 58, "2009"), loading = false)
            Spacer(Modifier.height(16.dp))
            PitLossCard(PitLoss(22.7, 14.7, 15.7))
            Spacer(Modifier.height(16.dp))
            CardSkeleton(120.dp)
        }
    }
}
