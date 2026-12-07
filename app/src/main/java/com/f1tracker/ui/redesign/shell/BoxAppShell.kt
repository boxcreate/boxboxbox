package com.f1tracker.ui.redesign.shell

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.geometry.Size

import androidx.compose.ui.draw.drawBehind

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Column
import android.app.Activity
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import com.f1tracker.ui.design.BoxMotion
import kotlin.math.sign
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.f1tracker.audio.AudioPlayerManager
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.data.models.RaceWeekendState
import com.f1tracker.ui.components.FullScreenAudioPlayer
import com.f1tracker.ui.components.MiniAudioPlayer
import com.f1tracker.ui.components.PodcastDetailOverlay
import com.f1tracker.ui.design.BoxDimens
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.BoxDestination
import com.f1tracker.ui.design.components.BoxHeader
import com.f1tracker.ui.design.components.BoxNavBar
import com.f1tracker.ui.design.components.EmptyState
import com.f1tracker.ui.redesign.calendar.CalendarScreen
import com.f1tracker.ui.redesign.feed.FeedFilter
import com.f1tracker.ui.redesign.feed.FeedScreen
import com.f1tracker.ui.redesign.live.LiveScreen
import com.f1tracker.ui.redesign.round.CircuitScreen
import com.f1tracker.ui.redesign.round.RoundScreen
import com.f1tracker.ui.redesign.round.RoundTab
import com.f1tracker.ui.redesign.standings.StandingsScreen
import com.f1tracker.ui.redesign.standings.StandingsTab
import com.f1tracker.ui.redesign.today.TodayScreen
import com.f1tracker.ui.screens.ReelsScreen
import com.f1tracker.ui.screens.YouTubePlayerScreen
import com.f1tracker.ui.viewmodels.MultimediaViewModel
import com.f1tracker.ui.viewmodels.RaceViewModel
import com.f1tracker.util.AnalyticsLogger
import com.f1tracker.util.UpdateStatus
import kotlinx.coroutines.delay

/** Space between the docked mini player and the top of the navigation bar area. */
private val MiniPlayerGap = 6.dp

/** Height of the docked mini player. */
private val MiniPlayerHeight = 62.dp

/** Extra space kept below scrolling content when the mini player is visible. */
private val MiniPlayerClearance = MiniPlayerHeight + MiniPlayerGap + 8.dp


/** What the content area shows: a tab root or the top of the detail stack. */
/**
 * Transition between shell screens. Opening a detail page slides it in from the right over the
 * previous screen, and going back reverses that. Switching tabs fades with a short shift in the
 * direction of the selected tab.
 */
private fun shellTransition(from: ShellScreen, to: ShellScreen): ContentTransform {
    val move = tween<IntOffset>(durationMillis = 340, easing = BoxMotion.Emphasized)
    return when {
        to.depth > from.depth -> ContentTransform(
            targetContentEnter = slideInHorizontally(move) { it / 4 } + fadeIn(tween(220)),
            initialContentExit = slideOutHorizontally(move) { -it / 12 } + fadeOut(tween(200)),
            targetContentZIndex = to.depth.toFloat(),
        )
        to.depth < from.depth -> ContentTransform(
            targetContentEnter = slideInHorizontally(move) { -it / 12 } + fadeIn(tween(220, delayMillis = 40)),
            initialContentExit = slideOutHorizontally(move) { it / 4 } + fadeOut(tween(200)),
            targetContentZIndex = -1f,
        )
        else -> {
            val direction = (to.tab.ordinal - from.tab.ordinal).sign
            ContentTransform(
                targetContentEnter = slideInHorizontally(move) { direction * it / 14 } + fadeIn(tween(220, delayMillis = 30)),
                initialContentExit = slideOutHorizontally(move) { -direction * it / 14 } + fadeOut(tween(140)),
            )
        }
    }
}

private data class ShellScreen(val key: String, val tab: BoxDestination, val route: DetailRoute?, val depth: Int)

/**
 * Root of the redesigned app: fixed [BoxHeader], tab content, detail pages pushed over the tabs,
 * the floating [BoxNavBar] and the docked podcast player.
 *
 * Full-screen layers (the YouTube player, the article reader and the full-screen audio player)
 * replace the chrome while open. Tab, detail stack and feed filter survive configuration changes;
 * each screen keeps its saveable state while another one is shown.
 */
