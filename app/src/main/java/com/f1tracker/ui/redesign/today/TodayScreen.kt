package com.f1tracker.ui.redesign.today

import com.f1tracker.ui.redesign.today.paddock.PaddockRaceGallery

import com.f1tracker.ui.redesign.today.lab.HomeLabState

import com.f1tracker.ui.redesign.today.paddock.PaddockHome
import com.f1tracker.ui.redesign.today.paddock.PaddockHomeSkeleton

import com.f1tracker.ui.redesign.today.lab.HomeFixtures

import com.f1tracker.ui.redesign.today.lab.HomeLab

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f1tracker.data.models.F1Video
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.data.models.NewsArticle
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.EmptyState
import com.f1tracker.ui.redesign.common.rememberAudioClipPlayer
import com.f1tracker.ui.redesign.feed.rememberLoadTimedOut
import com.f1tracker.ui.redesign.live.ChampionshipUiState
import com.f1tracker.ui.redesign.live.LiveChampionshipViewModel
import com.f1tracker.ui.redesign.round.LoadState
import com.f1tracker.ui.redesign.round.RoundTab
import com.f1tracker.ui.redesign.round.SectionError
import com.f1tracker.ui.redesign.standings.StandingsTab
import com.f1tracker.ui.viewmodels.MultimediaViewModel
import com.f1tracker.ui.viewmodels.NewsViewModel
import kotlinx.coroutines.delay
import java.time.Instant

/**
 * Today tab, drawn in the card language by [PaddockHome]: a full-bleed hero (the pole sitter, the
 * live leader, the winner or the champion) with the top three under it, then the weekend's
 * sessions, the championship, Latest, the last race, team radio and Fantasy; after the final race
 * of a season, the champions and the next season instead.
 *
 * The screen cross-fades from its skeleton to the loaded content, and every block switches
 * between its own skeleton, notice and content in place.
 *
 * [onOpenRoundTab] opens a round on a given tab, used by the "Race story" and "All clips" links;
 * when it is null those links fall back to [onOpenRound], which opens the round's default tab.
 * [onOpenStandings] opens the Standings tab on the given championship. The Latest tiles open
 * stories, videos and reels as the Feed tab does.
 *
 * While the screen is visible and the hero shows a session under way, the screen holds the shared
 * live timing connection for the live top three. The design lab ([HomeLab]) can replace the data
 * with a recorded moment of a race weekend.
 */
