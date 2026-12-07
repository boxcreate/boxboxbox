package com.f1tracker.ui.screens

import com.f1tracker.data.instagram.needsEmbed
import com.f1tracker.data.instagram.embedUrl
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.webkit.WebViewClient
import android.webkit.WebView
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.view.View
import android.view.MotionEvent
import android.os.SystemClock
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.f1tracker.data.instagram.InstagramCuration
import com.f1tracker.data.instagram.coverUrl
import com.f1tracker.data.instagram.isCarouselPost
import com.f1tracker.data.instagram.isVideo
import com.f1tracker.data.instagram.playableVideoUrl
import com.f1tracker.data.instagram.shortcode
import com.f1tracker.data.instagram.stillUrl
import com.f1tracker.data.models.InstagramMedia
import com.f1tracker.data.models.InstagramPost
import com.f1tracker.ui.design.BoxIcons
import com.f1tracker.ui.design.BoxTheme
import com.f1tracker.ui.design.components.EmptyState
import com.f1tracker.ui.design.components.SkeletonBlock
import com.f1tracker.ui.design.paddock.CardButton
import com.f1tracker.ui.design.paddock.CardShape
import com.f1tracker.ui.design.paddock.Gutter
import com.f1tracker.ui.design.quietClickable
import com.f1tracker.ui.redesign.feed.MediaImage
import com.f1tracker.ui.redesign.feed.PlayBadge
import com.f1tracker.ui.redesign.feed.ReelMediaCache
import com.f1tracker.ui.redesign.feed.ReelPlayer
import com.f1tracker.ui.redesign.feed.ReelSurface
import com.f1tracker.ui.redesign.feed.SlideDots
import com.f1tracker.ui.redesign.feed.SquareIconButton
import com.f1tracker.ui.design.paddock.WholeWordText
import com.f1tracker.ui.redesign.feed.handle
import com.f1tracker.ui.redesign.feed.prefetchImages
import com.f1tracker.ui.redesign.feed.relativeAge
import com.f1tracker.ui.redesign.feed.rememberReelPlayer
import com.f1tracker.ui.viewmodels.ReelsViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class ReelsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BoxTheme {
                ReelsScreen(onClose = { finish() })
            }
        }
    }
}

/** Reels after the active one whose covers are fetched ahead. */
private const val CoverPrefetchCount = 3

/** Reels after the active one whose first seconds of video are fetched ahead. */
private const val VideoPrefetchCount = 2

/** Delay before a loading indicator appears over a reel that has not started yet. */
private const val SpinnerDelayMs = 600L

