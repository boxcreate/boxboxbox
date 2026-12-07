package com.f1tracker.ui.redesign.round

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.data.models.HighlightVideo
import com.f1tracker.data.multiviewer.CircuitGeometry
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.CollapsingHeaderLayout
import com.f1tracker.ui.design.components.PositionChange
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.components.UnderlineTabs
import com.f1tracker.ui.design.paddock.*
import com.f1tracker.ui.design.paddock.CardSkeleton
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.paddock.HeroBlockGap
import com.f1tracker.ui.design.paddock.HeroTextTop
import com.f1tracker.ui.design.paddock.NoticeCard
import com.f1tracker.ui.design.paddock.PhotoCard
import com.f1tracker.ui.design.paddock.PhotoHero
import com.f1tracker.ui.design.paddock.RaceImage
import com.f1tracker.ui.design.paddock.SidePhotoCard
import com.f1tracker.ui.design.paddock.SkeletonBar
import com.f1tracker.ui.design.paddock.SquareShape
import com.f1tracker.ui.design.paddock.Tag
import com.f1tracker.ui.design.paddock.TopThreeCard
import com.f1tracker.ui.design.paddock.TopThreeCardSkeleton
import com.f1tracker.ui.design.paddock.TopThreeEntry
import com.f1tracker.ui.design.paddock.WholeWordText
import com.f1tracker.ui.design.paddock.heroTitleStyle
import com.f1tracker.ui.design.paddock.shortName
import com.f1tracker.ui.design.paddock.tap
import com.f1tracker.ui.design.rowClickable
import com.f1tracker.ui.redesign.common.rememberAudioClipPlayer
import com.f1tracker.ui.redesign.feed.MediaBadge
import com.f1tracker.ui.redesign.feed.MediaImage
import com.f1tracker.ui.redesign.feed.MediaMeta
import java.time.Instant
import java.time.Year
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.drop

/**
 * Tabs of a round page in display order. [SPRINT] and [SPRINT_QUALIFYING] appear only on sprint
 * weekends; see [roundTabs].
 */
enum class RoundTab(internal val label: String) {
    RACE("Race"),
    SPRINT("Sprint"),
    QUALIFYING("Qualifying"),
    SPRINT_QUALIFYING("Sprint qualifying"),
    STORY("Story"),
    HIGHLIGHTS("Highlights"),
}

/** Tabs shown for a round. A sprint weekend adds the sprint and sprint qualifying tabs. */
internal fun roundTabs(sprintWeekend: Boolean): List<RoundTab> =
    if (sprintWeekend) {
        RoundTab.entries
    } else {
        RoundTab.entries.filter { it != RoundTab.SPRINT && it != RoundTab.SPRINT_QUALIFYING }
    }

/** Inset of the hairline between ranked rows, aligned with the start of the driver name. */
internal val RankDividerStart = 116.dp