@Composable
fun TodayScreen(
    contentPadding: PaddingValues,
    onOpenRound: (season: String, round: String) -> Unit,
    onOpenCircuit: (season: String, round: String) -> Unit,
    onOpenLive: () -> Unit,
    onOpenStandings: (StandingsTab) -> Unit,
    onOpenFeed: () -> Unit,
    onOpenArticle: (String?) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenReels: (startPermalink: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenRoundTab: ((season: String, round: String, tab: RoundTab) -> Unit)? = null,
) {
    val viewModel: TodayViewModel = hiltViewModel()
    // Shared with the Feed tab, so both show the same stories and nothing is loaded twice.
    val newsViewModel: NewsViewModel = hiltViewModel()
    val multimediaViewModel: MultimediaViewModel = hiltViewModel()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val geometry by viewModel.geometry.collectAsStateWithLifecycle()
    val forecast by viewModel.forecast.collectAsStateWithLifecycle()
    val weekendTops by viewModel.weekendTops.collectAsStateWithLifecycle()
    val championship = viewModel.championship.collectAsStateWithLifecycle()
    // The Live tab's "if the race ended now" projection, shown while the race card has a live race.
    val liveChampionshipViewModel: LiveChampionshipViewModel = hiltViewModel()
    val projectedChampionship = liveChampionshipViewModel.state.collectAsStateWithLifecycle()
    val lastRace by viewModel.lastRace.collectAsStateWithLifecycle()
    val radio by viewModel.radio.collectAsStateWithLifecycle()
    val fantasy by viewModel.fantasy.collectAsStateWithLifecycle()
    val finale by viewModel.finale.collectAsStateWithLifecycle()
    // Passed down as state, so that only the race card recomposes when the live order changes.
    val liveTop = viewModel.liveTop.collectAsStateWithLifecycle()
    val finishedTop by viewModel.finishedTop.collectAsStateWithLifecycle()
    // Derived, so that a projection update that leaves the card unchanged, such as a new lap,
    // does not recompose the screen.
    val championshipView by remember {
        derivedStateOf {
            val raceIsLive = liveTop.value?.raceLike == true
            championshipViewOf(championship.value, projectedChampionship.value.takeIf { raceIsLive })
        }
    }
    val news by newsViewModel.newsArticles.collectAsStateWithLifecycle()
    val videos by multimediaViewModel.youtubeVideos.collectAsStateWithLifecycle()
    val posts by multimediaViewModel.instagramPosts.collectAsStateWithLifecycle()
    var latestAttempt by rememberSaveable { mutableIntStateOf(0) }
    val latest = rememberLatestState(news, videos, posts, latestAttempt)
    val retryLatest: () -> Unit = {
        latestAttempt++
        newsViewModel.refreshNews()
        multimediaViewModel.loadYouTubeVideos()
        multimediaViewModel.refreshInstagramFeed()
    }
    val audio = rememberAudioClipPlayer()

    // The design lab can swap in a recorded moment of a race weekend.
    val labState by HomeLab.state
    val labPickedAt by HomeLab.pickedAt
    val fixture = remember(labState, weekendTops) { HomeFixtures.build(labState, weekendTops) }
    val labGeometry by viewModel.labGeometry.collectAsStateWithLifecycle()
    LaunchedEffect(fixture != null) {
        if (fixture != null) viewModel.loadLabGeometry(HomeFixtures.CIRCUIT_KEY, HomeFixtures.YEAR)
    }
    val shownGeometry = if (fixture?.mode is TodayMode.Weekend) labGeometry else geometry

    // The clock is passed down as state so that only the items that show time recompose.
    val now = remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000 - System.currentTimeMillis() % 1000)
            now.value = Instant.now()
        }
    }
    // A recorded moment's clock starts at that moment and runs on in real time.
    val shownNow = remember(fixture, labPickedAt) {
        derivedStateOf {
            fixture?.let { it.baseNow.plusMillis(now.value.toEpochMilli() - labPickedAt) } ?: now.value
        }
    }
    val coarseNow = remember(shownNow) { derivedStateOf { Instant.ofEpochSecond(shownNow.value.epochSecond / 30 * 30) } }
    val shownMode: LoadState<TodayMode> = fixture?.let { LoadState.Ready(it.mode) } ?: mode
    val shownLiveTop: State<LiveTop?> = if (fixture != null) remember(fixture) { mutableStateOf(fixture.liveTop) } else liveTop
    val shownFinishedTop = if (fixture != null) fixture.finishedTop else finishedTop
    val shownTops = fixture?.weekendTops ?: weekendTops
    val shownForecast = fixture?.forecast ?: forecast
    val shownRadio: LoadState<FeaturedRadio> = fixture?.let { LoadState.Ready(it.radio) } ?: radio
    val shownFinale: LoadState<FinaleSummary> = fixture?.finale?.let { LoadState.Ready(it) } ?: finale

    // The screen counts as visible while it is composed and the app is in the foreground.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val lifecycle = lifecycleOwner.lifecycle
        val observer = LifecycleEventObserver { _, _ ->
            viewModel.setScreenVisible(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.setScreenVisible(false)
            // Reported again on return, so a session that ended meanwhile is not held for a moment.
            viewModel.setLiveSession(null)
        }
    }
    val heroLiveSession by remember {
        derivedStateOf {
            ((mode as? LoadState.Ready)?.value as? TodayMode.Weekend)?.race?.sessions?.firstOrNull { it.isLive(now.value) }
        }
    }
    LaunchedEffect(heroLiveSession, fixture) { viewModel.setLiveSession(if (fixture == null) heroLiveSession else null) }

    val openStory: (String, String) -> Unit = { season, round ->
        onOpenRoundTab?.invoke(season, round, RoundTab.STORY) ?: onOpenRound(season, round)
    }

    val homeActions = remember(audio) {
        HomeActions(
            onOpenRound = onOpenRound,
            onOpenCircuit = onOpenCircuit,
            onOpenLive = onOpenLive,
            onOpenStandings = onOpenStandings,
            onOpenStory = openStory,
            onOpenFeed = onOpenFeed,
            onOpenArticle = onOpenArticle,
            onOpenVideo = onOpenVideo,
            onOpenReel = onOpenReels,
            onRetryLatest = retryLatest,
            onRetry = viewModel::load,
            audio = audio,
        )
    }

    AnimatedContent(
        targetState = shownMode,
        modifier = modifier
            .fillMaxSize()
            .background(BoxTheme.colors.ground),
        transitionSpec = { fadeIn(BoxMotion.fade()) togetherWith fadeOut(BoxMotion.fade()) },
        contentKey = { it::class },
        label = "todayMode",
    ) { state ->
        when (state) {
            LoadState.Loading -> PaddockHomeSkeleton(contentPadding)
            is LoadState.Failed -> CenteredMessage(contentPadding) {
                SectionError(title = "Could not load today", message = state.message, onRetry = viewModel::load)
            }
            LoadState.Empty -> CenteredMessage(contentPadding) {
                EmptyState(
                    title = "No races yet",
                    message = "The calendar is not published yet. It shows up here the day it is announced.",
                    icon = BoxIcons.Calendar,
                )
            }
            is LoadState.Ready -> if (labState == HomeLabState.RaceCards) {
                PaddockRaceGallery(
                    races = HomeFixtures.calendar2027,
                    now = HomeFixtures.galleryNow,
                    contentPadding = contentPadding,
                    onOpenRound = onOpenRound,
                )
            } else {
                PaddockHome(
                    content = HomeContent(
                        mode = state.value,
                        now = shownNow,
                        coarseNow = coarseNow,
                        geometry = shownGeometry,
                        forecast = shownForecast,
                        liveTop = shownLiveTop,
                        liveExtras = fixture?.liveExtras,
                        finishedTop = shownFinishedTop,
                        weekendTops = shownTops,
                        championship = fixture?.championship?.let { LoadState.Ready(it) } ?: championshipView,
                        latest = latest,
                        lastRace = fixture?.lastRace?.let { LoadState.Ready(it) } ?: lastRace,
                        radio = shownRadio,
                        fantasy = fantasy,
                        finale = shownFinale,
                    ),
                    actions = homeActions,
                    contentPadding = contentPadding,
                )
            }
        }
    }
}

