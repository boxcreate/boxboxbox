package com.f1tracker.ui.redesign.live

import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.data.live.ConnectionStatus
import com.f1tracker.data.live.LiveTimingSource
import com.f1tracker.data.live.TimingColor
import com.f1tracker.data.live.TrackStatus
import com.f1tracker.data.models.RaceWeekendState
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxShapes
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.CollapsingHeaderLayout
import com.f1tracker.ui.design.components.RaceControlKind
import com.f1tracker.ui.design.components.SegmentStatus
import com.f1tracker.ui.design.components.UnderlineTabs
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.components.TyreCompound
import com.f1tracker.ui.redesign.common.AudioClipPlayer
import com.f1tracker.ui.redesign.common.rememberAudioClipPlayer
import com.f1tracker.ui.viewmodels.RaceViewModel
import kotlinx.coroutines.launch

private val LiveTabs = listOf("Timing", "Map", "Messages", "Tyres", "Analysis", "Stream", "Championship")
private const val TabTiming = 0
private const val TabMap = 1
private const val TabMessages = 2
private const val TabTyres = 3
private const val TabAnalysis = 4
private const val TabStream = 5
private const val TabChampionship = 6

/** Gap between a docked bar and the top of the floating navigation bar. */
private val DockLift = 4.dp

/** Space above the race bar card. */
private val HeaderTop = 8.dp

/** Space between the race bar card and the pinned tabs. */
private val TabsPadding = 8.dp

/** Height of the pinned tabs control. */
private val TabsHeight = 44.dp

/** What the Live screen shows as a whole. */
private enum class LiveMode { Live, Loading, Idle }

/** Live tab: timing, tyres, messages and stream for the current session. */
@Composable
fun LiveScreen(
    contentPadding: PaddingValues,
    onOpenRound: (season: String, round: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LiveViewModel = hiltViewModel(),
    raceViewModel: RaceViewModel = hiltViewModel(),
) {
    val audio = rememberAudioClipPlayer()
    LiveLifecycleEffect(viewModel = viewModel, audio = audio)

    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val clock = viewModel.clockRemainingMs.collectAsStateWithLifecycle()
    val detail by viewModel.driverDetail.collectAsStateWithLifecycle()
    val weekend by raceViewModel.raceWeekendState.collectAsStateWithLifecycle()
    val weekendLive = (weekend as? RaceWeekendState.Active)?.currentEvent?.isLive == true

    val onDriverClick: (String) -> Unit = remember(viewModel) { { number -> viewModel.selectDriver(number) } }
    val mode = when {
        ui.phase == LivePhase.Live -> LiveMode.Live
        ui.phase == LivePhase.Connecting && weekendLive -> LiveMode.Loading
        else -> LiveMode.Idle
    }

    Crossfade(
        targetState = mode,
        animationSpec = BoxMotion.fade(),
        label = "liveMode",
        modifier = modifier.fillMaxSize(),
    ) { target ->
        when (target) {
            LiveMode.Live -> LiveContent(
                ui = ui,
                clock = clock,
                audio = audio,
                raceViewModel = raceViewModel,
                onDriverClick = onDriverClick,
                onRetry = viewModel::retry,
                contentPadding = contentPadding,
            )
            LiveMode.Loading -> LoadingContent(contentPadding)
            LiveMode.Idle -> IdleContent(
                ui = ui,
                weekend = weekend,
                raceViewModel = raceViewModel,
                onOpenRound = onOpenRound,
                onDriverClick = onDriverClick,
                onRetry = viewModel::retry,
                contentPadding = contentPadding,
            )
        }
    }

    detail?.let { driver ->
        DriverSheet(detail = driver, audio = audio, onDismiss = { viewModel.selectDriver(null) })
    }
}

/**
 * Connects while the screen is started and stops audio when it stops. Leaving the destination
 * disposes the effect, which also counts as hidden.
 */
@Composable
private fun LiveLifecycleEffect(viewModel: LiveViewModel, audio: AudioClipPlayer) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel, audio) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onVisible()
                Lifecycle.Event.ON_STOP -> {
                    viewModel.onHidden()
                    audio.stop()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onHidden()
        }
    }
}