/**
 * Round page for one Grand Prix. A full-bleed hero carries the race: the winner, or the pole
 * sitter, on the team colour once there is a result, otherwise the host's flag with the circuit;
 * the tabs are pinned beneath it once it scrolls away, and each tab is a page of a horizontal
 * pager. Every tab shares the same hero, so switching tabs never changes the height of the page.
 *
 * [initialTab] selects the page shown first; a sprint tab requested for a weekend without a
 * sprint falls back to the race. [onOpenVideo] receives the YouTube video id of a highlight; the
 * host opens its video player.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RoundScreen(
    season: String,
    round: String,
    contentPadding: PaddingValues,
    onOpenCircuit: (season: String, round: String) -> Unit,
    modifier: Modifier = Modifier,
    initialTab: RoundTab = RoundTab.RACE,
    onOpenVideo: (videoId: String) -> Unit = {},
) {
    val viewModel: RoundViewModel = hiltViewModel(key = "round-$season-$round")
    LaunchedEffect(season, round) { viewModel.load(season, round) }

    var storyKind by rememberSaveable(season, round) { mutableStateOf(SessionKind.RACE) }

    val header by viewModel.header.collectAsStateWithLifecycle()
    val ready = (header as? LoadState.Ready)?.value

    // Whether the weekend has a sprint is known once the round loads, and is kept while the round
    // reloads so the tab set holds still; before the first load the tabs of a regular weekend show.
    // A new tab set starts a new pager on the selected tab, so the tab chosen while the round
    // loaded, or opened by a link, stays selected rather than the tab that now occupies its index.
    var knownSprintWeekend by rememberSaveable(season, round) { mutableStateOf(false) }
    val sprintWeekend = ready?.isSprintWeekend ?: knownSprintWeekend
    SideEffect { knownSprintWeekend = sprintWeekend }
    val tabs = remember(sprintWeekend) { roundTabs(sprintWeekend) }
    val tabLabels = remember(tabs) { tabs.map { it.label } }
    var selectedTab by rememberSaveable(season, round) { mutableStateOf(initialTab) }
    val pagerState = key(tabs) {
        rememberPagerState(initialPage = tabs.indexOf(selectedTab).coerceAtLeast(0)) { tabs.size }
    }
    LaunchedEffect(pagerState, tabs) {
        // The first value is the initial page, which already reflects the selected tab.
        snapshotFlow { pagerState.currentPage }.drop(1).collect { page -> tabs.getOrNull(page)?.let { selectedTab = it } }
    }

    val geometry by viewModel.geometry.collectAsStateWithLifecycle()
    val lapLength by viewModel.lapLength.collectAsStateWithLifecycle()
    val race by viewModel.race.collectAsStateWithLifecycle()
    val lastYear by viewModel.lastYear.collectAsStateWithLifecycle()
    val qualifying by viewModel.qualifying.collectAsStateWithLifecycle()
    val sprint by viewModel.sprint.collectAsStateWithLifecycle()
    val sprintQualifying by viewModel.sprintQualifying.collectAsStateWithLifecycle()
    val stories by viewModel.story.collectAsStateWithLifecycle()
    val highlights by viewModel.highlights.collectAsStateWithLifecycle()
    val highlightsSeason by viewModel.highlightsSeason.collectAsStateWithLifecycle()
    val audio = rememberAudioClipPlayer()

    // Each page keeps its own scroll position while the pager disposes pages out of view.
    val raceResultsList = rememberLazyListState()
    val raceUpcomingList = rememberLazyListState()
    val sprintList = rememberLazyListState()
    val qualifyingList = rememberLazyListState()
    val sprintQualifyingList = rememberLazyListState()
    val storyRaceList = rememberLazyListState()
    val storySprintList = rememberLazyListState()
    val highlightsList = rememberLazyListState()

    val storySession = if (ready?.isSprintWeekend == true) storyKind else SessionKind.RACE

    // The story and the highlights load once their page is targeted: on a tap or a fling the
    // target page changes at once, before the pager settles, so loading starts with the motion.
    // Sprint qualifying also comes from OpenF1 and loads on demand, but from the neighbouring tabs
    // already, so its times are usually in place when the page arrives.
    LaunchedEffect(ready, storySession, pagerState, tabs) {
        if (ready == null) return@LaunchedEffect
        val storyPage = tabs.indexOf(RoundTab.STORY)
        val highlightsPage = tabs.indexOf(RoundTab.HIGHLIGHTS)
        val sprintQualifyingPage = tabs.indexOf(RoundTab.SPRINT_QUALIFYING)
        snapshotFlow { pagerState.targetPage to pagerState.settledPage }.collect { (target, settled) ->
            if (target == storyPage || settled == storyPage) viewModel.loadStory(storySession)
            if (target == highlightsPage || settled == highlightsPage) viewModel.loadHighlights()
            if (sprintQualifyingPage >= 0 && (abs(target - sprintQualifyingPage) <= 1 || settled == sprintQualifyingPage)) {
                viewModel.loadSprintQualifying()
            }
        }
    }

    val bottom = contentPadding.calculateBottomPadding()
    val winner = race.valueOrNull()?.rows?.firstOrNull { it.position == 1 }?.driver
    val pole = qualifying.valueOrNull()?.firstOrNull()?.rows?.let { rows ->
        rows.firstOrNull { it.pole } ?: rows.firstOrNull { it.position == 1 && it.best != null }
    }?.driver
    val subject = remember(winner, pole) {
        when {
            winner != null -> HeroSubject(winner.canonical(), "won the race")
            pole != null -> HeroSubject(pole.canonical(), "on pole")
            else -> null
        }
    }
    val facts = heroFacts(ready, race, lastYear, lapLength, geometry, pole = if (winner == null) pole else null)

    // The fades run on plain keys: the round's header holds the feed's race, whose missing
    // session times (older seasons) make it unfit as a key of the animation's map.
    val headerKind = when (header) {
        is LoadState.Failed -> 1
        LoadState.Empty -> 2
        else -> 0
    }
    StateFade(
        targetState = headerKind,
        modifier = modifier
            .fillMaxSize()
            .background(BoxTheme.colors.ground),
    ) { kind ->
        when (kind) {
            1 -> PageMessage(contentPadding) {
                NoticeCard(
                    message = (header as? LoadState.Failed)?.message ?: "Could not load this round.",
                    actionLabel = "Try again",
                    onAction = viewModel::reload,
                )
            }
            2 -> PageMessage(contentPadding) {
                NoticeCard(message = "Round $round of the $season season is not on the calendar.")
            }
            else -> CollapsingHeaderLayout(
                header = {
                    // A drag on the hero moves the page like a drag on the list: the scrollable keeps
                    // none of it, so the collapsing layout around it takes the whole drag and fling.
                    StateFade(
                        targetState = ready != null,
                        modifier = Modifier.scrollable(rememberScrollableState { 0f }, Orientation.Vertical),
                    ) { loaded ->
                        val info = ready
                        if (!loaded || info == null) {
                            RoundHeroSkeleton()
                        } else {
                            RoundHero(
                                info = info,
                                subject = subject,
                                facts = facts,
                                onOpenCircuit = { onOpenCircuit(season, round) },
                            )
                        }
                    }
                },
                pinned = { UnderlineTabs(tabs = tabLabels, pagerState = pagerState) },
                body = {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondBoundsPageCount = 1,
                        key = { page -> tabs[page].name },
                    ) { page ->
                        when (tabs[page]) {
                            RoundTab.RACE -> RacePage(
                                info = ready,
                                race = race,
                                lastYear = lastYear,
                                resultsList = raceResultsList,
                                upcomingList = raceUpcomingList,
                                bottom = bottom,
                                onRetry = viewModel::reload,
                            )
                            RoundTab.SPRINT -> SprintPage(
                                info = ready,
                                state = sprint,
                                listState = sprintList,
                                bottom = bottom,
                                onRetry = viewModel::reload,
                            )
                            RoundTab.QUALIFYING -> QualifyingPage(
                                info = ready,
                                state = qualifying,
                                listState = qualifyingList,
                                bottom = bottom,
                                onRetry = viewModel::reload,
                            )
                            RoundTab.SPRINT_QUALIFYING -> QualifyingPage(
                                info = ready,
                                state = sprintQualifying,
                                listState = sprintQualifyingList,
                                bottom = bottom,
                                onRetry = { viewModel.loadSprintQualifying(force = true) },
                                session = SessionKind.SPRINT_QUALIFYING,
                            )
                            RoundTab.STORY -> StoryPage(
                                info = ready,
                                kind = storySession,
                                onSelectKind = { storyKind = it },
                                state = stories[storySession],
                                onRetry = { viewModel.loadStory(storySession, force = true) },
                                audio = audio,
                                raceListState = storyRaceList,
                                sprintListState = storySprintList,
                                bottom = bottom,
                            )
                            RoundTab.HIGHLIGHTS -> HighlightsPage(
                                info = ready,
                                state = highlights,
                                season = highlightsSeason,
                                listState = highlightsList,
                                bottom = bottom,
                                onRetry = { viewModel.loadHighlights(force = true) },
                                onOpenVideo = onOpenVideo,
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = contentPadding.calculateTopPadding()),
            )
        }
    }
}

// Hero.

/** The driver the hero features, and why: the race winner, or the pole sitter before the race. */
private class HeroSubject(val driver: DriverVisual, val reason: String)