/**
 * State of the Latest bento. It waits for the news, videos and reels, so that tiles do not
 * reorder as each source arrives; once any tile is ready it waits at most [LatestSettleMs] for the
 * rest. It fails when nothing has loaded after the Feed's own timeout; a new [attempt] restarts
 * the wait.
 */
@Composable
private fun rememberLatestState(
    news: List<NewsArticle>,
    videos: List<F1Video>,
    posts: List<InstagramPost>,
    attempt: Int,
): LoadState<List<BentoBlock>> {
    val items = remember(news, videos, posts) { buildLatestBento(news, videos, posts) }
    val hasItems = items.isNotEmpty()
    val complete = news.isNotEmpty() && videos.isNotEmpty() && posts.isNotEmpty()
    var settled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(hasItems) {
        if (hasItems && !settled) {
            delay(LatestSettleMs)
            settled = true
        }
    }
    val timedOut = rememberLoadTimedOut(hasContent = hasItems, attempt = attempt)
    return when {
        hasItems && (complete || settled) -> LoadState.Ready(items)
        !hasItems && timedOut -> LoadState.Failed("The latest stories could not be loaded.")
        else -> LoadState.Loading
    }
}

/** Longest wait for the remaining sources once the first Latest tile is ready. */
private const val LatestSettleMs = 2_500L

/**
 * The championship section: the official standings, or while a race or sprint is live on the race
 * card, the championships as they would stand if it ended now.
 */
private fun championshipViewOf(
    official: LoadState<ChampionshipSummary>,
    projected: ChampionshipUiState?,
): LoadState<ChampionshipView> {
    if (projected is ChampionshipUiState.Ready && !projected.official && projected.drivers.size >= 2) {
        return LoadState.Ready(projected.toProvisionalView())
    }
    return when (official) {
        is LoadState.Ready -> LoadState.Ready(official.value.toView())
        is LoadState.Failed -> LoadState.Failed(official.message)
        LoadState.Loading -> LoadState.Loading
        LoadState.Empty -> LoadState.Empty
    }
}

/** Full-screen error or empty state, centred in the space between the header and the navigation bar. */
@Composable
private fun CenteredMessage(contentPadding: PaddingValues, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