@Composable
fun BoxAppShell(
    updateStatus: UpdateStatus?,
    onUpdateClick: () -> Unit,
    intentData: Pair<String, String>?,
    onIntentHandled: () -> Unit,
    raceViewModel: RaceViewModel = hiltViewModel(),
    multimediaViewModel: MultimediaViewModel = hiltViewModel(),
) {
    val colors = BoxTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val updateAvailable = updateStatus is UpdateStatus.UpdateAvailable

    var tab by rememberSaveable { mutableStateOf(BoxDestination.Today) }
    val detailStack = rememberSaveable(saver = DetailStackSaver) { androidx.compose.runtime.mutableStateListOf<DetailRoute>() }
    // The hidden design lab's switcher, opened by a long press on the wordmark.
    var labOpen by remember { mutableStateOf(false) }
    var feedFilter by rememberSaveable { mutableStateOf(FeedFilter.Latest) }
    // Championship page to bring to the front when Standings is opened from a Today card.
    var standingsRequest by rememberSaveable { mutableStateOf<StandingsTab?>(null) }
    var feedRefreshTrigger by rememberSaveable { mutableLongStateOf(0L) }
    var reelsRefreshTrigger by rememberSaveable { mutableLongStateOf(0L) }
    var videoId by rememberSaveable { mutableStateOf<String?>(null) }
    var articleUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var showFullPlayer by rememberSaveable { mutableStateOf(false) }
    var hasRedirectedForSeasonBreak by rememberSaveable { mutableStateOf(false) }
    var immersive by remember { mutableStateOf(false) }
    var backPressedAt by remember { mutableLongStateOf(0L) }
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val saveableStateHolder = rememberSaveableStateHolder()

    val raceWeekendState by raceViewModel.raceWeekendState.collectAsState()
    val allRaces by raceViewModel.allRaces.collectAsState()
    val podcasts by multimediaViewModel.podcasts.collectAsState()
    val isLive = (raceWeekendState as? RaceWeekendState.Active)?.currentEvent?.isLive == true

    // Podcast playback, shared by the feed, the podcast page and the docked player.
    val audioPlayerManager = remember { AudioPlayerManager.getInstance(context.applicationContext) }
    var currentEpisode by rememberSaveable(stateSaver = EpisodeSaver) { mutableStateOf<PodcastEpisode?>(null) }
    val isPlaying by audioPlayerManager.isPlaying.collectAsState()
    var currentPosition by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            currentPosition = audioPlayerManager.getCurrentPosition()
            duration = audioPlayerManager.getDuration()
            delay(500)
        }
    }
    val playEpisode: (PodcastEpisode) -> Unit = { episode ->
        AnalyticsLogger.podcastPlayed(episode.title)
        currentEpisode = episode
        audioPlayerManager.playEpisode(episode.audioUrl)
    }
    val togglePlayback: () -> Unit = {
        if (isPlaying) audioPlayerManager.pause() else audioPlayerManager.play()
    }
    val currentShowName = remember(currentEpisode, podcasts) {
        currentEpisode?.let { episode -> podcasts.firstOrNull { show -> show.episodes.any { it.audioUrl == episode.audioUrl } }?.name }
    }

    // Navigation helpers.
    fun clearDetails() {
        detailStack.forEachIndexed { index, route -> saveableStateHolder.removeState(detailKey(index, route)) }
        detailStack.clear()
    }
    fun push(route: DetailRoute) {
        if (detailStack.lastOrNull() != route) detailStack.add(route)
    }
    fun pop() {
        val index = detailStack.lastIndex
        if (index >= 0) {
            saveableStateHolder.removeState(detailKey(index, detailStack[index]))
            detailStack.removeAt(index)
        }
    }
    fun selectTab(destination: BoxDestination) {
        clearDetails()
        standingsRequest = null
        tab = destination
    }
    fun openStandings(page: StandingsTab) {
        selectTab(BoxDestination.Standings)
        standingsRequest = page
    }
    val openVideo: (String) -> Unit = { id ->
        AnalyticsLogger.videoOpened(id)
        videoId = id
    }
    val openArticle: (String?) -> Unit = { url ->
        AnalyticsLogger.articleOpened(url)
        if (!url.isNullOrBlank()) articleUrl = url
    }
    val openRoundTab: (String, String, RoundTab) -> Unit = { season, round, roundTab ->
        val raceName = allRaces.firstOrNull { it.season == season && it.round == round }?.raceName
        AnalyticsLogger.raceViewed(raceName ?: "$season round $round", round)
        push(DetailRoute.Round(season, round, roundTab))
    }
    val openRound: (String, String) -> Unit = { season, round -> openRoundTab(season, round, RoundTab.RACE) }
    val openCircuit: (String, String) -> Unit = { season, round -> push(DetailRoute.Circuit(season, round)) }

    val topRoute = detailStack.lastOrNull()
    val screen = if (topRoute != null) {
        ShellScreen(detailKey(detailStack.lastIndex, topRoute), tab, topRoute, detailStack.size)
    } else {
        ShellScreen("tab/${tab.name}", tab, null, 0)
    }

    LaunchedEffect(screen.key) {
        AnalyticsLogger.screenView(screen.route?.analyticsName() ?: screen.tab.analyticsName())
        if (screen.tab != BoxDestination.Feed || screen.route != null) immersive = false
    }

    // One-time move to the feed when the season is over and the app opens on Today.
    LaunchedEffect(raceWeekendState) {
        if (!hasRedirectedForSeasonBreak &&
            raceWeekendState is RaceWeekendState.SeasonCompleted &&
            tab == BoxDestination.Today &&
            detailStack.isEmpty()
        ) {
            tab = BoxDestination.Feed
            feedRefreshTrigger = System.currentTimeMillis()
            hasRedirectedForSeasonBreak = true
        }
    }

    // Deep links and notification taps.
    LaunchedEffect(intentData) {
        val (url, targetTab) = intentData ?: return@LaunchedEffect
        AnalyticsLogger.deepLinkOpened(url, targetTab)
        resolveTargetTab(targetTab)?.let { target ->
            selectTab(target.destination)
            target.feedFilter?.let { feedFilter = it }
            hasRedirectedForSeasonBreak = true
        }
        if (url.isNotEmpty()) {
            val id = youTubeVideoId(url)
            if (id != null) videoId = id else articleUrl = url
        }
        onIntentHandled()
    }

    // The YouTube player changes the system bars; restore the edge-to-edge black bars after it.
    val barColor = colors.ground.toArgb()
    LaunchedEffect(videoId == null) {
        if (videoId == null) {
            (context as? ComponentActivity)?.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(barColor),
                navigationBarStyle = SystemBarStyle.dark(barColor),
            )
        }
    }

    BackHandler {
        when {
            showFullPlayer -> showFullPlayer = false
            videoId != null -> videoId = null
            articleUrl != null -> articleUrl = null
            detailStack.isNotEmpty() -> pop()
            tab != BoxDestination.Today -> selectTab(BoxDestination.Today)
            else -> {
                val now = System.currentTimeMillis()
                if (now - backPressedAt < 2000) {
                    (context as? Activity)?.finish()
                } else {
                    backPressedAt = now
                    Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val episode = currentEpisode
    when {
        showFullPlayer && episode != null -> Box(
            Modifier
                .fillMaxSize()
                .background(colors.ground)
                .systemBarsPadding(),
        ) {
            FullScreenAudioPlayer(
                episode = episode,
                isPlaying = isPlaying,
                currentPosition = currentPosition,
                duration = duration,
                onPlayPause = togglePlayback,
                onSeek = { audioPlayerManager.seekTo(it) },
                onClose = { showFullPlayer = false },
            )
        }
        videoId != null -> YouTubePlayerScreen(videoId = videoId!!)
        articleUrl != null -> ArticleWebView(
            url = articleUrl!!,
            onBack = { articleUrl = null },
            updateAvailable = updateAvailable,
            onUpdateClick = onUpdateClick,
        )
        else -> {
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val measuredHeader = with(density) { headerHeightPx.toDp() }
            val fallbackHeader = statusTop + BoxDimens.headerHeight
            val headerBottom = if (headerHeightPx > 0) measuredHeader else fallbackHeader
            val miniPlayerVisible = currentEpisode != null
            val contentPadding = PaddingValues(
                top = if (immersive) statusTop else headerBottom,
                bottom = when {
                    immersive -> navBottom
                    miniPlayerVisible -> navBottom + BoxDimens.navBarClearance + MiniPlayerClearance
                    else -> navBottom + BoxDimens.navBarClearance
                },
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.ground),
            ) {
                AnimatedContent(
                    targetState = screen,
                    contentKey = { it.key },
                    transitionSpec = { shellTransition(initialState, targetState) },
                    label = "shellContent",
                    modifier = Modifier.fillMaxSize(),
                ) { target ->
                    saveableStateHolder.SaveableStateProvider(target.key) {
                        when (val route = target.route) {
                            null -> TabContent(
                                tab = target.tab,
                                contentPadding = contentPadding,
                                feedFilter = feedFilter,
                                onSelectFeedFilter = { feedFilter = it },
                                feedRefreshTrigger = feedRefreshTrigger,
                                onOpenRound = openRound,
                                onOpenRoundTab = openRoundTab,
                                onOpenCircuit = openCircuit,
                                onSelectTab = ::selectTab,
                                standingsRequest = standingsRequest,
                                onOpenStandings = ::openStandings,
                                onStandingsRequestShown = { standingsRequest = null },
                                onOpenFeed = { selectTab(BoxDestination.Feed) },
                                onOpenArticle = openArticle,
                                onOpenVideo = openVideo,
                                onOpenReels = { permalink -> push(DetailRoute.Reels(permalink)) },
                                onPlayEpisode = playEpisode,
                                onPlayPause = togglePlayback,
                                onOpenPodcast = { podcast -> push(DetailRoute.Podcast(podcast.name)) },
                                currentEpisode = currentEpisode,
                                isPlaying = isPlaying,
                                onImmersiveChange = { immersive = it },
                            )
                            is DetailRoute.Round -> RoundScreen(
                                season = route.season,
                                round = route.round,
                                contentPadding = contentPadding,
                                onOpenCircuit = openCircuit,
                                initialTab = route.tab,
                                onOpenVideo = openVideo,
                            )
                            is DetailRoute.Circuit -> CircuitScreen(
                                season = route.season,
                                round = route.round,
                                contentPadding = contentPadding,
                            )
                            is DetailRoute.Reels -> Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(contentPadding)
                                    .background(colors.ground),
                            ) {
                                ReelsScreen(
                                    onClose = ::pop,
                                    startPermalink = route.startPermalink,
                                    refreshTrigger = reelsRefreshTrigger,
                                )
                            }
                            is DetailRoute.Podcast -> {
                                val podcast = podcasts.firstOrNull { it.name == route.name }
                                if (podcast != null) {
                                    PodcastDetailOverlay(
                                        podcast = podcast,
                                        onClose = ::pop,
                                        currentlyPlayingEpisode = currentEpisode,
                                        isPlaying = isPlaying,
                                        onEpisodeClick = playEpisode,
                                        onPlayPause = togglePlayback,
                                        contentPadding = contentPadding,
                                        showCloseButton = false,
                                    )
                                } else {
                                    EmptyState(
                                        title = "Podcast unavailable",
                                        message = "This show has not loaded. Go back and try again.",
                                        modifier = Modifier.padding(contentPadding),
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !immersive,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    BoxHeader(
                        modifier = Modifier
                            .onSizeChanged { headerHeightPx = it.height }
                            // Solid behind the wordmark, then fading out over the header's last
                            // few dp, so content scrolling under it dissolves instead of being cut.
                            .drawBehind {
                                val fade = HeaderFade.toPx().coerceAtMost(size.height)
                                val solid = size.height - fade
                                drawRect(colors.ground, size = Size(size.width, solid))
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to colors.ground,
                                        0.45f to colors.ground.copy(alpha = 0.8f),
                                        1f to colors.ground.copy(alpha = 0f),
                                        startY = solid,
                                        endY = size.height,
                                    ),
                                    topLeft = Offset(0f, solid),
                                    size = Size(size.width, fade),
                                )
                            }
                            .statusBarsPadding(),
                        updateAvailable = updateAvailable,
                        onUpdateClick = onUpdateClick,
                        onBack = if (detailStack.isNotEmpty()) ::pop else null,
                        onWordmarkLongPress = { labOpen = true },
                    )
                }
                if (labOpen) {
                    com.f1tracker.ui.redesign.today.lab.HomeLabSheet(onDismiss = { labOpen = false })
                }

                // Full-screen content such as the game keeps the whole screen; playback continues.
                if (!immersive) {
                    MiniAudioPlayer(
                        currentEpisode = currentEpisode,
                        isPlaying = isPlaying,
                        currentPosition = currentPosition,
                        duration = duration,
                        onPlayPause = togglePlayback,
                        onClose = {
                            audioPlayerManager.pause()
                            currentEpisode = null
                            showFullPlayer = false
                        },
                        onExpand = { showFullPlayer = true },
                        showName = currentShowName,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(
                                start = BoxDimens.cardInset,
                                end = BoxDimens.cardInset,
                                bottom = navBottom + BoxDimens.navBarClearance + MiniPlayerGap,
                            ),
                    )
                }

                AnimatedVisibility(
                    visible = !immersive,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    BoxNavBar(
                        selected = tab,
                        isLive = isLive,
                        onSelect = { destination ->
                            val top = detailStack.lastOrNull()
                            when {
                                destination == BoxDestination.Feed && top is DetailRoute.Reels -> {
                                    reelsRefreshTrigger = System.currentTimeMillis()
                                }
                                destination == tab && detailStack.isEmpty() && destination == BoxDestination.Feed -> {
                                    feedRefreshTrigger = System.currentTimeMillis()
                                }
                                else -> selectTab(destination)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    tab: BoxDestination,
    contentPadding: PaddingValues,
    feedFilter: FeedFilter,
    onSelectFeedFilter: (FeedFilter) -> Unit,
    feedRefreshTrigger: Long,
    onOpenRound: (String, String) -> Unit,
    onOpenRoundTab: (String, String, RoundTab) -> Unit,
    onOpenCircuit: (String, String) -> Unit,
    onSelectTab: (BoxDestination) -> Unit,
    standingsRequest: StandingsTab?,
    onOpenStandings: (StandingsTab) -> Unit,
    onStandingsRequestShown: () -> Unit,
    onOpenFeed: () -> Unit,
    onOpenArticle: (String?) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenReels: (String) -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onPlayPause: () -> Unit,
    onOpenPodcast: (com.f1tracker.data.models.Podcast) -> Unit,
    currentEpisode: PodcastEpisode?,
    isPlaying: Boolean,
    onImmersiveChange: (Boolean) -> Unit,
) {
    when (tab) {
        BoxDestination.Today -> TodayScreen(
            contentPadding = contentPadding,
            onOpenRound = onOpenRound,
            onOpenCircuit = onOpenCircuit,
            onOpenLive = { onSelectTab(BoxDestination.Live) },
            onOpenStandings = onOpenStandings,
            onOpenFeed = onOpenFeed,
            onOpenArticle = onOpenArticle,
            onOpenVideo = onOpenVideo,
            onOpenReels = onOpenReels,
            onOpenRoundTab = onOpenRoundTab,
        )
        BoxDestination.Live -> LiveScreen(
            contentPadding = contentPadding,
            onOpenRound = onOpenRound,
        )
        BoxDestination.Calendar -> CalendarScreen(
            contentPadding = contentPadding,
            onOpenRound = onOpenRound,
        )
        BoxDestination.Standings -> StandingsScreen(
            contentPadding = contentPadding,
            requestedTab = standingsRequest,
            onRequestedTabShown = onStandingsRequestShown,
        )
        BoxDestination.Feed -> FeedScreen(
            contentPadding = contentPadding,
            selectedFilter = feedFilter,
            onSelectFilter = onSelectFeedFilter,
            onOpenArticle = onOpenArticle,
            onOpenVideo = onOpenVideo,
            onOpenReels = onOpenReels,
            onPlayEpisode = onPlayEpisode,
            onPlayPause = onPlayPause,
            onOpenPodcast = onOpenPodcast,
            currentEpisode = currentEpisode,
            isPlaying = isPlaying,
            refreshTrigger = feedRefreshTrigger,
            onImmersiveChange = onImmersiveChange,
        )
    }
}

private fun detailKey(index: Int, route: DetailRoute): String = "detail/$index/${route.key}"

/** Height of the fade at the bottom of the app header. */
private val HeaderFade = 14.dp