/** Value of one hero fact. */
private sealed interface FactValue {
    /** A figure with an optional unit, such as "5.281" and "km". */
    data class Figure(val value: String, val unit: String? = null) : FactValue

    /** A driver shown by code. */
    data class Driver(val driver: DriverVisual) : FactValue
}

/** One figure in the hero; [value] is null while it loads. */
private data class HeroFact(val label: String, val value: FactValue?)

/**
 * Three facts for the hero: laps, lap length, and the winner once the race has a result, the pole
 * sitter ([pole]) once qualifying has one, or the number of corners before. A fact that is still
 * loading keeps its slot with a placeholder.
 */
private fun heroFacts(
    info: RoundHeader?,
    race: LoadState<RaceClassification>,
    lastYear: LoadState<RaceClassification>,
    lapLength: LoadState<String>,
    geometry: LoadState<CircuitGeometry>,
    pole: DriverVisual?,
): List<HeroFact> {
    if (info == null) return emptyList()
    val classification = race.valueOrNull()
    return buildList {
        val laps = classification?.laps ?: lastYear.valueOrNull()?.laps
        val lapsPending = race is LoadState.Loading || (race !is LoadState.Ready && lastYear is LoadState.Loading)
        when {
            laps != null -> add(HeroFact("Laps", FactValue.Figure(laps.toString())))
            lapsPending -> add(HeroFact("Laps", null))
        }
        when (lapLength) {
            is LoadState.Ready -> add(HeroFact("Lap length", FactValue.Figure(lapLength.value, "km")))
            LoadState.Loading -> add(HeroFact("Lap length", null))
            else -> Unit
        }
        val winner = classification?.rows?.firstOrNull { it.position == 1 }?.driver
        val corners = (geometry as? LoadState.Ready)?.value?.corners?.map { it.number }?.distinct()?.size?.takeIf { it > 0 }
        when {
            winner != null -> add(HeroFact("Winner", FactValue.Driver(winner)))
            race is LoadState.Loading && info.race.isFinished(Instant.now()) -> add(HeroFact("Winner", null))
            pole != null -> add(HeroFact("Pole", FactValue.Driver(pole)))
        }
        // The corners, then the race day, fill the row up to its three columns.
        if (size < 3) {
            when {
                corners != null -> add(HeroFact("Corners", FactValue.Figure(corners.toString())))
                geometry is LoadState.Loading -> add(HeroFact("Corners", null))
            }
        }
        if (size < 3) {
            info.raceStart?.let { add(HeroFact("Race day", FactValue.Figure(formatDayMonth(it).uppercase(Locale.ROOT)))) }
        }
    }
}

/** Height of the hero's kicker row. */
private val KickerHeight = 24.dp

/** Height of the two-line race title over the hero. */
private val HeroTitleHeight = 72.dp

/** Height of the circuit link, a full touch target. */
private val CircuitLinkHeight = 48.dp

/** Height of the row of facts. */
private val FactsHeight = 52.dp

/**
 * Space under the facts, above the pinned tabs: less than the hero family's block gap, since the
 * tabs bring their own height, so the round's hero stays as compact as Home's.
 */
private val HeroBottomGap = 12.dp

