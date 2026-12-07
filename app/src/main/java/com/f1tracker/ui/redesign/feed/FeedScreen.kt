package com.f1tracker.ui.redesign.feed

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.f1tracker.R
import com.f1tracker.data.instagram.playableVideoUrl
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.data.models.Podcast
import com.f1tracker.data.models.PodcastEpisode
import com.f1tracker.ui.design.BoxMotion
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.viewmodels.MultimediaViewModel
import com.f1tracker.ui.viewmodels.NewsViewModel
import com.f1tracker.util.AnalyticsLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Feed tab: a search button and rounded tabs (Latest, Social, News, Videos, Podcasts, Games) bound
 * to a swipeable pager, so the white selection follows the finger. Every page fills the pager and keeps its
 * own scroll position, so switching tabs never changes the height of the screen.
 *
 * A new [refreshTrigger] from the navigation bar scrolls the current list to the top and refreshes
 * it. While the Hotlap game runs full screen the tabs hide and [onImmersiveChange] reports true so
 * the shell can hide its chrome.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FeedScreen(
    contentPadding: PaddingValues,
    selectedFilter: FeedFilter,
    onSelectFilter: (FeedFilter) -> Unit,
    onOpenArticle: (String?) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenReels: (String) -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onPlayPause: () -> Unit,
    onOpenPodcast: (Podcast) -> Unit,
    currentEpisode: PodcastEpisode?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    refreshTrigger: Long = 0L,
    onImmersiveChange: (Boolean) -> Unit = {},
    newsViewModel: NewsViewModel = hiltViewModel(),
    multimediaViewModel: MultimediaViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val colors = BoxTheme.colors
    val scope = rememberCoroutineScope()
    val filters = FeedFilter.entries

    val newsArticles by newsViewModel.newsArticles.collectAsState()
    val isNewsRefreshing by newsViewModel.isRefreshing.collectAsState()
    val selectedNewsFilter by newsViewModel.selectedFilter.collectAsState()
    val videos by multimediaViewModel.youtubeVideos.collectAsState()
    val podcasts by multimediaViewModel.podcasts.collectAsState()
    val instagramPosts by multimediaViewModel.instagramPosts.collectAsState()
    val selectedVideoFilter by multimediaViewModel.selectedVideoFilter.collectAsState()
    val isInstagramRefreshing by multimediaViewModel.isInstagramRefreshing.collectAsState()

    // Not saveable: the game view itself restarts on its list when the screen is recreated.
    var gameFullScreen by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val currentOnImmersiveChange by rememberUpdatedState(onImmersiveChange)
    LaunchedEffect(gameFullScreen) { currentOnImmersiveChange(gameFullScreen) }
    DisposableEffect(Unit) { onDispose { currentOnImmersiveChange(false) } }

    val socialListState = rememberLazyListState(
        initialFirstVisibleItemIndex = multimediaViewModel.instagramScrollIndex.coerceIn(0, (instagramPosts.size - 1).coerceAtLeast(0)),
    )
    LaunchedEffect(socialListState.firstVisibleItemIndex, socialListState.isScrollInProgress) {
        if (!socialListState.isScrollInProgress && instagramPosts.isNotEmpty()) {
            multimediaViewModel.updateInstagramScrollPosition(socialListState.firstVisibleItemIndex)
        }
    }

    val latestListState = rememberLazyListState(
        initialFirstVisibleItemIndex = multimediaViewModel.latestScrollIndex,
        initialFirstVisibleItemScrollOffset = multimediaViewModel.latestScrollOffset,
    )
    val newsListState = rememberLazyListState(
        initialFirstVisibleItemIndex = newsViewModel.newsScrollIndex,
        initialFirstVisibleItemScrollOffset = newsViewModel.newsScrollOffset,
    )
    val videosListState = rememberLazyListState(
        initialFirstVisibleItemIndex = multimediaViewModel.videosScrollIndex,
        initialFirstVisibleItemScrollOffset = multimediaViewModel.videosScrollOffset,
    )
    LaunchedEffect(latestListState.firstVisibleItemIndex, latestListState.firstVisibleItemScrollOffset) {
        multimediaViewModel.updateLatestScrollPosition(latestListState.firstVisibleItemIndex, latestListState.firstVisibleItemScrollOffset)
    }
    LaunchedEffect(newsListState.firstVisibleItemIndex, newsListState.firstVisibleItemScrollOffset) {
        newsViewModel.updateScrollPosition(newsListState.firstVisibleItemIndex, newsListState.firstVisibleItemScrollOffset)
    }
    LaunchedEffect(videosListState.firstVisibleItemIndex, videosListState.firstVisibleItemScrollOffset) {
        multimediaViewModel.updateVideosScrollPosition(videosListState.firstVisibleItemIndex, videosListState.firstVisibleItemScrollOffset)
    }

    val pagerState = rememberPagerState(initialPage = selectedFilter.ordinal) { filters.size }
    val tabLabels = remember { filters.map { it.label } }

    // Keeps the pager on the filter chosen by the caller, for example from a deep link.
    LaunchedEffect(selectedFilter) {
        val target = selectedFilter.ordinal
        if (pagerState.currentPage != target) {
            if (abs(pagerState.currentPage - target) > 1) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
        }
    }

    // Reports swipes to the caller and resets the lists that were left, as before the redesign.
    LaunchedEffect(pagerState.settledPage) {
        val settled = filters[pagerState.settledPage]
        if (settled != selectedFilter) {
            AnalyticsLogger.feedTabChanged(settled.analyticsName)
        }
        onSelectFilter(settled)
        if (settled != FeedFilter.Latest) {
            multimediaViewModel.resetLatestScrollPosition()
            latestListState.scrollToItem(0)
        }
        if (settled != FeedFilter.News) {
            newsViewModel.resetScrollPosition()
            newsListState.scrollToItem(0)
        }
        if (settled != FeedFilter.Videos) {
            multimediaViewModel.resetVideosScrollPosition()
            videosListState.scrollToItem(0)
        }
    }

    val refreshCurrent: suspend (FeedFilter) -> Unit = { filter ->
        when (filter) {
            FeedFilter.Latest -> latestListState.animateScrollToItem(0)
            FeedFilter.Social -> {
                socialListState.animateScrollToItem(0)
                multimediaViewModel.refreshInstagramFeed()
            }
            FeedFilter.News -> {
                newsListState.animateScrollToItem(0)
                newsViewModel.refreshNews()
            }
            FeedFilter.Videos -> videosListState.animateScrollToItem(0)
            FeedFilter.Podcasts, FeedFilter.Games -> Unit
        }
    }

    var lastProcessedTrigger by rememberSaveable { mutableLongStateOf(refreshTrigger) }
    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0 && refreshTrigger != lastProcessedTrigger) {
            lastProcessedTrigger = refreshTrigger
            refreshCurrent(filters[pagerState.currentPage])
        }
    }

    val openInInstagram: (String) -> Unit = { permalink ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(permalink))) }
    }

    // Reels that play in the app open the reels player; reels whose video Instagram withholds open
    // in Instagram; image and carousel posts are shown in place on the Social page.
    val openPost: (InstagramPost) -> Unit = { post ->
        when {
            post.isVideo() && post.playableVideoUrl() != null -> onOpenReels(post.permalink)
            post.isVideo() -> openInInstagram(post.permalink)
            else -> {
                val index = instagramPosts.indexOfFirst { it.permalink == post.permalink }
                onSelectFilter(FeedFilter.Social)
                scope.launch {
                    pagerState.scrollToPage(FeedFilter.Social.ordinal)
                    if (index >= 0) socialListState.scrollToItem(index)
                }
            }
        }
    }

    val latestRows = remember(videos, instagramPosts, newsArticles, podcasts) {
        buildLatestRows(videos, instagramPosts, newsArticles, podcasts)
    }
    val hasLatestContent = videos.isNotEmpty() || instagramPosts.isNotEmpty() || newsArticles.isNotEmpty() || podcasts.isNotEmpty()
    var latestTimedOut by remember { mutableStateOf(false) }
    LaunchedEffect(hasLatestContent) {
        latestTimedOut = false
        if (!hasLatestContent) {
            delay(FeedLoadTimeoutMs)
            latestTimedOut = true
        }
    }
    val retryLatest: () -> Unit = {
        latestTimedOut = false
        newsViewModel.refreshNews()
        multimediaViewModel.loadYouTubeVideos()
        multimediaViewModel.loadPodcasts()
        multimediaViewModel.refreshInstagramFeed()
        scope.launch {
            delay(FeedLoadTimeoutMs)
            if (videos.isEmpty() && instagramPosts.isEmpty() && newsArticles.isEmpty() && podcasts.isEmpty()) {
                latestTimedOut = true
            }
        }
    }
    val latestActions = remember(onOpenVideo, onOpenArticle, onOpenPodcast, onPlayEpisode, onPlayPause, openPost) {
        LatestActions(
            onOpenVideo = onOpenVideo,
            onOpenPost = openPost,
            onOpenArticle = onOpenArticle,
            onOpenPodcast = onOpenPodcast,
            onPlayEpisode = onPlayEpisode,
            onPlayPause = onPlayPause,
            onOpenHotlap = { onSelectFilter(FeedFilter.Games) },
        )
    }

    val bottomPadding = contentPadding.calculateBottomPadding()
    val legacyMichroma = remember { FontFamily(Font(R.font.michroma, FontWeight.Normal)) }
    val legacyBrigends = remember { FontFamily(Font(R.font.brigends_expanded, FontWeight.Normal)) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.height(contentPadding.calculateTopPadding()))
            AnimatedVisibility(
                visible = !gameFullScreen,
                enter = fadeIn(BoxMotion.fade()) + expandVertically(BoxMotion.resize()),
                exit = fadeOut(BoxMotion.fade()) + shrinkVertically(BoxMotion.resize()),
            ) {
                FeedTabs(
                    tabs = tabLabels,
                    pagerState = pagerState,
                    onSearch = { searchOpen = true },
                    onReselect = { page -> scope.launch { refreshCurrent(filters[page]) } },
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondBoundsPageCount = 1,
                userScrollEnabled = !gameFullScreen,
                key = { filters[it].name },
            ) { page ->
                when (filters[page]) {
                    FeedFilter.Latest -> LatestGrid(
                        rows = latestRows,
                        hasContent = hasLatestContent,
                        loadTimedOut = latestTimedOut,
                        onRetry = retryLatest,
                        currentEpisode = currentEpisode,
                        isPlaying = isPlaying,
                        actions = latestActions,
                        listState = latestListState,
                        bottomPadding = bottomPadding,
                    )
                    FeedFilter.Social -> SocialPage(
                        posts = instagramPosts,
                        listState = socialListState,
                        isRefreshing = isInstagramRefreshing,
                        onRefresh = { multimediaViewModel.refreshInstagramFeed() },
                        onOpenInInstagram = openInInstagram,
                        onOpenReels = onOpenReels,
                        bottomPadding = bottomPadding,
                        isVisible = pagerState.settledPage == FeedFilter.Social.ordinal && !searchOpen,
                    )
                    FeedFilter.News -> NewsPage(
                        articles = newsArticles,
                        selectedFilter = selectedNewsFilter,
                        onFilterSelected = { newsViewModel.setSelectedFilter(it) },
                        isRefreshing = isNewsRefreshing,
                        onRefresh = { newsViewModel.refreshNews() },
                        onOpenArticle = onOpenArticle,
                        listState = newsListState,
                        bottomPadding = bottomPadding,
                    )
                    FeedFilter.Videos -> VideosPage(
                        videos = videos,
                        selectedFilter = selectedVideoFilter,
                        onFilterSelected = { multimediaViewModel.setSelectedVideoFilter(it) },
                        onOpenVideo = onOpenVideo,
                        onRetry = { multimediaViewModel.loadYouTubeVideos() },
                        listState = videosListState,
                        bottomPadding = bottomPadding,
                    )
                    FeedFilter.Podcasts -> PodcastsPage(
                        podcasts = podcasts,
                        currentEpisode = currentEpisode,
                        isPlaying = isPlaying,
                        onPlayEpisode = onPlayEpisode,
                        onPlayPause = onPlayPause,
                        onOpenPodcast = onOpenPodcast,
                        onRetry = { multimediaViewModel.loadPodcasts() },
                        bottomPadding = bottomPadding,
                    )
                    FeedFilter.Games -> GamesPage(
                        michromaFont = legacyMichroma,
                        brigendsFont = legacyBrigends,
                        onFullScreenToggle = { gameFullScreen = it },
                        bottomPadding = bottomPadding,
                    )
                }
            }
            // Cards scrolling up dissolve under the tabs instead of being cut at a hard edge.
            if (!gameFullScreen) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(PageTop - 2.dp)
                        .background(Brush.verticalGradient(listOf(colors.ground, colors.ground.copy(alpha = 0f)))),
                )
            }
            }
        }
        AnimatedVisibility(
            visible = searchOpen,
            enter = fadeIn(BoxMotion.fade()),
            exit = fadeOut(BoxMotion.fade()),
        ) {
            FeedSearchOverlay(
                news = newsArticles,
                videos = videos,
                posts = instagramPosts,
                podcasts = podcasts,
                contentPadding = contentPadding,
                onDismiss = { searchOpen = false },
                onOpenArticle = onOpenArticle,
                onOpenVideo = onOpenVideo,
                onOpenPost = { post ->
                    searchOpen = false
                    openPost(post)
                },
                onPlayEpisode = onPlayEpisode,
            )
        }
    }
}