/**
 * Running session: the session card scrolls away above pinned tabs, and the four pages sit in a
 * pager of fixed height, so changing tabs never resizes the screen. Each page keeps its own scroll
 * position. The race control ticker docks above the navigation bar on the Timing page, and the
 * commentary player on the Messages page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiveContent(
    ui: LiveUiState,
    clock: State<Long?>,
    audio: AudioClipPlayer,
    raceViewModel: RaceViewModel,
    onDriverClick: (String) -> Unit,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
) {
    val pagerState = rememberPagerState(initialPage = TabTiming) { LiveTabs.size }
    var showGapToLeader by rememberSaveable { mutableStateOf(false) }
    val timingList = rememberLazyListState()
    val tyresList = rememberLazyListState()
    val championshipList = rememberLazyListState()
    val analysisList = rememberLazyListState()
    val mapList = rememberLazyListState()
    val messagesList = rememberLazyListState()
    val streamList = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val layoutDirection = LocalLayoutDirection.current
    val start = contentPadding.calculateStartPadding(layoutDirection)
    val end = contentPadding.calculateEndPadding(layoutDirection)
    val bottom = contentPadding.calculateBottomPadding()
    val dockBottom = (bottom - DockLift).coerceAtLeast(12.dp)

    val latest = ui.messages.raceControl.firstOrNull()
    // Messages already present when the screen opens are not announced; each later one is shown
    // over the tower for a few seconds.
    var seenKey by rememberSaveable { mutableStateOf<String?>(null) }
    var alert by remember { mutableStateOf<RaceControlItem?>(null) }
    val alertProgress = remember { Animatable(1f) }
    val alertRequests = remember { MutableSharedFlow<RaceControlItem>(extraBufferCapacity = 8) }
    LaunchedEffect(latest?.key) {
        val item = latest ?: return@LaunchedEffect
        val previous = seenKey
        seenKey = item.key
        if (previous == null || previous == item.key || !item.raisesAlert()) return@LaunchedEffect
        alertRequests.emit(item)
    }
    // Alerts run on their own timer: a newer alert replaces the one on screen, and messages that
    // raise no alert leave it to finish.
    LaunchedEffect(alertRequests) {
        alertRequests.collectLatest { item ->
            alert = item
            alertProgress.snapTo(1f)
            alertProgress.animateTo(0f, tween(durationMillis = item.alertMillis().toInt(), easing = LinearEasing))
            alert = null
        }
    }
    val ticker = alert
    val chequered = ui.strip?.let { strip ->
        strip.raceLike && !strip.isRunning && strip.currentLap != null && strip.totalLaps != null && strip.currentLap >= strip.totalLaps
    } == true
    val commentary = ui.messages.commentaryUrl
    fun listPadding(dock: Dp?) = PaddingValues(bottom = if (dock != null) dockBottom + dock + 12.dp else bottom + 12.dp)
    val readClock = remember(clock) { { clock.value } }
    val page by remember(pagerState) { derivedStateOf { pagerState.currentPage } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = start, end = end),
    ) {
        CollapsingHeaderLayout(
            header = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = HeaderTop),
                ) {
                    ui.strip?.let { strip ->
                        RaceBar(
                            strip = strip,
                            connection = ui.connection,
                            source = ui.source,
                            clockMs = readClock,
                            commentaryUrl = commentary,
                            audio = audio,
                            onRetry = onRetry,
                        )
                    }
                }
            },
            pinned = { LiveTabsRow(pagerState) },
            body = {
                HorizontalPager(
                    state = pagerState,
                    key = { it },
                    modifier = Modifier.fillMaxSize(),
                ) { index ->
                    when (index) {
                        TabTiming -> TimingPage(
                            chequered = chequered,
                            tower = ui.tower,
                            showGapToLeader = showGapToLeader,
                            onGapModeChange = { showGapToLeader = it },
                            onDriverClick = onDriverClick,
                            listState = timingList,
                            contentPadding = listPadding(null),
                        )
                        TabMap -> TrackMapPage(
                            listState = mapList,
                            contentPadding = listPadding(null),
                            onDriverClick = onDriverClick,
                        )
                        TabAnalysis -> AnalysisPage(
                            listState = analysisList,
                            contentPadding = listPadding(null),
                            onDriverClick = onDriverClick,
                        )
                        TabChampionship -> ChampionshipPage(
                            listState = championshipList,
                            contentPadding = listPadding(null),
                        )
                        TabTyres -> TyresPage(
                            strategy = ui.strategy,
                            onDriverClick = onDriverClick,
                            listState = tyresList,
                            contentPadding = listPadding(null),
                        )
                        TabMessages -> MessagesPage(
                            messages = ui.messages,
                            audio = audio,
                            listState = messagesList,
                            contentPadding = listPadding(null),
                        )
                        TabStream -> StreamPage(
                            raceViewModel = raceViewModel,
                            listState = streamList,
                            contentPadding = listPadding(null),
                            commentaryUrl = commentary,
                            audio = audio,
                            meetingName = ui.strip?.meetingFullName,
                            country = ui.strip?.country,
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding()),
        )
        AnimatedVisibility(
            visible = page == TabTiming && ticker != null,
            enter = fadeIn(BoxMotion.fade()) + slideInVertically(BoxMotion.resize()) { it / 2 },
            exit = fadeOut(BoxMotion.fade()) + slideOutVertically(BoxMotion.resize()) { it / 2 },
            label = "ticker",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = Gutter, end = Gutter, bottom = dockBottom),
        ) {
            ticker?.let { item ->
                RaceControlAlert(
                    item = item,
                    progress = { alertProgress.value },
                    onOpen = {
                        alert = null
                        scope.launch { pagerState.animateScrollToPage(TabMessages, animationSpec = BoxMotion.indicator()) }
                    },
                )
            }
        }
    }
}

/** Segmented tabs bound to the pager, on the ground colour so content never shows behind them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiveTabsRow(pagerState: PagerState) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(BoxTheme.colors.ground),
    ) {
        UnderlineTabs(
            tabs = LiveTabs,
            pagerState = pagerState,
            contentPadding = PaddingValues(horizontal = Gutter),
            modifier = Modifier
                .padding(top = TabsPadding)
                .fillMaxWidth(),
        )
    }
}

/**
 * Placeholder of the running session while the feed connects during a scheduled session. It has
 * the size and shape of the session card, the tabs and the timing tower, so the loaded screen
 * replaces it without moving anything.
 */