/** Height of the flag image behind a hero with nobody to feature. */
private val HeroFlagHeight = 252.dp

/**
 * The round's hero, full bleed under the header: the winner (or the pole sitter) on the team colour
 * once there is a result, otherwise the host's flag with the circuit drawn over it. Over the lower
 * part: the flag, round and dates, the race title, the circuit (which opens the circuit page) and
 * three facts.
 */
@Composable
private fun RoundHero(
    info: RoundHeader,
    subject: HeroSubject?,
    facts: List<HeroFact>,
    onOpenCircuit: () -> Unit,
) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    PhotoHero(
        subject = subject?.driver,
        description = subject?.let { "${it.driver.fullName} ${it.reason}" } ?: "${info.raceName}, ${countryDisplayName(info.country)}",
        backdrop = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(HeroFlagHeight),
            ) { RaceImage(country = info.country, raceName = info.raceName) }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(KickerHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FlagImage(country = info.country, width = 27.dp, height = 18.dp)
            Text(
                text = heroEyebrow(info),
                style = type.label.copy(fontFeatureSettings = "tnum"),
                color = colors.textSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (info.isSprintWeekend) Tag("Sprint weekend")
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(HeroTitleHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            AutoShrinkText(
                text = displayRaceTitle(info.raceName),
                style = heroTitleStyle(),
                color = colors.text,
                minFontSize = 20.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(CircuitLinkHeight)
                .then(
                    if (info.circuitName.isNotBlank()) {
                        Modifier.rowClickable(onClickLabel = "Open circuit", role = Role.Button, onClick = onOpenCircuit)
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (info.circuitName.isNotBlank()) {
                Text(
                    text = info.circuitName,
                    style = type.buttonSecondary,
                    color = colors.textSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(BoxIcons.ChevronRight, contentDescription = null, tint = colors.text2, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(FactsHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            facts.take(3).forEach { fact ->
                key(fact.label) { HeroFactView(fact = fact, modifier = Modifier.weight(1f)) }
            }
            repeat(3 - facts.size.coerceAtMost(3)) { Spacer(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(HeroBottomGap))
    }
}

/** "Round 23 · 4–6 Dec": the round number and the dates of the weekend. */
private fun heroEyebrow(info: RoundHeader): String {
    val start = info.sessions.firstOrNull()?.start
    val end = info.raceStart ?: info.sessions.lastOrNull()?.start
    val dates = when {
        start != null && end != null -> formatDateRange(start, end)
        end != null -> formatDayMonth(end)
        else -> null
    }
    return listOfNotNull("Round ${info.round}", dates).joinToString(" · ")
}

/** One fact over the hero: a display figure over its label, as the champion's figures on Home. */
@Composable
private fun HeroFactView(fact: HeroFact, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val figure = type.displayMedium.copy(fontSize = 24.sp, lineHeight = 30.sp)
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Crossfade(targetState = fact.value, animationSpec = BoxMotion.fade(), label = "heroFact") { value ->
                when (value) {
                    null -> Box(Modifier.height(30.dp), contentAlignment = Alignment.CenterStart) { SkeletonBar(56.dp, 22.dp) }
                    is FactValue.Figure -> ScaleDownToFit {
                        Text(
                            text = buildAnnotatedString {
                                append(value.value)
                                if (value.unit != null) {
                                    withStyle(SpanStyle(fontSize = 13.sp, color = colors.text2)) {
                                        append(" ")
                                        append(value.unit)
                                    }
                                }
                            },
                            style = figure,
                            color = colors.text,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    is FactValue.Driver -> Text(
                        text = value.driver.code.uppercase(Locale.ROOT),
                        style = figure,
                        color = colors.text,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.semantics { contentDescription = value.driver.fullName },
                    )
                }
            }
        }
        Text(text = fact.label, style = type.label, color = colors.text2, maxLines = 1)
    }
}

/** Placeholder of the hero with the measurements of [RoundHero]. */
@Composable
private fun RoundHeroSkeleton() {
    Box(Modifier.fillMaxWidth()) {
        SkeletonBlock(
            Modifier
                .fillMaxWidth()
                .height(HeroTextTop - 24.dp),
            shape = SquareShape,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = HeroTextTop, start = Gutter, end = Gutter),
        ) {
            Row(
                modifier = Modifier.height(KickerHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonBar(27.dp, 18.dp)
                SkeletonBar(130.dp, 12.dp)
            }
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier.height(HeroTitleHeight),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) {
                SkeletonBar(230.dp, 28.dp)
                SkeletonBar(200.dp, 28.dp)
            }
            Box(Modifier.height(CircuitLinkHeight), contentAlignment = Alignment.CenterStart) { SkeletonBar(190.dp, 14.dp) }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FactsHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBar(56.dp, 22.dp)
                        SkeletonBar(44.dp, 11.dp)
                    }
                }
            }
            Spacer(Modifier.height(HeroBottomGap))
        }
    }
}

// Race tab.

/** Which layout the race page shows. */
private enum class RaceView { Pending, Loading, Results, Upcoming, Failed }

@Composable
private fun RacePage(
    info: RoundHeader?,
    race: LoadState<RaceClassification>,
    lastYear: LoadState<RaceClassification>,
    resultsList: LazyListState,
    upcomingList: LazyListState,
    bottom: Dp,
    onRetry: () -> Unit,
) {
    // A race that has not finished shows its schedule at once; only a finished race waits for results.
    val expectResults = remember(info) { info?.race?.isFinished(Instant.now()) == true }
    val view = when {
        race is LoadState.Ready -> RaceView.Results
        race is LoadState.Failed -> RaceView.Failed
        race is LoadState.Empty -> RaceView.Upcoming
        info == null -> RaceView.Pending
        expectResults -> RaceView.Loading
        else -> RaceView.Upcoming
    }
    StateFade(targetState = view, modifier = Modifier.fillMaxSize()) { target ->
        when (target) {
            RaceView.Pending -> PageList(rememberLazyListState(), bottom) {
                cardSectionSkeleton("pending-header", first = true)
                item(key = "pending-rows") { RowsCardSkeleton(rows = 6) }
            }
            RaceView.Loading -> PageList(rememberLazyListState(), bottom) { resultsSkeleton() }
            RaceView.Failed -> PageList(rememberLazyListState(), bottom) {
                item(key = "race-error") {
                    NoticeCard(
                        message = (race as? LoadState.Failed)?.message ?: "Could not load the results.",
                        actionLabel = "Try again",
                        onAction = onRetry,
                    )
                }
            }
            RaceView.Results -> PageList(resultsList, bottom) {
                race.valueOrNull()?.let { classificationItems(it, session = "Race") }
            }
            RaceView.Upcoming -> PageList(upcomingList, bottom) { upcomingItems(info, lastYear) }
        }
    }
}

private fun LazyListScope.resultsSkeleton() {
    item(key = "podium-skeleton") { TopThreeCardSkeleton(Modifier.padding(horizontal = Gutter)) }
    item(key = "fastest-skeleton") { RowsCardSkeleton(rows = 1, modifier = Modifier.padding(top = 12.dp)) }
    cardSectionSkeleton("classification-skeleton-header")
    item(key = "classification-skeleton") { RowsCardSkeleton(rows = 7) }
}

/**
 * A race or sprint result: the podium as a top-three card, the fastest lap, the rest of the
 * classified field as rows inside one card, then the drivers not classified.
 */
private fun LazyListScope.classificationItems(classification: RaceClassification, session: String) {
    val podium = classification.podium
    val podiumShown = podium.size == 3
    if (podiumShown) {
        item(key = "podium", contentType = "podium") {
            TopThreeCard(
                entries = podium.map { it.toTopThree() },
                title = session,
                note = classification.laps?.let { "$it laps" },
                modifier = Modifier.padding(horizontal = Gutter),
            )
        }
    }
    val fastest = classification.rows.firstOrNull { it.fastestLap != null }
    if (fastest != null) {
        item(key = "fastest-lap") {
            FastestLapCard(row = fastest, modifier = Modifier.padding(top = if (podiumShown) 12.dp else 0.dp))
        }
    }
    val classified = classification.rows.filter {
        it.status == ResultStatus.Classified && (!podiumShown || (it.position ?: 0) !in 1..3)
    }
    val unclassified = classification.rows.filter { it.status != ResultStatus.Classified }
    val nothingAbove = !podiumShown && fastest == null
    if (classified.isNotEmpty()) {
        cardSection("classification-header", "Classification", action = "Gap to winner", first = nothingAbove)
        cardRows(items = classified, key = { "result-${it.position}-${it.driver.code}" }) { row -> ResultRow(row) }
    }
    if (unclassified.isNotEmpty()) {
        cardSection("unclassified-header", "Not classified", first = nothingAbove && classified.isEmpty())
        cardRows(items = unclassified, key = { "unclassified-${it.position}-${it.driver.code}" }) { row -> ResultRow(row) }
    }
}

/** Schedule of a round that has not been raced, followed by last year's result at the circuit. */
private fun LazyListScope.upcomingItems(info: RoundHeader?, lastYear: LoadState<RaceClassification>) {
    cardSection("schedule-header", "Weekend schedule", action = "Your local time", first = true)
    val sessions = info?.sessions.orEmpty()
    if (sessions.isEmpty()) {
        item(key = "schedule-empty") {
            NoticeCard(message = "Session times are not published yet. They show up here in your local time.")
        }
    } else {
        // The race and the sprint lead, so their times are the first thing on the page.
        item(key = "key-sessions") { KeySessionTiles(sessions = sessions, now = Instant.now()) }
        val others = otherSessionsLatestFirst(sessions)
        if (others.isNotEmpty()) {
            cardSection("other-sessions-header", "Other sessions")
            item(key = "schedule") { ScheduleCard(sessions = others, all = sessions) }
        }
    }
    if (lastYear !is LoadState.Empty) {
        val previous = info?.season?.toIntOrNull()?.minus(1)?.toString()
        cardSection("last-year-header", "Last year", action = lastYear.valueOrNull()?.season ?: previous)
        item(key = "last-year") {
            StateFade(targetState = lastYear, contentKey = { it.kindKey() }) { state ->
                when (state) {
                    is LoadState.Ready -> ClassificationBlock(state.value, country = info?.country, limit = 10)
                    is LoadState.Failed -> NoticeCard(message = state.message)
                    else -> ClassificationBlockSkeleton(rows = 7)
                }
            }
        }
    }
}

/** The podium and the next classified drivers as one block, for last year's result. */
@Composable
private fun ClassificationBlock(classification: RaceClassification, country: String?, limit: Int) {
    val podium = classification.podium
    val podiumShown = podium.size == 3
    val rows = classification.rows
        .filter { it.status == ResultStatus.Classified && (!podiumShown || (it.position ?: 0) !in 1..3) }
        .take((limit - if (podiumShown) 3 else 0).coerceAtLeast(0))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (podiumShown) {
            TopThreeCard(
                entries = podium.map { it.toTopThree() },
                title = classification.raceName,
                note = classification.season,
                leading = { FlagImage(country = country, width = 24.dp, height = 16.dp) },
                modifier = Modifier.padding(horizontal = Gutter),
            )
        }
        if (rows.isNotEmpty()) {
            RowsCard { rows.forEach { row -> ResultRow(row) } }
        }
    }
}

@Composable
private fun ClassificationBlockSkeleton(rows: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TopThreeCardSkeleton(Modifier.padding(horizontal = Gutter))
        RowsCardSkeleton(rows = rows)
    }
}

/** The fastest lap of the race as a one-row card, its time in the session-best purple. */
@Composable
private fun FastestLapCard(row: ClassifiedRow, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    val driver = remember(row.driver) { row.driver.canonical() }
    RowsCard(modifier) {
        RankingRow(
            photo = RowPhoto.Driver(driver),
            title = driver.fullName,
            subtitle = rowSubtitle(row.fastestLapNumber?.let { "Fastest lap, lap $it" } ?: "Fastest lap"),
            trailing = {
                Text(
                    text = row.fastestLap.orEmpty(),
                    style = BoxTheme.type.timing.copy(fontSize = 17.sp),
                    color = colors.purple,
                    maxLines = 1,
                    softWrap = false,
                )
            },
        )
    }
}

/** One driver of a race classification. Drivers not classified show their status instead of a gap. */
@Composable
private fun ResultRow(row: ClassifiedRow) {
    val colors = BoxTheme.colors
    val classified = row.status == ResultStatus.Classified
    val driver = remember(row.driver) { row.driver.canonical() }
    RankingRow(
        photo = RowPhoto.Driver(driver),
        title = driver.fullName,
        subtitle = rowSubtitle(driver.teamName, row.statusDetail),
        lead = if (classified) row.positionLabel else "–",
        trailing = {
            TrailingSlot(minWidth = 72.dp) {
                if (classified) GapFigure(row) else StatusFigure(row)
            }
        },
    )
}

/**
 * Status of a driver who was not classified, such as "DNF", over the laps they completed, laid out
 * like [GapFigure] so the right edge of the card keeps one rhythm.
 */
@Composable
private fun StatusFigure(row: ClassifiedRow) {
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Tag(
            text = row.status.abbreviation.orEmpty(),
            modifier = Modifier.clearAndSetSemantics { contentDescription = row.status.description.orEmpty() },
        )
        val laps = row.lapsCompleted
        if (laps != null) {
            Text(
                text = if (laps == 1) "1 lap" else "$laps laps",
                style = BoxTheme.type.caption.copy(fontFeatureSettings = "tnum"),
                color = BoxTheme.colors.text3,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun GapFigure(row: ClassifiedRow) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text = row.gap, style = type.timing.copy(fontSize = 16.sp), color = colors.text, maxLines = 1, softWrap = false)
        val delta = row.delta
        when {
            row.pitLaneStart -> Text(
                text = "From pit lane",
                style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text3,
                maxLines = 1,
            )
            delta != null && delta != 0 && row.grid != null -> PositionChange(
                delta = delta,
                suffix = "from P${row.grid}",
                style = type.caption.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            )
        }
    }
}

// Sprint tab.

/**
 * Sprint classification of a sprint weekend, laid out as the race result. Before the sprint has
 * run the page says when it starts.
 */
@Composable
private fun SprintPage(
    info: RoundHeader?,
    state: LoadState<RaceClassification>,
    listState: LazyListState,
    bottom: Dp,
    onRetry: () -> Unit,
) {
    StateFade(targetState = state, contentKey = { it.kindKey() }, modifier = Modifier.fillMaxSize()) { target ->
        when (target) {
            LoadState.Loading -> PageList(rememberLazyListState(), bottom) { resultsSkeleton() }
            is LoadState.Failed -> PageList(rememberLazyListState(), bottom) {
                item(key = "sprint-error") { NoticeCard(message = target.message, actionLabel = "Try again", onAction = onRetry) }
            }
            LoadState.Empty -> PageList(rememberLazyListState(), bottom) {
                item(key = "sprint-empty") { NoResultsYet(info = info, session = SessionKind.SPRINT) }
            }
            is LoadState.Ready -> PageList(listState, bottom) { classificationItems(target.value, session = "Sprint") }
        }
    }
}

/**
 * A quiet card for a results tab whose [session] has not run, or has run without published results.
 * It names the session and, while the session is ahead, its start in the device time zone.
 */
@Composable
private fun NoResultsYet(info: RoundHeader?, session: SessionKind) {
    // Sentence-initial and in-sentence names of the session, such as "The sprint" and "sprint".
    val (subject, name) = when (session) {
        SessionKind.SPRINT -> "The sprint" to "sprint"
        SessionKind.SPRINT_QUALIFYING -> "Sprint qualifying" to "sprint qualifying"
        else -> "Qualifying" to "qualifying"
    }
    val scheduled = info?.sessions?.firstOrNull { it.kind == session }
    val now = Instant.now()
    NoticeCard(
        message = when {
            scheduled == null -> "${name.replaceFirstChar { it.titlecase(Locale.ROOT) }} results appear here after the session."
            scheduled.isFinished(now) -> "The $name results are not published yet."
            else -> "$subject runs on ${formatDayTime(scheduled.start)}. Results appear here afterwards."
        },
    )
}

// Qualifying and sprint qualifying tabs.

/** Knockout classification of qualifying, or of sprint qualifying when [session] says so. */
@Composable
private fun QualifyingPage(
    info: RoundHeader?,
    state: LoadState<List<QualifyingGroup>>,
    listState: LazyListState,
    bottom: Dp,
    onRetry: () -> Unit,
    session: SessionKind = SessionKind.QUALIFYING,
) {
    StateFade(targetState = state, contentKey = { it.kindKey() }, modifier = Modifier.fillMaxSize()) { target ->
        when (target) {
            LoadState.Loading -> PageList(rememberLazyListState(), bottom) {
                cardSectionSkeleton("quali-skeleton-header", first = true, width = 40.dp)
                item(key = "quali-top-skeleton") { TopThreeCardSkeleton(Modifier.padding(horizontal = Gutter), title = false) }
                item(key = "quali-skeleton") { RowsCardSkeleton(rows = 7, tall = true, modifier = Modifier.padding(top = 12.dp)) }
            }
            is LoadState.Failed -> PageList(rememberLazyListState(), bottom) {
                item(key = "quali-error") { NoticeCard(message = target.message, actionLabel = "Try again", onAction = onRetry) }
            }
            LoadState.Empty -> PageList(rememberLazyListState(), bottom) {
                item(key = "quali-empty") { NoResultsYet(info = info, session = session) }
            }
            is LoadState.Ready -> PageList(listState, bottom) {
                target.value.forEachIndexed { index, group ->
                    cardSection(
                        key = "quali-header-${group.title}",
                        title = group.title,
                        action = group.gapLabel,
                        first = index == 0,
                    )
                    var rows = group.rows
                    val top = rows.take(3)
                    // The front three of the final part are the qualifying podium.
                    if (index == 0 && top.size == 3 && top.all { it.best != null }) {
                        item(key = "quali-top-${group.title}") {
                            TopThreeCard(
                                entries = top.mapIndexed { place, row ->
                                    val known = row.driver.canonical()
                                    TopThreeEntry(
                                        driver = known,
                                        position = row.position ?: (place + 1),
                                        name = known.shortName(),
                                        figure = if (place == 0) row.best else row.gap ?: row.best,
                                    )
                                },
                                modifier = Modifier.padding(horizontal = Gutter),
                            )
                        }
                        rows = rows.drop(3)
                        if (rows.isNotEmpty()) item(key = "quali-top-gap-${group.title}") { Spacer(Modifier.height(12.dp)) }
                    }
                    cardRows(
                        items = rows,
                        key = { "quali-${group.title}-${it.position}-${it.driver.code}" },
                    ) { row -> QualifyingResultRow(row) }
                }
            }
        }
    }
}

/** One qualifying row: the time of the furthest part reached, its gap, and the earlier parts. */
@Composable
private fun QualifyingResultRow(row: QualifyingRow) {
    val colors = BoxTheme.colors
    val type = BoxTheme.type
    val parts = row.earlierParts
    val driver = remember(row.driver) { row.driver.canonical() }
    RankingRow(
        photo = RowPhoto.Driver(driver),
        title = driver.fullName,
        subtitle = rowSubtitle(driver.teamName),
        lead = row.position?.toString() ?: "–",
        size = if (parts != null) RowSize.Tall else RowSize.Regular,
        below = if (parts != null) {
            { Text(text = parts, style = type.timingSmall.copy(fontSize = 11.sp, lineHeight = 14.sp), color = colors.text3, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
        trailing = {
            TrailingSlot(minWidth = 72.dp) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = row.best ?: "No time",
                        style = type.timing.copy(fontSize = 16.sp),
                        color = when {
                            row.pole -> colors.purple
                            row.best == null -> colors.text3
                            else -> colors.text
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                    val caption = if (row.pole) "Pole" else row.gap
                    if (caption != null) {
                        Text(
                            text = caption,
                            style = type.caption.copy(fontFeatureSettings = "tnum"),
                            color = if (row.pole) colors.purpleTonalText else colors.text3,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
    )
}

// Highlights tab.

@Composable
private fun HighlightsPage(
    info: RoundHeader?,
    state: LoadState<List<HighlightVideo>>,
    season: String?,
    listState: LazyListState,
    bottom: Dp,
    onRetry: () -> Unit,
    onOpenVideo: (String) -> Unit,
) {
    StateFade(targetState = state, contentKey = { it.kindKey() }, modifier = Modifier.fillMaxSize()) { target ->
        when (target) {
            LoadState.Loading -> PageList(rememberLazyListState(), bottom) {
                item(key = "featured-skeleton") { FeaturedVideoSkeleton() }
                cardSectionSkeleton("more-skeleton-header")
                item(key = "more-skeleton") {
                    Column(verticalArrangement = Arrangement.spacedBy(VideoGap)) {
                        repeat(3) { CardSkeleton(VideoRowHeight, Modifier.padding(horizontal = Gutter)) }
                    }
                }
            }
            is LoadState.Failed -> PageList(rememberLazyListState(), bottom) {
                item(key = "highlights-error") { NoticeCard(message = target.message, actionLabel = "Try again", onAction = onRetry) }
            }
            LoadState.Empty -> PageList(rememberLazyListState(), bottom) {
                item(key = "highlights-empty") {
                    NoticeCard(message = "Videos from ${info?.raceName ?: "this race"} appear here once they are published.")
                }
            }
            is LoadState.Ready -> PageList(listState, bottom) {
                val videos = target.value
                val raceYear = info?.raceStart?.let { Year.from(it.atZone(ZoneOffset.UTC)).toString() }
                if (season != null && season != raceYear) {
                    cardSection("highlights-note", "Last year's highlights", action = season, first = true)
                }
                val featured = videos.first()
                item(key = "featured-${featured.id}") {
                    FeaturedVideoCard(video = featured, onClick = { onOpenVideo(featured.id) })
                }
                val rest = videos.drop(1).withIndex().toList()
                if (rest.isNotEmpty()) {
                    cardSection(
                        key = "more-header",
                        title = "More videos",
                        action = if (rest.size == 1) "1 video" else "${rest.size} videos",
                    )
                    rest.forEach { entry ->
                        item(key = "video-${entry.index}-${entry.value.id}") {
                            VideoRowCard(
                                video = entry.value,
                                onClick = { onOpenVideo(entry.value.id) },
                                modifier = Modifier.padding(top = if (entry.index == 0) 0.dp else VideoGap),
                            )
                        }
                    }
                }
            }
        }
    }
}

// Gson leaves declared non-null fields null when the feed omits them; these read them safely.

@Suppress("USELESS_CAST")
private fun HighlightVideo.safeTitle(): String = (title as String?).orEmpty()

@Suppress("USELESS_CAST")
private fun HighlightVideo.thumbnailUrl(): String = (thumbnail as String?) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"

@Suppress("USELESS_CAST")
private fun HighlightVideo.sessionLabel(): String? = (sessionType as String?)?.trim()?.takeIf { it.isNotEmpty() }

@Suppress("USELESS_CAST")
private fun HighlightVideo.publishedLabel(): String? = (publishedAt as String?)?.let(::parseOpenF1Instant)?.let { formatDayMonth(it) }

/** Gap between the video cards. */
private val VideoGap = 10.dp

/** Height of a [VideoRowCard]. */
private val VideoRowHeight = 96.dp

/** A highlight as a news tile: the thumbnail with the session as a video badge, the title and the date. */
private fun HighlightVideo.toTile(onClick: () -> Unit): NewsTile = NewsTile(
    key = id,
    image = thumbnailUrl(),
    title = safeTitle(),
    source = publishedLabel(),
    details = emptyList(),
    clickLabel = "Play ${safeTitle()}",
    onClick = onClick,
    badge = sessionLabel() ?: "Video",
    badgeIcon = BoxIcons.Play,
)

/** The newest highlight as the shared story card: the thumbnail at 16:9 over the title and the date. */
@Composable
private fun FeaturedVideoCard(video: HighlightVideo, onClick: () -> Unit) {
    val tile = remember(video) { video.toTile(onClick) }
    StoryCard(tile = tile, lead = false)
}

/** A further highlight as the shared wide tile, led by its thumbnail on the left. */
@Composable
private fun VideoRowCard(video: HighlightVideo, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tile = remember(video) { video.toTile(onClick) }
    WideTileCard(
        tile = tile,
        modifier = modifier
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .height(VideoRowHeight),
    )
}

/** Placeholder of [FeaturedVideoCard]. */
@Composable
private fun FeaturedVideoSkeleton() {
    StoryCardSkeleton(lead = false)
}

@Preview(widthDp = 390, heightDp = 600, backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun ScheduleCardPreview() {
    BoxTheme {
        val start = Instant.parse("2026-12-04T09:30:00Z")
        ScheduleCard(
            sessions = listOf(
                WeekendSession(SessionKind.FP1, start, start.plus(SessionKind.FP1.duration)),
                WeekendSession(SessionKind.QUALIFYING, start.plusSeconds(86_400), start.plusSeconds(90_000)),
                WeekendSession(SessionKind.RACE, start.plusSeconds(172_800), start.plusSeconds(180_000)),
            ),
        )
    }
}