/**
 * Full-screen vertical reels player.
 *
 * One [ReelPlayer] serves every page: the settled page loads its video into it, the cover stays on
 * screen until the first frame is drawn, and the next reels' covers and first seconds of video are
 * fetched ahead into the caches. Reels whose video Instagram withholds, and reels that fail to
 * play, show their cover with a way to open them in Instagram. The list opens at
 * [startPermalink] when it is in the list. The host provides the way back; [onClose] is kept for
 * callers that pass it.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ReelsScreen(
    viewModel: ReelsViewModel = hiltViewModel(),
    onClose: () -> Unit,
    startPermalink: String? = null,
    refreshTrigger: Long = 0L,
) {
    val reels by viewModel.reels.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val loadFailed by viewModel.loadFailed.collectAsState()
    val context = LocalContext.current
    val effectiveStartPermalink = startPermalink
        ?: (context as? android.app.Activity)?.intent?.getStringExtra("start_permalink")
    val colors = BoxTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        when {
            reels.isNotEmpty() -> ReelsPager(
                reels = reels,
                startPermalink = effectiveStartPermalink,
                refreshTrigger = refreshTrigger,
                onVideoError = viewModel::onVideoError,
            )
            isLoading -> ReelSkeleton()
            else -> EmptyState(
                title = if (loadFailed) "Reels did not load" else "No reels right now",
                message = if (loadFailed) {
                    "Check your connection and try again."
                } else {
                    "New reels appear here as the accounts post them."
                },
                icon = BoxIcons.Feed,
                actionLabel = "Try again",
                onAction = viewModel::refresh,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReelsPager(
    reels: List<InstagramPost>,
    startPermalink: String?,
    refreshTrigger: Long,
    onVideoError: () -> Unit,
) {
    val context = LocalContext.current
    val reelPlayer = rememberReelPlayer()
    var muted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(muted) { reelPlayer.setMuted(muted) }
    val currentOnVideoError by rememberUpdatedState(onVideoError)
    DisposableEffect(reelPlayer) {
        reelPlayer.onError = { currentOnVideoError() }
        onDispose { reelPlayer.onError = {} }
    }

    val initialPage = remember { startIndex(reels, startPermalink) }
    val pagerState = rememberPagerState(initialPage = initialPage) { reels.size }
    val currentReels by rememberUpdatedState(reels)

    // Keeps the reel on screen when a reload reorders the list.
    var settledId by remember { mutableStateOf(reels.getOrNull(initialPage)?.id) }
    LaunchedEffect(pagerState.settledPage) { settledId = currentReels.getOrNull(pagerState.settledPage)?.id }
    LaunchedEffect(reels) {
        val index = reels.indexOfFirst { it.id == settledId }
        if (index >= 0 && index != pagerState.currentPage) pagerState.scrollToPage(index)
    }

    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) pagerState.animateScrollToPage(0)
    }

    // Fetches the next covers at once and the next videos once the active one has started.
    LaunchedEffect(pagerState.settledPage, reels) {
        val page = pagerState.settledPage
        prefetchImages(context, (page + 1..page + CoverPrefetchCount).mapNotNull { reels.getOrNull(it)?.coverUrl() })
        val activeKey = reels.getOrNull(page)?.playableVideoUrl()?.let(InstagramCuration::cacheKey)
        if (activeKey != null) {
            withTimeoutOrNull(2_500) { snapshotFlow { reelPlayer.firstFrameKey }.first { it == activeKey } }
        }
        (page + 1..page + VideoPrefetchCount)
            .mapNotNull { reels.getOrNull(it)?.playableVideoUrl() }
            .forEach { ReelMediaCache.prefetch(context, it) }
    }

    VerticalPager(
        state = pagerState,
        key = { reels[it].id },
        beyondBoundsPageCount = 1,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        ReelPage(
            post = reels[page],
            active = page == pagerState.settledPage,
            reelPlayer = reelPlayer,
            muted = muted,
            onToggleMute = { muted = !muted },
        )
    }
}

/** Index of the reel with [permalink], matched by shortcode as well; 0 when it is not listed. */
private fun startIndex(reels: List<InstagramPost>, permalink: String?): Int {
    if (permalink.isNullOrBlank()) return 0
    val exact = reels.indexOfFirst { it.permalink == permalink }
    if (exact >= 0) return exact
    val code = InstagramCuration.ShortcodePattern.find(permalink)?.groupValues?.getOrNull(1) ?: return 0
    return reels.indexOfFirst { it.shortcode() == code }.coerceAtLeast(0)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReelPage(
    post: InstagramPost,
    active: Boolean,
    reelPlayer: ReelPlayer,
    muted: Boolean,
    onToggleMute: () -> Unit,
) {
    val context = LocalContext.current
    val colors = BoxTheme.colors
    val openInInstagram = {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(post.permalink))) }
        Unit
    }
    val items = post.children?.data.orEmpty()
    // Instagram withholds the video file of many reels; those play through its embedded player,
    // which shows the account, caption and actions itself.
    val embed = post.needsEmbed()
    val carouselPager = if (!embed && post.isCarouselPost() && items.isNotEmpty()) rememberPagerState { items.size } else null
    val showsSoundControl = if (carouselPager != null) {
        items.getOrNull(carouselPager.settledPage)?.let { it.isVideo() && !it.media_url.isNullOrBlank() } == true
    } else {
        post.playableVideoUrl() != null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        if (embed) {
            ReelEmbed(post = post, active = active, reelPlayer = reelPlayer, onOpenInInstagram = openInInstagram)
        } else {
            if (carouselPager != null) {
                HorizontalPager(
                    state = carouselPager,
                    key = { items[it].id },
                    modifier = Modifier.fillMaxSize(),
                ) { slide ->
                    CarouselSlide(
                        item = items[slide],
                        active = active && slide == carouselPager.settledPage,
                        reelPlayer = reelPlayer,
                        muted = muted,
                        onOpenInInstagram = openInInstagram,
                    )
                }
            } else {
                ReelVideo(
                    cover = post.coverUrl(),
                    url = post.playableVideoUrl(),
                    active = active,
                    reelPlayer = reelPlayer,
                    muted = muted,
                    onOpenInInstagram = openInInstagram,
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.38f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, colors.ground.copy(alpha = 0.55f), colors.ground.copy(alpha = 0.92f)),
                        ),
                    ),
            )

            if (carouselPager != null && items.size > 1) {
                SlideDots(
                    count = items.size,
                    selected = carouselPager.currentPage,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                        .semantics { contentDescription = "Slide ${carouselPager.currentPage + 1} of ${items.size}" },
                )
            }

            ReelDetails(
                post = post,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, end = 76.dp, bottom = 20.dp),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val actionBackground = colors.ground.copy(alpha = 0.55f)
                if (showsSoundControl) {
                    SquareIconButton(
                        icon = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        contentDescription = if (muted) "Turn sound on" else "Turn sound off",
                        onClick = onToggleMute,
                        size = 48.dp,
                        iconSize = 20.dp,
                        background = actionBackground,
                    )
                }
                SquareIconButton(
                    icon = BoxIcons.Share,
                    contentDescription = "Share reel",
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, post.permalink)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, null)) }
                    },
                    size = 48.dp,
                    iconSize = 20.dp,
                    background = actionBackground,
                )
                SquareIconButton(
                    icon = Icons.Filled.OpenInNew,
                    contentDescription = "Open in Instagram",
                    onClick = openInInstagram,
                    size = 48.dp,
                    iconSize = 19.dp,
                    background = actionBackground,
                )
            }
        }
    }
}