@Composable
private fun LoadingContent(contentPadding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding() + HeaderTop)
            .clipToBounds(),
    ) {
        RaceBarSkeleton()
        Box(
            Modifier
                .padding(top = TabsPadding)
                .fillMaxWidth()
                .height(TabsHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .padding(horizontal = Gutter)
                    .fillMaxWidth()
                    .height(18.dp),
                shape = BoxShapes.badge,
            )
        }
        TimingSkeleton(modifier = Modifier.padding(top = 12.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Preview(name = "Live timing", widthDp = 390, heightDp = 844, backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun LiveContentPreview() {
    BoxTheme {
        val ui = remember { previewState() }
        val pagerState = rememberPagerState { LiveTabs.size }
        var showGap by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            ui.strip?.let {
                RaceBar(
                    strip = it,
                    connection = ui.connection,
                    source = ui.source,
                    clockMs = { null },
                    commentaryUrl = null,
                    audio = rememberAudioClipPlayer(),
                    modifier = Modifier.padding(top = HeaderTop),
                )
            }
            LiveTabsRow(pagerState)
            TimingPage(
                tower = ui.tower,
                showGapToLeader = showGap,
                onGapModeChange = { showGap = it },
                onDriverClick = {},
                listState = rememberLazyListState(),
                contentPadding = PaddingValues(bottom = 24.dp),
            )
        }
    }
}

@Preview(name = "Live loading", widthDp = 390, heightDp = 844, backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun LiveLoadingPreview() {
    BoxTheme { LoadingContent(PaddingValues()) }
}

/** Sample data for the preview only. */
private fun previewState(): LiveUiState {
    val pattern = listOf(SegmentStatus.Yellow, SegmentStatus.Green, SegmentStatus.Yellow, SegmentStatus.Purple)
    fun row(position: Int, number: String, code: String, name: String, team: String, color: Long, gap: String?, inPit: Boolean = false) =
        TowerRow(
            racingNumber = number,
            code = code,
            fullName = name,
            lastName = name.substringAfter(' '),
            teamName = team,
            teamColor = androidx.compose.ui.graphics.Color(color),
            headshotUrl = null,
            position = position.toString(),
            positionChange = if (position % 3 == 0) 1 else 0,
            subline = if (inPit) "2 stops" else "1 stop",
            sublineAlert = false,
            segments = List(24) { if (inPit) SegmentStatus.Pit else pattern[(it + position) % 4] },
            segmentGroups = listOf(5, 9, 10),
            primary = if (position == 1) "Leader" else gap,
            gapToLeader = if (position == 1) "Leader" else gap,
            lastLap = "1:27.${100 + position * 37}",
            lastLapColor = if (position == 3) TimingColor.OVERALL_BEST else TimingColor.NORMAL,
            tyre = if (position % 2 == 0) TyreCompound.Hard else TyreCompound.Medium,
            tyreAge = 10 + position,
            inPit = inPit,
            retired = false,
            dimmed = false,
            knockoutLineBelow = false,
        )
    return LiveUiState(
        phase = LivePhase.Live,
        connection = ConnectionStatus.CONNECTED,
        source = LiveTimingSource.OFFICIAL,
        strip = SessionStripUi(
            meetingName = "Abu Dhabi GP",
            sessionName = "Race",
            isRunning = true,
            raceLike = true,
            currentLap = 34,
            totalLaps = 58,
            qualifyingPart = null,
            sessionDurationMs = null,
            trackStatus = TrackStatus.YELLOW,
            trackTemperature = "Track 28.4°",
            airTemperature = "Air 25.1°",
            raining = false,
        ),
        tower = TimingTowerUi(
            mode = TowerMode.Race,
            rows = listOf(
                row(1, "12", "ANT", "Kimi Antonelli", "Mercedes", 0xFF27F4D2, null),
                row(2, "6", "HAD", "Isack Hadjar", "Red Bull Racing", 0xFF3671C6, "+1.204"),
                row(3, "63", "RUS", "George Russell", "Mercedes", 0xFF27F4D2, "+3.677"),
                row(4, "1", "VER", "Max Verstappen", "Red Bull Racing", 0xFF3671C6, "+1.151"),
                row(5, "44", "HAM", "Lewis Hamilton", "Ferrari", 0xFFE8002D, null, inPit = true),
            ),
            hasSegments = true,
            hasTyres = true,
            hasLastLaps = true,
        ),
        messages = MessagesUi(
            raceControl = listOf(
                RaceControlItem(
                    key = "1",
                    lapLabel = "L33",
                    timeLabel = null,
                    kind = RaceControlKind.Message,
                    title = "Car 18 (STR) time deleted",
                    detail = "Track limits at turn 5",
                ),
            ),
        ),
    )
}