/**
 * A reel whose video file Instagram withholds, played through Instagram's embedded player. Only the
 * reel on screen loads the player; the others show their cover. The player is scaled to fit the
 * screen and centred. A transparent layer above it leaves vertical swipes to the reels pager and
 * passes taps to the player; links in the player open Instagram.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReelEmbed(
    post: InstagramPost,
    active: Boolean,
    reelPlayer: ReelPlayer,
    onOpenInInstagram: () -> Unit,
) {
    val colors = BoxTheme.colors
    LaunchedEffect(active) { if (active) reelPlayer.stop() }
    val embedUrl = post.embedUrl()
    if (!active || embedUrl == null) {
        MediaImage(
            model = post.coverUrl(),
            contentScale = ContentScale.Fit,
            background = colors.ground,
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    val context = LocalContext.current
    var ready by remember(embedUrl) { mutableStateOf(false) }
    var failed by remember(embedUrl) { mutableStateOf(false) }
    val webView = remember(embedUrl) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }

                override fun onPageFinished(view: WebView, url: String) {
                    view.fitEmbed()
                    // The player lays itself out after the page loads; fit it again once it has.
                    view.postDelayed({
                        view.fitEmbed()
                        ready = true
                    }, EmbedSettleMs)
                    view.postDelayed({ view.fitEmbed() }, EmbedSettleMs * 3)
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) failed = true
                }
            }
            loadUrl(embedUrl)
        }
    }
    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(webView) { detectTapGestures(onTap = { webView.tapAt(it.x, it.y) }) },
        )
        if (!ready && !failed) {
            MediaImage(
                model = post.coverUrl(),
                contentScale = ContentScale.Fit,
                background = colors.ground,
                modifier = Modifier.fillMaxSize(),
            )
            CircularProgressIndicator(
                color = colors.text,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp),
            )
        }
        if (failed) {
            UnavailablePanel(
                title = "This reel did not load",
                message = "Check your connection and try again, or watch it on Instagram.",
                primaryLabel = "Try again",
                onPrimary = {
                    failed = false
                    ready = false
                    webView.reload()
                },
                secondaryLabel = "Watch on Instagram",
                onSecondary = onOpenInInstagram,
            )
        }
    }
}

/** Time the embedded player needs to lay itself out after its page loads. */
private const val EmbedSettleMs = 700L

/**
 * Scales the embedded player so the whole of it fits the view, centres it vertically, and darkens
 * the page around it to match the reels screen.
 */
private fun WebView.fitEmbed() {
    val viewHeight = height / resources.displayMetrics.density
    if (viewHeight <= 0f) return
    evaluateJavascript(
        """
        (function() {
          var b = document.body;
          if (!b) return;
          b.style.zoom = 1;
          b.style.marginTop = '0px';
          // Only the page around Instagram's card turns black; the card keeps its own colours.
          document.documentElement.style.background = '#000';
          var h = document.documentElement.scrollHeight;
          var s = Math.min(1, $viewHeight / h);
          b.style.zoom = s;
          b.style.marginTop = Math.max(0, ($viewHeight - h * s) / 2 / s) + 'px';
        })();
        """.trimIndent(),
        null,
    )
}

/** Delivers a tap at ([x], [y]) to the web view, as if the finger had touched it there. */
private fun WebView.tapAt(x: Float, y: Float) {
    val down = SystemClock.uptimeMillis()
    val press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0)
    val release = MotionEvent.obtain(down, down + 50, MotionEvent.ACTION_UP, x, y, 0)
    dispatchTouchEvent(press)
    dispatchTouchEvent(release)
    press.recycle()
    release.recycle()
}

/** One carousel slide: a video plays like a reel, an image fits the screen. */
@Composable
private fun CarouselSlide(
    item: InstagramMedia,
    active: Boolean,
    reelPlayer: ReelPlayer,
    muted: Boolean,
    onOpenInInstagram: () -> Unit,
) {
    if (item.isVideo()) {
        ReelVideo(
            cover = item.stillUrl(),
            url = item.media_url?.takeIf { it.isNotBlank() },
            active = active,
            reelPlayer = reelPlayer,
            muted = muted,
            onOpenInInstagram = onOpenInInstagram,
        )
    } else {
        LaunchedEffect(active) { if (active) reelPlayer.stop() }
        MediaImage(
            model = item.stillUrl(),
            contentScale = ContentScale.Fit,
            background = BoxTheme.colors.ground,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * A reel's video. While [active], [url] plays through [reelPlayer] and the cover stays above the
 * surface until the first frame is drawn; a tap pauses and resumes. Without a [url], or after a
 * playback error, the cover stays with a panel that offers Instagram, and a retry after errors.
 */
@Composable
private fun ReelVideo(
    cover: String?,
    url: String?,
    active: Boolean,
    reelPlayer: ReelPlayer,
    muted: Boolean,
    onOpenInInstagram: () -> Unit,
) {
    val colors = BoxTheme.colors
    val key = remember(url) { url?.let(InstagramCuration::cacheKey) }
    var paused by remember(url) { mutableStateOf(false) }
    LaunchedEffect(active, url) {
        paused = false
        if (!active) return@LaunchedEffect
        if (url != null) reelPlayer.play(url, muted) else reelPlayer.stop()
    }
    LaunchedEffect(paused) {
        if (active && key != null && reelPlayer.loadedKey == key) {
            if (paused) reelPlayer.pause() else reelPlayer.resume()
        }
    }

    val failed = key != null && reelPlayer.failedKey == key
    val showsVideo = active && key != null && !failed && reelPlayer.loadedKey == key
    val started = showsVideo && reelPlayer.firstFrameKey == key
    val waiting = showsVideo && (!started || reelPlayer.isBuffering) && !paused
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        showSpinner = false
        if (waiting) {
            delay(SpinnerDelayMs)
            showSpinner = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (showsVideo) {
                    Modifier.quietClickable(onClickLabel = if (paused) "Play" else "Pause") { paused = !paused }
                } else {
                    Modifier
                },
            ),
    ) {
        if (showsVideo) {
            ReelSurface(reelPlayer = reelPlayer, modifier = Modifier.matchParentSize())
        }
        if (!started) {
            MediaImage(
                model = cover,
                contentScale = ContentScale.Fit,
                background = colors.ground,
                modifier = Modifier.matchParentSize(),
            )
        }
        when {
            url == null -> UnavailablePanel(
                title = "This reel plays on Instagram",
                message = "Instagram does not share this video with other apps, usually because of its music.",
                primaryLabel = "Watch on Instagram",
                onPrimary = onOpenInInstagram,
            )
            failed -> UnavailablePanel(
                title = "This reel did not play",
                message = "Check your connection and try again, or watch it on Instagram.",
                primaryLabel = "Try again",
                onPrimary = { reelPlayer.play(url, muted) },
                secondaryLabel = "Watch on Instagram",
                onSecondary = onOpenInInstagram,
            )
            showsVideo && paused -> PlayBadge(size = 64.dp, modifier = Modifier.align(Alignment.Center))
            showSpinner -> CircularProgressIndicator(
                color = colors.text,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(32.dp),
            )
        }
    }
}

/** A card over the dimmed cover with the message and one or two actions side by side. */
@Composable
private fun BoxScope.UnavailablePanel(
    title: String,
    message: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val colors = BoxTheme.colors
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(colors.ground.copy(alpha = 0.6f)),
    )
    Column(
        modifier = Modifier
            .align(Alignment.Center)
            .padding(horizontal = Gutter)
            .fillMaxWidth()
            .clip(CardShape)
            .background(colors.card)
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 16.dp),
    ) {
        Text(text = title, style = BoxTheme.type.cardTitle.copy(fontSize = 18.sp, lineHeight = 23.sp), color = colors.text)
        Spacer(Modifier.height(6.dp))
        Text(text = message, style = BoxTheme.type.body, color = colors.textSoft)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(text = primaryLabel, onClick = onPrimary, modifier = Modifier.weight(1f))
            if (secondaryLabel != null && onSecondary != null) {
                CardButton(text = secondaryLabel, onClick = onSecondary, primary = false, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Account, age and caption of a reel; a tap on the caption shows more of it. */
@Composable
private fun ReelDetails(post: InstagramPost, modifier: Modifier = Modifier) {
    val colors = BoxTheme.colors
    var expanded by remember(post.id) { mutableStateOf(false) }
    val caption = post.caption?.trim().orEmpty()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = post.handle(),
                style = BoxTheme.type.rowTitle,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val age = relativeAge(post.timestamp)
            if (age.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(text = age, style = BoxTheme.type.caption, color = colors.textOnMedia, maxLines = 1)
            }
        }
        if (caption.isNotEmpty()) {
            // Cut at a whole word, two lines until tapped.
            WholeWordText(
                text = caption,
                style = BoxTheme.type.body.copy(lineHeight = 20.sp),
                color = colors.textSoft,
                maxLines = if (expanded) 8 else 2,
                modifier = Modifier.quietClickable(onClickLabel = if (expanded) "Show less" else "Show more") { expanded = !expanded },
            )
        }
    }
}

/** Placeholder while the reels load: the full-bleed frame and the details block of a reel. */
@Composable
private fun ReelSkeleton() {
    Box(Modifier.fillMaxSize()) {
        SkeletonBlock(Modifier.fillMaxSize(), shape = RectangleShape)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 76.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .width(110.dp)
                    .height(13.dp)
                    .background(BoxTheme.colors.raised, RoundedCornerShape(4.dp)),
            )
            Box(
                Modifier
                    .fillMaxWidth(0.8f)
                    .height(12.dp)
                    .background(BoxTheme.colors.raised, RoundedCornerShape(4.dp)),
            )
        }
    }
}
